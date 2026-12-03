package com.reco1l.verktex.ui.container

import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.Stopwatch
import kotlin.math.abs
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
     * How long, in seconds of wall time, an update can spend fast-forwarding, see [fastForward].
     */
    var maxFastForwardTime = 0.03f

    private val stopwatch = Stopwatch().also { it.startMeasuring() }

    // Where a fast-forward goes, NaN when none is going on, and what's called once it's there.
    private var fastForwardTarget = Float.NaN
    private var onFastForwarded: (() -> Unit)? = null

    /**
     * Whether the clock is fast-forwarding, see [fastForward].
     */
    val isFastForwarding: Boolean
        get() = !fastForwardTarget.isNaN()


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
        fastForwardTarget = time
        onFastForwarded = onEnd
    }

    /**
     * Stops the fast-forward going on, if any, without calling its end.
     */
    fun cancelFastForward() {
        fastForwardTarget = Float.NaN
        onFastForwarded = null
    }

    // Processes the steps of a fast-forward an update has time for.
    private fun updateFastForward() {
        val stableClock = clock
        stopwatch.restart()

        while (stableClock.time < fastForwardTarget && stopwatch.elapsedSeconds < maxFastForwardTime) {
            val step = abs(stableClock.rate).coerceAtLeast(0.05f) / 60f
            stableClock.processFrameAt(min(stableClock.time + step, fastForwardTarget))
            onFrame?.invoke(stableClock)
            super.onUpdate(stableClock)
            onFrameUpdated?.invoke(stableClock)

            // A frame may have ended it (cancelFastForward()).
            if (!isFastForwarding) {
                return
            }
        }

        if (stableClock.time >= fastForwardTarget) {
            val onEnd = onFastForwarded
            cancelFastForward()
            onEnd?.invoke()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        if (isFastForwarding) {
            updateFastForward()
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
