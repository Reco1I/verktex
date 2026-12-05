package com.reco1l.verktex.math

import kotlin.math.PI
import kotlin.math.abs

/**
 * [PI] as a [Float].
 */
const val PI_F = PI.toFloat()

/**
 * Checks if this float is almost equal to another float, within a given epsilon.
 */
fun Float.almostEquals(other: Float, epsilon: Float = 1e-3f): Boolean {
    return abs(this - other) <= epsilon
}

/**
 * Checks if this double is almost equal to another double, within a given epsilon.
 */
fun Double.almostEquals(other: Double, epsilon: Double = 1e-7): Boolean {
    return abs(this - other) <= epsilon
}

/**
 * Checks if this float is almost zero, within a given epsilon.
 */
fun Float.almostZero(epsilon: Float = 1e-3f): Boolean {
    return almostEquals(0f, epsilon)
}

/**
 * Converts degrees to radians.
 */
fun Float.toRadians() = (toDouble() * (PI / 180)).toFloat()

/**
 * Converts degrees to radians.
 */
fun Double.toRadians() = this * PI / 180

/**
 * Converts radians to degrees.
 */
fun Float.toDegrees() = (toDouble() * (180 / PI)).toFloat()

/**
 * Converts radians to degrees.
 */
fun Double.toDegrees() = this * 180 / PI
