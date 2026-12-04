package com.reco1l.verktex.io.compression

import okio.IOException

/**
 * A decoder of DEFLATE's raw streams (RFC 1951), in common code, for the platforms without zlib
 * (the web). It decodes a whole stream at once, its output being its own window.
 */
object Inflate {

    // The base lengths and extra bits of the length codes 257 to 285, and of the distance codes.
    private val LengthBase = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val LengthExtra = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DistanceBase = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
    private val DistanceExtra = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)

    // The order the code lengths of the code length code come in.
    private val CodeLengthOrder = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private const val FastBits = 9

    private val FixedLiterals: Huffman by lazy {
        val lengths = IntArray(288) { when { it < 144 -> 8; it < 256 -> 9; it < 280 -> 7; else -> 8 } }
        Huffman(lengths, 0, 288)
    }

    private val FixedDistances: Huffman by lazy { Huffman(IntArray(30) { 5 }, 0, 30) }

    /**
     * Decodes the raw DEFLATE stream in [input] from [offset] to [end].
     *
     * @param expectedSize The size of the output, when it's known, or -1.
     * @return The decoded bytes. What follows the end of the stream is ignored.
     * @throws IOException If the stream isn't valid.
     */
    fun inflate(input: ByteArray, offset: Int = 0, end: Int = input.size, expectedSize: Int = -1): ByteArray {
        val state = State(input, offset, end, if (expectedSize >= 0) expectedSize else maxOf(64, (end - offset) * 3))
        do {
            val last = state.bits(1)
            when (state.bits(2)) {
                0 -> state.stored()
                1 -> state.codes(FixedLiterals, FixedDistances)
                2 -> state.dynamic()
                else -> throw IOException("Invalid DEFLATE block type")
            }
        } while (last == 0)
        return if (state.size == state.output.size) state.output else state.output.copyOf(state.size)
    }

    /**
     * A canonical Huffman code, decoded through a table of its codes up to [FastBits] long and bit
     * by bit beyond.
     */
    private class Huffman(lengths: IntArray, start: Int, count: Int) {

        // The number of codes of each length, and the symbols sorted by code.
        val counts = IntArray(16)
        val symbols = IntArray(count)

        // For each FastBits bits (read first to last), the symbol and its length (symbol shl 4 or
        // length), or 0 when the code is longer.
        val fast = IntArray(1 shl FastBits)

        init {
            for (i in 0 until count) counts[lengths[start + i]]++
            counts[0] = 0

            var left = 1
            for (length in 1..15) {
                left = (left shl 1) - counts[length]
                if (left < 0) throw IOException("Invalid Huffman code: oversubscribed")
            }

            val offsets = IntArray(16)
            for (length in 1 until 15) offsets[length + 1] = offsets[length] + counts[length]
            for (i in 0 until count) {
                val length = lengths[start + i]
                if (length != 0) symbols[offsets[length]++] = i
            }

            // The canonical codes, reversed as they're read, filling the table.
            var code = 0
            var index = 0
            for (length in 1..15) {
                for (n in 0 until counts[length]) {
                    if (length <= FastBits) {
                        var reversed = 0
                        for (b in 0 until length) reversed = reversed or (((code shr b) and 1) shl (length - 1 - b))
                        var r = reversed
                        while (r < fast.size) {
                            fast[r] = (symbols[index] shl 4) or length
                            r += 1 shl length
                        }
                    }
                    code++
                    index++
                }
                code = code shl 1
            }
        }
    }

    private class State(val input: ByteArray, var position: Int, val end: Int, capacity: Int) {

        var output = ByteArray(capacity)
        var size = 0

        private var bitBuffer = 0
        private var bitCount = 0

        fun bits(count: Int): Int {
            while (bitCount < count) {
                if (position >= end) throw IOException("Unexpected end of DEFLATE stream")
                bitBuffer = bitBuffer or ((input[position++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            val value = bitBuffer and ((1 shl count) - 1)
            bitBuffer = bitBuffer ushr count
            bitCount -= count
            return value
        }

        private fun ensure(extra: Int) {
            if (size + extra > output.size) {
                output = output.copyOf(maxOf(size + extra, output.size * 2))
            }
        }

        fun stored() {
            bitBuffer = 0
            bitCount = 0
            if (position + 4 > end) throw IOException("Unexpected end of DEFLATE stream")
            val length = (input[position].toInt() and 0xFF) or ((input[position + 1].toInt() and 0xFF) shl 8)
            val complement = (input[position + 2].toInt() and 0xFF) or ((input[position + 3].toInt() and 0xFF) shl 8)
            position += 4
            if (length != complement.inv() and 0xFFFF) throw IOException("Invalid stored DEFLATE block")
            if (position + length > end) throw IOException("Unexpected end of DEFLATE stream")
            ensure(length)
            input.copyInto(output, size, position, position + length)
            position += length
            size += length
        }

        fun decode(code: Huffman): Int {
            // Fill up to FastBits bits when the input has them, for the table.
            while (bitCount < FastBits && position < end) {
                bitBuffer = bitBuffer or ((input[position++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            val entry = code.fast[bitBuffer and ((1 shl FastBits) - 1)]
            if (entry != 0 && (entry and 15) <= bitCount) {
                val length = entry and 15
                bitBuffer = bitBuffer ushr length
                bitCount -= length
                return entry shr 4
            }

            // Bit by bit, as puff decodes.
            var value = 0
            var first = 0
            var index = 0
            for (length in 1..15) {
                value = value or bits(1)
                val count = code.counts[length]
                if (value - count < first) return code.symbols[index + (value - first)]
                index += count
                first += count
                first = first shl 1
                value = value shl 1
            }
            throw IOException("Invalid Huffman code")
        }

        fun codes(literals: Huffman, distances: Huffman) {
            while (true) {
                val symbol = decode(literals)
                when {
                    symbol < 256 -> {
                        ensure(1)
                        output[size++] = symbol.toByte()
                    }

                    symbol == 256 -> return

                    else -> {
                        val lengthCode = symbol - 257
                        if (lengthCode >= 29) throw IOException("Invalid DEFLATE length code")
                        val length = LengthBase[lengthCode] + bits(LengthExtra[lengthCode])
                        val distanceCode = decode(distances)
                        if (distanceCode >= 30) throw IOException("Invalid DEFLATE distance code")
                        val distance = DistanceBase[distanceCode] + bits(DistanceExtra[distanceCode])
                        if (distance > size) throw IOException("DEFLATE distance too far back")

                        ensure(length)
                        val out = output
                        var from = size - distance
                        var to = size
                        repeat(length) { out[to++] = out[from++] }
                        size = to
                    }
                }
            }
        }

        fun dynamic() {
            val literalCount = bits(5) + 257
            val distanceCount = bits(5) + 1
            val codeLengthCount = bits(4) + 4
            if (literalCount > 286 || distanceCount > 30) throw IOException("Invalid DEFLATE code counts")

            val lengths = IntArray(320)
            for (i in 0 until codeLengthCount) lengths[CodeLengthOrder[i]] = bits(3)
            val codeLengths = Huffman(lengths, 0, 19)

            lengths.fill(0, 0, 19)
            var index = 0
            while (index < literalCount + distanceCount) {
                var symbol = decode(codeLengths)
                if (symbol < 16) {
                    lengths[index++] = symbol
                } else {
                    var length = 0
                    when (symbol) {
                        16 -> {
                            if (index == 0) throw IOException("DEFLATE repeat with no length")
                            length = lengths[index - 1]
                            symbol = 3 + bits(2)
                        }
                        17 -> symbol = 3 + bits(3)
                        else -> symbol = 11 + bits(7)
                    }
                    if (index + symbol > literalCount + distanceCount) throw IOException("Too many DEFLATE lengths")
                    repeat(symbol) { lengths[index++] = length }
                }
            }
            if (lengths[256] == 0) throw IOException("DEFLATE code without an end of block")

            codes(Huffman(lengths, 0, literalCount), Huffman(lengths, literalCount, distanceCount))
        }
    }
}
