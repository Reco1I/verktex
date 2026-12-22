package com.reco1l.verktex.ui

import com.reco1l.verktex.bindables.Bindable

/**
 * The transforms a component plays as it enters each of its states, of any type [S]: a [TransformSequence] block per
 * state, played either way the transforms API places transforms:
 *
 * - **Running** ([run]), relative to now: reactions of the UI, such as a button to hover and presses (see
 *   [InteractionTransitions]) or a component to a state of its own (see [TransitionState]).
 * - **Kept** ([play]), at an absolute time on the component's clock: reactions on a clock that can jump, such as
 *   gameplay's, whose state depends on the time alone, so seeking back before the time shows the earlier state again.
 *
 * ```
 * val judgement = stateTransitions<HitResult> {
 *     on(HitResult.Miss) { fadeIn(0.15f).then(0.5f).fadeOut(0.2f).fromStart().translateToY(40f, 0.85f, Easing.InQuad) }
 *     otherwise { scaleTo(1.4f, 0.1f).then().scaleTo(1f, 0.1f).delay(0.6f).fadeOut(0.2f) }
 * }
 *
 * val endTime = judgement.play(piece, result, hitTime)
 * ```
 *
 * A state without a block plays the [otherwise] block, or nothing. Transforms added in a block start together, at the
 * time the state is played at, unless [TransformSequence.then] or [TransformSequence.delay] make them wait, and
 * [TransformSequence.fromStart] goes back to that time. It keeps no state of its own, so one instance can be shared by
 * every component it animates.
 */
open class StateTransitions<S> {

    private val blocks = HashMap<S, TransformSequence.() -> Unit>()

    private var fallback: (TransformSequence.() -> Unit)? = null

    /**
     * Sets the transforms to play when the component enters one of [states].
     */
    fun on(vararg states: S, block: TransformSequence.() -> Unit) {
        for (state in states) {
            blocks[state] = block
        }
    }

    /**
     * Sets the transforms to play when the component enters a state without its own block.
     */
    fun otherwise(block: TransformSequence.() -> Unit) {
        fallback = block
    }

    /**
     * The block set for [state] itself, null if there's none.
     */
    protected fun ownBlock(state: S): (TransformSequence.() -> Unit)? = blocks[state]

    /**
     * The block played when the component enters [state], null if there's none.
     */
    open fun blockFor(state: S): (TransformSequence.() -> Unit)? = blocks[state] ?: fallback

    /**
     * Adds the transforms of [state] to [target] as running transforms, starting now. Nothing is cancelled: a
     * [TransitionState] cancels what the previous state started.
     *
     * @return Whether [state] had a block.
     */
    fun run(target: Component, state: S): Boolean {
        val block = blockFor(state) ?: return false
        target.transformSequence(block = block)
        return true
    }

    /**
     * Adds the transforms of [state] to [target] as kept transforms, starting at [time] on its clock (see
     * [transformsAt]).
     *
     * @return The time the transforms of [target] end at, see [transformsEndTime], for callers to extend lifetimes
     * with. [time] if [state] has no block, which leaves the transforms as they were.
     */
    fun play(target: Component, state: S, time: Float): Float {
        val block = blockFor(state) ?: return time
        target.transformsAt(time, block)
        return maxOf(time, target.transformsEndTime())
    }
}

/**
 * Creates a [StateTransitions] keyed by states of type [S].
 */
inline fun <S> stateTransitions(block: StateTransitions<S>.() -> Unit) =
    StateTransitions<S>().apply(block)


/**
 * A state of [target], of any type [S], that plays its [transitions] as it changes.
 *
 * Setting [value] runs them as running transforms: the transforms the previous state started and still running are
 * cancelled (they keep the values they reached, and their callbacks aren't called), then the block of the new state
 * runs, its transforms starting from the current values. [play] places them at a time as kept transforms instead. The
 * other transforms of [target] are left alone either way.
 *
 * The initial state plays nothing: the component is expected to start with its look.
 */
class TransitionState<S>(
    private val target: Component,
    initial: S,
    val transitions: StateTransitions<S>
) {

    private val slot = target.transitionSlot()

    private var current = initial

    /**
     * The state of the component. Setting another runs its transitions from now.
     */
    var value: S
        get() = current
        set(value) {
            if (current == value) {
                return
            }
            current = value

            val block = transitions.blockFor(value)
            if (block != null) slot.run { transformSequence(block = block) } else slot.cancel()
        }

    /**
     * Sets the state to [state] and plays its transitions as kept transforms from [time] on the clock of the
     * component, even when it's the current state. Nothing is cancelled but what [value] last started running: kept
     * transforms stay until the component's transforms are cleared, and seeking back before [time] shows the earlier
     * state again.
     *
     * @return The time the transforms of the component end at, see [StateTransitions.play].
     */
    fun play(state: S, time: Float): Float {
        slot.cancel()
        current = state
        return transitions.play(target, state, time)
    }

    /**
     * Takes the value of [bindable] as the state, now and on each of its changes, until [target] is detached.
     */
    fun follow(bindable: Bindable<S>) {
        target.bindings.bind(bindable) { value = it.newValue }
    }
}

/**
 * Creates a [TransitionState] of this component, starting at [initial], which plays [transitions] as it changes.
 */
fun <S> Component.transitionState(initial: S, transitions: StateTransitions<S>) =
    TransitionState(this, initial, transitions)

/**
 * Creates a [TransitionState] of this component, starting at [initial], which plays the transitions [block] declares
 * as it changes.
 */
inline fun <S> Component.transitionState(initial: S, block: StateTransitions<S>.() -> Unit) =
    TransitionState(this, initial, stateTransitions(block))
