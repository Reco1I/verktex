package com.reco1l.verktex.math

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatMathTest {

    @Test
    fun convertsAngles() {
        assertEquals(PI, 180.0.toRadians(), 1e-12)
        assertEquals(PI_F / 2, 90f.toRadians(), 1e-6f)
        assertEquals(180.0, PI.toDegrees(), 1e-12)
        assertEquals(90f, (PI_F / 2).toDegrees(), 1e-4f)
    }

    @Test
    fun comparesWithinEpsilon() {
        assertTrue(1.0.almostEquals(1.0 + 1e-8))
        assertFalse(1.0.almostEquals(1.0 + 1e-6))
        assertTrue(0.0005f.almostZero())
        assertFalse(0.05f.almostZero(0.01f))
    }
}
