package com.reco1l.verktex.ui

import com.reco1l.verktex.ResolutionPolicy
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec4
import kotlin.math.max

/**
 * The space a root of the engine (a scene of the stack, the overlays) is laid out in, and how it's
 * placed in the window: a [width] by [height] space drawn scaled by [scale] and moved by
 * [offsetX], [offsetY], in window pixels. It's the window itself unless the engine's
 * [resolution policy][com.reco1l.verktex.Verktex.resolutionPolicy] says otherwise.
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
     * content) is kept as it is, scaled. What the window cuts of the space isn't safe either.
     */
    fun toLocalSafeArea(windowSafeArea: Vec4): Vec4 {
        if (isWindow) {
            return windowSafeArea
        }

        fun inset(value: Float, bar: Float) = when {
            bar < 0f -> (value - bar) / scale
            value <= 0f -> value / scale
            else -> max(0f, value - bar) / scale
        }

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
         * The space of a root in a window of [windowWidth] by [windowHeight] pixels: the [policy]'s, or the window's
         * while it has no size.
         */
        fun of(windowWidth: Float, windowHeight: Float, policy: ResolutionPolicy): RootSpace {
            if (windowWidth <= 0f || windowHeight <= 0f) {
                return RootSpace(windowWidth, windowHeight)
            }
            return policy.spaceFor(windowWidth, windowHeight)
        }
    }
}
