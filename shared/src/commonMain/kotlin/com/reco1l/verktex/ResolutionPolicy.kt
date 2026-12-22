package com.reco1l.verktex

import com.reco1l.verktex.ui.RootSpace
import kotlin.jvm.JvmOverloads
import kotlin.math.max
import kotlin.math.min

/**
 * The resolution the engine lays everything out in, and how it covers the window: [Verktex.resolutionPolicy]. The
 * scenes, the overlays and the diagnostics (the debug tools, the performance overlay) all follow it, so an
 * application designed for a fixed resolution looks the same on every window, the engine's own tools included.
 *
 * It's not a resolution to render at: everything is drawn at the window's, which
 * [VerktexSettings.ResolutionScale][com.reco1l.verktex.settings.VerktexSettings.ResolutionScale] lowers without
 * changing anything of the layout.
 */
sealed class ResolutionPolicy {

    /**
     * What a density independent pixel is worth in the resolution's pixels, whatever the display's density: a fixed
     * resolution is already scaled to the window, which the density would scale again. Null follows the display.
     */
    abstract val pixelsPerDip: Float?

    /**
     * The space everything is laid out in for a window of [windowWidth] by [windowHeight] pixels, none of them 0.
     */
    internal abstract fun spaceFor(windowWidth: Float, windowHeight: Float): RootSpace


    /**
     * The window's own resolution, the default.
     */
    data object Window : ResolutionPolicy() {
        override val pixelsPerDip: Float? get() = null

        override fun spaceFor(windowWidth: Float, windowHeight: Float) = RootSpace(windowWidth, windowHeight)
    }

    /**
     * [width] by [height], scaled to fit the window and centered in it, with bars beside it when their ratios
     * differ. Without bars for less than a pixel of the resolution, which only come from rounding the sizes: the
     * resolution grows by it instead.
     */
    data class Fit @JvmOverloads constructor(
        val width: Float,
        val height: Float,
        override val pixelsPerDip: Float = 1f
    ) : ResolutionPolicy() {

        init {
            requireSize(width, height)
        }

        override fun spaceFor(windowWidth: Float, windowHeight: Float): RootSpace {
            val scale = min(windowWidth / width, windowHeight / height)
            val fullWidth = windowWidth / scale
            val fullHeight = windowHeight / scale

            return centered(
                if (fullWidth - width < 1f) fullWidth else width,
                if (fullHeight - height < 1f) fullHeight else height,
                scale, windowWidth, windowHeight
            )
        }
    }

    /**
     * [width] by [height], scaled to cover the window and centered in it: what doesn't fit is cut at both sides.
     */
    data class Fill @JvmOverloads constructor(
        val width: Float,
        val height: Float,
        override val pixelsPerDip: Float = 1f
    ) : ResolutionPolicy() {

        init {
            requireSize(width, height)
        }

        override fun spaceFor(windowWidth: Float, windowHeight: Float) =
            centered(width, height, max(windowWidth / width, windowHeight / height), windowWidth, windowHeight)
    }

    /**
     * As wide as [width] and as tall as the window's ratio makes it, covering the window.
     */
    data class FixedWidth @JvmOverloads constructor(
        val width: Float,
        override val pixelsPerDip: Float = 1f
    ) : ResolutionPolicy() {

        init {
            requireSize(width, 1f)
        }

        override fun spaceFor(windowWidth: Float, windowHeight: Float): RootSpace {
            val scale = windowWidth / width
            return RootSpace(width, windowHeight / scale, scale)
        }
    }

    /**
     * As tall as [height] and as wide as the window's ratio makes it, covering the window.
     */
    data class FixedHeight @JvmOverloads constructor(
        val height: Float,
        override val pixelsPerDip: Float = 1f
    ) : ResolutionPolicy() {

        init {
            requireSize(1f, height)
        }

        override fun spaceFor(windowWidth: Float, windowHeight: Float): RootSpace {
            val scale = windowHeight / height
            return RootSpace(windowWidth / scale, height, scale)
        }
    }


    internal companion object {

        private fun requireSize(width: Float, height: Float) =
            require(width > 0f && height > 0f) { "A resolution needs a size, got $width by $height." }

        private fun centered(width: Float, height: Float, scale: Float, windowWidth: Float, windowHeight: Float) = RootSpace(
            width = width,
            height = height,
            scale = scale,
            offsetX = (windowWidth - width * scale) / 2f,
            offsetY = (windowHeight - height * scale) / 2f,
        )
    }
}
