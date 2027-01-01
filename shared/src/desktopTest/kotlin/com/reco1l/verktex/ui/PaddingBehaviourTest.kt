package com.reco1l.verktex.ui

import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.coverParentPadding
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The padding behaviours: covering the parent's padding ([Padding.coverParentPadding]) and growing into
 * the safe area ([Padding.extendIntoSafeArea]), which a scene has by default.
 */
class PaddingBehaviourTest {

    // A scene 800x600 in a safe area root with a safe area of 40 on the left, 20 at the top, 30 on the right
    // and 10 at the bottom: its content area is (40, 20, 770, 590).
    private val scene = Scene()

    private val root = object : Container(), SafeAreaRoot {
        override val safeArea = Vec4(40f, 20f, 30f, 10f)
    }.apply {
        width = fill()
        height = fill()
        +scene
    }

    private fun layout() {
        root.measure(LayoutConstraints(0f, 800f, 0f, 600f))
        root.layout(Vec4(0f, 0f, 800f, 600f))
    }

    private fun Container.filler() = Container().apply {
        width = fill()
        height = fill()
    }.also { this += it }


    @Test
    fun `a scene keeps the safe area by default`() {
        val child = scene.filler()
        layout()

        assertEquals(Vec4(40f, 20f, 30f, 10f), scene.layoutPadding)
        assertEquals(Vec4(0f, 0f, 800f, 600f), scene.bounds)
        assertEquals(Vec4(40f, 20f, 770f, 590f), child.bounds)
    }

    @Test
    fun `a scene in another one, as an overlay, grows into the safe area and keeps its content out of it`() {
        val overlay = Scene()
        scene += overlay
        val content = overlay.filler()
        val bar = Container().apply {
            width = fill()
            height = 50f.px
            padding = extendIntoSafeArea()
        }
        overlay += bar
        layout()

        assertEquals(Vec4(40f, 20f, 30f, 10f), overlay.safeArea)
        assertEquals(Vec4(0f, 0f, 800f, 600f), overlay.bounds)
        assertEquals(Vec4(40f, 20f, 30f, 10f), overlay.layoutPadding)
        assertEquals(Vec4(40f, 20f, 770f, 590f), content.bounds)
        // Against the edges of the content of the overlay, it grows to those of the root as well.
        assertEquals(Vec4(40f, 20f, 30f, 0f), bar.paddingLayout.extent)
        assertEquals(Vec4(0f, 0f, 800f, 70f), bar.bounds)
    }

    @Test
    fun `outside of a safe area root there's the window's safe area, none without a window`() {
        val component = Container()
        Container() += component

        assertEquals(Vec4.Zero, component.safeArea)
    }

    @Test
    fun `a scene adds its own padding to the safe area or covers it without the behaviour`() {
        val child = scene.filler()

        scene.padding = Padding(5f.px).extendIntoSafeArea()
        layout()
        assertEquals(Vec4(45f, 25f, 765f, 585f), child.bounds)

        scene.padding = Padding.Zero
        layout()
        assertEquals(Vec4(0f, 0f, 800f, 600f), child.bounds)
    }

    @Test
    fun `extending into the safe area grows on the sides against it and keeps the content in place`() {
        val bar = Container().apply {
            width = fill()
            height = 50f.px
            padding = Padding(5f.px).extendIntoSafeArea()
        }
        scene += bar
        val content = bar.filler()
        layout()

        // Against the left, top and right edges, not the bottom one.
        assertEquals(Vec4(40f, 20f, 30f, 0f), bar.paddingLayout.extent)
        assertEquals(Vec4(0f, 0f, 800f, 70f), bar.bounds)
        assertEquals(Vec4(45f, 25f, 35f, 5f), bar.layoutPadding)
        assertEquals(Vec4(45f, 25f, 765f, 65f), content.bounds)
    }

    @Test
    fun `covering the parent's padding ignores it, content included`() {
        val cover = Container().apply {
            width = fill()
            height = fill()
            padding = coverParentPadding()
        }
        scene += cover
        val content = cover.filler()
        layout()

        assertEquals(Vec4(0f, 0f, 800f, 600f), cover.bounds)
        assertEquals(Vec4.Zero, cover.layoutPadding)
        assertEquals(Vec4(0f, 0f, 800f, 600f), content.bounds)
    }

    @Test
    fun `covering the parent's padding and extending into the safe area keeps the content out of it`() {
        val modal = Container().apply {
            width = fill()
            height = fill()
            padding = coverParentPadding().extendIntoSafeArea()
        }
        scene += modal
        val content = modal.filler()
        layout()

        // Already at the edges, it doesn't grow, its content is inset by the safe area.
        assertEquals(Vec4(0f, 0f, 800f, 600f), modal.bounds)
        assertEquals(Vec4.Zero, modal.paddingLayout.extent)
        assertEquals(Vec4(40f, 20f, 30f, 10f), modal.layoutPadding)
        assertEquals(Vec4(40f, 20f, 770f, 590f), content.bounds)
        assertEquals(Vec2(730f, 570f), content.measuredSize)
    }

    @Test
    fun `covering a padding that isn't the safe area drops it`() {
        val wrapper = Container().apply {
            width = fill()
            height = fill()
            padding = Padding(10f.px)
        }
        scene += wrapper

        val both = Container().apply {
            width = fill()
            height = fill()
            padding = coverParentPadding().extendIntoSafeArea()
        }
        wrapper += both
        val content = both.filler()
        layout()

        // In the wrapper's space, the wrapper being the scene's content area, 730x570 at (40, 20): over
        // the wrapper's padding, then into the safe area up to the edges of the scene.
        assertEquals(Vec4(-40f, -20f, 760f, 580f), both.bounds)
        assertEquals(Vec4(40f, 20f, 30f, 10f), both.layoutPadding)
        assertEquals(Vec4(40f, 20f, 770f, 590f), content.bounds)
    }

    @Test
    fun `covering a parent grown into the safe area covers what it grew`() {
        val extended = scene.filler().apply { padding = extendIntoSafeArea() }

        val cover = Container().apply {
            width = fill()
            height = fill()
            padding = coverParentPadding()
        }
        extended += cover
        layout()

        assertEquals(Vec4(0f, 0f, 800f, 600f), extended.bounds)
        assertEquals(Vec4(40f, 20f, 30f, 10f), extended.layoutPadding)
        assertEquals(Vec4(0f, 0f, 800f, 600f), cover.bounds)
        assertEquals(Vec4.Zero, cover.layoutPadding)
    }

    @Test
    fun `a component partly in the safe area grows to the edge and keeps its content out of it`() {
        val bar = Container().apply {
            width = fill()
            height = 50f.px
            y = (-15f).px
            padding = extendIntoSafeArea()
        }
        scene += bar
        val content = bar.filler()
        layout()

        // 5 from the top edge: it grows by those 5, its content starts below the safe area's 20.
        assertEquals(5f, bar.paddingLayout.extent.y)
        assertEquals(20f, bar.layoutPadding.y)
        assertEquals(0f, bar.bounds.y)
        assertEquals(20f, content.bounds.y)
    }

    @Test
    fun `the behaviours combine in any order and once`() {
        val sides = Padding(5f.px)

        assertEquals(sides.coverParentPadding().extendIntoSafeArea(), sides.extendIntoSafeArea().coverParentPadding())
        assertEquals(sides.extendIntoSafeArea(), sides.extendIntoSafeArea().extendIntoSafeArea())
        assertEquals(sides.coverParentPadding(), sides.coverParentPadding().coverParentPadding())
        assertNotEquals(sides, sides.extendIntoSafeArea())
        assertNotEquals(sides.coverParentPadding(), sides.extendIntoSafeArea())
    }

    @Test
    fun `the content below a bar follows the keyboard's shift past the height of the bar`() {
        val bar = Container().apply {
            width = fill()
            height = 50f.px
            padding = extendIntoSafeArea()
        }
        val content = Container()
        val body = Container().apply {
            width = fill()
            height = fill()
            padding = extendIntoSafeArea()
            this += content.apply {
                width = 100f.px
                height = 100f.px
            }
        }
        val shiftedScene = Scene().apply {
            this += LinearContainer().apply {
                orientation = LinearContainer.Orientation.Vertical
                width = fill()
                height = fill()
                this += bar
                this += body
            }
        }
        var shift = 0f
        val shiftedRoot = object : Container(), SafeAreaRoot {
            override val safeArea get() = Vec4(0f, -shift, 0f, shift)
        }.apply {
            width = fill()
            height = fill()
            this += shiftedScene
        }

        // Up to, over and past the bar's height, and back.
        for (value in listOf(0f, 20f, 48f, 49.5f, 50.5f, 52f, 120f, 50.5f, 30f, 0f)) {
            shift = value
            shiftedScene.invalidateMeasure()
            shiftedRoot.measure(LayoutConstraints(0f, 800f, 0f, 600f))
            shiftedRoot.layout(Vec4(0f, 0f, 800f, 600f))

            assertEquals("shifted by $value", 50f - value, content.toSceneSpace(0f, 0f).y, 1e-3f)
            // The bar stays at the edge, its content is what moves.
            assertEquals("shifted by $value", 0f, bar.toSceneSpace(0f, 0f).y, 1e-3f)
            assertEquals("shifted by $value", -value, bar.layoutPadding.y, 1e-3f)
        }
    }
}
