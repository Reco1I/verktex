package com.reco1l.verktex.ui.container

import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.FrameStableClock
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.SongClock
import com.reco1l.verktex.time.TestClock
import com.reco1l.verktex.ui.Component
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStabilityContainerTest {

    // Records the clock and the times it was updated with.
    private class RecordingComponent : Component() {
        val clocks = mutableListOf<FrameClock>()
        val times = mutableListOf<Float>()

        override fun onUpdate(clock: FrameClock) {
            clocks += clock
            times += clock.time
        }

        override fun onDraw(renderer: Renderer) = Unit
    }

    private val track = TestClock()
    private val stableClock = FrameStableClock(SongClock(applyOffsets = false, source = track))
    private val child = RecordingComponent()
    private val container = FrameStabilityContainer(stableClock).apply {
        maxCatchUpTime = 10f
        this += child
    }

    private val engineTime = ManualClock()
    private val engineClock = FramedClock(engineTime, false)

    private fun update() {
        engineClock.processFrame()
        container.update(engineClock)
    }

    @Test
    fun `Children are updated with the container's clock, which is their timing source`() {
        update()

        assertSame(stableClock, child.clocks.single())
        assertSame(stableClock, child.timing.active)
    }

    @Test
    fun `A jump of the clock is caught up with in frame-stable steps within one update`() {
        update()
        track.start()
        update()
        child.times.clear()

        var frames = 0
        container.onFrame = { frames++ }

        // 300ms ahead at once (less than what the clock takes as the track's glitch): steps of at most a frame
        // (1/60s) each, all in this update.
        val target = track.time + 0.3f
        track.time = target
        update()

        assertTrue("caught up in several frames: ${child.times}", child.times.size > 10)
        assertEquals(child.times.size, frames)
        assertEquals(target, child.times.last(), 1e-2f)

        for (i in 1 until child.times.size) {
            assertTrue(child.times[i] - child.times[i - 1] <= 1 / 60f * 1.2f + 1e-4f)
        }
    }
}
