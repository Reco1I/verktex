package com.reco1l.verktex.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mat4Test {

    private fun assertVec(expected: Vec3, actual: Vec3) {
        assertEquals(expected.x, actual.x, 1e-4f)
        assertEquals(expected.y, actual.y, 1e-4f)
        assertEquals(expected.z, actual.z, 1e-4f)
    }

    @Test
    fun transformationsApplyInTheOrderTheyreWritten() {
        // Scaled, then turned a quarter around Z, then moved: (1, 0, 0) becomes (2, 0, 0), (0, 2, 0), (10, 2, 0).
        val matrix = Mat4().scale(2f, 2f, 2f).rotateZ(90f).translate(10f, 0f, 0f)

        assertVec(Vec3(10f, 2f, 0f), matrix.transformPoint(1f, 0f, 0f))
    }

    @Test
    fun rotationsTurnCounterclockwiseSeenFromTheirAxis() {
        assertVec(Vec3(0f, 0f, 1f), Mat4().rotateX(90f).transformPoint(0f, 1f, 0f))
        assertVec(Vec3(1f, 0f, 0f), Mat4().rotateY(90f).transformPoint(0f, 0f, 1f))
        assertVec(Vec3(0f, 1f, 0f), Mat4().rotateZ(90f).transformPoint(1f, 0f, 0f))
    }

    @Test
    fun concatAppliesTheOtherMatrixFirst() {
        val move = Mat4().translate(5f, 0f, 0f)
        val scale = Mat4().scale(2f, 2f, 2f)

        assertVec(Vec3(7f, 0f, 0f), Mat4().set(move).concat(scale).transformPoint(1f, 0f, 0f))
        assertVec(Vec3(12f, 0f, 0f), Mat4().set(move).preConcat(scale).transformPoint(1f, 0f, 0f))
    }

    @Test
    fun inverseUndoesTheMatrix() {
        val matrix = Mat4().scale(2f, 3f, 4f).rotateX(30f).rotateY(-50f).translate(1f, 2f, 3f)
        val inverse = Mat4().set(matrix)

        assertTrue(inverse.invert())
        assertVec(Vec3(4f, -2f, 7f), inverse.transformPoint(matrix.transformPoint(4f, -2f, 7f)))
    }

    @Test
    fun aSingularMatrixIsLeftAsItWas() {
        val matrix = Mat4().scale(0f, 1f, 1f)
        val copy = Mat4().set(matrix)

        assertFalse(matrix.invert())
        assertEquals(copy, matrix)
    }

    @Test
    fun perspectiveDepthGoesFromZeroAtNearToOneAtFar() {
        val projection = Mat4().setPerspective(90f, 1f, 1f, 10f)

        assertEquals(0f, projection.transformPoint(0f, 0f, -1f).z, 1e-5f)
        assertEquals(1f, projection.transformPoint(0f, 0f, -10f).z, 1e-5f)
        // At 90 degrees, a point as far to the side as in front is at the edge.
        assertEquals(1f, projection.transformPoint(4f, 0f, -4f).x, 1e-5f)
    }

    @Test
    fun lookAtPutsTheTargetInFront() {
        val view = Mat4().setLookAt(eye = Vec3(3f, 0f, 0f), target = Vec3.Zero, up = Vec3.UnitY)

        assertVec(Vec3(0f, 0f, -3f), view.transformPoint(Vec3.Zero))
        // Looking towards -x from +x, +z is on the left.
        assertVec(Vec3(-1f, 0f, -3f), view.transformPoint(0f, 0f, 1f))
    }

    @Test
    fun lookAtAlongTheUpVectorStillWorks() {
        val view = Mat4().setLookAt(eye = Vec3(0f, 5f, 0f), target = Vec3.Zero, up = Vec3.UnitY)

        assertVec(Vec3(0f, 0f, -5f), view.transformPoint(Vec3.Zero))
    }
}
