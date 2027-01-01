package com.reco1l.verktex.audio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How loud a file is along its time, to draw it: the peak of each [RESOLUTION]th of a second, see
 * [AudioDriver.readWaveform].
 */
class Waveform internal constructor(private val peaks: ByteArray) {

    /**
     * The length of the audio, in seconds.
     */
    val length: Double
        get() = peaks.size.toDouble() / RESOLUTION

    /**
     * The peak between [from] and [to], in seconds, from 0 to 1: 0 out of the audio.
     */
    fun peakBetween(from: Double, to: Double): Float {
        val first = max(0.0, from * RESOLUTION).toInt()
        // The one from is in at least.
        val last = (to * RESOLUTION).toInt().coerceAtLeast(first + 1).coerceAtMost(peaks.size)
        if (to <= 0) {
            return 0f
        }

        var peak = 0
        for (i in first until last) {
            peak = max(peak, peaks[i].toInt())
        }
        return peak / MAX_PEAK
    }


    /**
     * Makes a [Waveform] from the samples of the audio as they're decoded, from -1 to 1, the ones of each of its
     * [channels] interleaved.
     */
    class Builder(private val sampleRate: Int, private val channels: Int) {

        private var peaks = ByteArray(RESOLUTION * 240)
        private var count = 0

        private var sampleIndex = 0L
        private var peak = 0f

        fun add(sample: Float) {
            peak = max(peak, abs(sample))
            sampleIndex++

            // Counted from the start, as the rate isn't a multiple of the resolution.
            if (sampleIndex % channels == 0L && sampleIndex / channels * RESOLUTION / sampleRate > count) {
                flush()
            }
        }

        private fun flush() {
            if (count == peaks.size) {
                peaks = peaks.copyOf(peaks.size * 2)
            }
            peaks[count++] = (peak.coerceAtMost(1f) * MAX_PEAK).roundToInt().toByte()
            peak = 0f
        }

        fun build(): Waveform {
            if (peak > 0f) flush()
            return Waveform(peaks.copyOf(count))
        }
    }

    companion object {

        /**
         * How many peaks there are in a second.
         */
        const val RESOLUTION = 1000

        private const val MAX_PEAK = 127f
    }
}
