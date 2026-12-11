package com.reco1l.verktex.ui

import com.reco1l.verktex.bindables.Bindable
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class StateTransitionsTest {

    private class TestComponent : Component() {
        override fun onDraw(renderer: Renderer) = Unit
    }

    private enum class Tab { Home, Profile, Settings }

    private val time = ManualClock()
    private val frames = FramedClock(time, false)
    private val component = TestComponent().also { it.timing.source = time }

    private fun advanceTo(to: Float) {
        time.time = to
        frames.processFrame()
        component.update(frames)
    }

    @Test
    fun `The initial state plays nothing`() {
        component.transitionState(Tab.Home) { on(Tab.Home) { fadeTo(0f, 1f) } }

        advanceTo(1f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Changing the state runs its block`() {
        val state = component.transitionState(Tab.Home) {
            on(Tab.Profile) { fadeTo(0f, 1f) }
        }

        state.value = Tab.Profile
        advanceTo(0.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `One block can be set for several states`() {
        val state = component.transitionState(Tab.Home) {
            on(Tab.Profile, Tab.Settings) { fadeTo(0f, 1f) }
            otherwise { fadeTo(1f, 1f) }
        }

        state.value = Tab.Settings
        advanceTo(1f)
        assertEquals(0f, component.alpha, 1e-4f)

        state.value = Tab.Profile
        advanceTo(2f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `A state without a block runs the fallback`() {
        val state = component.transitionState(Tab.Home) {
            on(Tab.Profile) { fadeTo(0f, 1f) }
            otherwise { scaleTo(2f, 1f) }
        }

        state.value = Tab.Settings
        advanceTo(1f)
        assertEquals(2f, component.scaleX, 1e-4f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Changing the state cancels the previous block and continues from the current value`() {
        val state = component.transitionState(Tab.Home) {
            on(Tab.Home) { fadeTo(1f, 1f) }
            on(Tab.Profile) { fadeTo(0f, 1f) }
        }

        state.value = Tab.Profile
        advanceTo(0.5f)
        state.value = Tab.Home

        // The fade out would set the alpha back to 0.25 if it were still running.
        advanceTo(0.75f)
        assertEquals(0.625f, component.alpha, 1e-4f)
        advanceTo(2f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Other transforms of the component keep running`() {
        val state = component.transitionState(false) {
            on(true) { fadeTo(0f, 1f) }
            on(false) { fadeTo(1f, 1f) }
        }

        component.scaleTo(3f, 1f)
        state.value = true
        state.value = false

        advanceTo(1f)
        assertEquals(3f, component.scaleX, 1e-4f)
    }

    @Test
    fun `Follows a bindable`() {
        val selected = Bindable(Tab.Home)
        val state = component.transitionState(Tab.Home) { on(Tab.Settings) { fadeTo(0f, 1f) } }
        state.follow(selected)

        selected.value = Tab.Settings
        assertSame(Tab.Settings, state.value)

        advanceTo(1f)
        assertEquals(0f, component.alpha, 1e-4f)
    }

    @Test
    fun `Interaction transitions fall back to related states`() {
        val idle: TransformSequence.() -> Unit = {}
        val hovered: TransformSequence.() -> Unit = {}
        val other: TransformSequence.() -> Unit = {}

        val transitions = interactionTransitions {
            idle(idle)
            hovered(hovered)
            otherwise(other)
        }

        assertSame(hovered, transitions.blockFor(InteractionState.Pressed))
        assertSame(idle, transitions.blockFor(InteractionState.Disabled))
        assertSame(other, interactionTransitions { otherwise(other) }.blockFor(InteractionState.Pressed))
    }

    // Kept, played at a time.

    private val judgement = stateTransitions<Tab> {
        on(Tab.Profile) { fadeOut(1f) }
        otherwise { scaleTo(2f, 0.5f).then().fadeOut(0.5f) }
    }

    @Test
    fun `Playing a state places its block at the given time`() {
        val end = judgement.play(component, Tab.Profile, 10f)
        assertEquals(11f, end, 1e-4f)

        advanceTo(9f)
        assertEquals(1f, component.alpha, 1e-4f)
        advanceTo(10.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `Played transforms are kept, seeking back shows the earlier state`() {
        judgement.play(component, Tab.Profile, 10f)

        advanceTo(12f)
        assertEquals(0f, component.alpha, 1e-4f)
        advanceTo(10.25f)
        assertEquals(0.75f, component.alpha, 1e-4f)
        advanceTo(5f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Playing a state without a block plays the fallback`() {
        val end = judgement.play(component, Tab.Home, 10f)
        assertEquals(11f, end, 1e-4f)

        advanceTo(10.5f)
        assertEquals(2f, component.scaleX, 1e-4f)
        assertEquals(1f, component.alpha, 1e-4f)
    }

    @Test
    fun `Nothing plays without a block nor a fallback`() {
        val strict = stateTransitions<Tab> { on(Tab.Profile) { fadeOut(1f) } }

        assertEquals(10f, strict.play(component, Tab.Home, 10f), 1e-4f)
        assertFalse(strict.run(component, Tab.Home))
        assertNull(component.transforms)
    }

    @Test
    fun `The same transitions run relative to now`() {
        advanceTo(3f)
        assertTrue(judgement.run(component, Tab.Profile))

        advanceTo(3.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
    }

    @Test
    fun `fromStart goes back to the start of the block in both modes`() {
        val transitions = stateTransitions<Tab> {
            otherwise { fadeOut(1f).then().scaleTo(3f, 1f).fromStart().rotateTo(90f, 1f) }
        }

        transitions.play(component, Tab.Home, 10f)
        advanceTo(10.5f)
        assertEquals(45f, component.rotationZ, 1e-4f)

        val other = TestComponent().also { it.timing.source = time }
        transitions.run(other, Tab.Home)
        time.time = 11f
        frames.processFrame()
        other.update(frames)
        assertEquals(45f, other.rotationZ, 1e-4f)
    }

    @Test
    fun `A transition state plays kept transforms at a time`() {
        val state = component.transitionState(Tab.Home) { on(Tab.Settings) { fadeOut(1f) } }

        assertEquals(11f, state.play(Tab.Settings, 10f), 1e-4f)
        assertSame(Tab.Settings, state.value)

        advanceTo(10.5f)
        assertEquals(0.5f, component.alpha, 1e-4f)
        advanceTo(9f)
        assertEquals(1f, component.alpha, 1e-4f)
    }
}
