package com.reco1l.verktex.ui.container

import com.reco1l.verktex.ui.Interactive
import com.reco1l.verktex.ui.InteractionController
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.ui.InteractionState
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock


inline fun Container.clickableContainer(builder: ClickableContainer.() -> Unit) = ClickableContainer().apply(builder).also { +it }

open class ClickableContainer : Container(), Interactive {

    override val interaction = InteractionController(this)

    /**
     * Whether the button is being pressed or not.
     */
    var isPressed = false
        private set

    override val isHoverable
        get() = true

    override val interactionState
        get() = if (isPressed) InteractionState.Pressed else super.interactionState

    //region Events

    /**
     * The action to perform when the button is pressed.
     */
    var onActionDown: (() -> Unit)? = null

    /**
     * The action to perform when the button is released.
     */
    var onActionUp: (() -> Unit)? = null

    /**
     * The action to perform when the button is cancelled.
     */
    var onActionCancel: (() -> Unit)? = null

    /**
     * The action to perform when the button is long pressed, or right clicked while
     * [com.reco1l.verktex.VerktexOptions.rightClickAsLongPress] is on.
     */
    var onActionLongPress: (() -> Unit)? = null

    //endregion

    /**
     * How far the pointer can go from where it pressed before the press is cancelled, its movement being left to
     * what's under this from then on, e.g. a list it scrolls. Null, the default, for as far as it goes: a
     * [ScrollableContainer] cancels the presses of its children by itself.
     */
    var dragTolerance: Dimension.Fixed? = null

    // Where the current press started, in scene space.
    private var pressX = 0f
    private var pressY = 0f

    // Seconds the current press lasted so far, counted with the game clock.
    private var pressedTime = 0f

    // The finger pressing this container, others must not release or cancel it.
    private var pressPointerId = -1

    // Whether the current press is a right click standing for a long press, see
    // VerktexOptions.rightClickAsLongPress. It fires on release instead of after a delay.
    private var isRightClickPress = false


    override var isInterceptingInput = true

    override fun onInputEvent(event: InputEvent): Boolean {

        if (dispatchToChildren(event)) {
            return true
        }

        // Other events (e.g. keys) are not handled by clickable containers.
        if (event !is PointerEvent) {
            return interceptInput(event)
        }

        if (event.action != PointerEvent.Action.Down && (!isPressed || event.pointerId != pressPointerId)) {
            return false
        }

        return when (event.action) {
            PointerEvent.Action.Down -> {
                // Already held by another finger.
                if (isPressed) return true

                val isRightClick = event.button == PointerEvent.Button.Right && Verktex.options.rightClickAsLongPress

                // A right click isn't a click, only the components with a long press take it.
                if (isRightClick && onActionLongPress == null) return false

                isRightClickPress = isRightClick
                isPressed = true
                pressPointerId = event.pointerId
                pressX = event.x
                pressY = event.y
                onActionDown?.invoke()
                pressedTime = 0f
                true
            }

            PointerEvent.Action.Up -> {
                if (!containsScenePoint(event.x, event.y)) {
                    onActionCancel?.invoke()
                } else if (isRightClickPress) {
                    onActionLongPress?.invoke()
                } else {
                    onActionUp?.invoke()
                }
                isPressed = false
                true
            }

            PointerEvent.Action.Move -> {
                if (isDragged(event)) {
                    isPressed = false
                    onActionCancel?.invoke()
                    false
                } else {
                    true
                }
            }

            // Cancel events are dispatched to every component, so they must not be consumed.
            PointerEvent.Action.Unknown, PointerEvent.Action.Cancel -> {
                onActionCancel?.invoke()
                isPressed = false
                false
            }
        }
    }

    // Both points are converted as this is now, which may have moved since the press (e.g. with the list it's in).
    private fun isDragged(event: PointerEvent): Boolean {
        val tolerance = dragTolerance ?: return false
        val press = toLocalSpaceFromScene(pressX, pressY)
        val current = toLocalSpaceFromScene(event.x, event.y)

        return press.distance(current) > tolerance.toPixels()
    }

    override fun onUpdate(clock: FrameClock) {
        if (isPressed) {
            pressedTime += clock.elapsedFrameTime

            if (!isRightClickPress && onActionLongPress != null && pressedTime >= LONG_PRESS_DURATION) {
                isPressed = false
                onActionLongPress?.invoke()
            }
        }
        super.onUpdate(clock)
    }


    companion object {
        private const val LONG_PRESS_DURATION = 0.5f
    }

}