package com.reco1l.verktex.ui

/**
 * Blocks of kept transforms keyed by a state of any type, played on a component at a given time: the counterpart of
 * [StateTransitions] for a clock that can jump, such as gameplay's. E.g. the judgement of a hit object:
 *
 * ```
 * val judgement = timedTransitions<HitResult> {
 *     this[HitResult.Miss] = { fadeInFrom(0f, 0.15f).moveToY(40f, 0.5f, Easing.InQuad).then().fadeOut(0.2f) }
 *     otherwise { scaleTo(1.4f, 0.1f).then().scaleTo(1f, 0.1f).delay(0.6f).fadeOut(0.2f) }
 * }
 *
 * val endTime = judgement.play(piece, result, hitTime)
 * ```
 *
 * It keeps no state of its own, so one instance can be shared by every component it animates. A block starts at the
 * time it's played at, and what it adds are kept transforms (see [transformsAt]): seeking and going back in time give
 * the same state as playing forward. A state without a block plays the [otherwise] block, or nothing.
 */
class TimedTransitions<S> {

    private val blocks = HashMap<S, TransformSequence.() -> Unit>()

    private var fallback: (TransformSequence.() -> Unit)? = null

    /**
     * Sets the transforms to add when [state] is played.
     */
    operator fun set(state: S, block: TransformSequence.() -> Unit) {
        blocks[state] = block
    }

    /**
     * Sets the transforms to add when a state without its own block is played.
     */
    fun otherwise(block: TransformSequence.() -> Unit) {
        fallback = block
    }

    /**
     * The block played for [state], null if there's none.
     */
    fun blockFor(state: S): (TransformSequence.() -> Unit)? = blocks[state] ?: fallback

    /**
     * Adds the transforms of [state] to [target], starting at [time] on its clock.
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
 * Creates a [TimedTransitions] keyed by states of type [S].
 */
inline fun <S> timedTransitions(block: TimedTransitions<S>.() -> Unit) =
    TimedTransitions<S>().apply(block)
