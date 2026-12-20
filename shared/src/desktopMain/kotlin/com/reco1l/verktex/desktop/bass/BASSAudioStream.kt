package com.reco1l.verktex.desktop.bass

import com.reco1l.verktex.audio.AudioStream
import com.reco1l.verktex.desktop.bass.BassFxNative.BASS_ATTRIB_TEMPO
import com.reco1l.verktex.desktop.bass.BassFxNative.BASS_ATTRIB_TEMPO_FREQ
import com.reco1l.verktex.desktop.bass.BassNative as BASS
import com.sun.jna.Memory
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A BASS stream, adapted from the Android one.
 *
 * @param data The memory the stream plays from, for one created from memory. BASS doesn't copy
 * it, so it's kept referenced until the stream is disposed.
 */
class BASSAudioStream(
    /**
     * The channel ID of the audio stream.
     */
    val id: Int,
    private var data: Memory? = null,
) : AudioStream() {

    override val isPlaying: Boolean
        get() = BASS.BASS_ChannelIsActive(id) == BASS.BASS_ACTIVE_PLAYING

    override val isPaused: Boolean
        get() = BASS.BASS_ChannelIsActive(id) == BASS.BASS_ACTIVE_PAUSED

    override val isStalled: Boolean
        get() = BASS.BASS_ChannelIsActive(id) == BASS.BASS_ACTIVE_STALLED

    override val length: Double
        get() {
            val length = BASS.BASS_ChannelGetLength(id, BASS.BASS_POS_BYTE)
            if (length == -1L) return 0.0
            return BASS.BASS_ChannelBytes2Seconds(id, length)
        }

    // Whether the stream played to its end, which BASS then reports as the position 0: it reads as its length until
    // it's played or moved again, as osu!framework's tracks do, so a clock following it doesn't jump back.
    @Volatile
    private var hasCompleted = false

    override var position: Double
        get() {
            if (hasCompleted && !isPlaying) return length

            val pos = BASS.BASS_ChannelGetPosition(id, BASS.BASS_POS_BYTE)
            if (pos == -1L) return 0.0
            return BASS.BASS_ChannelBytes2Seconds(id, pos)
        }
        set(value) {
            if (value < 0.0) throw IllegalArgumentException("Position cannot be negative")

            hasCompleted = false
            val pos = BASS.BASS_ChannelSeconds2Bytes(id, value)

            // While changing the speed the output position isn't the one that has to be moved.
            BASS.BASS_ChannelSetPosition(id, pos, if (speed == 1f) BASS.BASS_POS_BYTE else BASS.BASS_POS_DECODE)
        }

    override var volume: Float
        get() = readAttribute(id, BASS.BASS_ATTRIB_VOL)
        set(value) {
            BASS.BASS_ChannelSetAttribute(id, BASS.BASS_ATTRIB_VOL, value)
        }

    override var pitch = 1f
        set(value) {
            if (field == value) return
            field = value
            updateFrequency()
        }

    override var adjustPitch = false
        set(value) {
            if (field == value) return
            field = value
            updateFrequency()
        }

    override var speed = 1f
        set(value) {
            if (field == value) return
            field = value
            updateFrequency()
        }

    override var looping = false
        set(value) {
            if (field == value) return
            field = value
            BASS.BASS_ChannelFlags(id, if (value) BASS.BASS_SAMPLE_LOOP else 0, BASS.BASS_SAMPLE_LOOP)
        }

    override var frequency = 0f
        set(value) {
            field = value
            BASS.BASS_ChannelSetAttribute(id, BASS_ATTRIB_TEMPO_FREQ, value)
            BASS.BASS_ChannelSetAttribute(id, BASS_ATTRIB_TEMPO, 0f)
        }

    override var onEnd: (() -> Unit)? = null

    override var lowPassCutoff = MAX_LOW_PASS_CUTOFF
        set(value) {
            if (field == value) return
            field = value
            lowPassFX = applyFilter(lowPassFX, BassFxNative.BASS_BFX_BQF_LOWPASS, value, value < MAX_LOW_PASS_CUTOFF)
        }

    override var highPassCutoff = 0f
        set(value) {
            if (field == value) return
            field = value
            highPassFX = applyFilter(highPassFX, BassFxNative.BASS_BFX_BQF_HIGHPASS, value, value > 0f)
        }


    // The handles of the filters' effects, 0 without them.
    private var lowPassFX = 0
    private var highPassFX = 0

    // Animated every frame, so the parameters are reused.
    private val filterParameters = BassFxNative.BiquadFilter()

    // Read instead of BASS_CHANNELINFO, the frequency the channel was created with.
    private val baseFrequency = readAttribute(id, BASS.BASS_ATTRIB_FREQ)

    // Kept referenced as long as the sync exists, JNA frees a collected callback.
    private val endSync = BASS.SyncProc { _, _, _, _ -> onCompleted() }

    private val spectrumBuffer by lazy {
        ByteBuffer.allocateDirect(FFT_SIZE shl 1).order(ByteOrder.nativeOrder())
    }


    init {
        frequency = baseFrequency
        BASS.BASS_ChannelSetSync(id, BASS.BASS_SYNC_END, 0, endSync, null)
    }


    private fun updateFrequency() {
        var newFrequency = baseFrequency * pitch

        if (adjustPitch) {
            newFrequency *= speed
        }

        frequency = newFrequency
        BASS.BASS_ChannelSetAttribute(id, BASS_ATTRIB_TEMPO, if (adjustPitch) 0f else (speed - 1f) * 100f)
    }


    /**
     * Sets, updates or removes the biquad filter [fx] of [type] at [cutoff], returning its handle.
     */
    private fun applyFilter(fx: Int, type: Int, cutoff: Float, isEnabled: Boolean): Int {
        if (!isEnabled) {
            if (fx != 0) BASS.BASS_ChannelRemoveFX(id, fx)
            return 0
        }

        val handle = if (fx != 0) fx else BASS.BASS_ChannelSetFX(id, BassFxNative.BASS_FX_BFX_BQF, 0)
        if (handle == 0) return 0

        filterParameters.lFilter = type
        // Below the Nyquist frequency, as BASS_FX requires.
        filterParameters.fCenter = cutoff.coerceIn(1f, baseFrequency / 2f - 1f)
        filterParameters.fQ = FILTER_Q
        filterParameters.lChannel = BassFxNative.BASS_BFX_CHANALL
        BASS.BASS_FXSetParameters(handle, filterParameters)
        return handle
    }


    override fun play(restart: Boolean) {
        if (isPlaying && !restart) return
        hasCompleted = false
        BASS.BASS_ChannelPlay(id, restart)
    }

    override fun pause() {
        if (!isPlaying) return
        BASS.BASS_ChannelPause(id)
    }

    override fun stop() {
        hasCompleted = false
        BASS.BASS_ChannelStop(id)
    }

    // From BASS's thread, at the end of the stream, or of each loop while it's looping.
    private fun onCompleted() {
        if (!looping) {
            hasCompleted = true
        }
        onEnd?.invoke()
    }

    override fun dispose() {
        BASS.BASS_ChannelStop(id)
        BASS.BASS_ChannelFree(id)
        data = null
    }


    override fun readFFT(): FloatArray? {
        if (!isPlaying) return null

        spectrumBuffer.clear()
        BASS.BASS_ChannelGetData(id, spectrumBuffer, BASS.BASS_DATA_FFT1024)

        val spectrum = FloatArray(FFT_SIZE shr 1)
        spectrumBuffer.asFloatBuffer().get(spectrum)
        return spectrum
    }

    private val levels = FloatArray(2)

    override fun readLevel(): Float? {
        if (!isPlaying) return null

        // The peaks of both channels over the last 20 ms, as osu!framework's amplitudes.
        if (!BASS.BASS_ChannelGetLevelEx(id, levels, LEVEL_LENGTH, BASS.BASS_LEVEL_STEREO)) return null
        return maxOf(levels[0], levels[1]).coerceIn(0f, 1f)
    }


    private companion object {
        const val FFT_SIZE = 1024
        const val LEVEL_LENGTH = 0.02f
    }
}
