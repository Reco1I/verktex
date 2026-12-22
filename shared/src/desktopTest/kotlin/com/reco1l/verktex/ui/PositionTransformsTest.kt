package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.data.px
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class PositionTransformsTest {

    private val time = ManualClock()
    private val frames = FramedClock(time, false)

    private fun Component.advanceTo(to: Float) {
        time.time = to
        frames.processFrame()
        update(frames)
    }

    @Test
    fun `Moving changes the position and translating doesn't`() {
        val box = Box().apply { timing.source = time }
        box.position = Vec2(10f, 20f)
        box.moveTo(110f, 40f, 1f)
        box.translateTo(50f, 0f, 1f)
        box.advanceTo(0.5f)

        assertEquals(60f, box.position.x, 0.01f)
        assertEquals(30f, box.position.y, 0.01f)
        assertEquals(25f, box.translationX.resolve(0f), 0.01f)
    }

    @Test
    fun `Each axis moves on its own`() {
        val box = Box().apply { timing.source = time }
        box.position = Vec2(10f, 20f)
        box.moveToY(120f, 1f)
        box.advanceTo(0.5f)

        assertEquals(10f, box.position.x, 0.01f)
        assertEquals(70f, box.position.y, 0.01f)
    }

    @Test
    fun `The size and the background's color are animated`() {
        val box = Box().apply { timing.source = time }
        box.setSize(100f, 50f)
        box.widthTo(200f, 1f)
        box.heightTo(100f, 1f)
        box.background = Background.Color(Color4.Transparent)
        box.backgroundColorTo(Color4.White, 1f)
        box.advanceTo(0.5f)

        assertEquals(150f, (box.width as Dimension.Fixed).toPixels(), 0.01f)
        assertEquals(75f, (box.height as Dimension.Fixed).toPixels(), 0.01f)
        assertEquals(0.5f, (box.background as Background.Color).color.alpha, 0.01f)
    }

    @Test
    fun `Kept moves go back in time`() {
        val box = Box().apply { timing.source = time }
        box.newAbsoluteSequence(1f).moveToX(100f, 1f).then().moveToX(0f, 1f)

        box.advanceTo(1.5f)
        assertEquals(50f, box.position.x, 0.01f)

        box.advanceTo(1f)
        assertEquals(0f, box.position.x, 0.01f)
    }

    @Test
    fun `A relative position is resolved with the parent's size`() {
        val box = Box().apply { x = 0.5f.pct }
        val parent = Container().apply {
            setSize(400f, 300f)
            plusAssign(box)
        }
        parent.measure(LayoutConstraints.Unbounded)
        parent.layout(Vec4(0f, 0f, 400f, 300f))

        assertEquals(200f, box.position.x, 0.01f)
    }
}
