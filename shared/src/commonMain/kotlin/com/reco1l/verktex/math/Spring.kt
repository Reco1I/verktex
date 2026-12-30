package com.reco1l.verktex.math

import kotlin.math.abs
import kotlin.math.exp

/**
 * A critically damped spring: it takes its [position] to a target as fast as it can without
 * oscillating, speeding up and slowing down smoothly. The target can move meanwhile, the [velocity] is
 * kept. It's solved exactly, so it moves the same way at any frame rate and long frames don't make it
 * overshoot.
 */
class Spring(

    /**
     * How fast it gets to the target, in 1/s: it's about a tenth of the way left after 4 / stiffness seconds.
     */
    val stiffness: Float
) {

    var position = 0f

    /**
     * The velocity in units per second.
     */
    var velocity = 0f

    /**
     * Moves towards [target] for [deltaTimeSec] seconds.
     */
    fun advance(target: Float, deltaTimeSec: Float) {
        val offset = position - target
        val pull = velocity + stiffness * offset
        val decay = exp(-stiffness * deltaTimeSec)

        position = target + (offset + pull * deltaTimeSec) * decay
        velocity = (velocity - stiffness * pull * deltaTimeSec) * decay
    }

    /**
     * Whether it's within [distance] of the target and slower than [speed].
     */
    fun isAtRest(target: Float, distance: Float, speed: Float) = abs(position - target) <= distance && abs(velocity) <= speed
}
