package com.reco1l.verktex.ui.scene3d

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Mat4
import com.reco1l.verktex.data.Vec3

/**
 * A [mesh] placed in the world of a [Viewport3D]: scaled by [scale], rotated around the X, then the Y and then
 * the Z axis, and moved to [position].
 */
class Model3D(var mesh: Mesh) {

    var position = Vec3.Zero

    var scale = Vec3.One

    /**
     * The rotation around the X axis, in degrees.
     */
    var rotationX = 0f

    /**
     * The rotation around the Y axis, in degrees.
     */
    var rotationY = 0f

    /**
     * The rotation around the Z axis, in degrees.
     */
    var rotationZ = 0f

    /**
     * Multiplies the colors of the mesh, as a component's color and alpha multiply what it draws.
     */
    var color = Color4.White

    var isVisible = true

    /**
     * Whether [Viewport3D.pick] finds it, and so whether it takes the viewport's presses and hover.
     */
    var isHittable = true

    /**
     * Writes into [out] the matrix from the mesh's space to the world's.
     */
    fun modelMatrix(out: Mat4): Mat4 = out.identity()
        .scale(scale.x, scale.y, scale.z)
        .rotateX(rotationX)
        .rotateY(rotationY)
        .rotateZ(rotationZ)
        .translate(position.x, position.y, position.z)
}
