package com.reco1l.verktex.graphics

import com.reco1l.verktex.web.toUint8Array
import org.khronos.webgl.Uint8Array

/**
 * On the web, bytes kept in a JavaScript typed array, which WebGL reads without a copy: decoded images
 * and rasterised glyphs come from the browser as one, and only pixels made in Kotlin are copied into one.
 */
actual abstract class PixelBuffer {

    /**
     * The bytes, tightly packed.
     */
    abstract val array: Uint8Array
}

/**
 * A [PixelBuffer] over [array].
 */
class JsPixelBuffer(override val array: Uint8Array) : PixelBuffer()

actual fun pixelBufferOf(bytes: ByteArray): PixelBuffer = JsPixelBuffer(bytes.toUint8Array())

internal actual fun extrudePixels(pixels: PixelBuffer, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): PixelBuffer =
    JsPixelBuffer(extrude(pixels.array, width, height, left, top, right, bottom))

// Whole pixels copied as 32-bit words, in JavaScript where typed arrays are fast.
private fun extrude(pixels: Uint8Array, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): Uint8Array = js("""{
    const paddedWidth = left + width + right;
    const paddedHeight = top + height + bottom;
    const source = new Uint32Array(pixels.buffer, pixels.byteOffset, width * height);
    const target = new Uint32Array(paddedWidth * paddedHeight);
    for (let paddedY = 0; paddedY < paddedHeight; paddedY++) {
        const y = Math.min(Math.max(paddedY - top, 0), height - 1);
        const row = source.subarray(y * width, y * width + width);
        const start = paddedY * paddedWidth;
        target.fill(row[0], start, start + left);
        target.set(row, start + left);
        target.fill(row[width - 1], start + left + width, start + paddedWidth);
    }
    return new Uint8Array(target.buffer);
}""")
