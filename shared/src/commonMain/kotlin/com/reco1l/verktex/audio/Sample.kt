package com.reco1l.verktex.audio

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile

/**
 * A sound played as many times at once as [concurrency] allows, each play a [SampleChannel] of its own. Playing
 * it once more than that stops the play started the longest ago.
 *
 * Its playbacks are kept and reused, at most [concurrency] of them, since a playback is only released with its
 * [resource]. The sample doesn't own [resource] (its [SoundStore] does): once it's released, the sample plays
 * nothing.
 */
class Sample(

    /**
     * The audio sample played.
     */
    val resource: AudioSample,

    /**
     * How many plays of the sample can be heard at once.
     */
    val concurrency: Int = DEFAULT_CONCURRENCY

) {

    init {
        require(concurrency > 0) { "The concurrency must be positive" }
    }

    private val lock = SynchronizedObject()

    private val playbacks = arrayOfNulls<AudioPlayback>(concurrency)
    private val channels = arrayOfNulls<SampleChannel>(concurrency)

    // The order in which the slots' channels were last started, the oldest one taken first once all are playing.
    private val startedAt = LongArray(concurrency)
    private var startCount = 0L


    /**
     * A channel to play the sample with, not playing yet. Its settings are the defaults until changed, before
     * or after [SampleChannel.play]. If every playback of the sample is in use, the one started the longest ago
     * is stopped and its channel no longer does anything.
     */
    fun getChannel(): SampleChannel = synchronized(lock) {
        var slot = -1

        for (i in 0 until concurrency) {
            val channel = channels[i]
            if (channel == null || !channel.isActive) {
                slot = i
                break
            }
        }

        if (slot == -1) {
            slot = 0
            for (i in 1 until concurrency) {
                if (startedAt[i] < startedAt[slot]) {
                    slot = i
                }
            }
        }

        channels[slot]?.invalidate()

        val playback = playbacks[slot] ?: resource.createPlayback().also { playbacks[slot] = it }
        playback.stop()
        playback.looping = false
        playback.pitch = 1f

        val channel = SampleChannel(this, playback)
        channel.applyVolume()
        channels[slot] = channel
        startedAt[slot] = ++startCount
        channel
    }

    /**
     * Plays the sample on a new channel, see [getChannel].
     */
    fun play(): SampleChannel = getChannel().also { it.play() }

    /**
     * Stops every play of the sample.
     */
    fun stop() = synchronized(lock) {
        for (i in 0 until concurrency) {
            channels[i]?.stop()
        }
    }


    internal fun onStarted(channel: SampleChannel) = synchronized(lock) {
        val slot = channels.indexOf(channel)
        if (slot != -1) {
            startedAt[slot] = ++startCount
        }
    }


    companion object {
        /**
         * The [concurrency] of samples when none is given.
         */
        const val DEFAULT_CONCURRENCY = 2
    }
}

/**
 * A play of a [Sample], see [Sample.getChannel]. Once the sample needs its playback for a newer play, the channel
 * stops and does nothing anymore.
 */
class SampleChannel internal constructor(private val sample: Sample, private val playback: AudioPlayback) {

    // Written under the sample's lock, read from any thread.
    @Volatile
    private var isValid = true

    /**
     * The volume of the play, multiplied by [Sounds.sampleVolume].
     */
    var volume = 1f
        set(value) {
            field = value
            applyVolume()
        }

    /**
     * The rate the sample plays at, which changes its pitch. 1 is its own.
     */
    var pitch = 1f
        set(value) {
            field = value
            if (isValid) playback.pitch = value
        }

    /**
     * Whether the play starts over when it ends, until stopped.
     */
    var looping = false
        set(value) {
            field = value
            if (isValid) playback.looping = value
        }

    /**
     * Whether the play is being heard.
     */
    val isPlaying: Boolean
        get() = isValid && playback.isPlaying

    /**
     * Whether the channel still holds its playback and it's playing or paused, so the sample doesn't take it.
     */
    internal val isActive: Boolean
        get() = isValid && (playback.isPlaying || playback.isPaused)


    /**
     * Plays the sample from its beginning.
     */
    fun play() {
        if (!isValid) return
        applyVolume()
        sample.onStarted(this)
        playback.play(restart = true)
    }

    /**
     * Stops the play.
     */
    fun stop() {
        if (isValid) playback.stop()
    }


    internal fun applyVolume() {
        if (isValid) playback.volume = volume * Sounds.sampleVolume
    }

    internal fun invalidate() {
        if (isValid) playback.stop()
        isValid = false
    }
}
