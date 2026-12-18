package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec3
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.setHierarchyScrollPrevention
import com.reco1l.verktex.ui.scene3d.Mesh
import com.reco1l.verktex.ui.scene3d.Model3D
import com.reco1l.verktex.ui.scene3d.Viewport3D
import com.reco1l.verktex.ui.text.text
import kotlin.math.roundToInt

/**
 * Adds the "3D" test: a box spinning in a [Viewport3D], lit and seen with perspective, which a drag turns.
 * The viewport is hit only where the box is, so hovering it grows it and pressing around it does nothing,
 * and it's a component as any other: the 2D transformations of the sidebar apply to what it drew.
 */
internal fun UITestSuite.addScene3DTests() {
    test("3D") {
        val viewport = SpinningBoxViewport()

        container {
            anchor = Anchor.Center
            origin = Anchor.Center
            width = 0.7f.pct
            height = 0.7f.pct
            radius = CornerRadius(16f.dip)
            background = Background.Color(Color4(0.12f, 0.13f, 0.18f))

            +viewport.apply {
                width = fill()
                height = fill()
            }

            text {
                anchor = Anchor.BottomCenter
                origin = Anchor.BottomCenter
                y = (-12f).dip
                text = "Drag the box to turn it"
                alpha = 0.6f
            }
        }

        onEachFrame { clock ->
            viewport.advance(clock.elapsedFrameTime)
        }

        stepLabel("Box")
        toggleStep("Spin", true) { viewport.isSpinning = it }
        sliderStep("Speed", 0f, 360f, 60f, step = 1f, format = { "${it.roundToInt()}°/s" }) { viewport.speed = it }
        step("Drag the box") { input.drag(viewport, from = Anchor.Center, to = Vec2(0.8f, 0.35f)) }
        toggleStep("Hit only the box", true) { viewport.hitsModelsOnly = it }

        stepLabel("Camera")
        sliderStep("Field of view", 10f, 120f, 50f, step = 1f, format = { "${it.roundToInt()}°" }) { viewport.camera.fieldOfView = it }
        sliderStep("Distance", 2f, 10f, 4f, step = 0.1f, format = { "${(it * 10).roundToInt() / 10f}" }) { viewport.distance = it; viewport.placeCamera() }
        sliderStep("Yaw", -180f, 180f, 0f, step = 1f, format = { "${it.roundToInt()}°" }) { viewport.yaw = it; viewport.placeCamera() }
        sliderStep("Pitch", -89f, 89f, 15f, step = 1f, format = { "${it.roundToInt()}°" }) { viewport.pitch = it; viewport.placeCamera() }

        stepLabel("Light")
        toggleStep("Lighting", true) { viewport.isLit = it }
        sliderStep("Ambient", 0f, 1f, 0.35f, format = UITestSliderStep.PercentFormat) { viewport.ambientLight = it }

        stepLabel("2D transformations of the viewport")
        sliderStep("Rotation Z", -180f, 180f, 0f, step = 1f, format = { "${it.roundToInt()}°" }) { viewport.rotationZ = it }
        sliderStep("Scale", 0.3f, 1.5f, 1f) { viewport.scale = it }
        sliderStep("Alpha", 0f, 1f, 1f, format = UITestSliderStep.PercentFormat) { viewport.alpha = it }
    }
}


private class SpinningBoxViewport : Viewport3D() {

    val box = add(Model3D(Mesh.box(faceColors = FACE_COLORS)))

    var isSpinning = true
    var speed = 60f

    var distance = 4f
    var yaw = 0f
    var pitch = 15f

    private var pressPointerId = -1
    private var lastX = 0f
    private var lastY = 0f

    init {
        placeCamera()

        interaction.onHoverEnter = { box.scale = Vec3(1.1f) }
        interaction.onHoverExit = { box.scale = Vec3.One }
    }

    fun placeCamera() = camera.orbit(yaw, pitch, distance)

    fun advance(seconds: Float) {
        if (isSpinning && pressPointerId == -1) {
            box.rotationY = (box.rotationY + speed * seconds) % 360f
        }
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }

        if (event.action != PointerEvent.Action.Down && event.pointerId != pressPointerId) {
            return false
        }

        when (event.action) {
            PointerEvent.Action.Down -> {
                pressPointerId = event.pointerId
                lastX = event.x
                lastY = event.y
                setHierarchyScrollPrevention(true)
            }

            PointerEvent.Action.Move -> {
                // A drag across the viewport's width turns the box half a turn, whatever its 2D transformations.
                val turn = 180f / bounds.width.coerceAtLeast(1f)
                val from = toLocalSpaceFromScene(lastX, lastY)
                val to = toLocalSpaceFromScene(event.x, event.y)
                box.rotationY += (to.x - from.x) * turn
                box.rotationX = (box.rotationX + (to.y - from.y) * turn).coerceIn(-89f, 89f)
                lastX = event.x
                lastY = event.y
            }

            else -> {
                pressPointerId = -1
                setHierarchyScrollPrevention(false)
                return event.action == PointerEvent.Action.Up
            }
        }
        return true
    }

    companion object {
        private val FACE_COLORS = listOf(
            Colors.Red400, Colors.Pink400, Colors.Blue400, Colors.Yellow400, Colors.Green400, Colors.Purple400
        ).map { it.alpha(1f) }
    }
}
