package com.reco1l.verktex.graphics

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Vec4
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Joins the commands of a recorded frame that draw with the same state but have others between them, see
 * [Renderer.mergesCommands]: a command is drawn along with an earlier one when nothing between them draws in the pixels
 * it does, which gives the same picture.
 *
 * One that can't join any goes back next to the first with its shader, under the same condition: the background of a card doesn't keep what's over it from joining
 * the content of the cards before.
 *
 * A command whose vertices are inside its scissor, and where its clip covers every pixel whole, draws the same without
 * them, so it can join those of other components: the text of all the cards of a list, each with a clip of its own.
 */
internal class CommandMerger {

    // The commands left, as they were found. Each has a slot here and in what follows, and order has the slots as they're
    // drawn.
    private val merged = ArrayList<DrawCommand>()
    private var order = IntArray(64)

    // The place in order of each slot, once it's known.
    private var places = IntArray(64)

    // What each merged command needs of its scissor and its clip.
    private val scissors = ArrayList<Vec4?>()
    private val clips = ArrayList<ShaderClip?>()

    // The pixels each merged command may draw: left, top, right and bottom.
    private var bounds = IntArray(64 * 4)

    // The slot of each command given.
    private var indices = IntArray(64)

    // Those of the command being placed.
    private val current = IntArray(4)
    private val scissorPixels = IntArray(4)


    /**
     * The edge of the pixels the command at [index] may draw, after the last [merge]: 0 to 3, its left, top, right and
     * bottom.
     */
    fun boundsOf(index: Int, edge: Int): Int = bounds[order[index] * 4 + edge]

    /**
     * Merges [commands] in place, moving the rectangles of [occluders] along with them. Calls [release] with each
     * command that joined another one, whose buffer isn't needed anymore.
     *
     * [damage] gives the bounds of the commands whose vertices don't tell them, null when it didn't read this frame.
     */
    fun merge(
        commands: ArrayDeque<DrawCommand>,
        occluders: Occluders,
        splitter: ClipSplitter,
        damage: FrameDamage?,
        origin: FramebufferOrigin,
        windowWidth: Int,
        windowHeight: Int,
        release: (DrawCommand) -> Unit,
    ) {
        val count = commands.size
        if (indices.size < count) indices = IntArray(max(count, indices.size * 2))
        if (order.size < count) order = IntArray(max(count, order.size * 2))
        if (places.size < count) places = IntArray(max(count, places.size * 2))
        if (bounds.size < count * 4) bounds = IntArray(max(count * 4, bounds.size * 2))

        // The place nothing goes before: after the last command that depends on what was drawn until it.
        var barrier = 0
        var isReordered = false

        for (i in 0 until count) {
            val command = commands[i]

            findScissorPixels(command.scissor, origin, windowWidth, windowHeight)
            scissorPixels.copyInto(current)

            var scissor = command.scissor
            var clip = command.clip
            val isMergeable = isMergeable(command)

            if (isMergeable) {
                findVertices(command)

                val isInScissor = scissor == null || (current[0] >= scissorPixels[0] && current[1] >= scissorPixels[1] &&
                    current[2] <= scissorPixels[2] && current[3] <= scissorPixels[3])

                if (clip != null && clip.isClipping && scissor != null && isInScissor && splitter.isCovered(clip, scissor, current, origin, windowHeight)) {
                    clip = clip.withoutClipping
                }
                // A clip is split by its scissor, see ClipSplitter.
                if (isInScissor && clip?.isClipping != true) scissor = null

                current[0] = max(current[0], scissorPixels[0])
                current[1] = max(current[1], scissorPixels[1])
                current[2] = min(current[2], scissorPixels[2])
                current[3] = min(current[3], scissorPixels[3])
            } else if (damage != null) {
                for (edge in 0..3) current[edge] = damage.boundsOf(i, edge)
            }

            place = merged.size
            val into = if (isMergeable) findEarliest(command, scissor, clip, barrier, occluders.has(i)) else -1
            if (into >= 0) {
                append(command, into)
                indices[i] = into
                release(command)
                continue
            }

            val slot = merged.size
            if (place < slot) {
                order.copyInto(order, place + 1, place, slot)
                isReordered = true
            }
            order[place] = slot
            if (command.clearDepth || command.captureTexture != null || command.target != null || command.depthState.enabled) {
                barrier = slot + 1
            }

            indices[i] = slot
            current.copyInto(bounds, merged.size * 4)
            merged += command
            scissors += scissor
            clips += clip
        }

        if (merged.size < count || isReordered) {
            commands.clear()
            for (i in 0 until merged.size) {
                commands.addLast(merged[order[i]])
                places[order[i]] = i
            }
            for (i in 0 until count) indices[i] = places[indices[i]]
            occluders.move(indices)
        }
        merged.clear()
        scissors.clear()
        clips.clear()
    }

    // The buffer has to be the renderer's own and only of this command, with its vertices in the window's pixels.
    private fun isMergeable(command: DrawCommand): Boolean =
        command.buffer != null && command.instanceBuffer == null && command.firstVertex == 0 && command.vertexCount < 0 &&
            command.target == null && !command.depthState.enabled && command.texture?.isExternal != true &&
            command.vertexLayout.isInPixels

    // Where the command being placed goes if it joins no other, see findEarliest.
    private var place = 0

    /**
     * The slot of the first command from [barrier] on the one being placed can be drawn with, or -1, setting [place]. The first one rather than the
     * nearest: in a list of cards each layer of a card joins the same layer of the first one.
     */
    private fun findEarliest(command: DrawCommand, scissor: Vec4?, clip: ShaderClip?, barrier: Int, isOccluder: Boolean): Int {
        var earliest = -1
        val last = max(barrier, merged.size - MAX_DISTANCE)
        for (at in merged.lastIndex downTo last) {
            val i = order[at]
            val overlaps = overlaps(i)
            // An opaque box hides what's under it only from a later command, see Renderer.isWorthACommand.
            if (!(overlaps && isOccluder) && canMerge(merged[i], command) && scissors[i] == scissor && isSame(clips[i], clip)) {
                earliest = i
            }
            // Next to those with its shader, so that it isn't in the way of the ones after it.
            if (merged[i].shader === command.shader) place = at + 1
            if (overlaps) break
        }
        while (place < merged.size && merged[order[place]].shader === command.shader) place++
        return earliest
    }

    private fun overlaps(index: Int): Boolean {
        val at = index * 4
        return current[0] < bounds[at + 2] && current[2] > bounds[at] && current[1] < bounds[at + 3] && current[3] > bounds[at + 1]
    }

    // Boxes don't sample the texture of the UI shader, see Renderer.setUIState.
    private fun canMerge(into: DrawCommand, command: DrawCommand): Boolean =
        into.shader === command.shader &&
            into.vertexLayout === command.vertexLayout &&
            into.isQuads == command.isQuads &&
            isMergeable(into) &&
            (into.texture === command.texture || ((into.texture == null || command.texture == null) && BuiltIn.Shaders.isUI(command.shader))) &&
            into.blendMode == command.blendMode &&
            into.depthState == command.depthState &&
            (into.uniformSet === command.uniformSet || into.uniformSet == command.uniformSet)

    private fun isSame(a: ShaderClip?, b: ShaderClip?): Boolean {
        if (a === b) return true
        val first = a ?: ShaderClip.NONE
        val second = b ?: ShaderClip.NONE
        return first.transform == second.transform && first.translation == second.translation && first.rect == second.rect &&
            first.radii == second.radii && first.scrim == second.scrim
    }

    private fun append(command: DrawCommand, index: Int) {
        val into = merged[index]
        into.buffer!!.append(command.buffer!!)

        val texture = into.texture ?: command.texture
        if (texture !== into.texture || into.scissor !== scissors[index] || into.clip !== clips[index]) {
            merged[index] = into.copy(texture = texture, scissor = scissors[index], clip = clips[index])
        }

        val isEmpty = current[2] <= current[0] || current[3] <= current[1]
        if (isEmpty) return

        val at = index * 4
        if (bounds[at + 2] <= bounds[at] || bounds[at + 3] <= bounds[at + 1]) {
            current.copyInto(bounds, at)
            return
        }
        bounds[at] = min(bounds[at], current[0])
        bounds[at + 1] = min(bounds[at + 1], current[1])
        bounds[at + 2] = max(bounds[at + 2], current[2])
        bounds[at + 3] = max(bounds[at + 3], current[3])
    }

    // The pixels backends round the scissor to, those of the window without one.
    private fun findScissorPixels(scissor: Vec4?, origin: FramebufferOrigin, windowWidth: Int, windowHeight: Int) {
        val pixels = scissorPixels
        if (scissor == null) {
            pixels[0] = 0
            pixels[1] = 0
            pixels[2] = windowWidth
            pixels[3] = windowHeight
            return
        }
        val width = scissor.z.toInt().coerceAtLeast(0)
        val height = scissor.w.toInt().coerceAtLeast(0)
        val x = scissor.x.toInt()
        val y = when (origin) {
            FramebufferOrigin.TopLeft -> scissor.y.toInt()
            FramebufferOrigin.BottomLeft -> windowHeight - (windowHeight - scissor.y - scissor.w).toInt() - height
        }
        pixels[0] = x.coerceIn(0, windowWidth)
        pixels[1] = y.coerceIn(0, windowHeight)
        pixels[2] = (x + width).coerceIn(0, windowWidth)
        pixels[3] = (y + height).coerceIn(0, windowHeight)
    }

    // Sets current to the pixels around the vertices, wherever they are.
    private fun findVertices(command: DrawCommand) {
        val buffer = command.buffer!!
        val words = buffer.words
        val end = buffer.wordCount
        val stride = command.vertexLayout.stride / 4

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var i = 0
        while (i < end) {
            val x = Float.fromBits(words[i])
            val y = Float.fromBits(words[i + 1])
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            i += stride
        }

        if (minX > maxX || minY > maxY) {
            // Nothing is drawn without vertices.
            current[2] = current[0]
            current[3] = current[1]
            return
        }
        current[0] = floor(minX).toInt()
        current[1] = floor(minY).toInt()
        current[2] = ceil(maxX).toInt()
        current[3] = ceil(maxY).toInt()
    }


    private companion object {
        // How many commands back one is looked for, so that a frame of many that can't be joined costs little.
        const val MAX_DISTANCE = 32
    }
}
