package com.reco1l.verktex

import com.reco1l.verktex.input.Input
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.ui.Scene
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Events queued by a platform wait for the update worker, which dispatches them in order, with their pointer deltas,
 * and runs what the platform gave for the ones nothing consumed.
 */
class InputQueueTest {

    // Consumes pointer events and the keys it's told to.
    private class RecordingScene : Scene() {
        val events = mutableListOf<String>()
        val deltas = mutableListOf<Float>()
        var consumedKeys = emptySet<KeyboardEvent.Key>()

        override fun onInputEvent(event: InputEvent): Boolean = when (event) {
            is PointerEvent -> {
                events += "pointer ${event.action}"
                deltas += event.deltaX
                true
            }
            is KeyboardEvent -> {
                events += "key ${event.action} ${event.key}"
                event.key in consumedKeys
            }
            else -> false
        }
    }

    private lateinit var scene: RecordingScene

    @Before
    fun showScene() {
        Input.clearPendingEvents()

        // The engine is loaded before the first scene is made: a scene loading it reads its empty scene uninitialized.
        Verktex.scene

        scene = RecordingScene()
        Verktex.resetScenes(scene)
    }

    @After
    fun clearQueue() {
        Input.clearPendingEvents()
    }

    private fun enqueueKey(action: KeyboardEvent.Action, key: KeyboardEvent.Key, onUnconsumed: (() -> Unit)? = null) =
        Input.enqueueKeyboardEvent(action, key, false, false, false, false, onUnconsumed)

    @Test
    fun queuedEventsWaitForTheUpdateAndKeepTheirOrder() {
        Input.enqueuePointerEvent(PointerEvent.Action.Down, PointerEvent.Button.Left, 0, 1f, 1f)
        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.A)
        Input.enqueuePointerEvent(PointerEvent.Action.Move, PointerEvent.Button.Left, 0, 5f, 1f)
        Input.enqueuePointerEvent(PointerEvent.Action.Move, PointerEvent.Button.Left, 0, 7f, 1f)

        assertTrue(scene.events.isEmpty())

        Input.dispatchPendingEvents()

        assertEquals(
            listOf("pointer Down", "key Down A", "pointer Move", "pointer Move"),
            scene.events
        )
        // Taken from the previous event of the pointer as they're dispatched.
        assertEquals(listOf(0f, 4f, 2f), scene.deltas)

        // Dispatched once.
        Input.dispatchPendingEvents()
        assertEquals(4, scene.events.size)
    }

    @Test
    fun unconsumedActionsRunForTheEventsNothingConsumed() {
        scene.consumedKeys = setOf(KeyboardEvent.Key.Enter)
        val ran = mutableListOf<String>()

        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.Enter) { ran += "enter" }
        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.Back) { ran += "back" }
        enqueueKey(KeyboardEvent.Action.Up, KeyboardEvent.Key.Back)

        Input.dispatchPendingEvents()

        assertEquals(listOf("back"), ran)
    }

    @Test
    fun equalEventsKeepTheirOwnActions() {
        val ran = mutableListOf<Int>()

        // Equal data classes, told apart by their place in the queue.
        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.Back) { ran += 1 }
        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.Back) { ran += 2 }

        Input.dispatchPendingEvents()

        assertEquals(listOf(1, 2), ran)
    }

    @Test
    fun clearedEventsAreNeverDispatched() {
        var ran = false
        enqueueKey(KeyboardEvent.Action.Down, KeyboardEvent.Key.Back) { ran = true }

        Input.clearPendingEvents()
        Input.dispatchPendingEvents()

        assertTrue(scene.events.isEmpty())
        assertEquals(false, ran)
    }
}
