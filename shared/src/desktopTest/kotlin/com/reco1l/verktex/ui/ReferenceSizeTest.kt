package com.reco1l.verktex.ui

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.container.Container
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The engine's reference size ([Verktex.referenceSize]): root scenes laid out in it and drawn scaled to fit the
 * window, centered.
 */
class ReferenceSizeTest {

    @After
    fun tearDown() {
        Verktex.referenceSize = null
    }

    private fun assertVec(expected: Vec2, actual: Vec2) {
        assertEquals(expected.x, actual.x, 1e-3f)
        assertEquals(expected.y, actual.y, 1e-3f)
    }

    private fun assertVec(expected: Vec4, actual: Vec4) {
        assertEquals(expected.x, actual.x, 1e-3f)
        assertEquals(expected.y, actual.y, 1e-3f)
        assertEquals(expected.z, actual.z, 1e-3f)
        assertEquals(expected.w, actual.w, 1e-3f)
    }


    @Test
    fun `without a reference size the space is the window's`() {
        assertEquals(RootSpace(1920f, 1080f), RootSpace.of(1920f, 1080f, null))
    }

    @Test
    fun `the reference size fits the window and is centered in it`() {
        // Wider than 16:9: bars at the sides.
        assertEquals(RootSpace(1280f, 720f, 1.5f, 240f, 0f), RootSpace.of(2400f, 1080f, Vec2(1280f, 720f)))
        // Taller: bars above and below.
        assertEquals(RootSpace(1280f, 720f, 1f, 0f, 120f), RootSpace.of(1280f, 960f, Vec2(1280f, 720f)))
    }

    @Test
    fun `the window's safe area is taken into the space, the bars beside it absorbing what they cover`() {
        val space = RootSpace.of(2400f, 1080f, Vec2(1280f, 720f))

        // A cutout of 300 at the left reaches 60 window pixels into the space, 40 of its own; one of 100 at the right
        // stays in the bar; a negative inset (the keyboard's shift) is only scaled.
        assertVec(Vec4(40f, 20f, 0f, -20f), space.toLocalSafeArea(Vec4(300f, 30f, 100f, -30f)))
    }

    @Test
    fun `a root scene is laid out in the reference size and converts window points into it`() {
        Verktex.referenceSize = Vec2(1280f, 720f)

        val scene = Scene()
        val child = Container().apply {
            width = 100f.px
            height = 100f.px
            x = 640f.px
            y = 360f.px
        }
        scene += child

        scene.layoutInWindow(2400f, 1080f)

        assertVec(Vec4(0f, 0f, 1280f, 720f), scene.bounds)
        // The child's top left corner, at (640, 360) of the reference space, is at (240 + 640 * 1.5, 360 * 1.5).
        assertVec(Vec2(1200f, 540f), child.toSceneSpace(0f, 0f))
        assertVec(Vec2(10f, 20f), child.toLocalSpaceFromScene(1215f, 570f))
    }

    @Test
    fun `a scene that doesn't follow the reference size, or an embedded one, is laid out over the window`() {
        Verktex.referenceSize = Vec2(1280f, 720f)

        val scene = Scene().apply { followsReferenceSize = false }
        scene.layoutInWindow(2400f, 1080f)

        assertVec(Vec4(0f, 0f, 2400f, 1080f), scene.bounds)
        assertVec(Vec2(100f, 100f), scene.toSceneSpace(100f, 100f))

        // Embedded in another component, a scene is laid out by its parent and keeps its parent's space.
        val embedded = Scene()
        Container().apply {
            width = fill()
            height = fill()
            this += embedded
        }
        assertNull(embedded.rootSpace)
    }

    @Test
    fun `changing the reference size lays the scene out again in the new one`() {
        val scene = Scene()
        scene.layoutInWindow(1920f, 1080f)
        assertVec(Vec4(0f, 0f, 1920f, 1080f), scene.bounds)

        Verktex.referenceSize = Vec2(1280f, 720f)
        scene.layoutInWindow(1920f, 1080f)
        assertVec(Vec4(0f, 0f, 1280f, 720f), scene.bounds)
        assertVec(Vec2(1920f, 1080f), scene.toSceneSpace(1280f, 720f))

        Verktex.referenceSize = null
        scene.layoutInWindow(1920f, 1080f)
        assertVec(Vec4(0f, 0f, 1920f, 1080f), scene.bounds)
        assertVec(Vec2(1280f, 720f), scene.toSceneSpace(1280f, 720f))
    }
}
