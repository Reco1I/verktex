package com.reco1l.verktex.ui.container

import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.Stopwatch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A container whose children live on a [FrameStableClock], as
 * osu!lazer's `GameplayClockContainer`: it's the clock of its children ([timing] source, inherited by them), and
 * each of its updates processes a frame of the clock, calls [onFrame], updates the children with the clock instead
 * of the engine's, then calls [onFrameUpdated]. While the clock catches up after a jump, more frames are processed in the same update, up
 * to [maxCatchUpTime] of wall time, each moving the clock by at most a frame-stable amount.
 *
 * @param clock The clock its children are updated with.
 */
open class FrameStabilityContainer(val clock: FrameStableClock) : Container() {

    /**
     * Called for each frame of the [clock], before the children are updated with it.
     */
    var onFrame: ((FrameStableClock) -> Unit)? = null

    /**
     * Called for each frame of the [clock], after the children were updated with it:
     * what the children did in the frame is known.
     */
    var onFrameUpdated: ((FrameStableClock) -> Unit)? = null

    /**
     * How long, in seconds of wall time, an update can spend processing frames while the clock catches up.
     */
    var maxCatchUpTime = 0.01f

    /**
     * How long, in seconds of wall time, an update can spend fast-forwarding or rewinding, see [fastForward] and
     * [rewind].
     */
    var maxFastForwardTime = 0.03f

    private val stopwatch = Stopwatch().also { it.startMeasuring() }

    // Where a fast-forward or a rewind goes, NaN when none is going on, which way, and what's called once it's there.
    private var seekTarget = Float.NaN
    private var isSeekBackward = false
    private var onSeekEnd: (() -> Unit)? = null

    /**
     * Whether the clock is fast-forwarding, see [fastForward].
     */
    val isFastForwarding: Boolean
        get() = !seekTarget.isNaN() && !isSeekBackward

    /**
     * Whether the clock is rewinding, see [rewind].
     */
    val isRewinding: Boolean
        get() = !seekTarget.isNaN() && isSeekBackward


    init {
        timing.source = clock
    }


    /**
     * Moves the clock forward to [time], a frame-stable step at a time (a 60th of a second at its rate), ahead of its
     * reference clock, processing each step as any frame: [onFrame], the children's update and [onFrameUpdated]. As
     * many steps as [maxFastForwardTime] allows are processed in each update, then [onEnd] is called once the clock is
     * there, from which the reference clock should be seeked to the same time. Seeking a simulation forward this way
     * leaves it as it would have been played, as osu!lazer's replays seek.
     */
    fun fastForward(time: Float, onEnd: () -> Unit) {
        seekTarget = time
        isSeekBackward = false
        onSeekEnd = onEnd
    }

    /**
     * Moves the clock back to [time], a frame-stable step at a time, as [fastForward] moves it forward: each step is
     * processed as any frame, the clock's elapsed time negative, so what lives on it plays backwards, as osu!lazer's
     * replays rewind. Then [onEnd] is called once the clock is there. Calling it again while it rewinds changes where
     * it goes and what's called.
     */
    fun rewind(time: Float, onEnd: () -> Unit) {
        seekTarget = time
        isSeekBackward = true
        onSeekEnd = onEnd
    }

    /**
     * Stops the fast-forward or the rewind going on, if any, without calling its end.
     */
    fun cancelFastForward() {
        seekTarget = Float.NaN
        onSeekEnd = null
    }

    // Processes the steps of a fast-forward or a rewind an update has time for.
    private fun updateSeek() {
        val stableClock = clock
        stopwatch.restart()

        fun isThere() = if (isSeekBackward) stableClock.time <= seekTarget else stableClock.time >= seekTarget

        while (!isThere() && stopwatch.elapsedSeconds < maxFastForwardTime) {
            val step = abs(stableClock.rate).coerceAtLeast(0.05f) / 60f
            val time = if (isSeekBackward) max(stableClock.time - step, seekTarget) else min(stableClock.time + step, seekTarget)

            stableClock.processFrameAt(time)
            onFrame?.invoke(stableClock)
            super.onUpdate(stableClock)
            onFrameUpdated?.invoke(stableClock)

            // A frame may have ended it (cancelFastForward()).
            if (seekTarget.isNaN()) {
                return
            }
        }

        if (isThere()) {
            val onEnd = onSeekEnd
            cancelFastForward()
            onEnd?.invoke()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        if (!seekTarget.isNaN()) {
            updateSeek()
            return
        }

        val stableClock = this.clock
        stopwatch.restart()

        do {
            stableClock.processFrame()
            onFrame?.invoke(stableClock)
            super.onUpdate(stableClock)
            onFrameUpdated?.invoke(stableClock)
        } while (stableClock.requiresCatchUp && stopwatch.elapsedSeconds < maxCatchUpTime)
    }
}
