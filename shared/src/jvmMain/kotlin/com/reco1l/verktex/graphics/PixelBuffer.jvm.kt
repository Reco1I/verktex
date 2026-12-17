package com.reco1l.verktex.graphics

import java.nio.ByteBuffer
import java.nio.ByteOrder

actual typealias PixelBuffer = java.nio.ByteBuffer

actual fun pixelBufferOf(bytes: ByteArray): PixelBuffer {
    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
    buffer.put(bytes)
    buffer.flip()
    return buffer
}

internal actual fun extrudePixels(pixels: PixelBuffer, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): PixelBuffer {
    val paddedWidth = left + width + right
    val paddedHeight = top + height + bottom

    // Whole pixels are copied as ints, their byte order doesn't matter as long as both sides share it.
    val source = pixels.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    val extruded = ByteBuffer.allocateDirect(paddedWidth * paddedHeight * 4).order(ByteOrder.LITTLE_ENDIAN)
    val target = extruded.asIntBuffer()
    val row = IntArray(width)

    for (paddedY in 0 until paddedHeight) {
        source.position((paddedY - top).coerceIn(0, height - 1) * width)
        source.get(row)

        val start = paddedY * paddedWidth
        for (i in 0 until left) {
            target.put(start + i, row[0])
        }
        for (i in 0 until right) {
            target.put(start + left + width + i, row[width - 1])
        }
        target.position(start + left)
        target.put(row)
    }

    return extruded
}
