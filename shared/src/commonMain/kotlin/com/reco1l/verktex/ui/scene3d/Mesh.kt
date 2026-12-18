package com.reco1l.verktex.ui.scene3d

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec3
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.VertexLayout

/**
 * The triangles of a 3D shape, each vertex with its position, normal and color, in the space of the
 * [Model3D]s drawing it. It's immutable: its vertices are uploaded to the GPU once, and kept there between
 * frames, for every model drawing it. Made with [Mesh.build], or [Mesh.box].
 */
class Mesh private constructor(

    /**
     * The vertices, [FLOATS_PER_VERTEX] floats each: the position (x, y, z), the normal (x, y, z) and the
     * color, premultiplied (red, green, blue, alpha). Every three are a triangle.
     */
    internal val vertices: FloatArray
) {

    /**
     * The number of vertices, three per triangle.
     */
    val vertexCount = vertices.size / FLOATS_PER_VERTEX

    // Written once, then drawn from what the GPU keeps.
    internal var buffer: Buffer? = null
    internal var isUploaded = false

    internal fun writeTo(buffer: Buffer) {
        buffer.clear()
        buffer.requireCapacity(vertices.size * 4)
        for (value in vertices) {
            buffer.putFloat(value)
        }
    }

    /**
     * The distance along the ray from ([originX], [originY], [originZ]) towards ([directionX], [directionY],
     * [directionZ]) to the nearest triangle it crosses, in lengths of the direction, or null when it crosses
     * none. Both faces of a triangle are hit.
     */
    fun intersectRay(originX: Float, originY: Float, originZ: Float, directionX: Float, directionY: Float, directionZ: Float): Float? {
        var nearest = Float.POSITIVE_INFINITY

        for (triangle in 0 until vertexCount / 3) {
            val a = triangle * 3 * FLOATS_PER_VERTEX
            val b = a + FLOATS_PER_VERTEX
            val c = b + FLOATS_PER_VERTEX

            // Möller–Trumbore.
            val e1x = vertices[b] - vertices[a]
            val e1y = vertices[b + 1] - vertices[a + 1]
            val e1z = vertices[b + 2] - vertices[a + 2]
            val e2x = vertices[c] - vertices[a]
            val e2y = vertices[c + 1] - vertices[a + 1]
            val e2z = vertices[c + 2] - vertices[a + 2]

            val px = directionY * e2z - directionZ * e2y
            val py = directionZ * e2x - directionX * e2z
            val pz = directionX * e2y - directionY * e2x
            val determinant = e1x * px + e1y * py + e1z * pz
            if (determinant > -EPSILON && determinant < EPSILON) continue

            val inverse = 1f / determinant
            val tx = originX - vertices[a]
            val ty = originY - vertices[a + 1]
            val tz = originZ - vertices[a + 2]

            val u = (tx * px + ty * py + tz * pz) * inverse
            if (u < 0f || u > 1f) continue

            val qx = ty * e1z - tz * e1y
            val qy = tz * e1x - tx * e1z
            val qz = tx * e1y - ty * e1x

            val v = (directionX * qx + directionY * qy + directionZ * qz) * inverse
            if (v < 0f || u + v > 1f) continue

            val distance = (e2x * qx + e2y * qy + e2z * qz) * inverse
            if (distance >= 0f && distance < nearest) {
                nearest = distance
            }
        }

        return if (nearest.isFinite()) nearest else null
    }


    /**
     * Adds triangles to a [Mesh], see [Mesh.build].
     */
    class Builder {

        private var vertices = FloatArray(FLOATS_PER_VERTEX * 36)
        private var size = 0

        /**
         * Adds a vertex at [position] with [normal] and [color]. Every three vertices make a triangle.
         */
        fun vertex(position: Vec3, normal: Vec3, color: Color4) {
            if (size + FLOATS_PER_VERTEX > vertices.size) {
                vertices = vertices.copyOf(vertices.size * 2)
            }

            val alpha = color.alpha
            vertices[size++] = position.x
            vertices[size++] = position.y
            vertices[size++] = position.z
            vertices[size++] = normal.x
            vertices[size++] = normal.y
            vertices[size++] = normal.z
            vertices[size++] = color.red * alpha
            vertices[size++] = color.green * alpha
            vertices[size++] = color.blue * alpha
            vertices[size++] = alpha
        }

        /**
         * Adds the triangle ([a], [b], [c]), flat: its normal is the one its vertices turn counterclockwise around.
         */
        fun triangle(a: Vec3, b: Vec3, c: Vec3, color: Color4) {
            val normal = (b - a).cross(c - a).normalized()
            vertex(a, normal, color)
            vertex(b, normal, color)
            vertex(c, normal, color)
        }

        /**
         * Adds the flat quad ([a], [b], [c], [d]), its corners in counterclockwise order seen from its front.
         */
        fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, color: Color4) {
            triangle(a, b, c, color)
            triangle(a, c, d, color)
        }

        fun build() = Mesh(vertices.copyOf(size))
    }

    companion object {

        /**
         * The floats of a vertex: position, normal and color.
         */
        const val FLOATS_PER_VERTEX = 10

        /**
         * The layout of a mesh's vertices for the [com.reco1l.verktex.BuiltIn.Shaders.Mesh] shader.
         */
        val LAYOUT = VertexLayout(listOf(
            VertexLayout.Attribute(0, 3),
            VertexLayout.Attribute(1, 3),
            VertexLayout.Attribute(2, 4)
        ))

        private const val EPSILON = 1e-7f

        /**
         * Builds a mesh from the triangles [block] adds.
         */
        fun build(block: Builder.() -> Unit) = Builder().apply(block).build()

        /**
         * A box of [width] x [height] x [depth] centered on the origin, each face of a color of [faceColors]
         * (+x, -x, +y, -y, +z, -z), repeated when there are fewer.
         */
        fun box(width: Float = 1f, height: Float = 1f, depth: Float = 1f, faceColors: List<Color4> = listOf(Color4.White)): Mesh {
            require(faceColors.isNotEmpty()) { "A box needs at least one face color." }

            val x = width / 2f
            val y = height / 2f
            val z = depth / 2f
            fun color(face: Int) = faceColors[face % faceColors.size]

            return build {
                quad(Vec3(x, -y, z), Vec3(x, -y, -z), Vec3(x, y, -z), Vec3(x, y, z), color(0))
                quad(Vec3(-x, -y, -z), Vec3(-x, -y, z), Vec3(-x, y, z), Vec3(-x, y, -z), color(1))
                quad(Vec3(-x, y, z), Vec3(x, y, z), Vec3(x, y, -z), Vec3(-x, y, -z), color(2))
                quad(Vec3(-x, -y, -z), Vec3(x, -y, -z), Vec3(x, -y, z), Vec3(-x, -y, z), color(3))
                quad(Vec3(-x, -y, z), Vec3(x, -y, z), Vec3(x, y, z), Vec3(-x, y, z), color(4))
                quad(Vec3(x, -y, -z), Vec3(-x, -y, -z), Vec3(-x, y, -z), Vec3(x, y, -z), color(5))
            }
        }
    }
}
