package com.reco1l.verktex

import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.PointerEvent.Action
import com.reco1l.verktex.input.PointerEvent.Button
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.DragGesture
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.control.SeekBar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A finger over a control in a [ScrollableContainer] scrolls it or drags the control, never both: see [DragGesture].
 */
class DragInScrollTest {

    private class FixedClock : FrameClock() {
        override val time = 0f
        override val isRunning = true
        override val elapsedFrameTime = 1f / 60f
        override val lastFrameTime = 0f
    }

    private val clock = FixedClock()
    private val calls = mutableListOf<String>()

    private val slider = SeekBar(0.5f).apply {
        width = 200f.px
        height = 40f.px
        onStartDragging = { calls += "start" }
        onStopDragging = { calls += "stop" }
    }

    private val button = ClickableContainer().apply {
        y = 50f.px
        width = 200f.px
        height = 40f.px
        onActionUp = { calls += "click" }
    }

    private val content = Container().apply {
        width = 200f.px
        height = 1000f.px
        this += slider
        this += button
    }

    private val list = ScrollableContainer().apply {
        width = 200f.px
        height = 100f.px
        scrollAxes = Axis.Y
        this += content
    }

    private val root = Container().apply { this += list }


    @Before
    fun layOut() {
        // Dips need a policy, the platform isn't attached in tests.
        Verktex.resolutionPolicy = ResolutionPolicy.Fit(800f, 600f, 1f)
        frames(1)
    }

    @After
    fun resetPolicy() {
        Verktex.resolutionPolicy = ResolutionPolicy.Window
    }

    private fun frames(count: Int) = repeat(count) {
        root.update(clock)
        root.measure(LayoutConstraints(0f, 800f, 0f, 600f))
        root.layout(Vec4(0f, 0f, 800f, 600f))
    }

    private fun pointer(action: Action, x: Float, y: Float, id: Int = 0, time: Long = 1) =
        root.onInputEvent(PointerEvent(action, Button.Left, id, x, y, time = time))


    @Test
    fun scrollingFromASliderLeavesItsValue() {
        pointer(Action.Down, 20f, 20f)
        for (y in 18 downTo -30 step 4) pointer(Action.Move, 22f, y.toFloat())
        assertTrue(list.isUserScrolling)
        assertTrue(list.scrollY > 0f)

        // Sideways from then on it's still a scroll.
        pointer(Action.Move, 150f, -30f)
        pointer(Action.Up, 150f, -30f)

        assertEquals(0.5f, slider.value, 0f)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun draggingAlongASliderDragsItWithoutScrolling() {
        pointer(Action.Down, 100f, 20f)
        assertEquals(emptyList<String>(), calls)

        pointer(Action.Move, 130f, 22f)
        assertEquals(listOf("start"), calls)
        assertEquals(0.65f, slider.value, 1e-3f)

        // Up or down from then on it's still the slider's.
        pointer(Action.Move, 160f, -60f)
        pointer(Action.Up, 160f, -60f)

        assertEquals(0.8f, slider.value, 1e-3f)
        assertEquals(0f, list.scrollY, 0f)
        assertEquals(listOf("start", "stop"), calls)
    }

    @Test
    fun tappingASliderSetsItAsItsReleased() {
        pointer(Action.Down, 40f, 20f)
        assertEquals(0.5f, slider.value, 0f)

        pointer(Action.Up, 40f, 20f)
        assertEquals(0.2f, slider.value, 1e-3f)
        assertEquals(listOf("start", "stop"), calls)
    }

    @Test
    fun holdingASliderTakesTheFinger() {
        pointer(Action.Down, 40f, 20f)
        frames((DragGesture.HOLD_DURATION * 60).toInt() + 1)
        assertEquals(0.2f, slider.value, 1e-3f)

        pointer(Action.Move, 60f, 80f)
        assertEquals(0.3f, slider.value, 1e-3f)
        assertFalse(list.isUserScrolling)
        assertEquals(0f, list.scrollY, 0f)
    }

    @Test
    fun aSliderWithNothingToScrollIsDraggedAsItsPressed() {
        content.height = 90f.px
        frames(1)

        pointer(Action.Down, 40f, 20f)
        assertEquals(0.2f, slider.value, 1e-3f)
    }

    @Test
    fun theListScrollsWithAnotherFingerAfterASliderIsDragged() {
        pointer(Action.Down, 100f, 20f)
        pointer(Action.Move, 150f, 20f)
        pointer(Action.Up, 150f, 20f)

        pointer(Action.Down, 100f, 95f, id = 1)
        pointer(Action.Move, 100f, 40f, id = 1)
        assertTrue(list.isUserScrolling)
    }

    // A fling, its samples 10 ms apart.
    private fun fling() {
        pointer(Action.Down, 100f, 95f, time = 1)
        pointer(Action.Move, 100f, 70f, time = 11)
        pointer(Action.Move, 100f, 60f, time = 21)
        pointer(Action.Up, 100f, 60f, time = 21)
        frames(1)
        assertTrue(list.velocityY < 0f)
    }

    @Test
    fun aPressOnAFastListOnlyStopsIt() {
        fling()

        val y = 80f - list.scrollY
        pointer(Action.Down, 100f, y, time = 100)
        assertEquals(0f, list.velocityY, 0f)
        pointer(Action.Up, 100f, y, time = 150)
        assertEquals(emptyList<String>(), calls)

        // Still now, it clicks.
        pointer(Action.Down, 100f, y, time = 200)
        pointer(Action.Up, 100f, y, time = 250)
        assertEquals(listOf("click"), calls)
    }

    @Test
    fun aPressOnASlowListGoesToWhatIsUnderIt() {
        // Long enough for the fling to slow down, with the button under the finger again.
        fling()
        while (list.velocityY < -350f) frames(1)
        assertTrue(list.velocityY < 0f)
        button.y = (list.scrollY + 30f).px
        root.measure(LayoutConstraints(0f, 800f, 0f, 600f))
        root.layout(Vec4(0f, 0f, 800f, 600f))

        val y = 50f
        pointer(Action.Down, 100f, y, time = 100)
        assertEquals(0f, list.velocityY, 0f)
        pointer(Action.Up, 100f, y, time = 150)
        assertEquals(listOf("click"), calls)
    }
}
