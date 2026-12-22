package com.reco1l.verktex.ui

import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KeptTransformsTest {

    private class TestComponent : Component() {
        override fun onDraw(renderer: Renderer) = Unit
    }

    private lateinit var component: Component
    private lateinit var time: ManualClock
    private lateinit var frames: FramedClock

    @Before
    fun setUp() {
        component = TestComponent()
        time = ManualClock()
        frames = FramedClock(time, false)
        component.timing.source = time
    }

    private fun seek(to: Float) {
        time.time = to
        frames.processFrame()
        component.update(frames)
    }

    @Test
    fun `Step interpolates between its values`() {
        component.alpha = 0f
        component.transformsAt(10f) { fadeIn(2f) }

        seek(11f)
        assertEquals(0.5f, component.alpha, 1e-4f)

        seek(12f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Step without duration keeps the value it starts from until it's reached`() {
        component.alpha = 1f
        component.transformsAt(10f) { fadeOut() }

        seek(5f)
        assertEquals(1f, component.alpha, 1e-4f)

        seek(10f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `Next step starts from where the previous one ended`() {
        component.alpha = 0f
        component.transformsAt(0f) { fadeTo(0.5f, 1f).then().fadeTo(1f, 1f) }

        seek(1.5f)
        assertEquals(0.75f, component.alpha, 1e-4f)
    }

    @Test
    fun `Going back in time restores the earlier state`() {
        component.alpha = 0f
        component.transformsAt(1f) { fadeIn(1f).then().fadeOut(1f) }

        seek(3f)
        assertEquals(0f, component.alpha, 1e-4f)

        seek(1.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)

        seek(0f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `State doesn't depend on the frames in between`() {
        val other = TestComponent()
        other.timing.source = time

        component.alpha = 0f
        other.alpha = 0f

        component.transformsAt(0f) { fadeIn(1f).then().delay(1f).fadeOut(1f) }
        other.transformsAt(0f) { fadeIn(1f).then().delay(1f).fadeOut(1f) }

        for (i in 0..25) {
            seek(i / 10f)
        }

        time.time = 2.5f
        frames.processFrame()
        other.update(frames)

        assertEquals(component.alpha, other.alpha, 1e-4f)
    }

    @Test
    fun `Callback is called once even if time goes back`() {
        var calls = 0

        component.transformsAt(0f) { fadeOut(1f).after { calls++ } }

        seek(0.5f)
        assertEquals(0, calls)

        seek(1f)
        assertEquals(1, calls)

        seek(0f)
        seek(2f)
        assertEquals(1, calls)
    }

    @Test
    fun `Kept transforms stay once finished while running ones are removed`() {
        component.alpha = 0f
        component.transformsAt(0f) { fadeIn(1f) }
        component.transformSequence { scaleTo(2f, 1f) }

        seek(2f)
        assertEquals(1f, component.alpha, 1e-4f)
        assertEquals(2f, component.scaleX, 1e-4f)
        assertFalse(component.isAnimating)

        // The fade is still there to go back to, the scale was removed and stays where it ended.
        seek(0.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
        assertEquals(2f, component.scaleX, 1e-4f)
        assertTrue(component.isAnimating)
    }

    @Test
    fun `The latest kept transform added wins where several have started`() {
        component.alpha = 1f
        component.transformsAt(0f) { fadeIn(1f) }
        component.transformsAt(5f) { fadeOut(1f) }
        // A reaction played later on, at an earlier time.
        component.transformsAt(2f) { fadeTo(0.25f) }

        seek(7f)
        assertEquals(0.25f, component.alpha, 1e-4f)
    }

    @Test
    fun `A kept transform replaces a running one on its property`() {
        component.alpha = 0f
        component.fadeTo(1f, 10f)
        component.transformsAt(1f) { fadeTo(0.5f) }

        seek(1f)
        seek(5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `A kept sequence can be continued by its at`() {
        component.alpha = 0f
        component.transformSequence { fadeTo(0.5f).at(1f).fadeIn(1f).then().fadeOut(1f) }

        seek(3f)
        assertEquals(0f, component.alpha, 1e-4f)

        // The fade in starts from the alpha the component had when it was added.
        seek(1.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `Fading in from a value ignores the previous one`() {
        component.alpha = 0.8f
        component.transformsAt(1f) { fadeInFrom(0f, 1f) }

        seek(0f)
        assertEquals(0f, component.alpha, 1e-4f)

        seek(1.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `Several callbacks of a sequence are all called`() {
        var calls = 0

        component.transformsAt(0f) { fadeOut(1f).after { calls++ }.after { calls++ } }

        seek(1f)
        assertEquals(2, calls)
    }

    @Test
    fun `The end time covers delays and callbacks`() {
        component.transformsAt(1f) { fadeOut(1f).then().delay(2f).after { } }

        assertEquals(4f, component.transformsEndTime(), 1e-4f)
    }

    @Test
    fun `A slot doesn't cancel a pooled transform reused after a clear`() {
        val slot = component.transitionSlot()
        component.alpha = 1f

        slot.run { transformsAt(0f) { scaleTo(2f, 1f) } }
        component.clearTransforms()

        // Reuses the pooled transform the slot still refers to.
        component.transformsAt(0f) { fadeOut(1f) }
        slot.cancel()

        seek(1f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `Clear allows reusing it with new steps`() {
        component.alpha = 1f
        component.transformsAt(0f) { fadeOut(1f) }

        seek(1f)
        assertEquals(0f, component.alpha, 1e-4f)

        component.clearTransforms()
        component.transformsAt(1f) { fadeIn(1f) }

        seek(1.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `Scale and movement are applied`() {
        component.transformsAt(0f) { scaleTo(2f, 1f).translateTo(10f, 20f, 1f).rotateTo(90f, 1f) }

        seek(1f)

        assertEquals(2f, component.scaleX, 1e-4f)
        assertEquals(2f, component.scaleY, 1e-4f)
        assertEquals(10f, component.translationX.resolve(0f), 1e-4f)
        assertEquals(20f, component.translationY.resolve(0f), 1e-4f)
        assertEquals(90f, component.rotationZ, 1e-4f)
    }

    @Test
    fun `Loop plays again every period, holding its end value between iterations`() {
        component.alpha = 0f
        // Fades in over 1s, three times, starting at 10, 14 and 18.
        component.transformsAt(10f) { fadeIn(1f).from(0f).loop(3, 4f) }

        seek(10.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)

        seek(12f)
        assertEquals(1f, component.alpha, 1e-4f)

        seek(14.25f)
        assertEquals(0.25f, component.alpha, 1e-4f)

        seek(18.75f)
        assertEquals(0.75f, component.alpha, 1e-4f)

        seek(30f)
        assertEquals(1f, component.alpha, 1e-4f)

        // Back to an earlier iteration.
        seek(14.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)

        seek(5f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `Loop ends once its last iteration does`() {
        component.transformsAt(10f) { fadeIn(1f).loop(3, 4f) }

        assertEquals(19f, component.transformsEndTime(), 1e-4f)

        seek(18.5f)
        assertTrue(component.isAnimating)

        seek(19f)
        assertFalse(component.isAnimating)
    }

    @Test
    fun `Next step after a loop starts from its end value, once it ended`() {
        var called = false

        component.alpha = 0f
        component.transformsAt(0f) {
            fadeTo(0.5f, 1f).from(0f).loop(2, 2f)
            then()
            fadeTo(1f, 1f)
            after { called = true }
        }

        // The loop ends at 3, the next step starts there from 0.5.
        seek(3.5f)
        assertEquals(0.75f, component.alpha, 1e-4f)

        seek(4f)
        assertTrue(called)
    }

    @Test
    fun `Fixed start values replace the chained ones`() {
        component.transformsAt(0f) {
            translateToX(100f, 1f).from(0f)
            translateTo(10f, 20f, 1f).from(0f, 0f)
            scaleTo(2f, 1f).from(1f, 3f)
            colorTo(com.reco1l.verktex.data.Colors.White, 1f).from(com.reco1l.verktex.data.Colors.Black)
        }
        component.transformsAt(5f) { translateToX(200f, 1f).from(50f) }

        seek(0.5f)
        assertEquals(5f, component.translationX.resolve(0f), 1e-4f)
        assertEquals(10f, component.translationY.resolve(0f), 1e-4f)
        assertEquals(1.5f, component.scaleX, 1e-4f)
        assertEquals(2.5f, component.scaleY, 1e-4f)
        // From black rather than the component's white, halfway in linear light.
        assertTrue(component.color.red in 0.6f..0.9f)

        // Held at the start of the first step before it begins.
        seek(-1f)
        assertEquals(0f, component.translationY.resolve(0f), 1e-4f)
        assertEquals(1f, component.scaleX, 1e-4f)

        seek(5.5f)
        assertEquals(125f, component.translationX.resolve(0f), 1e-4f)
    }

    @Test
    fun `Interleaved loops apply the iteration that started last`() {
        // Out and back, every 2 seconds from 1: osu! storyboards loop several commands of a property together.
        component.transformsAt(1f) { translateToX(100f, 1f).from(0f).loop(3, 2f) }
        component.transformsAt(2f) { translateToX(0f, 1f).from(100f).loop(3, 2f) }

        seek(1.5f)
        assertEquals(50f, component.translationX.resolve(0f), 1e-3f)

        seek(2.5f)
        assertEquals(50f, component.translationX.resolve(0f), 1e-3f)

        // The first one's third iteration started after the second one's second.
        seek(5.25f)
        assertEquals(25f, component.translationX.resolve(0f), 1e-3f)

        seek(6.5f)
        assertEquals(50f, component.translationX.resolve(0f), 1e-3f)

        seek(3.25f)
        assertEquals(25f, component.translationX.resolve(0f), 1e-3f)
    }
}
