package com.reco1l.verktex.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class Vec2Test {

    @Test
    fun measuresLengthsAndDistances() {
        val vector = Vec2(3f, 4f)

        assertEquals(5f, vector.length, 1e-6f)
        assertEquals(25f, vector.lengthSquared, 1e-6f)
        assertEquals(5f, Vec2.Zero.distance(vector), 1e-6f)
        assertEquals(25f, Vec2.Zero.distanceSquared(vector), 1e-6f)
        assertEquals(25f, Vec2.distanceSquared(0f, 0f, 3f, 4f), 1e-6f)
    }

    @Test
    fun multipliesAsDotProduct() {
        assertEquals(11f, Vec2(1f, 2f).dot(Vec2(3f, 4f)), 1e-6f)
    }

    @Test
    fun normalizesToALengthOfOne() {
        val normalized = Vec2(3f, 4f).normalized()

        assertEquals(0.6f, normalized.x, 1e-6f)
        assertEquals(0.8f, normalized.y, 1e-6f)
        assertSame(Vec2.Zero, Vec2.Zero.normalized())
    }

    @Test
    fun scalesFromEitherSide() {
        assertEquals(Vec2(2f, 4f), 2f * Vec2(1f, 2f))
    }
}
