package com.reco1l.verktex.io.compression

/**
 * The CRC-32 of zip and gzip (IEEE 802.3, reflected), computed in parts with [update].
 */
class Crc32 {

    private var crc = 0.inv()

    /**
     * The CRC-32 of the bytes given so far.
     */
    val value: Long
        get() = crc.inv().toLong() and 0xFFFFFFFFL

    fun update(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset) {
        var c = crc
        for (i in offset until offset + length) {
            c = Table[(c xor bytes[i].toInt()) and 0xFF] xor (c ushr 8)
        }
        crc = c
    }

    private companion object {
        val Table = IntArray(256) { n ->
            var c = n
            repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
            c
        }
    }
}
