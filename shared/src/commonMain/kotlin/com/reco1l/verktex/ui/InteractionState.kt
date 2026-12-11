package com.reco1l.verktex.ui

/**
 * The state of a component as the user interacts with it, see [Interactive.interactionState].
 */
enum class InteractionState {

    /**
     * Neither hovered, pressed nor disabled.
     */
    Idle,

    /**
     * A pointer is over it, see [InteractionController.isHovered].
     */
    Hovered,

    /**
     * It's being pressed, e.g. [com.reco1l.verktex.ui.container.ClickableContainer.isPressed].
     */
    Pressed,

    /**
     * It doesn't take input, e.g. [Button.isEnabled] is false.
     */
    Disabled
}

/**
 * The transforms a component runs when its [Interactive.interactionState] changes, e.g.
 *
 * ```
 * transitions {
 *     idle { scaleTo(1f, 0.15f, Easing.OutQuad) }
 *     hovered { scaleTo(1.05f, 0.15f, Easing.OutQuad) }
 *     pressed { scaleTo(0.95f, 0.08f) }
 * }
 * ```
 *
 * The [StateTransitions] of the interaction state: a state without a block runs the one of a related state, pressed
 * falling back to hovered, and every state to idle, then to [otherwise]. Changing the state cancels the transforms the
 * previous block started and still running, the other transforms of the component are left alone. The block of the
 * initial state runs on the first update.
 */
class InteractionTransitions : StateTransitions<InteractionState>() {

    fun idle(block: TransformSequence.() -> Unit) = on(InteractionState.Idle, block = block)

    fun hovered(block: TransformSequence.() -> Unit) = on(InteractionState.Hovered, block = block)

    fun pressed(block: TransformSequence.() -> Unit) = on(InteractionState.Pressed, block = block)

    fun disabled(block: TransformSequence.() -> Unit) = on(InteractionState.Disabled, block = block)

    override fun blockFor(state: InteractionState): (TransformSequence.() -> Unit)? {
        return ownBlock(state)
            ?: (if (state == InteractionState.Pressed) ownBlock(InteractionState.Hovered) else null)
            ?: ownBlock(InteractionState.Idle)
            ?: super.blockFor(state)
    }
}

/**
 * Creates an [InteractionTransitions].
 */
inline fun interactionTransitions(block: InteractionTransitions.() -> Unit) =
    InteractionTransitions().apply(block)

/**
 * Sets the [InteractionController.transitions] of this component.
 */
inline fun Interactive.transitions(block: InteractionTransitions.() -> Unit) {
    interaction.transitions = interactionTransitions(block)
}
