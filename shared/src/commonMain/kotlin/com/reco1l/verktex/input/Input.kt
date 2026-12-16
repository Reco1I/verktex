package com.reco1l.verktex.input

import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Verktex
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * The InputManager class is responsible for managing and dispatching input events such as keyboard,
 * character, pointer, and scroll events.
 *
 * Input dispatching should be done by the game host of the specific platform, and this class
 * provides a centralized way to handle these events.
 *
 * A platform whose events come on another thread than the update worker's queues them ([enqueueKeyboardEvent],
 * [enqueuePointerEvent], [enqueueScrollEvent]) instead of dispatching them: its thread never waits for the component
 * tree, which the update and draw workers hold while they run, and the update worker dispatches them in order at the
 * start of its next update ([dispatchPendingEvents]), as osu!framework's input handlers and AndEngine's touch
 * controller do. Whether they're consumed isn't known when they're queued, so the platform tells the system they are,
 * and gives what the system would have done with one nothing consumes (e.g. Android's back press finishing the
 * activity) as the event's `onUnconsumed`, run by the update worker if nothing did. The `dispatch` functions dispatch
 * right away, from the update worker or a platform with a single thread.
 */
object Input {

    /**
     * The pool for reusable [KeyboardEvent] objects.
     */
    private val keyboardEventPool = poolOf { KeyboardEvent() }

    /**
     * The pool for reusable [PointerEvent] objects.
     */
    private val pointerEventPool = poolOf { PointerEvent() }

    /**
     * The pool for reusable [ScrollEvent] objects.
     */
    private val scrollEventPool = poolOf { ScrollEvent() }


    /**
     * A map that keeps track of the current state of pointer events, indexed by pointer ID.
     * This is used to calculate deltas for pointer movement.
     */
    private val pointerState = mutableMapOf<Int, PointerEvent>()

    /**
     * Whether the game host dispatches the batched (historical) samples of a move as their own
     * [PointerEvent.Action.Move] events before the current one, for high-precision input.
     */
    @JvmStatic
    var dispatchHistoricalMoves = false

    /**
     * Guards the [pendingEvents] and the pools of the queued events, which the platform's thread and the update
     * worker share.
     */
    private val queueLock = SynchronizedObject()

    /**
     * The events queued by the platform, oldest first, until the update worker dispatches them.
     */
    private val pendingEvents = ArrayDeque<InputEvent>()

    /**
     * The events taken out of [pendingEvents] by the update worker as it dispatches them.
     */
    private val dispatchingEvents = ArrayDeque<InputEvent>()

    // The queued events, reused once dispatched. They grow as a burst of events needs, never logging it.
    private val queuedKeyboardEvents = ArrayDeque<KeyboardEvent>()
    private val queuedPointerEvents = ArrayDeque<PointerEvent>()
    private val queuedScrollEvents = ArrayDeque<ScrollEvent>()

    // What the platform does with each of the pending and dispatching events when nothing consumes it, in their order,
    // null for nothing (see the `enqueue` functions). The events are data classes: they're matched by their place.
    private val pendingActions = ArrayDeque<(() -> Unit)?>()
    private val dispatchingActions = ArrayDeque<(() -> Unit)?>()


    //region Utils

    private fun <T> poolOf(initialize: () -> T): ArrayDeque<T> {
        return ArrayDeque<T>().apply {
            repeat(10) { add(initialize()) }
        }
    }

    private fun <T> ArrayDeque<T>.removeLastOrElse(initialize: () -> T): T {
        val last = removeLastOrNull()
        if (last == null) {
            Logger.w("InputManager", "Pool exhausted, allocating new entry...")
            return initialize()
        }
        return last
    }

    //endregion


    /**
     * Dispatches a keyboard event to the engine component stack.
     *
     * @param action The action of the keyboard event (e.g., key down, key up).
     * @param key The key associated with the event.
     * @param shiftPressed Whether the Shift key is pressed.
     * @param ctrlPressed Whether the Control key is pressed.
     * @param altPressed Whether the Alt key is pressed.
     * @param metaPressed Whether the Meta key is pressed.
     *
     * @return True if the event was consumed by any component, false otherwise.
     */
    fun dispatchKeyboardEvent(
        action: KeyboardEvent.Action,
        key: KeyboardEvent.Key,
        shiftPressed: Boolean,
        ctrlPressed: Boolean,
        altPressed: Boolean,
        metaPressed: Boolean
    ): Boolean {
        val event = keyboardEventPool.removeLastOrElse { KeyboardEvent() }
        event.set(action, key, shiftPressed, ctrlPressed, altPressed, metaPressed)

        val consumed = Verktex.onInputEvent(event)
        keyboardEventPool.addLast(event)
        return consumed
    }

    /**
     * Queues a keyboard event, dispatched at the start of the next update, see [dispatchKeyboardEvent].
     *
     * @param onUnconsumed What the platform does with the event when nothing consumes it, run by the update worker
     * then, e.g. Android finishing the activity on a back press. Null for nothing.
     */
    @JvmOverloads
    fun enqueueKeyboardEvent(
        action: KeyboardEvent.Action,
        key: KeyboardEvent.Key,
        shiftPressed: Boolean,
        ctrlPressed: Boolean,
        altPressed: Boolean,
        metaPressed: Boolean,
        onUnconsumed: (() -> Unit)? = null
    ) = synchronized(queueLock) {
        val event = queuedKeyboardEvents.removeLastOrNull() ?: KeyboardEvent()
        event.set(action, key, shiftPressed, ctrlPressed, altPressed, metaPressed)
        enqueue(event, onUnconsumed)
    }

    private fun KeyboardEvent.set(
        action: KeyboardEvent.Action,
        key: KeyboardEvent.Key,
        shiftPressed: Boolean,
        ctrlPressed: Boolean,
        altPressed: Boolean,
        metaPressed: Boolean
    ) {
        this.action = action
        this.key = key
        this.shiftPressed = shiftPressed
        this.ctrlPressed = ctrlPressed
        this.altPressed = altPressed
        this.metaPressed = metaPressed
    }

    /**
     * Dispatches a pointer event to the engine component stack.
     *
     * @param action The action of the pointer event (e.g., pointer down, pointer up).
     * @param button The button associated with the event.
     * @param pointerId The ID of the pointer.
     * @param x The x-coordinate of the pointer.
     * @param y The y-coordinate of the pointer.
     * @param time The time of the event in milliseconds, zero when unknown.
     * @return True if the event was consumed by any component, false otherwise.
     */
    @JvmOverloads
    fun dispatchPointerEvent(
        action: PointerEvent.Action,
        button: PointerEvent.Button,
        pointerId: Int,
        x: Float,
        y: Float,
        time: Long = 0
    ): Boolean {
        val event = pointerEventPool.removeLastOrElse { PointerEvent() }
        event.set(action, button, pointerId, x, y, time)

        val consumed = dispatchPointer(event)
        pointerEventPool.addLast(event)
        return consumed
    }

    /**
     * Queues a pointer event, dispatched at the start of the next update, see [dispatchPointerEvent].
     *
     * @param onUnconsumed What the platform does with the event when nothing consumes it, see [enqueueKeyboardEvent].
     */
    @JvmOverloads
    fun enqueuePointerEvent(
        action: PointerEvent.Action,
        button: PointerEvent.Button,
        pointerId: Int,
        x: Float,
        y: Float,
        time: Long = 0,
        onUnconsumed: (() -> Unit)? = null
    ) = synchronized(queueLock) {
        val event = queuedPointerEvents.removeLastOrNull() ?: PointerEvent()
        event.set(action, button, pointerId, x, y, time)
        enqueue(event, onUnconsumed)
    }

    private fun PointerEvent.set(action: PointerEvent.Action, button: PointerEvent.Button, pointerId: Int, x: Float, y: Float, time: Long) {
        this.action = action
        this.button = button
        this.pointerId = pointerId
        this.x = x
        this.y = y
        this.time = time
    }

    // Dispatches [event], its delta taken from the last event of its pointer as it's dispatched, in order.
    private fun dispatchPointer(event: PointerEvent): Boolean {
        val previousEvent = pointerState[event.pointerId]
        if (previousEvent != null) {
            event.deltaX = event.x - previousEvent.x
            event.deltaY = event.y - previousEvent.y

            previousEvent.action = event.action
            previousEvent.button = event.button
            previousEvent.x = event.x
            previousEvent.y = event.y
            previousEvent.time = event.time
        } else {
            event.deltaX = 0f
            event.deltaY = 0f
            pointerState[event.pointerId] = event.copy(deltaX = 0f, deltaY = 0f)
        }

        return Verktex.onInputEvent(event)
    }

    /**
     * Dispatches a scroll event to the engine component stack.
     *
     * @param pointerId The ID of the pointer.
     * @param x The x-coordinate of the pointer, the scroll goes to the components under it.
     * @param y The y-coordinate of the pointer.
     * @param deltaX The horizontal scroll amount, in wheel notches, positive is left.
     * @param deltaY The vertical scroll amount, in wheel notches, positive is up.
     * @return True if the event was consumed by any component, false otherwise.
     */
    fun dispatchScrollEvent(
        pointerId: Int,
        x: Float,
        y: Float,
        deltaX: Float,
        deltaY: Float
    ): Boolean {
        val event = scrollEventPool.removeLastOrElse { ScrollEvent() }
        event.set(pointerId, x, y, deltaX, deltaY)

        val consumed = Verktex.onInputEvent(event)
        scrollEventPool.addLast(event)
        return consumed
    }

    /**
     * Queues a scroll event, dispatched at the start of the next update, see [dispatchScrollEvent].
     *
     * @param onUnconsumed What the platform does with the event when nothing consumes it, see [enqueueKeyboardEvent].
     */
    @JvmOverloads
    fun enqueueScrollEvent(
        pointerId: Int,
        x: Float,
        y: Float,
        deltaX: Float,
        deltaY: Float,
        onUnconsumed: (() -> Unit)? = null
    ) = synchronized(queueLock) {
        val event = queuedScrollEvents.removeLastOrNull() ?: ScrollEvent()
        event.set(pointerId, x, y, deltaX, deltaY)
        enqueue(event, onUnconsumed)
    }

    private fun ScrollEvent.set(pointerId: Int, x: Float, y: Float, deltaX: Float, deltaY: Float) {
        this.pointerId = pointerId
        this.x = x
        this.y = y
        this.deltaX = deltaX
        this.deltaY = deltaY
    }

    // Holding the queue's lock.
    private fun enqueue(event: InputEvent, onUnconsumed: (() -> Unit)?) {
        // Nothing dispatches them while the engine doesn't update (e.g. before it starts): the oldest are dropped.
        if (pendingEvents.size >= MAX_PENDING_EVENTS) {
            release(pendingEvents.removeFirst())
            pendingActions.removeFirst()
        }
        pendingEvents.addLast(event)
        pendingActions.addLast(onUnconsumed)
    }

    // Holding the queue's lock.
    private fun release(event: InputEvent) {
        when (event) {
            is KeyboardEvent -> queuedKeyboardEvents.addLast(event)
            is PointerEvent -> queuedPointerEvents.addLast(event)
            is ScrollEvent -> queuedScrollEvents.addLast(event)
            else -> Unit
        }
    }

    /**
     * Dispatches the events queued since the last update, oldest first. Called by the update worker, holding the
     * component tree, at the start of each update.
     */
    internal fun dispatchPendingEvents() {
        synchronized(queueLock) {
            if (pendingEvents.isEmpty()) {
                return
            }
            dispatchingEvents.addAll(pendingEvents)
            dispatchingActions.addAll(pendingActions)
            pendingEvents.clear()
            pendingActions.clear()
        }

        for (i in dispatchingEvents.indices) {
            val event = dispatchingEvents[i]
            val consumed = if (event is PointerEvent) dispatchPointer(event) else Verktex.onInputEvent(event)

            if (!consumed) {
                dispatchingActions[i]?.invoke()
            }
        }
        dispatchingActions.clear()

        synchronized(queueLock) {
            for (event in dispatchingEvents) {
                release(event)
            }
        }
        dispatchingEvents.clear()
    }

    /**
     * Drops the events queued and not dispatched, e.g. as the engine stops.
     */
    internal fun clearPendingEvents() = synchronized(queueLock) {
        while (pendingEvents.isNotEmpty()) {
            release(pendingEvents.removeFirst())
        }
        pendingActions.clear()
    }

    /**
     * Sets where a pointer that isn't pressing (a mouse cursor) hovers, in window pixels. The
     * hovered components are resolved on the next update, see [HoverEvent]. Touches never hover.
     */
    fun dispatchHover(x: Float, y: Float) {
        Verktex.setHoverPosition(x, y)
    }

    /**
     * Tells the engine the hovering pointer left the window, nothing is hovered anymore.
     */
    fun dispatchHoverExit() {
        Verktex.clearHoverPosition()
    }

    // The most events kept while the engine doesn't dispatch them.
    private const val MAX_PENDING_EVENTS = 1024
}
