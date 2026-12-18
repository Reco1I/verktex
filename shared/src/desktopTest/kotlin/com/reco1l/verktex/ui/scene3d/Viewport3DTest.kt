package com.reco1l.verktex.ui.scene3d

import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec3
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.px
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Viewport3DTest {

    private fun viewport(builder: Viewport3D.() -> Unit) = Viewport3D().apply {
        width = 400f.px
        height = 400f.px
        builder()
        measure(LayoutConstraints(0f, 400f, 0f, 400f))
        layout(Vec4(0f, 0f, 400f, 400f))
        calculateTransformations()
    }

    @Test
    fun aRayThroughABoxHitsItsNearestFace() {
        val distance = Mesh.box().intersectRay(0f, 0f, 5f, 0f, 0f, -1f)

        assertEquals(4.5f, distance!!, 1e-5f)
    }

    @Test
    fun aRayBesideABoxMissesIt() {
        assertNull(Mesh.box().intersectRay(2f, 0f, 5f, 0f, 0f, -1f))
    }

    @Test
    fun theViewportIsHitOnlyWhereAModelIs() {
        lateinit var box: Model3D
        val viewport = viewport {
            camera.position = Vec3(0f, 0f, 4f)
            box = add(Model3D(Mesh.box()))
        }

        assertSame(box, viewport.pick(200f, 200f))
        assertTrue(viewport.containsLocalPoint(200f, 200f))
        assertNull(viewport.pick(10f, 10f))
        assertFalse(viewport.containsLocalPoint(10f, 10f))

        viewport.hitsModelsOnly = false
        assertTrue(viewport.containsLocalPoint(10f, 10f))
    }

    @Test
    fun pickingFindsTheNearestModelAndFollowsItsPlacement() {
        lateinit var near: Model3D
        lateinit var moved: Model3D
        val viewport = viewport {
            camera.position = Vec3(0f, 0f, 6f)
            add(Model3D(Mesh.box()).apply { position = Vec3(0f, 0f, -2f) })
            near = add(Model3D(Mesh.box()).apply { position = Vec3(0f, 0f, 1f) })
            moved = add(Model3D(Mesh.box()).apply { position = Vec3(2f, 0f, 0f) })
        }

        assertSame(near, viewport.pick(200f, 200f))

        // Right of the center, where the moved box is: x = 2 at a distance of 6, with a 50 degree field of view.
        val x = 200f + 200f * 2f / (6f * kotlin.math.tan(25.0 * kotlin.math.PI / 180.0).toFloat())
        assertSame(moved, viewport.pick(x, 200f))

        moved.isHittable = false
        assertNull(viewport.pick(x, 200f))
    }
}
