package com.reco1l.verktex.graphics

import kotlin.math.max
import kotlin.math.min

/**
 * The opaque rectangles recorded in a frame, in window pixels, with the index of the command each is in, see
 * [Renderer.cullsOccluded]. Up to [CAPACITY], the largest ones.
 *
 * It also takes the large draws ([addCovered]), opaque or not, to tell which rectangles hide any: writing one that hides
 * nothing to the depth buffer costs pixels and saves none.
 */
internal class Occluders {

    var count = 0
        private set

    private val commands = IntArray(CAPACITY)

    // Left, top, right and bottom of each.
    private val rects = FloatArray(CAPACITY * 4)

    private var coveredCount = 0
    private val coveredCommands = IntArray(CAPACITY)
    private val coveredRects = FloatArray(CAPACITY * 4)


    fun clear() {
        count = 0
        coveredCount = 0
    }

    /**
     * Adds a rectangle of the command [command], the commands being added in order. When there's no room it takes the
     * place of the smallest one, unless it's smaller.
     */
    fun add(command: Int, left: Float, top: Float, right: Float, bottom: Float) {
        if (count == CAPACITY) {
            var smallest = 0
            for (i in 1 until count) {
                if (area(i) < area(smallest)) smallest = i
            }
            if ((right - left) * (bottom - top) <= area(smallest)) return

            // Removed, keeping the order.
            commands.copyInto(commands, smallest, smallest + 1, count)
            rects.copyInto(rects, smallest * 4, (smallest + 1) * 4, count * 4)
            count--
        }

        commands[count] = command
        rects[count * 4] = left
        rects[count * 4 + 1] = top
        rects[count * 4 + 2] = right
        rects[count * 4 + 3] = bottom
        count++
    }

    /**
     * Adds the bounds of a large draw of the command [command], which rectangles of later ones may hide. The first
     * ones are kept, those with the most over them.
     */
    fun addCovered(command: Int, left: Float, top: Float, right: Float, bottom: Float) {
        if (coveredCount == CAPACITY) return

        coveredCommands[coveredCount] = command
        coveredRects[coveredCount * 4] = left
        coveredRects[coveredCount * 4 + 1] = top
        coveredRects[coveredCount * 4 + 2] = right
        coveredRects[coveredCount * 4 + 3] = bottom
        coveredCount++
    }

    /**
     * Drops the rectangles that hide less than [MIN_HIDDEN] of their own area of the large draws of earlier commands,
     * of those before [tested].
     */
    fun keepHiding(tested: Int) {
        var kept = 0
        for (i in 0 until count) {
            var hidden = 0f
            for (j in 0 until coveredCount) {
                if (coveredCommands[j] >= tested || coveredCommands[j] >= commands[i]) break

                val width = min(rects[i * 4 + 2], coveredRects[j * 4 + 2]) - max(rects[i * 4], coveredRects[j * 4])
                val height = min(rects[i * 4 + 3], coveredRects[j * 4 + 3]) - max(rects[i * 4 + 1], coveredRects[j * 4 + 1])
                if (width > 0f && height > 0f) hidden += width * height
            }
            if (hidden < area(i) * MIN_HIDDEN) continue

            commands[kept] = commands[i]
            rects.copyInto(rects, kept * 4, i * 4, i * 4 + 4)
            kept++
        }
        count = kept
    }

    /**
     * Drops the rectangles of the commands from [command] on.
     */
    fun keepBefore(command: Int) {
        while (count > 0 && commands[count - 1] >= command) count--
    }

    /**
     * Whether a rectangle is in the command [command].
     */
    fun has(command: Int): Boolean {
        for (i in 0 until count) {
            if (commands[i] == command) return true
        }
        return false
    }

    /**
     * Gives each rectangle the command its own was joined to, [indices] having the new index of each command.
     */
    fun move(indices: IntArray) {
        for (i in 0 until count) commands[i] = indices[commands[i]]
        for (i in 0 until coveredCount) coveredCommands[i] = indices[coveredCommands[i]]
        sort(commands, rects, count)
        sort(coveredCommands, coveredRects, coveredCount)
    }

    // By command, keeping the order of those of the same one. They're few and mostly sorted.
    private fun sort(commands: IntArray, rects: FloatArray, count: Int) {
        for (i in 1 until count) {
            var j = i
            while (j > 0 && commands[j - 1] > commands[j]) {
                val command = commands[j]
                commands[j] = commands[j - 1]
                commands[j - 1] = command
                for (edge in 0..3) {
                    val value = rects[j * 4 + edge]
                    rects[j * 4 + edge] = rects[j * 4 - 4 + edge]
                    rects[j * 4 - 4 + edge] = value
                }
                j--
            }
        }
    }

    /**
     * The command of a rectangle, from the front (the last added) to the back.
     */
    fun commandAt(index: Int): Int = commands[count - 1 - index]

    /**
     * Writes the rectangles to [buffer] from the front to the back, [VERTICES] vertices of [VertexLayout.Default] each.
     */
    fun writeFrontToBack(buffer: Buffer) {
        for (i in count - 1 downTo 0) {
            val left = rects[i * 4]
            val top = rects[i * 4 + 1]
            val right = rects[i * 4 + 2]
            val bottom = rects[i * 4 + 3]

            buffer.putVertex(left, top, 0f, 0f, -1)
            buffer.putVertex(right, top, 0f, 0f, -1)
            buffer.putVertex(right, bottom, 0f, 0f, -1)

            buffer.putVertex(left, top, 0f, 0f, -1)
            buffer.putVertex(right, bottom, 0f, 0f, -1)
            buffer.putVertex(left, bottom, 0f, 0f, -1)
        }
    }

    private fun area(index: Int): Float =
        (rects[index * 4 + 2] - rects[index * 4]) * (rects[index * 4 + 3] - rects[index * 4 + 1])


    companion object {
        const val CAPACITY = 32
        const val VERTICES = 6
        private const val MIN_HIDDEN = 0.5f
    }
}
