package com.reco1l.verktex.ui.scene3d

import com.reco1l.verktex.data.Mat4
import com.reco1l.verktex.data.Vec3

/**
 * A perspective camera at [position] looking at [target], of a [Viewport3D]. What it sees between [near]
 * and [far] fills the viewport, [fieldOfView] degrees high and as wide as the viewport's aspect ratio gives.
 */
class Camera {

    /**
     * Where the camera is, in world space.
     */
    var position = Vec3(0f, 0f, 5f)

    /**
     * The point the camera looks at, in world space.
     */
    var target = Vec3.Zero

    /**
     * The direction the top of the viewport points to as much as it can, in world space.
     */
    var up = Vec3.UnitY

    /**
     * The vertical field of view, in degrees: wider shows more of the world, with a stronger perspective.
     */
    var fieldOfView = 50f

    /**
     * The distance to the camera from which things are drawn. Keep it as large as the scene allows: the depth
     * buffer's precision is spread from [near] to [far], most of it close to [near].
     */
    var near = 0.1f

    /**
     * The distance to the camera up to which things are drawn.
     */
    var far = 100f

    /**
     * Writes into [out] the view matrix, from world space to the camera's, where it looks towards -z.
     */
    fun viewMatrix(out: Mat4): Mat4 = out.setLookAt(position, target, up)

    /**
     * Writes into [out] the projection matrix of a viewport with the width over the height of [aspectRatio].
     */
    fun projectionMatrix(aspectRatio: Float, out: Mat4): Mat4 = out.setPerspective(fieldOfView, aspectRatio, near, far)

    /**
     * Places the camera at [distance] from [target], turned [yaw] degrees around it from +z towards +x and
     * raised [pitch] degrees above its horizontal plane, as an orbiting camera does.
     */
    fun orbit(yaw: Float, pitch: Float, distance: Float) {
        val direction = Mat4().rotateX(-pitch).rotateY(yaw).transformDirection(0f, 0f, 1f)
        position = target + direction * distance
    }
}
