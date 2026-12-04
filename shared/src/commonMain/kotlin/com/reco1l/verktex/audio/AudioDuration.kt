package com.reco1l.verktex.audio

/**
 * The duration of an audio file read from its headers, for the platforms that only know it once the
 * file is decoded (the web's media elements): MP3 (exact with a Xing, Info or VBRI header, else from
 * the first frame's bit rate), Ogg (Vorbis and Opus), WAV and FLAC.
 */
object AudioDuration {

    /**
     * The duration of [bytes] in seconds, or null when its format isn't one of these or it's
     * malformed.
     */
    fun of(bytes: ByteArray): Double? = try {
        when {
            bytes.startsWith("RIFF") && bytes.startsWith("WAVE", 8) -> wav(bytes)
            bytes.startsWith("fLaC") -> flac(bytes)
            bytes.startsWith("OggS") -> ogg(bytes)
            else -> mp3(bytes)
        }?.takeIf { it > 0.0 && it.isFinite() }
    } catch (e: IndexOutOfBoundsException) {
        null
    }

    private fun ByteArray.startsWith(text: String, offset: Int = 0) =
        size >= offset + text.length && text.indices.all { this[offset + it] == text[it].code.toByte() }

    private fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
    private fun ByteArray.u16le(at: Int) = u8(at) or (u8(at + 1) shl 8)
    private fun ByteArray.u32le(at: Int) = (u16le(at).toLong()) or (u16le(at + 2).toLong() shl 16)
    private fun ByteArray.u32be(at: Int) = (u8(at).toLong() shl 24) or (u8(at + 1).toLong() shl 16) or (u8(at + 2).toLong() shl 8) or u8(at + 3).toLong()
    private fun ByteArray.u64le(at: Int) = u32le(at) or (u32le(at + 4) shl 32)

    private fun wav(bytes: ByteArray): Double? {
        var byteRate = 0L
        var position = 12
        while (position + 8 <= bytes.size) {
            val size = bytes.u32le(position + 4)
            when {
                bytes.startsWith("fmt ", position) -> byteRate = bytes.u32le(position + 16)
                bytes.startsWith("data", position) -> {
                    if (byteRate == 0L) return null
                    // A stream being written says 0 or more than there is.
                    val dataSize = if (size == 0L || size > bytes.size - position - 8) (bytes.size - position - 8).toLong() else size
                    return dataSize.toDouble() / byteRate
                }
            }
            position += 8 + size.toInt() + (size.toInt() and 1)
        }
        return null
    }

    private fun flac(bytes: ByteArray): Double? {
        // STREAMINFO, the first metadata block: 20 bits of sample rate, 36 of total samples.
        val info = 8
        val sampleRate = (bytes.u8(info + 10) shl 12) or (bytes.u8(info + 11) shl 4) or (bytes.u8(info + 12) shr 4)
        val samples = ((bytes.u8(info + 13) and 0x0F).toLong() shl 32) or bytes.u32be(info + 14)
        return if (sampleRate == 0 || samples == 0L) null else samples.toDouble() / sampleRate
    }

    private fun ogg(bytes: ByteArray): Double? {
        // The identification header, in the first page's packet.
        val segments = bytes.u8(26)
        val packet = 27 + segments
        val rate: Int
        var preSkip = 0
        when {
            bytes[packet] == 1.toByte() && bytes.startsWith("vorbis", packet + 1) -> rate = bytes.u32le(packet + 12).toInt()
            bytes.startsWith("OpusHead", packet) -> {
                rate = 48000
                preSkip = bytes.u16le(packet + 10)
            }
            else -> return null
        }
        if (rate <= 0) return null

        // The last page's granule position, the number of samples up to its end.
        for (i in bytes.size - 27 downTo 0) {
            if (bytes.startsWith("OggS", i)) {
                val granule = bytes.u64le(i + 6)
                return if (granule <= 0) null else (granule - preSkip).toDouble() / rate
            }
        }
        return null
    }

    // Bit rates (kbps) by version (MPEG-1, 2/2.5) and layer, and sample rates by version.
    private val BitRates = arrayOf(
        intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448), // V1 L1
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384),    // V1 L2
        intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320),     // V1 L3
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256),    // V2 L1
        intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160),         // V2 L2, L3
    )
    private val SampleRates = arrayOf(intArrayOf(44100, 48000, 32000), intArrayOf(22050, 24000, 16000), intArrayOf(11025, 12000, 8000))

    private fun mp3(bytes: ByteArray): Double? {
        var start = 0
        // ID3v2 tags come first; their size is synchsafe.
        while (bytes.startsWith("ID3", start)) {
            val size = (bytes.u8(start + 6) shl 21) or (bytes.u8(start + 7) shl 14) or (bytes.u8(start + 8) shl 7) or bytes.u8(start + 9)
            val footer = if (bytes.u8(start + 5) and 0x10 != 0) 10 else 0
            start += 10 + size + footer
        }

        // The first frame header, within a few kilobytes of junk at most.
        var frame = -1
        for (i in start until minOf(bytes.size - 4, start + 65536)) {
            if (bytes.u8(i) == 0xFF && bytes.u8(i + 1) and 0xE0 == 0xE0) {
                val versionBits = (bytes.u8(i + 1) shr 3) and 3
                val layerBits = (bytes.u8(i + 1) shr 1) and 3
                val bitRateIndex = bytes.u8(i + 2) shr 4
                val sampleRateIndex = (bytes.u8(i + 2) shr 2) and 3
                if (versionBits != 1 && layerBits != 0 && bitRateIndex in 1..14 && sampleRateIndex != 3) {
                    frame = i
                    break
                }
            }
        }
        if (frame < 0) return null

        val versionBits = (bytes.u8(frame + 1) shr 3) and 3 // 3: MPEG-1, 2: MPEG-2, 0: MPEG-2.5
        val layer = 4 - ((bytes.u8(frame + 1) shr 1) and 3)
        val isV1 = versionBits == 3
        val bitRate = BitRates[if (isV1) layer - 1 else if (layer == 1) 3 else 4][bytes.u8(frame + 2) shr 4] * 1000
        val sampleRate = SampleRates[when (versionBits) { 3 -> 0; 2 -> 1; else -> 2 }][(bytes.u8(frame + 2) shr 2) and 3]
        val isMono = (bytes.u8(frame + 3) shr 6) == 3
        val samplesPerFrame = when {
            layer == 1 -> 384
            layer == 3 && !isV1 -> 576
            else -> 1152
        }

        // Xing or Info (after the side information), or VBRI (32 bytes in): the number of frames.
        val sideInfo = if (isV1) (if (isMono) 17 else 32) else (if (isMono) 9 else 17)
        val xing = frame + 4 + sideInfo
        if (bytes.startsWith("Xing", xing) || bytes.startsWith("Info", xing)) {
            if (bytes.u32be(xing + 4) and 1L != 0L) {
                val frames = bytes.u32be(xing + 8)
                if (frames > 0) return frames.toDouble() * samplesPerFrame / sampleRate
            }
        }
        if (bytes.startsWith("VBRI", frame + 36)) {
            val frames = bytes.u32be(frame + 36 + 14)
            if (frames > 0) return frames.toDouble() * samplesPerFrame / sampleRate
        }

        // A constant bit rate: the audio's size over it, without an ID3v1 tag at the end.
        val end = if (bytes.size >= 128 && bytes.startsWith("TAG", bytes.size - 128)) bytes.size - 128 else bytes.size
        return (end - frame).toDouble() * 8 / bitRate
    }
}
