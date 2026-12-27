package com.reco1l.verktex.graphics

import kotlin.math.max
import kotlin.math.min

/**
 * A few rectangles of the window, in pixels from its top left corner, which never overlap: what's drawn in each of them
 * is drawn once.
 */
internal class DamageRects {

    // Left, top, right and bottom of each.
    private val edges = IntArray((MAX_RECTS + 1) * 4)

    var count = 0
        private set

    /**
     * Whether it's the whole window, whatever the rectangles are.
     */
    var isWhole = false

    val area: Long
        get() {
            var total = 0L
            for (i in 0 until count) total += areaOf(left(i), top(i), right(i), bottom(i))
            return total
        }


    fun left(index: Int) = edges[index * 4]
    fun top(index: Int) = edges[index * 4 + 1]
    fun right(index: Int) = edges[index * 4 + 2]
    fun bottom(index: Int) = edges[index * 4 + 3]

    fun clear() {
        count = 0
        isWhole = false
    }

    fun addAll(other: DamageRects) {
        if (other.isWhole) isWhole = true
        for (i in 0 until other.count) add(other.left(i), other.top(i), other.right(i), other.bottom(i))
    }

    /**
     * Adds a rectangle, joined with the ones it overlaps, or is next to: one draw of a bit more is cheaper than two.
     */
    fun add(left: Int, top: Int, right: Int, bottom: Int) {
        if (right <= left || bottom <= top) return

        var x0 = left
        var y0 = top
        var x1 = right
        var y1 = bottom

        while (true) {
            // Joining may make it reach another one, all are looked at again.
            var i = 0
            while (i < count) {
                val joined = joinedArea(i, x0, y0, x1, y1)
                val overlaps = left(i) < x1 && x0 < right(i) && top(i) < y1 && y0 < bottom(i)
                if (overlaps || joined <= areaOf(x0, y0, x1, y1) + areaOf(left(i), top(i), right(i), bottom(i)) + JOINED_WASTE) {
                    x0 = min(x0, left(i))
                    y0 = min(y0, top(i))
                    x1 = max(x1, right(i))
                    y1 = max(y1, bottom(i))
                    remove(i)
                    i = 0
                } else {
                    i++
                }
            }

            if (count < MAX_RECTS) break

            // No room for another: it's joined with the one that grows the least.
            var nearest = 0
            var least = Long.MAX_VALUE
            for (j in 0 until count) {
                val growth = joinedArea(j, x0, y0, x1, y1) - areaOf(left(j), top(j), right(j), bottom(j))
                if (growth < least) {
                    least = growth
                    nearest = j
                }
            }
            x0 = min(x0, left(nearest))
            y0 = min(y0, top(nearest))
            x1 = max(x1, right(nearest))
            y1 = max(y1, bottom(nearest))
            remove(nearest)
        }

        val at = count++ * 4
        edges[at] = x0
        edges[at + 1] = y0
        edges[at + 2] = x1
        edges[at + 3] = y1
    }

    private fun remove(index: Int) {
        count--
        edges.copyInto(edges, index * 4, count * 4, count * 4 + 4)
    }

    private fun joinedArea(index: Int, x0: Int, y0: Int, x1: Int, y1: Int) =
        areaOf(min(x0, left(index)), min(y0, top(index)), max(x1, right(index)), max(y1, bottom(index)))

    private fun areaOf(x0: Int, y0: Int, x1: Int, y1: Int) = (x1 - x0).toLong() * (y1 - y0)


    companion object {
        /**
         * Each one is a pass over the commands in it.
         */
        const val MAX_RECTS = 4

        // The pixels drawn for nothing that are cheaper than another rectangle.
        private const val JOINED_WASTE = 64L * 64L
    }
}
