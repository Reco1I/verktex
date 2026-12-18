package com.reco1l.verktex.data

import kotlin.math.sqrt

/**
 * Represents a 3D vector with x, y and z components. In 3D space (see [com.reco1l.verktex.ui.scene3d.Viewport3D])
 * the axes are right-handed, with y up and the camera looking towards -z by default.
 */
data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float
) {

    constructor(value: Float = 0f) : this(value, value, value)


    //region Operators
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(other: Vec3) = Vec3(x * other.x, y * other.y, z * other.z)
    operator fun times(scalar: Float) = Vec3(x * scalar, y * scalar, z * scalar)
    operator fun div(scalar: Float) = Vec3(x / scalar, y / scalar, z / scalar)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    //endregion


    /**
     * The length of this vector.
     */
    val length
        get() = sqrt(lengthSquared)

    /**
     * The square of this vector's length, which avoids [length]'s square root when comparing lengths.
     */
    val lengthSquared
        get() = x * x + y * y + z * z

    fun dot(other: Vec3) = x * other.x + y * other.y + z * other.z

    /**
     * The cross product, perpendicular to both vectors: with right-handed axes, x cross y is z.
     */
    fun cross(other: Vec3) = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    /**
     * This vector scaled to a length of 1, or this vector itself if its length is 0.
     */
    fun normalized(): Vec3 {
        val length = length
        return if (length == 0f) this else Vec3(x / length, y / length, z / length)
    }

    companion object {
        val Zero = Vec3(0f)
        val One = Vec3(1f)
        val UnitX = Vec3(1f, 0f, 0f)
        val UnitY = Vec3(0f, 1f, 0f)
        val UnitZ = Vec3(0f, 0f, 1f)
    }
}
