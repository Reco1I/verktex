package com.reco1l.verktex.android

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Whether the TrueType or OpenType font of [input] (the first one of a collection) is a variable font with a
 * `wght` axis, which its `fvar` table tells. Android only tells the axes of a typeface along with the ones of the
 * system's fonts it falls back to.
 */
internal fun hasWeightAxis(input: InputStream): Boolean = try {
    FontReader(input).hasWeightAxis()
} catch (_: EOFException) {
    false
}

// Reads forwards alone, as what's read of a font comes in order.
private class FontReader(input: InputStream) {

    private val data = DataInputStream(input)
    private var position = 0L

    fun hasWeightAxis(): Boolean {
        if (readInt() == TAG_COLLECTION) {
            // The version and the number of fonts, then where each is.
            skipTo(12)
            skipTo(readOffset())
            readInt()
        }

        val tableCount = readShort()
        // What searches the tables by their tag.
        skipTo(position + 6)

        repeat(tableCount) {
            val tag = readInt()
            // The checksum.
            readInt()
            val offset = readOffset()
            // The length.
            readInt()

            if (tag == TAG_VARIATIONS) {
                return hasWeightAxis(offset)
            }
        }
        return false
    }

    private fun hasWeightAxis(tableOffset: Long): Boolean {
        // The version.
        skipTo(tableOffset + 4)
        val axesOffset = tableOffset + readShort()
        // Reserved.
        readShort()
        val axisCount = readShort()
        val axisSize = readShort()

        for (i in 0 until axisCount) {
            skipTo(axesOffset + i * axisSize)
            if (readInt() == TAG_WEIGHT) return true
        }
        return false
    }

    private fun readInt() = data.readInt().also { position += 4 }

    private fun readOffset() = readInt().toLong() and 0xFFFFFFFFL

    private fun readShort() = data.readUnsignedShort().also { position += 2 }

    private fun skipTo(target: Long) {
        // A font that isn't laid out in order is malformed.
        if (target < position) throw EOFException()

        while (position < target) {
            val skipped = data.skip(target - position)
            if (skipped > 0) {
                position += skipped
            } else {
                data.readByte()
                position++
            }
        }
    }

    private companion object {
        const val TAG_COLLECTION = 0x74746366 // ttcf
        const val TAG_VARIATIONS = 0x66766172 // fvar
        const val TAG_WEIGHT = 0x77676874 // wght
    }
}
