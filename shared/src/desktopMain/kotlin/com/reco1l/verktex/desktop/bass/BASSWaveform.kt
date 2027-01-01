package com.reco1l.verktex.desktop.bass

import com.reco1l.verktex.audio.Waveform
import com.reco1l.verktex.desktop.DesktopProvider
import com.reco1l.verktex.desktop.bass.BassNative as BASS
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Decodes the file at [path] with BASS, without playing it, see [com.reco1l.verktex.audio.AudioDriver.readWaveform].
 */
internal suspend fun readBASSWaveform(provider: DesktopProvider, path: String, isExternal: Boolean): Waveform? {
    val flags = BASS.BASS_STREAM_PRESCAN or BASS.BASS_STREAM_DECODE or BASS.BASS_SAMPLE_FLOAT

    // Kept until it's decoded: BASS reads it from there.
    val data = if (isExternal) null else readIntoMemory(provider, path)
    val (file, encoding) = if (isExternal) BASS.path(path) else data!! to 0

    // Nothing plays it, so it can be decoded as fast as it goes.
    val channel = BASS.BASS_StreamCreateFile(data != null, file, 0, data?.size() ?: 0, flags or encoding)
    if (channel == 0) {
        return null
    }

    try {
        val frequency = FloatArray(1)
        if (!BASS.BASS_ChannelGetAttribute(channel, BASS.BASS_ATTRIB_FREQ, frequency)) {
            return null
        }
        val sampleRate = frequency[0].roundToInt()
        val channels = (BASS.BASS_ChannelSeconds2Bytes(channel, 1.0) / Float.SIZE_BYTES / sampleRate).toInt().coerceAtLeast(1)

        val builder = Waveform.Builder(sampleRate, channels)
        val buffer = ByteBuffer.allocateDirect(CHUNK_SIZE).order(ByteOrder.nativeOrder())
        val samples = buffer.asFloatBuffer()

        while (true) {
            currentCoroutineContext().ensureActive()
            val size = BASS.BASS_ChannelGetData(channel, buffer, CHUNK_SIZE)
            // -1 at its end.
            if (size <= 0) break
            for (i in 0 until size / Float.SIZE_BYTES) {
                builder.add(samples.get(i))
            }
        }
        return builder.build()
    } finally {
        BASS.BASS_ChannelFree(channel)
    }
}

private const val CHUNK_SIZE = 1 shl 16
