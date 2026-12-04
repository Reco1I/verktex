package com.reco1l.verktex.data

import org.junit.Test
import org.junit.Assert.assertEquals

class Mat2Test {

    @Test
    fun rotationAroundXShrinksTheHeight() {
        val matrix = Mat2().apply { rotate3D(60f, 0f) }
        val point = matrix.transform(10f, 10f)

        assertEquals(10f, point.x, 1e-4f)
        assertEquals(5f, point.y, 1e-4f)
    }

    @Test
    fun rotationAroundYShrinksTheWidth() {
        val matrix = Mat2().apply { rotate3D(0f, 60f) }
        val point = matrix.transform(10f, 10f)

        assertEquals(5f, point.x, 1e-4f)
        assertEquals(10f, point.y, 1e-4f)
    }

    @Test
    fun rotationPastNinetyDegreesMirrors() {
        val matrix = Mat2().apply { rotate3D(0f, 180f) }

        assertEquals(-10f, matrix.transform(10f, 0f).x, 1e-4f)
    }

    @Test
    fun rotationAppliesAfterTheExistingTransformations() {
        val matrix = Mat2().apply {
            translate(4f, 6f)
            rotate3D(60f, 60f)
        }
        val point = matrix.transform(0f, 0f)

        // The translated point (4, 6), rotated around X then Y.
        assertEquals(4f * 0.5f + 6f * 0.75f, point.x, 1e-4f)
        assertEquals(6f * 0.5f, point.y, 1e-4f)
    }
}
