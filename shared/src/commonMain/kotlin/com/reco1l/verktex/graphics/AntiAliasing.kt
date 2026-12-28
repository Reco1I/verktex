package com.reco1l.verktex.graphics

import com.reco1l.verktex.VerktexOptions
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings

/**
 * How the edges of what's drawn on the window are smoothed, chosen with [VerktexSettings.AntiAliasing], by name, or by
 * the application with [VerktexOptions.antiAliasing]. It's read once, as the graphics context is created.
 *
 * Boxes, rounded corners, lines, clips and text are smooth whatever the mode, their shaders antialias them.
 * Multisampling smooths the edges of the geometry, which nothing else does: rotated or skewed textures and plain
 * colors, 3D models and paths. It costs memory and fill rate, and the whole window is drawn for every frame that
 * changed instead of only what did, see [GPUContext.bufferAge].
 *
 * A device without a mode uses the closest one it has, see [GPUContext.sampleCount]. The web only has multisampling or
 * none, the browser chooses the samples. What's drawn into a texture ([DrawCommand.target]) isn't multisampled.
 */
enum class AntiAliasing(

    /**
     * The samples asked for each pixel, 1 without multisampling.
     */
    val samples: Int,
) {

    Off(1),

    MSAA2x(2),

    MSAA4x(4),

    MSAA8x(8);


    companion object {

        /**
         * The mode named [name], or [Off] if there's none of that name.
         */
        fun fromName(name: String?): AntiAliasing = entries.firstOrNull { it.name == name } ?: Off

        /**
         * The mode to create the graphics context with: the one [options] force, or the setting's.
         */
        internal fun choose(options: VerktexOptions): AntiAliasing =
            options.antiAliasing ?: fromName(Settings[VerktexSettings.AntiAliasing])
    }
}
