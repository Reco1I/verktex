package com.reco1l.verktex.graphics

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The size an image of [width] x [height] pixels is decoded at to fit [maxWidth] x [maxHeight] (0 for no limit), keeping
 * its aspect ratio and never scaling it up, as `Provider.createTextureSource` decodes one. Each side is at least one
 * pixel.
 */
internal fun scaledImageSize(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
    val scaleX = if (maxWidth > 0) maxWidth.toFloat() / width else 1f
    val scaleY = if (maxHeight > 0) maxHeight.toFloat() / height else 1f
    val scale = min(1f, min(scaleX, scaleY))

    if (scale >= 1f) {
        return width to height
    }
    return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
}
