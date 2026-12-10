package com.reco1l.verktex.ui.shape

import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.px
import kotlin.math.max
import kotlin.math.min

inline fun Container.line(builder: Line.() -> Unit) = Line().apply(builder).also { +it }

class Line : Canvas() {

    /**
     * The starting point of the line.
     */
    var fromPoint = Vec2.Zero

    /**
     * The ending point of the line.
     */
    var toPoint = Vec2.Zero

    /**
     * The width of the line.
     */
    var lineWidth = 1f.px


    // Drawn between its points, wherever its bounds are: a line of an empty component is culled by the box around its
    // points, widened by half its width, not by its bounds.
    override fun intersectsSceneRect(x: Float, y: Float, width: Float, height: Float): Boolean {
        validateTransformations()

        val half = lineWidth.toPixels() / 2f
        val left = min(fromPoint.x, toPoint.x) - half
        val top = min(fromPoint.y, toPoint.y) - half
        val right = max(fromPoint.x, toPoint.x) + half
        val bottom = max(fromPoint.y, toPoint.y) + half

        val m = localToSceneMatrix
        val corners = arrayOf(
            m.transform(left, top), m.transform(right, top), m.transform(right, bottom), m.transform(left, bottom),
        )

        return corners.minOf { it.x } <= x + width && corners.maxOf { it.x } >= x &&
            corners.minOf { it.y } <= y + height && corners.maxOf { it.y } >= y
    }

    override fun onDraw(renderer: Renderer) {
        renderer.drawLine(fromPoint.x, fromPoint.y, toPoint.x, toPoint.y, lineWidth.toPixels(), color)
    }
}
