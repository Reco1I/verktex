package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.setHierarchyScrollPrevention
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The drag of a control that follows the finger, such as a slider's, which leaves the finger to the
 * [ScrollableContainer]s the control is in when it means to scroll them.
 *
 * Where nothing around the control scrolls, the drag starts with the press. Otherwise the press changes nothing until
 * it's known what it's for:
 * - Moving along one of the control's [axes] that nothing around it scrolls along starts the drag.
 * - Holding still for [HOLD_DURATION] starts it too, in any direction from then on.
 * - Releasing before either is a tap: a drag that starts and ends there.
 * - Moving any other way is left to the containers, which cancel the press as they start scrolling.
 *
 * Nothing scrolls while the control is dragged. The [owner] gives it its pointer events ([onPointerEvent]) and
 * updates ([onUpdate]).
 *
 * @param owner The control dragged.
 * @param axes The axes the control is dragged along.
 * @param onStart Called as the drag starts, before the first [onDrag].
 * @param onDrag Called with where the finger is, in scene space, as the drag starts and each time it moves.
 * @param onEnd Called once the drag ends, released or cancelled.
 */
class DragGesture(
    private val owner: Component,
    private val axes: Axis,
    private val onStart: () -> Unit,
    private val onDrag: (sceneX: Float, sceneY: Float) -> Unit,
    private val onEnd: () -> Unit,
) {

    /**
     * Whether the control is being dragged. A press that may still be a scroll isn't a drag.
     */
    var isDragging = false
        private set

    // The finger pressing the control, others are ignored.
    private var pointerId = -1

    private var pressX = 0f
    private var pressY = 0f
    private var lastX = 0f
    private var lastY = 0f

    // Seconds since the press, counted with the owner's clock.
    private var pressedTime = 0f

    // What the containers around the control scroll along, and how far a finger goes before they do.
    private var scrollsHorizontally = false
    private var scrollsVertically = false
    private var minimumTravel = 0f


    /**
     * Follows [event], returning whether it's consumed.
     */
    fun onPointerEvent(event: PointerEvent): Boolean {
        if (event.action == PointerEvent.Action.Down) {
            // Already held by another finger.
            if (pointerId != -1) return true

            pointerId = event.pointerId
            pressX = event.x
            pressY = event.y
            lastX = event.x
            lastY = event.y
            pressedTime = 0f
            findScrollingAncestors()

            if (!scrollsHorizontally && !scrollsVertically) {
                start()
            }
            return true
        }

        if (pointerId == -1 || event.pointerId != pointerId) {
            return false
        }

        when (event.action) {
            PointerEvent.Action.Move -> {
                lastX = event.x
                lastY = event.y

                if (isDragging) {
                    onDrag(lastX, lastY)
                } else if (hasTravelled() && isAlongControl()) {
                    start()
                }
            }

            PointerEvent.Action.Up -> {
                lastX = event.x
                lastY = event.y

                if (!isDragging && !hasTravelled()) {
                    start()
                }
                end()
            }

            // Cancel events are dispatched to every component, so they must not be consumed.
            else -> {
                end()
                return false
            }
        }
        return true
    }

    /**
     * Starts the drag of a press held long enough.
     */
    fun onUpdate(clock: FrameClock) {
        if (pointerId == -1 || isDragging) {
            return
        }
        pressedTime += clock.elapsedFrameTime

        if (pressedTime >= HOLD_DURATION) {
            start()
        }
    }


    private fun start() {
        isDragging = true
        owner.setHierarchyScrollPrevention(true)
        onStart()
        onDrag(lastX, lastY)
    }

    private fun end() {
        pointerId = -1

        if (isDragging) {
            isDragging = false
            owner.setHierarchyScrollPrevention(false)
            onEnd()
        }
    }

    // As the containers measure it, so that one of them and the control never both take the same drag.
    private fun hasTravelled() = hypot(lastX - pressX, lastY - pressY) > minimumTravel

    private fun isAlongControl() = if (abs(lastX - pressX) > abs(lastY - pressY)) {
        axes.isHorizontal && !scrollsHorizontally
    } else {
        axes.isVertical && !scrollsVertically
    }

    private fun findScrollingAncestors() {
        scrollsHorizontally = false
        scrollsVertically = false
        minimumTravel = Float.POSITIVE_INFINITY

        var ancestor = owner.parent
        while (ancestor != null) {
            if (ancestor is ScrollableContainer && !ancestor.preventScrolling) {
                // Content that fits has nowhere to scroll to.
                scrollsHorizontally = scrollsHorizontally || (ancestor.scrollAxes.isHorizontal && ancestor.maxScrollX > 0f)
                scrollsVertically = scrollsVertically || (ancestor.scrollAxes.isVertical && ancestor.maxScrollY > 0f)
                minimumTravel = minOf(minimumTravel, ancestor.minimumTravel.y)
            }
            ancestor = ancestor.parent
        }
    }


    companion object {

        /**
         * How long a control in something that scrolls is held before it's dragged, in seconds.
         */
        const val HOLD_DURATION = 0.25f
    }
}
