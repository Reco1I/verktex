package com.reco1l.verktex

import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.PointerEvent.Action
import com.reco1l.verktex.input.PointerEvent.Button
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.shape.Box
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.round

/**
 * Scrolling moves the content by fractions of a pixel, the same way in both directions and at any frame rate,
 * goes past the edges and back smoothly, and ends at a whole pixel.
 */
class ScrollSmoothnessTest {

    private class FixedClock(rate: Int) : FrameClock() {
        override val time = 0f
        override val isRunning = true
        override val elapsedFrameTime = 1f / rate
        override val lastFrameTime = 0f
    }

    @Before
    fun setPolicy() {
        // Dips need a policy, the platform isn't attached in tests.
        Verktex.resolutionPolicy = ResolutionPolicy.Fit(800f, 600f, 1f)
    }

    @After
    fun resetPolicy() {
        Verktex.resolutionPolicy = ResolutionPolicy.Window
    }

    private fun Container.frame(clock: FrameClock) {
        update(clock)
        measure(LayoutConstraints(0f, 200f, 0f, 200f))
        layout(Vec4(0f, 0f, 200f, 200f))
    }

    // The scroll of each frame after a finger going at [speed] pixels a second is lifted, until it stops.
    private fun fling(speed: Float, from: Float, rate: Int): List<Float> {
        val clock = FixedClock(rate)
        val list = ScrollableContainer().apply {
            width = 200f.px
            height = 200f.px
            scrollAxes = Axis.Y
            this += Box().apply {
                width = 200f.px
                height = 10000f.px
            }
        }
        list.frame(clock)
        list.scrollY = from

        var y = 100f
        list.onInputEvent(PointerEvent(Action.Down, Button.Left, 0, 50f, y, time = 1000))
        for (i in 1..12) {
            y += speed * 0.01f
            list.onInputEvent(PointerEvent(Action.Move, Button.Left, 0, 50f, y, time = 1000L + i * 10))
        }
        list.onInputEvent(PointerEvent(Action.Up, Button.Left, 0, 50f, y, time = 1121))

        val scrolls = mutableListOf(list.scrollY)
        repeat(rate * 6) {
            list.frame(clock)
            scrolls += list.scrollY
        }
        return scrolls
    }

    @Test
    fun aFlingSlowsDownEvenlyInBothDirections() {
        for (speed in listOf(-600f, 600f)) {
            // Without the frame it settles at a whole pixel in.
            val steps = fling(speed, from = 5000f, rate = 120).zipWithNext { a, b -> abs(b - a) }.takeWhile { it > 0f }.dropLast(1)

            assertTrue(steps.size > 60)
            steps.zipWithNext { a, b -> assertTrue("$a then $b", b <= a + 1e-2f && a - b < 0.2f) }
        }
    }

    @Test
    fun aFlingGoesAsFarAtAnyFrameRateAndEndsAtAWholePixel() {
        val slow = fling(-900f, from = 3000f, rate = 60).last()
        val fast = fling(-900f, from = 3000f, rate = 240).last()

        assertEquals(slow, fast, 2f)
        assertEquals(round(fast), fast, 0f)
    }

    @Test
    fun aFlingPastTheEdgeComesBackToIt() {
        val scrolls = fling(1500f, from = 400f, rate = 120)

        assertTrue(scrolls.min() < -5f)
        assertEquals(0f, scrolls.last(), 0f)

        // Its speed never jumps, at the edge neither.
        scrolls.zipWithNext { a, b -> b - a }.dropWhile { it == 0f }
            .zipWithNext { a, b -> assertTrue("$a then $b", abs(b - a) < 4f) }
    }


    private class Row : RecyclableComponent<Int>() {
        override val isRecyclable = true

        init {
            width = fill()
            height = 50f.px
        }

        override fun onBind(data: Int) = Unit
    }

    @Test
    fun boundItemsKeepTheOrderOfTheData() {
        val clock = FixedClock(60)
        val recycler = RecyclerContainer<Int, Row>().apply {
            width = fill()
            height = fill()
            onCreateComponent = { Row() }
            data = (0 until 50).toList()
        }
        repeat(3) { recycler.frame(clock) }

        for (scroll in listOf(700f, 650f, 480f, 0f)) {
            recycler.scrollY = scroll
            recycler.frame(clock)

            val shown = recycler.componentWrapper.map { (it as Row).boundData!! }
            assertEquals(shown.sorted(), shown)
            assertEquals((scroll / 50f).toInt(), shown.first())
        }
    }
}
