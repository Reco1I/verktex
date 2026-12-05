package com.reco1l.verktex.data

import kotlin.math.*

/**
 * Represents a 2D vector with x and y components.
 */
data class Vec2(
    val x: Float,
    val y: Float
) {

    constructor(value: Float = 0f) : this(value, value)


    //region Operators
    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(other: Vec2) = Vec2(x * other.x, y * other.y)
    operator fun times(scalar: Float) = Vec2(x * scalar, y * scalar)
    operator fun div(other: Vec2) = Vec2(x / other.x, y / other.y)
    operator fun div(scalar: Float) = Vec2(x / scalar, y / scalar)
    operator fun unaryMinus() = Vec2(-x, -y)
    //endregion


    /**
     * Calculates the distance between this vector and another vector.
     */
    /**
     * The length of this vector.
     */
    val length
        get() = hypot(x, y)

    /**
     * The square of this vector's length, which avoids [length]'s square root when comparing lengths.
     */
    val lengthSquared
        get() = x * x + y * y


    fun distance(other: Vec2) = hypot(x - other.x, y - other.y)

    /**
     * The square of the distance to [other], which avoids [distance]'s square root when comparing distances.
     */
    fun distanceSquared(other: Vec2): Float {
        val dx = other.x - x
        val dy = other.y - y
        return dx * dx + dy * dy
    }

    fun dot(other: Vec2) = x * other.x + y * other.y

    /**
     * This vector scaled to a length of 1, or this vector itself if its length is 0.
     */
    fun normalized(): Vec2 {
        val lengthSquared = lengthSquared
        if (lengthSquared == 0f) {
            return this
        }
        return this * (1f / sqrt(lengthSquared))
    }

    /**
     * Expands this vector by the horizontal and vertical components of another vector of type Vec4.
     */
    fun expand(other: Vec4) = Vec2(
        x = x + other.horizontal,
        y = y + other.vertical
    )


    companion object {

        /**
         * A vector with both components set to zero (0, 0).
         */
        val Zero = Vec2()

        /**
         * A vector with both components set to one (1, 1).
         */
        val One = Vec2(1f)

        /**
         * The square of the distance between two points, without making vectors of them.
         */
        fun distanceSquared(x1: Float, y1: Float, x2: Float, y2: Float): Float {
            val dx = x2 - x1
            val dy = y2 - y1
            return dx * dx + dy * dy
        }

    }
}

operator fun Float.times(vector: Vec2) = vector * this
