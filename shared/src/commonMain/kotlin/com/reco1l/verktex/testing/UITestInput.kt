package com.reco1l.verktex.testing

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.ITextInput
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.control.TextInput

/**
 * Emulates the user's input on what a test shows: presses, drags, scrolls, keys and typing, dispatched
 * as a platform dispatches real input, so they go through hit testing and the components' own handling.
 * Components are given by reference, never by coordinates: where to press is taken from a component's
 * bounds, in fractions of its size ([Anchor]s), as each gesture starts, so it follows the layout.
 *
 * Gestures play one after another on the stage's clock, at a person's pace: a step queues them and
 * returns, and the steps run in sequence wait for them to end. A gesture that finds its component
 * hidden, or whose press nothing takes, fails the step: the queue is dropped and the failure logged.
 */
class UITestInput internal constructor(private val log: (String) -> Unit) {

    // Something to do once [delay] passed since the last action ended. Repeated every [delay] while it returns false.
    private class Action(val delay: Float, val block: () -> Boolean)

    private val queue = ArrayDeque<Action>()

    private var elapsed = 0f

    // Whether the action queued last was added while playing, so the ones queued with it go after it.
    private var insertIndex = -1

    /**
     * Called when a gesture fails, after the queue was dropped.
     */
    internal var onFailure: ((String) -> Unit)? = null

    /**
     * Whether gestures are queued or playing.
     */
    val isBusy
        get() = queue.isNotEmpty()

    /**
     * The time left to play what's queued, as long as it doesn't wait for something else.
     */
    internal val remainingTime
        get() = (queue.sumOf { it.delay.toDouble() }.toFloat() - elapsed).coerceAtLeast(0f)


    //region Gestures

    /**
     * Presses and releases [component] at [at], a point in fractions of its size (its center by default).
     */
    fun click(component: Component, at: Vec2 = Anchor.Center) {
        var position = Vec2.Zero
        then(GESTURE_GAP) {
            position = locate(component, at)
            hover(position)
            press(component, position)
        }
        then(PRESS_DURATION) { pointer(PointerEvent.Action.Up, position) }
    }

    /**
     * Presses and releases the component [find] gives as the click starts, for one that doesn't exist yet
     * when it's queued (e.g. an option of a menu opened by the click before).
     */
    fun click(at: Vec2 = Anchor.Center, find: () -> Component?) {
        var position = Vec2.Zero
        then(GESTURE_GAP) {
            val component = find() ?: fail("Found nothing to click")
            position = locate(component, at)
            hover(position)
            press(component, position)
        }
        then(PRESS_DURATION) { pointer(PointerEvent.Action.Up, position) }
    }

    /**
     * Presses [component] at [at] and holds it [seconds] before releasing it.
     */
    fun longPress(component: Component, at: Vec2 = Anchor.Center, seconds: Float = LONG_PRESS_DURATION) {
        var position = Vec2.Zero
        then(GESTURE_GAP) {
            position = locate(component, at)
            hover(position)
            press(component, position)
        }
        then(seconds) { pointer(PointerEvent.Action.Up, position) }
    }

    /**
     * Presses [component] at [from] and drags it to [to] in [seconds], both in fractions of its size as it
     * was when the drag started: beyond 0 and 1 the drag goes past its edges.
     */
    fun drag(component: Component, from: Vec2, to: Vec2, seconds: Float = DRAG_DURATION) {
        var start = Vec2.Zero
        var end = Vec2.Zero
        then(GESTURE_GAP) {
            start = locate(component, from)
            end = locate(component, to, mustContain = false)
            hover(start)
            press(component, start)
        }
        for (i in 1..DRAG_MOVES) {
            then(seconds / DRAG_MOVES) {
                val progress = i.toFloat() / DRAG_MOVES
                pointer(PointerEvent.Action.Move, Vec2(start.x + (end.x - start.x) * progress, start.y + (end.y - start.y) * progress))
            }
        }
        then(PRESS_DURATION) { pointer(PointerEvent.Action.Up, end) }
    }

    /**
     * Scrolls the wheel over [component] by [notches], positive scrolling up as a wheel does.
     */
    fun scroll(component: Component, notches: Float, at: Vec2 = Anchor.Center) {
        then(GESTURE_GAP) {
            val position = locate(component, at)
            hover(position)
            Input.dispatchScrollEvent(POINTER_ID, position.x, position.y, 0f, notches)
        }
    }

    /**
     * Presses and releases [key], as a keyboard does.
     */
    fun press(key: KeyboardEvent.Key) {
        then(GESTURE_GAP) { key(KeyboardEvent.Action.Down, key) }
        then(PRESS_DURATION) { key(KeyboardEvent.Action.Up, key) }
    }

    /**
     * Types [text] in the focused text input a character at a time, as a keyboard does: each one is
     * checked by the input as the platform checks it, which rejects what it doesn't allow.
     */
    fun type(text: String) {
        for (char in text) {
            then(TYPE_INTERVAL) {
                val input = focusedTextInput()
                insert(input, char.toString())
                true
            }
        }
    }

    /**
     * Pastes [text] in the focused text input at once, checked by the input as the platform checks it.
     */
    fun paste(text: String) {
        then(GESTURE_GAP) {
            insert(focusedTextInput(), text)
            true
        }
    }

    /**
     * Deletes the last [count] characters of the focused text input, a backspace at a time, or all of
     * them when it's null.
     */
    fun erase(count: Int? = null) {
        var left = count
        repeated(TYPE_INTERVAL) {
            val input = focusedTextInput()
            if (input.value.isEmpty() || left == 0) return@repeated true
            left = left?.minus(1)

            val result = input.value.dropLast(1)
            if (!input.isTextValid(result)) {
                input.notifyInputError()
                log("The text input rejected deleting from \"${input.value}\"")
                return@repeated true
            }
            input.value = result
            false
        }
    }

    /**
     * Presses the action key of the soft keyboard (enter) on the focused text input.
     */
    fun confirm() {
        then(GESTURE_GAP) {
            focusedTextInput().onImeAction()
            true
        }
    }

    /**
     * Waits [seconds] before the next gesture, e.g. for a menu to open.
     */
    fun wait(seconds: Float) {
        then(seconds) { true }
    }

    /**
     * Waits until [condition] is true before the next gesture.
     */
    fun waitUntil(condition: () -> Boolean) {
        repeated(0f) { condition() }
    }

    //endregion

    //region Queue

    private fun then(delay: Float, block: () -> Unit) = enqueue(Action(delay) { block(); true })

    private fun repeated(delay: Float, block: () -> Boolean) = enqueue(Action(delay, block))

    private fun enqueue(action: Action) {
        if (insertIndex >= 0) {
            queue.add(insertIndex++, action)
        } else {
            queue.addLast(action)
        }
    }

    /**
     * Plays the gestures queued, on the stage's clock.
     */
    internal fun update(elapsedTime: Float) {
        elapsed += elapsedTime

        while (queue.isNotEmpty()) {
            val action = queue.first()
            if (elapsed < action.delay) return

            // What the action queues itself plays right after it.
            insertIndex = 1
            val isDone = try {
                action.block()
            } catch (e: GestureFailure) {
                insertIndex = -1
                cancel()
                log("Input failed: ${e.message}")
                onFailure?.invoke(e.message ?: "")
                return
            } finally {
                insertIndex = -1
            }

            if (!isDone) {
                // Again once its delay passes, or the next frame when it has none.
                elapsed = 0f
                return
            }

            queue.remove(action)
            elapsed -= action.delay
        }
        elapsed = 0f
    }

    /**
     * Drops the gestures queued, releasing the pointer if it was pressing.
     */
    internal fun cancel() {
        queue.clear()
        elapsed = 0f
        if (isPressing) {
            isPressing = false
            Input.dispatchPointerEvent(PointerEvent.Action.Cancel, PointerEvent.Button.Left, POINTER_ID, lastPosition.x, lastPosition.y)
        }
    }

    //endregion

    //region Dispatching

    private var isPressing = false

    private var lastPosition = Vec2.Zero

    private fun hover(position: Vec2) = Input.dispatchHover(position.x, position.y)

    private fun press(component: Component, position: Vec2) {
        if (!pointer(PointerEvent.Action.Down, position)) {
            fail("Nothing took the press on ${describe(component)}")
        }
    }

    private fun pointer(action: PointerEvent.Action, position: Vec2): Boolean {
        isPressing = action == PointerEvent.Action.Down || (isPressing && action == PointerEvent.Action.Move)
        lastPosition = position
        return Input.dispatchPointerEvent(action, PointerEvent.Button.Left, POINTER_ID, position.x, position.y)
    }

    private fun key(action: KeyboardEvent.Action, key: KeyboardEvent.Key) {
        Input.dispatchKeyboardEvent(action, key, shiftPressed = false, ctrlPressed = false, altPressed = false, metaPressed = false)
    }

    private fun focusedTextInput(): ITextInput {
        val focused = Verktex.focusedComponent as? TextInput ?: fail("No text input is focused, click one first")
        return focused.imeTarget
    }

    // The checks of the platforms' text editing: the character limit, each character inserted, then the whole text.
    private fun insert(input: ITextInput, text: String) {
        val result = input.value + text
        val isAccepted = (input.maxCharacters <= 0 || result.length <= input.maxCharacters)
            && text.all { input.isCharacterAllowed(it.toString()) }
            && input.isTextValid(result)

        if (!isAccepted) {
            input.notifyInputError()
            log("The text input rejected \"$text\"")
            return
        }
        input.value = result
    }

    /**
     * Where [component] is at [at], in fractions of its size, in the scene space input is dispatched in.
     */
    private fun locate(component: Component, at: Vec2, mustContain: Boolean = true): Vec2 {
        var current: Component? = component
        var root: Component = component
        while (current != null) {
            if (!current.isVisible) fail("${describe(component)} isn't shown")
            root = current
            current = current.parent
        }
        if (root !is Scene) fail("${describe(component)} isn't attached")

        val bounds = component.bounds
        if (bounds.width <= 0f || bounds.height <= 0f) fail("${describe(component)} has no size")

        val position = component.toSceneSpace(bounds.width * at.x, bounds.height * at.y)
        if (mustContain && !component.containsScenePoint(position.x, position.y)) {
            fail("${describe(component)} isn't under its own point $at")
        }
        return position
    }

    private fun describe(component: Component): String {
        val name = component::class.simpleName ?: "A component"
        return if (component is TextButton) "$name \"${component.text}\"" else name
    }

    private class GestureFailure(message: String) : Exception(message)

    private fun fail(message: String): Nothing = throw GestureFailure(message)

    //endregion


    private companion object {
        // Not the mouse's nor a finger's, so the user's own input doesn't interfere.
        const val POINTER_ID = 42

        const val GESTURE_GAP = 0.15f
        const val PRESS_DURATION = 0.1f
        const val LONG_PRESS_DURATION = 0.8f
        const val DRAG_DURATION = 0.4f
        const val DRAG_MOVES = 12
        const val TYPE_INTERVAL = 0.05f
    }
}


/**
 * Finds the first component of the subtree of [root] (itself included) of type [T] that matches [predicate],
 * e.g. a dialog's button by its text.
 */
inline fun <reified T : Component> findComponent(root: Component, crossinline predicate: (T) -> Boolean = { true }): T? {
    return findComponentWhere(root) { it is T && predicate(it) } as T?
}

/**
 * Finds the first component of the subtree of [root] (itself included) that matches [predicate], depth first.
 */
fun findComponentWhere(root: Component, predicate: (Component) -> Boolean): Component? {
    if (predicate(root)) return root
    if (root is Container) {
        for (i in 0 until root.childCount) {
            findComponentWhere(root[i], predicate)?.let { return it }
        }
    }
    return null
}
