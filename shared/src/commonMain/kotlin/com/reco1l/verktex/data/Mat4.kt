package com.reco1l.verktex.data

import com.reco1l.verktex.math.toRadians
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * A 4x4 matrix transforming homogeneous 3D points, for 3D drawing (see [com.reco1l.verktex.ui.scene3d.Viewport3D]).
 * This implementation is **mutable** (for performance purposes), as [Mat2].
 *
 * Its [values] are column-major, as shaders read a `mat4`: the element of row `r` and column `c` is
 * `values[c * 4 + r]`, and the translation is in `values[12]`, `values[13]` and `values[14]`. Points are
 * column vectors, transformed as `M * p`.
 *
 * As with [Mat2], [translate], [scale] and the rotations are applied after the existing transformations
 * (`M = T * M`), so they're written in the order they affect a point, and [concat] applies the given
 * matrix first (`M = M * other`).
 */
class Mat4 {

    /**
     * The 16 elements, column-major. Shaders can be given the array itself as a `mat4` uniform.
     */
    val values = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    private val scratch = FloatArray(16)


    operator fun get(row: Int, column: Int) = values[column * 4 + row]

    operator fun set(row: Int, column: Int, value: Float) {
        values[column * 4 + row] = value
    }

    /**
     * Resets the matrix to the identity matrix, which represents no transformation.
     */
    fun identity(): Mat4 {
        values.fill(0f)
        values[0] = 1f
        values[5] = 1f
        values[10] = 1f
        values[15] = 1f
        return this
    }

    /**
     * Sets the values of this matrix to be equal to another matrix.
     */
    fun set(other: Mat4): Mat4 {
        other.values.copyInto(values)
        return this
    }

    /**
     * Sets this matrix to the 2D transformation [matrix], in the X and Y axes, leaving Z as it is.
     */
    fun set(matrix: Mat2): Mat4 {
        identity()
        values[0] = matrix.a
        values[1] = matrix.b
        values[4] = matrix.c
        values[5] = matrix.d
        values[12] = matrix.tx
        values[13] = matrix.ty
        return this
    }

    /**
     * Applies [other] before this matrix: `this = this * other`.
     */
    fun concat(other: Mat4): Mat4 {
        multiply(values, other.values, scratch)
        scratch.copyInto(values)
        return this
    }

    /**
     * Applies [other] after this matrix: `this = other * this`.
     */
    fun preConcat(other: Mat4): Mat4 {
        multiply(other.values, values, scratch)
        scratch.copyInto(values)
        return this
    }

    /**
     * Moves the coordinate system by (dx, dy, dz), after the existing transformations.
     */
    fun translate(dx: Float, dy: Float, dz: Float): Mat4 {
        // Adds the translation times the last row (w), to each of the first three rows.
        for (column in 0 until 4) {
            val w = values[column * 4 + 3]
            values[column * 4] += dx * w
            values[column * 4 + 1] += dy * w
            values[column * 4 + 2] += dz * w
        }
        return this
    }

    /**
     * Scales the coordinate system by (sx, sy, sz), after the existing transformations.
     */
    fun scale(sx: Float, sy: Float, sz: Float): Mat4 {
        for (column in 0 until 4) {
            values[column * 4] *= sx
            values[column * 4 + 1] *= sy
            values[column * 4 + 2] *= sz
        }
        return this
    }

    /**
     * Rotates around the X axis by [degrees], after the existing transformations: counterclockwise
     * seen from +x, so y turns towards z.
     */
    fun rotateX(degrees: Float) = rotateRows(1, 2, degrees)

    /**
     * Rotates around the Y axis by [degrees], after the existing transformations: counterclockwise
     * seen from +y, so z turns towards x.
     */
    fun rotateY(degrees: Float) = rotateRows(2, 0, degrees)

    /**
     * Rotates around the Z axis by [degrees], after the existing transformations: counterclockwise
     * seen from +z, so x turns towards y.
     */
    fun rotateZ(degrees: Float) = rotateRows(0, 1, degrees)

    // Rotating the plane of the axes (from, to) mixes those two rows.
    private fun rotateRows(from: Int, to: Int, degrees: Float): Mat4 {
        if (degrees == 0f) return this
        val radians = degrees.toRadians()
        val cos = cos(radians)
        val sin = sin(radians)

        for (column in 0 until 4) {
            val a = values[column * 4 + from]
            val b = values[column * 4 + to]
            values[column * 4 + from] = cos * a - sin * b
            values[column * 4 + to] = sin * a + cos * b
        }
        return this
    }

    /**
     * Sets this matrix to a perspective projection, with a vertical field of view of [fieldOfView]
     * degrees and the width over the height of [aspectRatio], of what's between [near] and [far] in
     * front of the camera (towards -z).
     *
     * The depth it gives goes from 0 at [near] to 1 at [far], as Vulkan clips it. OpenGL clips from -1
     * to 1, so it keeps what this matrix gives as well, with half of the depth buffer's precision.
     */
    fun setPerspective(fieldOfView: Float, aspectRatio: Float, near: Float, far: Float): Mat4 {
        val focal = 1f / tan(fieldOfView.toRadians() / 2f)

        values.fill(0f)
        this[0, 0] = focal / aspectRatio
        this[1, 1] = focal
        this[2, 2] = far / (near - far)
        this[2, 3] = near * far / (near - far)
        this[3, 2] = -1f
        return this
    }

    /**
     * Sets this matrix to the view of a camera at [eye] looking at [target], with [up] pointing up as
     * much as it can: it moves the world so the camera is at the origin looking towards -z.
     */
    fun setLookAt(eye: Vec3, target: Vec3, up: Vec3): Mat4 {
        val forward = (target - eye).normalized()
        var right = forward.cross(up).normalized()

        // Looking along the up vector, any right does.
        if (right.lengthSquared == 0f) {
            right = forward.cross(if (abs(forward.x) < 0.9f) Vec3.UnitX else Vec3.UnitY).normalized()
        }
        val trueUp = right.cross(forward)

        values.fill(0f)
        this[0, 0] = right.x; this[0, 1] = right.y; this[0, 2] = right.z
        this[1, 0] = trueUp.x; this[1, 1] = trueUp.y; this[1, 2] = trueUp.z
        this[2, 0] = -forward.x; this[2, 1] = -forward.y; this[2, 2] = -forward.z
        this[0, 3] = -right.dot(eye)
        this[1, 3] = -trueUp.dot(eye)
        this[2, 3] = forward.dot(eye)
        this[3, 3] = 1f
        return this
    }

    /**
     * Transposes the matrix, swapping its rows and columns.
     */
    fun transpose(): Mat4 {
        for (row in 0 until 4) {
            for (column in row + 1 until 4) {
                val value = this[row, column]
                this[row, column] = this[column, row]
                this[column, row] = value
            }
        }
        return this
    }

    /**
     * Inverts the matrix. Returns false and leaves it as it was when it has no inverse.
     */
    fun invert(): Boolean {
        val m = values
        val inv = scratch

        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]
        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]
        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]
        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]

        val determinant = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (determinant == 0f || determinant.isNaN()) {
            return false
        }

        val inverse = 1f / determinant
        for (i in 0 until 16) {
            values[i] = inv[i] * inverse
        }
        return true
    }

    /**
     * Transforms the point (x, y, z), dividing by the resulting w as a projection does.
     */
    fun transformPoint(x: Float, y: Float, z: Float): Vec3 {
        val w = this[3, 0] * x + this[3, 1] * y + this[3, 2] * z + this[3, 3]
        return Vec3(
            (this[0, 0] * x + this[0, 1] * y + this[0, 2] * z + this[0, 3]) / w,
            (this[1, 0] * x + this[1, 1] * y + this[1, 2] * z + this[1, 3]) / w,
            (this[2, 0] * x + this[2, 1] * y + this[2, 2] * z + this[2, 3]) / w
        )
    }

    fun transformPoint(point: Vec3) = transformPoint(point.x, point.y, point.z)

    /**
     * Transforms the direction (x, y, z): as a point, but without the translation and the projection.
     */
    fun transformDirection(x: Float, y: Float, z: Float) = Vec3(
        this[0, 0] * x + this[0, 1] * y + this[0, 2] * z,
        this[1, 0] * x + this[1, 1] * y + this[1, 2] * z,
        this[2, 0] * x + this[2, 1] * y + this[2, 2] * z
    )

    override fun equals(other: Any?) = other is Mat4 && values.contentEquals(other.values)

    override fun hashCode() = values.contentHashCode()

    override fun toString() = (0 until 4).joinToString(prefix = "Mat4(", postfix = ")") { row ->
        (0 until 4).joinToString(prefix = "[", postfix = "]") { column -> this[row, column].toString() }
    }

    companion object {
        // out = a * b, column-major. out must be neither a nor b.
        private fun multiply(a: FloatArray, b: FloatArray, out: FloatArray) {
            for (column in 0 until 4) {
                for (row in 0 until 4) {
                    out[column * 4 + row] =
                        a[row] * b[column * 4] +
                        a[4 + row] * b[column * 4 + 1] +
                        a[8 + row] * b[column * 4 + 2] +
                        a[12 + row] * b[column * 4 + 3]
                }
            }
        }
    }
}
