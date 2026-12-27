package com.reco1l.verktex.graphics

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Vec4
import kotlin.concurrent.Volatile
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Tells the part of the window that changed since the last frames, the only one that has to be drawn over a buffer that
 * still has one of them, see [Renderer.redrawsChangesOnly].
 *
 * The commands of a frame are compared with the last one's: a command that isn't the same changes the pixels it draws and
 * those it drew, and one that only has other vertices changes those of the quads that differ. Whatever can't be told
 * changes the whole window.
 */
internal class FrameDamage {

    /**
     * What's kept of a command to compare the next frame's with.
     */
    private class Record {
        // Everything it draws with but its vertices, 0 when that can't be told.
        var state = 0L

        // Whether its vertices are in the window's pixels, so they're compared one by one.
        var isInPixels = false
        var isQuads = false
        var stride = 0
        var words = IntArray(0)
        var wordCount = 0

        // The buffer and its version, which tell whether other vertices changed.
        var buffer: Buffer? = null
        var clearCount = 0
        var bufferWords = 0
        var firstVertex = 0
        var vertexCount = 0

        // The pixels it may draw: left, top, right and bottom.
        val bounds = IntArray(4)
    }

    private var records = ArrayList<Record>()
    private var recordCount = 0
    private var lastRecords = ArrayList<Record>()
    private var lastCount = 0

    // Whether lastRecords has the last frame drawn.
    private var isLastKnown = false

    private val clearColor = FloatArray(4)
    private var width = 0
    private var height = 0

    // What changed in each of the last frames drawn, the newest at historyIndex.
    private val history = Array(MAX_AGE) { DamageRects().apply { isWhole = true } }
    private var historyIndex = 0

    private val drawn = DamageRects()

    private var largeInARow = 0
    private var framesToIgnore = 0

    @Volatile
    private var isInvalidated = false


    /**
     * Has the next frame drawn whole. From any thread.
     */
    fun invalidate() {
        isInvalidated = true
    }

    /**
     * What to draw of a frame of [commands] over [clearColor], in a buffer with the frame drawn [age] frames ago (0 when it's
     * unknown), or null for all of it. To be called for each frame drawn. The result is valid until the next call.
     */
    fun next(commands: List<DrawCommand>, clearColor: FloatArray, width: Int, height: Int, origin: FramebufferOrigin, age: Int): DamageRects? {
        if (isInvalidated || width != this.width || height != this.height) {
            isInvalidated = false
            this.width = width
            this.height = height
            history.forEach { it.isWhole = true }
            isLastKnown = false
            framesToIgnore = 0
        }

        historyIndex = (historyIndex + 1) % MAX_AGE
        val damage = history[historyIndex]
        damage.clear()

        // Without a known buffer there's nothing to gain from the comparison, nor while everything changes.
        if (age == 0 || framesToIgnore > 0) {
            if (framesToIgnore > 0) framesToIgnore--
            damage.isWhole = true
            isLastKnown = false
            return null
        }

        val isKnown = isLastKnown
        val records = lastRecords.also { lastRecords = records }.also { records = it }
        val lastCount = recordCount.also { lastCount = it }
        recordCount = commands.size
        while (records.size < commands.size) records += Record()

        var isWhole = !isKnown || !clearColor.contentEquals(this.clearColor)
        for (i in commands.indices) {
            if (!read(commands[i], records[i], origin)) isWhole = true
        }
        clearColor.copyInto(this.clearColor)
        // What a frame draws into a texture may be drawn by the next one with the same commands as before.
        isLastKnown = commands.none { it.captureTexture != null || it.target != null }

        if (!isWhole) compare(records, commands.size, lastRecords, lastCount, damage)
        damage.isWhole = isWhole

        // The buffer misses what changed since the frame it has.
        drawn.clear()
        if (age > MAX_AGE) return null
        for (i in 0 until age) drawn.addAll(history[(historyIndex - i + MAX_AGE) % MAX_AGE])

        val limit = (width.toLong() * height * MAX_REDRAWN).toLong()
        val isLarge = damage.isWhole || damage.area > limit
        largeInARow = if (isLarge && isKnown) largeInARow + 1 else if (isLarge) largeInARow else 0
        if (largeInARow >= LARGE_IN_A_ROW) {
            largeInARow = LARGE_IN_A_ROW - 1
            framesToIgnore = IGNORED_FRAMES
        }

        return drawn.takeIf { !it.isWhole && it.area <= limit }
    }

    /**
     * The edge of the pixels the command at [index] of the last frame given to [next] may draw: 0 to 3, its left, top,
     * right and bottom.
     */
    fun boundsOf(index: Int, edge: Int): Int = records[index].bounds[edge]

    // Reads the command into the record. Returns false when the whole window has to be drawn.
    private fun read(command: DrawCommand, record: Record, origin: FramebufferOrigin): Boolean {
        // They take what's been drawn, or draw what isn't in the window.
        if (command.captureTexture != null || command.target != null) return false

        val texture = command.texture
        val isUnknown = texture != null && (texture.isExternal || texture.state != GPUResource.State.Loaded || texture.hasPendingUploads)
        record.state = if (isUnknown) 0L else DrawFingerprint.ofState(command, DrawFingerprint.SEED)

        val buffer = command.buffer
        val layout = command.vertexLayout
        val stride = layout.stride / 4
        val isInPixels = buffer != null && command.instanceBuffer == null && (layout === VertexLayout.Default || layout === VertexLayout.UI)
        val firstVertex = command.firstVertex
        val vertexCount = if (buffer == null) 0 else command.drawnVertexCount()

        findScissor(command.scissor, origin, record.bounds)

        if (buffer != null && isInPixels) {
            val from = firstVertex * stride
            val count = vertexCount * stride
            if (record.words.size < count) record.words = IntArray(max(count, record.words.size * 2))
            buffer.words.copyInto(record.words, 0, from, from + count)
            record.wordCount = count
            limit(record.bounds, record.words, 0, count, stride)
        } else {
            record.wordCount = 0
            // A path's vertices are placed by its transformation.
            if (buffer != null && BuiltIn.Shaders.isPath(command.shader)) {
                val matrix = command.uniformSet.entries["uTransform"] as? FloatArray
                if (matrix != null) limitPath(record.bounds, buffer.words, firstVertex * stride, (firstVertex + vertexCount) * stride, stride, matrix)
            }
        }

        record.isInPixels = isInPixels
        record.isQuads = command.isQuads
        record.stride = stride
        record.buffer = buffer
        record.clearCount = buffer?.clearCount ?: 0
        record.bufferWords = buffer?.wordCount ?: 0
        record.firstVertex = firstVertex
        record.vertexCount = vertexCount
        return true
    }

    // The pixels backends round the scissor to, those of the window without one.
    private fun findScissor(scissor: Vec4?, origin: FramebufferOrigin, bounds: IntArray) {
        if (scissor == null) {
            bounds[0] = 0
            bounds[1] = 0
            bounds[2] = width
            bounds[3] = height
            return
        }
        val scissorWidth = scissor.z.toInt().coerceAtLeast(0)
        val scissorHeight = scissor.w.toInt().coerceAtLeast(0)
        val x = scissor.x.toInt()
        val y = when (origin) {
            FramebufferOrigin.TopLeft -> scissor.y.toInt()
            FramebufferOrigin.BottomLeft -> height - (height - scissor.y - scissor.w).toInt() - scissorHeight
        }
        bounds[0] = x.coerceIn(0, width)
        bounds[1] = y.coerceIn(0, height)
        bounds[2] = (x + scissorWidth).coerceIn(0, width)
        bounds[3] = (y + scissorHeight).coerceIn(0, height)
    }

    private var minX = 0f
    private var minY = 0f
    private var maxX = 0f
    private var maxY = 0f

    private fun findVertices(words: IntArray, from: Int, to: Int, stride: Int) {
        minX = Float.POSITIVE_INFINITY
        minY = Float.POSITIVE_INFINITY
        maxX = Float.NEGATIVE_INFINITY
        maxY = Float.NEGATIVE_INFINITY
        var i = from
        while (i < to) {
            val x = Float.fromBits(words[i])
            val y = Float.fromBits(words[i + 1])
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            i += stride
        }
    }

    // Limits the bounds to those of the vertices.
    private fun limit(bounds: IntArray, words: IntArray, from: Int, to: Int, stride: Int) {
        findVertices(words, from, to, stride)
        limitToVertices(bounds)
    }

    private fun limitPath(bounds: IntArray, words: IntArray, from: Int, to: Int, stride: Int, matrix: FloatArray) {
        findVertices(words, from, to, stride)
        if (minX > maxX) return limitToVertices(bounds)

        val x0 = min(minX * matrix[0], maxX * matrix[0]) + min(minY * matrix[4], maxY * matrix[4]) + matrix[12]
        val x1 = max(minX * matrix[0], maxX * matrix[0]) + max(minY * matrix[4], maxY * matrix[4]) + matrix[12]
        val y0 = min(minX * matrix[1], maxX * matrix[1]) + min(minY * matrix[5], maxY * matrix[5]) + matrix[13]
        val y1 = max(minX * matrix[1], maxX * matrix[1]) + max(minY * matrix[5], maxY * matrix[5]) + matrix[13]
        minX = x0 - 1f
        minY = y0 - 1f
        maxX = x1 + 1f
        maxY = y1 + 1f
        limitToVertices(bounds)
    }

    private fun limitToVertices(bounds: IntArray) {
        // Nothing is drawn without vertices.
        if (minX > maxX || minY > maxY) {
            bounds[2] = bounds[0]
            bounds[3] = bounds[1]
            return
        }
        bounds[0] = max(bounds[0], floor(minX).toInt())
        bounds[1] = max(bounds[1], floor(minY).toInt())
        bounds[2] = min(bounds[2], ceil(maxX).toInt())
        bounds[3] = min(bounds[3], ceil(maxY).toInt())
    }

    private fun compare(records: List<Record>, count: Int, lastRecords: List<Record>, lastCount: Int, damage: DamageRects) {
        // The commands added or removed are between those that are the same at the start and at the end.
        var start = 0
        var end = 0
        if (count != lastCount) {
            val common = min(count, lastCount)
            while (start < common && isAligned(records[start], lastRecords[start])) start++
            while (end < common - start && isAligned(records[count - 1 - end], lastRecords[lastCount - 1 - end])) end++
        } else {
            start = count
        }

        for (i in 0 until start) compare(records[i], lastRecords[i], damage)
        for (i in 1..end) compare(records[count - i], lastRecords[lastCount - i], damage)
        // A depth clear has the bounds of the window, as it may change all that's tested after it.
        for (i in start until count - end) damage.add(records[i].bounds)
        for (i in start until lastCount - end) damage.add(lastRecords[i].bounds)
    }

    private fun isAligned(record: Record, last: Record) = record.state == last.state

    private fun compare(record: Record, last: Record, damage: DamageRects) {
        if (record.state == 0L || record.state != last.state) {
            damage.add(record.bounds)
            damage.add(last.bounds)
            return
        }

        if (!record.isInPixels) {
            if (record.buffer !== last.buffer || record.clearCount != last.clearCount || record.bufferWords != last.bufferWords ||
                record.firstVertex != last.firstVertex || record.vertexCount != last.vertexCount) {
                damage.add(record.bounds)
                damage.add(last.bounds)
            }
            return
        }

        val group = record.stride * (if (record.isQuads) 4 else 3)
        if (record.wordCount == last.wordCount) {
            compareGroups(record, last, group, damage)
            return
        }

        if (record.wordCount % group != 0 || last.wordCount % group != 0) {
            damage.add(record.bounds)
            damage.add(last.bounds)
            return
        }

        // Vertices were added or removed: between the groups that are the same at the start and at the end.
        val common = min(record.wordCount, last.wordCount)
        var start = 0
        while (start + group <= common && isSame(record, start, last, start, group)) start += group
        var end = 0
        while (end + group <= common - start && isSame(record, record.wordCount - end - group, last, last.wordCount - end - group, group)) end += group

        addGroup(record, start, record.wordCount - end, damage)
        addGroup(last, start, last.wordCount - end, damage)
    }

    // Compares them a quad or a triangle at a time.
    private fun compareGroups(record: Record, last: Record, group: Int, damage: DamageRects) {
        var i = 0
        while (i < record.wordCount) {
            val end = min(i + group, record.wordCount)
            if (!isSame(record, i, last, i, end - i)) {
                addGroup(record, i, end, damage)
                addGroup(last, i, end, damage)
            }
            i = end
        }
    }

    private fun isSame(record: Record, at: Int, last: Record, lastAt: Int, count: Int): Boolean {
        val words = record.words
        val lastWords = last.words
        for (i in 0 until count) {
            if (words[at + i] != lastWords[lastAt + i]) return false
        }
        return true
    }

    private val groupBounds = IntArray(4)

    private fun addGroup(record: Record, from: Int, to: Int, damage: DamageRects) {
        if (from >= to) return
        record.bounds.copyInto(groupBounds)
        limit(groupBounds, record.words, from, to, record.stride)
        damage.add(groupBounds)
    }

    private fun DamageRects.add(bounds: IntArray) = add(bounds[0], bounds[1], bounds[2], bounds[3])


    private companion object {
        // The oldest frame a buffer can have, swap chains have two to four.
        const val MAX_AGE = 4

        // The part of the window from which all of it is drawn: a tiler reads back what it keeps.
        const val MAX_REDRAWN = 0.7f

        // While this many frames in a row change most of the window, only some are compared.
        const val LARGE_IN_A_ROW = 4
        const val IGNORED_FRAMES = 8
    }
}
