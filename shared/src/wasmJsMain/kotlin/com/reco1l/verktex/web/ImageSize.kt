package com.reco1l.verktex.web

/**
 * Reads the size of an encoded image from its header (PNG, JPEG, GIF, BMP or WebP), or null for other
 * formats or a damaged header. The browser decodes images asynchronously, while the engine needs their
 * size as soon as it loads them.
 */
internal fun readImageSize(bytes: ByteArray): Pair<Int, Int>? {
    fun u8(i: Int) = bytes[i].toInt() and 0xFF
    fun be16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    fun le16(i: Int) = u8(i) or (u8(i + 1) shl 8)
    fun be32(i: Int) = (be16(i) shl 16) or be16(i + 2)
    fun le32(i: Int) = le16(i) or (le16(i + 2) shl 16)
    fun has(vararg magic: Int, at: Int = 0) = bytes.size >= at + magic.size && magic.indices.all { u8(at + it) == magic[it] }

    try {
        return when {
            // The IHDR chunk comes first.
            has(0x89, 0x50, 0x4E, 0x47) && bytes.size >= 24 -> be32(16) to be32(20)

            has(0xFF, 0xD8) -> {
                // The first start of frame segment (SOF0 to SOF15 but DHT, JPG and DAC) holds the size.
                var i = 2
                while (i + 9 < bytes.size) {
                    if (u8(i) != 0xFF) return null
                    val marker = u8(i + 1)
                    if (marker == 0xFF) { i++; continue }
                    val length = be16(i + 2)
                    if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                        return be16(i + 7) to be16(i + 5)
                    }
                    i += 2 + length
                }
                null
            }

            has(0x47, 0x49, 0x46) && bytes.size >= 10 -> le16(6) to le16(8)

            // Rows go upwards when the height is positive, its size either way.
            has(0x42, 0x4D) && bytes.size >= 26 -> le32(18) to kotlin.math.abs(le32(22))

            has(0x52, 0x49, 0x46, 0x46) && has(0x57, 0x45, 0x42, 0x50, at = 8) && bytes.size >= 30 -> when {
                has(0x56, 0x50, 0x38, 0x20, at = 12) -> (le16(26) and 0x3FFF) to (le16(28) and 0x3FFF)
                has(0x56, 0x50, 0x38, 0x4C, at = 12) -> {
                    val bits = le32(21)
                    ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
                }
                has(0x56, 0x50, 0x38, 0x58, at = 12) -> {
                    (1 + (u8(24) or (u8(25) shl 8) or (u8(26) shl 16))) to (1 + (u8(27) or (u8(28) shl 8) or (u8(29) shl 16)))
                }
                else -> null
            }

            else -> null
        }?.takeIf { (width, height) -> width > 0 && height > 0 }
    } catch (_: IndexOutOfBoundsException) {
        return null
    }
}
