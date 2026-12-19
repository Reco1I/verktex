package com.reco1l.verktex.audio

import kotlin.time.TimeSource

/**
 * A silent [AudioStream] of a given [length]: its position advances with the time
 * of [timeSource] while it plays, at the rate its [speed], [pitch] and [frequency] give a stream, and it ends, loops
 * and calls [onEnd] as a stream does. It stands for a track that can't be played (none, or no audio output), so what
 * follows a track's position, a gameplay clock, still runs.
 *
 * It needs no update: its position is worked out from the time each time it's read, which is also when it ends.
 *
 * @param length The length of the track, in seconds.
 */
class VirtualAudioStream(
    override val length: Double,
    private val timeSource: TimeSource = TimeSource.Monotonic
) : AudioStream() {

    // The position at the last change of the rate or of the state, and the time of that change.
    private var basePosition = 0.0
    private var baseMark = timeSource.markNow()

    private var playing = false
    private var paused = false
    private var disposed = false

    // The rate set through the frequency, overriding the pitch until it or the speed changes.
    private var frequencyRate = Float.NaN

    override var onEnd: (() -> Unit)? = null

    override val isPlaying: Boolean
        get() {
            advance()
            return playing
        }

    override val isPaused: Boolean
        get() = paused

    override val isStalled: Boolean
        get() = false

    override var position: Double
        get() {
            advance()
            return currentPosition()
        }
        set(value) {
            basePosition = value.coerceIn(0.0, length)
            baseMark = timeSource.markNow()
        }

    override var volume = 1f

    override var pitch = 1f
        set(value) = changeRate { field = value; frequencyRate = Float.NaN }

    override var speed = 1f
        set(value) = changeRate { field = value; frequencyRate = Float.NaN }

    override var adjustPitch = false

    override var looping = false

    override var frequency: Float
        get() = BASE_FREQUENCY * (if (frequencyRate.isNaN()) pitch else frequencyRate)
        set(value) = changeRate { frequencyRate = value / BASE_FREQUENCY }

    // How many seconds of the track pass in a second.
    private val rate: Double
        get() = speed.toDouble() * (if (frequencyRate.isNaN()) pitch else frequencyRate)


    override fun play(restart: Boolean) {
        if (disposed) {
            return
        }

        // From where it was seeked to, as a stream plays, or from the start when asked or once it ended.
        val position = currentPosition()
        basePosition = if (restart || length > 0 && position >= length) 0.0 else position

        baseMark = timeSource.markNow()
        playing = true
        paused = false
    }

    override fun pause() {
        if (!playing) {
            return
        }

        basePosition = currentPosition()
        playing = false
        paused = true
    }

    override fun stop() {
        playing = false
        paused = false
        basePosition = 0.0
    }

    override fun readFFT(): FloatArray? = null

    override fun dispose() {
        stop()
        disposed = true
        onEnd = null
    }


    // Keeps the position reached at the old rate, then changes the rate.
    private inline fun changeRate(change: () -> Unit) {
        basePosition = currentPosition()
        baseMark = timeSource.markNow()
        change()
    }

    // The position the time gives, past the end while playing until advance() ends or loops it.
    private fun currentPosition(): Double {
        if (!playing) {
            return basePosition
        }
        return basePosition + baseMark.elapsedNow().inWholeNanoseconds / 1e9 * rate
    }

    // Ends the track, or starts it over when looping, once its position passed its length.
    private fun advance() {
        if (!playing || length <= 0 || currentPosition() < length) {
            return
        }

        if (looping) {
            basePosition = currentPosition() % length
            baseMark = timeSource.markNow()
        } else {
            playing = false
            paused = false
            basePosition = length
        }

        onEnd?.invoke()
    }

    companion object {
        /**
         * The frequency the track plays at with a pitch of 1, in Hz, as a stream of 44.1 kHz does.
         */
        const val BASE_FREQUENCY = 44100f
    }
}
