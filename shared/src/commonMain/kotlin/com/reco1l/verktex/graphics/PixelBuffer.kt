package com.reco1l.verktex.graphics

/**
 * Bytes handed to the graphics backends, e.g. the pixels a texture uploads, see
 * [Texture.PixelTarget]. On the JVM it's a [java.nio.ByteBuffer], and its data lies between
 * its position and limit, so platforms pass direct buffers to their native APIs without a copy.
 */
expect abstract class PixelBuffer

/**
 * A buffer holding a copy of [bytes], from its position to its limit, e.g. pixels made in code for a
 * [PixelsSource].
 */
expect fun pixelBufferOf(bytes: ByteArray): PixelBuffer

/**
 * Returns the [width] x [height] RGBA8 [pixels], tightly packed, surrounded by [left], [top], [right]
 * and [bottom] pixels that repeat the closest edge pixel, as a new buffer of (left + width + right) x
 * (top + height + bottom) pixels. [pixels] is left as it was.
 */
internal expect fun extrudePixels(pixels: PixelBuffer, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): PixelBuffer

/**
 * [extrudePixels] with [padding] pixels on every side.
 */
internal fun extrudePixels(pixels: PixelBuffer, width: Int, height: Int, padding: Int): PixelBuffer =
    extrudePixels(pixels, width, height, padding, padding, padding, padding)
