package com.reco1l.verktex.ui.container

import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.Stopwatch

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

    private val stopwatch = Stopwatch().also { it.startMeasuring() }


    init {
        timing.source = clock
    }


    override fun onUpdate(clock: FrameClock) {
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
