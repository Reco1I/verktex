package com.reco1l.verktex.graphics

import com.reco1l.verktex.graphics.FrameSync.Companion.MAX_RATE
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameSyncTest {

    @Test
    fun `vsync modes leave drawing to the display and update at four times the refresh rate`() {
        assertEquals(FrameLimits(VSyncMode.On, MAX_RATE, 240f), FrameSync.VSync.limits(60f))
        assertEquals(FrameLimits(VSyncMode.LowLatency, MAX_RATE, 480f), FrameSync.LowLatencyVSync.limits(120f))
    }

    @Test
    fun `refresh rate multiples draw at the multiple and update at twice it`() {
        assertEquals(FrameLimits(VSyncMode.Off, 120f, 240f), FrameSync.Limit2x.limits(60f))
        assertEquals(FrameLimits(VSyncMode.Off, 576f, MAX_RATE), FrameSync.Limit4x.limits(144f))
        assertEquals(FrameLimits(VSyncMode.Off, 480f, 960f), FrameSync.Limit8x.limits(60f))
    }

    @Test
    fun `nothing goes over the cap`() {
        assertEquals(FrameLimits(VSyncMode.Off, MAX_RATE, MAX_RATE), FrameSync.Limit8x.limits(144f))
        assertEquals(FrameLimits(VSyncMode.Off, MAX_RATE, MAX_RATE), FrameSync.Unlimited.limits(60f))
    }

    @Test
    fun `the refresh rate is rounded`() {
        assertEquals(120f, FrameSync.Limit2x.limits(59.94f).drawRate)
    }

    @Test
    fun `an unknown refresh rate counts as one`() {
        assertEquals(2f, FrameSync.Limit2x.limits(0f).drawRate)
    }

    @Test
    fun `modes are found by name, vsync otherwise`() {
        assertEquals(FrameSync.Limit4x, FrameSync.fromName("Limit4x"))
        assertEquals(FrameSync.VSync, FrameSync.fromName("Limit3x"))
    }
}
