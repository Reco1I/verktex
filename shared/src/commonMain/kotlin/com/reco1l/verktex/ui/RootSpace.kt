package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import kotlin.math.max
import kotlin.math.min

/**
 * The space a root of the engine (a scene of the stack, the overlays) is laid out in, and how it's
 * placed in the window: a [width] by [height] space drawn scaled by [scale] and moved by
 * [offsetX], [offsetY], in window pixels. It's the window itself unless the engine has a
 * [reference size][com.reco1l.verktex.Verktex.referenceSize], whose space is scaled to fit the
 * window and centered in it.
 */
internal data class RootSpace(
    val width: Float,
    val height: Float,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {

    /**
     * Whether the space is the window's, without a transformation to apply.
     */
    val isWindow
        get() = scale == 1f && offsetX == 0f && offsetY == 0f

    /**
     * Applies the transformation from this space to the window after the ones [matrix] already has.
     */
    fun applyTo(matrix: Mat2) {
        if (isWindow) {
            return
        }
        matrix.scale(scale, scale)
        matrix.translate(offsetX, offsetY)
    }

    /**
     * The window's [safe area][com.reco1l.verktex.Verktex.windowSafeArea] (left, top, right and
     * bottom, in window pixels) in this space: what of it covers the space, in its units. A cutout in
     * the bars beside the space doesn't reach it, and a negative inset (the keyboard's shift of the
     * content) is kept as it is, scaled.
     */
    fun toLocalSafeArea(windowSafeArea: Vec4): Vec4 {
        if (isWindow) {
            return windowSafeArea
        }

        fun inset(value: Float, bar: Float) = if (value <= 0f) value / scale else max(0f, value - bar) / scale

        // The space is centered, so the bars at either side are as wide as its offset.
        return Vec4(
            inset(windowSafeArea.x, offsetX),
            inset(windowSafeArea.y, offsetY),
            inset(windowSafeArea.z, offsetX),
            inset(windowSafeArea.w, offsetY),
        )
    }


    companion object {

        /**
         * The space of a root in a window of [windowWidth] by [windowHeight] pixels: the window's, or
         * [referenceSize] scaled to fit it and centered.
         */
        fun of(windowWidth: Float, windowHeight: Float, referenceSize: Vec2?): RootSpace {
            if (referenceSize == null || referenceSize.x <= 0f || referenceSize.y <= 0f || windowWidth <= 0f || windowHeight <= 0f) {
                return RootSpace(windowWidth, windowHeight)
            }

            val scale = min(windowWidth / referenceSize.x, windowHeight / referenceSize.y)

            return RootSpace(
                width = referenceSize.x,
                height = referenceSize.y,
                scale = scale,
                offsetX = (windowWidth - referenceSize.x * scale) / 2f,
                offsetY = (windowHeight - referenceSize.y * scale) / 2f,
            )
        }
    }
}
