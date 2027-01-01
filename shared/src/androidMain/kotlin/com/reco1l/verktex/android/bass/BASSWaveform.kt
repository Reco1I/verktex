package com.reco1l.verktex.android.bass

import android.content.Context
import com.reco1l.verktex.audio.Waveform
import com.un4seen.bass.BASS
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Decodes the file at [path] with BASS, without playing it, see [com.reco1l.verktex.audio.AudioDriver.readWaveform].
 */
internal suspend fun readBASSWaveform(context: Context, path: String, isExternal: Boolean): Waveform? {
    val flags = BASS.BASS_STREAM_PRESCAN or BASS.BASS_STREAM_DECODE or BASS.BASS_SAMPLE_FLOAT

    fun open() =
        if (isExternal) BASS.BASS_StreamCreateFile(path, 0, 0, flags)
        else BASS.BASS_StreamCreateFile(BASS.Asset(context.assets, path), 0, 0, flags)

    // Nothing plays it, so it can be decoded as fast as it goes.
    val channel = open().let {
        // Another driver plays the audio: BASS only decodes, without a device.
        if (it == 0 && BASS.BASS_ErrorGetCode() == BASS.BASS_ERROR_INIT && BASS.BASS_Init(0, 44100, 0)) open() else it
    }
    if (channel == 0) {
        return null
    }

    try {
        val frequency = BASS.FloatValue()
        if (!BASS.BASS_ChannelGetAttribute(channel, BASS.BASS_ATTRIB_FREQ, frequency)) {
            return null
        }
        val sampleRate = frequency.value.roundToInt()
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
        BASS.BASS_StreamFree(channel)
    }
}

private const val CHUNK_SIZE = 1 shl 16
