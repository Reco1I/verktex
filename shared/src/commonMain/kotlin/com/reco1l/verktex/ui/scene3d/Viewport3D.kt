package com.reco1l.verktex.ui.scene3d

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Mat4
import com.reco1l.verktex.data.Vec3
import com.reco1l.verktex.graphics.CompareFunction
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.InteractionController
import com.reco1l.verktex.ui.Interactive

/**
 * A component drawing a 3D world: its [models], seen through its [camera] with perspective, depth tested
 * and lit by a directional light. It's laid out, transformed and clipped as any other component: the
 * camera's view fills its bounds, then its own 2D transformations apply to what it drew.
 *
 * It's hit where a model is ([hitsModelsOnly], see [pick]), so presses and hover around the models reach
 * what's below it. It's [Interactive]: reactions to hover (`interaction.onHoverEnter`...) follow the models.
 */
open class Viewport3D : Canvas(), Interactive {

    override val interaction = InteractionController(this)

    /**
     * The camera the world is seen through.
     */
    val camera = Camera()

    /**
     * The models drawn, in this order.
     */
    val models = mutableListOf<Model3D>()

    /**
     * The direction towards the light, in world space: the faces turned to it are lit the most.
     */
    var lightDirection = Vec3(-0.4f, 0.7f, 0.6f)

    /**
     * How lit the faces turned away from the light are, from 0 (black) to 1 (as lit as the ones turned to it).
     */
    var ambientLight = 0.35f

    /**
     * Whether the light shades the faces. Without it, the models show their colors as they are.
     */
    var isLit = true

    /**
     * Whether only the models hit the viewport (see [pick]), rather than its whole bounds.
     */
    var hitsModelsOnly = true

    init {
        // Its own depth: what was drawn before in the frame doesn't hide the models.
        depthState = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.LessEqual)
        clearDepthBeforeDraw = true
    }


    fun add(model: Model3D): Model3D {
        models += model
        return model
    }

    fun remove(model: Model3D) {
        models -= model
    }


    //region Drawing

    private val view = Mat4()
    private val projection = Mat4()
    private val viewProjection = Mat4()
    private val sceneMatrix = Mat4()
    private val componentMatrix = Mat4()
    private val model = Mat4()

    override fun onDraw(renderer: Renderer) {
        val width = bounds.width
        val height = bounds.height
        if (width <= 0f || height <= 0f || models.isEmpty()) {
            return
        }

        camera.viewMatrix(view)
        camera.projectionMatrix(width / height, projection)
        viewProjection.set(projection).concat(view)

        // From clip space to the component's local pixels (y down), then through its 2D transformation to the
        // scene's: affine in x/w and y/w, so it's linear in clip space and the perspective division stays the
        // GPU's, keeping the interpolation perspective correct.
        sceneMatrix.identity()
            .scale(width / 2f, -height / 2f, 1f)
            .translate(width / 2f, height / 2f, 0f)
            .preConcat(componentMatrix.set(renderer.currentTransform))

        val light = lightDirection.normalized()

        for (model3D in models) {
            if (!model3D.isVisible || model3D.mesh.vertexCount == 0) continue

            val mesh = model3D.mesh
            val buffer = mesh.buffer ?: renderer.createVertexBuffer().also { mesh.buffer = it }
            if (!mesh.isUploaded) {
                mesh.writeTo(buffer)
                mesh.isUploaded = true
            }

            val uniforms = obtainUniforms(renderer)
            model3D.modelMatrix(model)

            uniforms.transform.set(sceneMatrix).concat(viewProjection).concat(model)

            // Normals turn with the inverse transpose, which keeps them perpendicular under a non uniform scale.
            uniforms.normalMatrix.set(model)
            if (uniforms.normalMatrix.invert()) uniforms.normalMatrix.transpose() else uniforms.normalMatrix.identity()

            val tint = model3D.color
            val color = color
            renderer.transformColorInto(tint.red * color.red, tint.green * color.green, tint.blue * color.blue,
                tint.alpha, uniforms.color)

            if (isLit) {
                uniforms.light[0] = light.x
                uniforms.light[1] = light.y
                uniforms.light[2] = light.z
                uniforms.light[3] = ambientLight.coerceIn(0f, 1f)
            } else {
                uniforms.light.fill(0f)
                uniforms.light[3] = 1f
            }

            renderer.drawVertices(BuiltIn.Shaders.Mesh, buffer, Mesh.LAYOUT, 0, mesh.vertexCount, uniforms.set)
        }
    }

    // The uniforms of the next draw of this frame: a draw's are read when the frame ends, so each draw of a
    // frame has its own, reused in the next frames.
    private fun obtainUniforms(renderer: Renderer): DrawUniforms {
        if (uniformsFrame != renderer.frameIndex) {
            uniformsFrame = renderer.frameIndex
            uniformsUsed = 0
        }

        return drawUniforms.getOrNull(uniformsUsed++) ?: DrawUniforms().also { drawUniforms += it }
    }

    private val drawUniforms = ArrayList<DrawUniforms>(1)
    private var uniformsFrame = -1L
    private var uniformsUsed = 0

    private class DrawUniforms {
        val transform = Mat4()
        val normalMatrix = Mat4()
        val color = FloatArray(4)
        val light = FloatArray(4)

        val set = Shader.UniformSet()
            .set("uTransform", transform.values)
            .set("uNormalMatrix", normalMatrix.values)
            .set("uTint", color)
            .set("uLight", light)
    }

    //endregion


    //region Hit testing

    /**
     * The nearest model at the point ([x], [y]) of the viewport, in its local space, or null when there's none.
     */
    fun pick(x: Float, y: Float): Model3D? {
        val width = bounds.width
        val height = bounds.height
        if (width <= 0f || height <= 0f) {
            return null
        }

        val inverse = Mat4()
        camera.projectionMatrix(width / height, inverse).concat(camera.viewMatrix(Mat4()))
        if (!inverse.invert()) {
            return null
        }

        // The ray through the point, from the near plane (depth 0) to the far one (depth 1), in world space.
        val ndcX = x / width * 2f - 1f
        val ndcY = 1f - y / height * 2f
        val near = inverse.transformPoint(ndcX, ndcY, 0f)
        val far = inverse.transformPoint(ndcX, ndcY, 1f)

        var nearest: Model3D? = null
        var nearestDistance = Float.POSITIVE_INFINITY
        val toModel = Mat4()

        for (model3D in models) {
            if (!model3D.isVisible || !model3D.isHittable) continue

            model3D.modelMatrix(toModel)
            if (!toModel.invert()) continue

            // Affine, so the distance along the ray, in lengths of near to far, is the same in every model's space.
            val origin = toModel.transformPoint(near)
            val end = toModel.transformPoint(far)
            val distance = model3D.mesh.intersectRay(origin.x, origin.y, origin.z,
                end.x - origin.x, end.y - origin.y, end.z - origin.z) ?: continue

            if (distance <= 1f && distance < nearestDistance) {
                nearestDistance = distance
                nearest = model3D
            }
        }

        return nearest
    }

    override fun containsLocalPoint(x: Float, y: Float): Boolean {
        if (!super.containsLocalPoint(x, y)) {
            return false
        }
        return !hitsModelsOnly || pick(x, y) != null
    }

    //endregion
}
