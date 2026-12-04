package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fadingBorder
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.GradientBox
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.shape.Arc
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.Circle
import com.reco1l.verktex.ui.shape.Line
import com.reco1l.verktex.ui.shape.Triangle
import com.reco1l.verktex.ui.themed
import kotlin.math.roundToInt

/**
 * Adds the "Shapes" test: a subsection per shape, shown alone in the middle of the stage, with sliders
 * for what every component has (its size relative to the stage, transformations, corners, border and
 * shadow) and for the shape's own properties.
 */
internal fun UITestSuite.addShapeTests() {
    test("Shapes") {
        subsection("Box") {
            val box = shape(Box()) { color = Colors.Red400 }
            commonSteps(box)
        }

        subsection("Panel") {
            // A container drawing its background, under its border, as panels and cards do.
            val panel = shape(Container()) { background = Background.Color(Color4(0.2f, 0.22f, 0.3f)) }
            commonSteps(panel, hasColor = false)
            stepLabel("Panel")
            optionStep("Background", BACKGROUNDS, label = { it.first }) { panel.background = it.second }
        }

        subsection("Circle") {
            val circle = shape(Circle()) { color = Colors.Blue400 }
            commonSteps(circle, initialHeight = 0.4f)
            stepLabel("Circle")
            sliderStep("Start angle", 0f, 360f, 0f, step = 1f, format = ::degrees) { circle.startAngle = it }
            sliderStep("End angle", 0f, 360f, 360f, step = 1f, format = ::degrees) { circle.endAngle = it }
        }

        subsection("Triangle") {
            val triangle = shape(Triangle()) { color = Colors.Purple400 }
            commonSteps(triangle)
            stepLabel("Triangle")
            sliderStep("Middle", 0f, 1f, 0.5f, format = UITestSliderStep.PercentFormat) { triangle.middle = it }
        }

        subsection("Arc") {
            val arc = shape(Arc()) { color = Colors.Yellow400 }
            commonSteps(arc, initialHeight = 0.4f)
            stepLabel("Arc")
            sliderStep("Thickness", 1f, 80f, 12f, step = 1f, format = { "${it.roundToInt()} dip" }) { arc.thickness = it.dip.toPixels() }
            sliderStep("Start angle", 0f, 360f, 0f, step = 1f, format = ::degrees) { arc.startAngle = it }
            val progress = sliderStep("Progress", -1f, 1f, 0.6f, format = UITestSliderStep.PercentFormat) { arc.progress = it }
            toggleStep("Rounded caps", true) { arc.roundedCaps = it }

            var isFilling = false
            var time = 0f
            toggleStep("Fill and empty") { isFilling = it }
            onEachFrame { clock ->
                if (!isFilling) return@onEachFrame
                time = (time + clock.elapsedFrameTime) % 2f
                progress.value = if (time < 1f) time else 2f - time
            }
        }

        subsection("Line") {
            val line = shape(Line()) { color = Colors.White }
            commonSteps(line, initialHeight = 0.2f)
            stepLabel("Line")
            sliderStep("Line width", 1f, 40f, 4f, step = 1f, format = { "${it.roundToInt()} dip" }) { line.lineWidth = it.dip }

            // From one corner of its bounds to another, so the size sliders move its ends.
            val directions = listOf("Down" to (Vec2(0f, 0f) to Vec2(1f, 1f)), "Up" to (Vec2(0f, 1f) to Vec2(1f, 0f)), "Across" to (Vec2(0f, 0.5f) to Vec2(1f, 0.5f)))
            var direction = directions.first().second
            optionStep("Direction", directions, label = { it.first }) { direction = it.second }
            onEachFrame {
                val size = Vec2(line.bounds.width, line.bounds.height)
                line.fromPoint = Vec2(direction.first.x * size.x, direction.first.y * size.y)
                line.toPoint = Vec2(direction.second.x * size.x, direction.second.y * size.y)
            }
        }

        subsection("Gradient") {
            val gradient = shape(GradientBox()) {
                colorStart = Colors.Pink400.alpha(1f)
                colorEnd = Colors.Blue600.alpha(1f)
            }
            commonSteps(gradient, hasColor = false)
            stepLabel("Gradient")
            sliderStep("Angle", 0f, 360f, 90f, step = 1f, format = ::degrees) { gradient.gradientAngle = it }
            optionStep("Start color", COLORS, initialValue = COLORS[6], label = { it.first }) { gradient.colorStart = it.second.alpha(1f) }
            optionStep("End color", COLORS, initialValue = COLORS[4], label = { it.first }) { gradient.colorEnd = it.second.alpha(1f) }
        }
    }
}


/**
 * Adds [component] in the middle of the stage, over a faint frame of the whole stage.
 */
private fun <T : Component> UITestStage.shape(component: T, block: T.() -> Unit): T {
    container {
        width = fill()
        height = fill()

        +component.apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            block()
        }
    }
    return component
}

/**
 * Adds the steps changing what every component has: its size relative to the stage, its color, its
 * transformations, its corners, its border and its shadow.
 */
private fun UITestStage.commonSteps(component: Component, hasColor: Boolean = true, initialWidth: Float = 0.4f, initialHeight: Float = 0.3f) {
    stepLabel("Size, relative to the stage")
    sliderStep("Width", 0.02f, 1f, initialWidth, format = UITestSliderStep.PercentFormat) { component.width = it.pct }
    sliderStep("Height", 0.02f, 1f, initialHeight, format = UITestSliderStep.PercentFormat) { component.height = it.pct }

    stepLabel("Appearance")
    if (hasColor) {
        optionStep("Color", COLORS, initialValue = COLORS.firstOrNull { it.second == component.color } ?: COLORS.last(), label = { it.first }) {
            component.color = it.second
        }
    }
    sliderStep("Alpha", 0f, 1f, 1f, format = UITestSliderStep.PercentFormat) { component.alpha = it }

    stepLabel("Transformations")
    sliderStep("Scale", 0.1f, 3f, 1f) { component.scale = it }
    sliderStep("Rotation X", -180f, 180f, 0f, step = 1f, format = ::degrees) { component.rotationX = it }
    sliderStep("Rotation Y", -180f, 180f, 0f, step = 1f, format = ::degrees) { component.rotationY = it }
    sliderStep("Rotation Z", -180f, 180f, 0f, step = 1f, format = ::degrees) { component.rotationZ = it }
    sliderStep("Translation X", -400f, 400f, 0f, step = 1f, format = ::dips) { component.translationX = it.dip }
    sliderStep("Translation Y", -300f, 300f, 0f, step = 1f, format = ::dips) { component.translationY = it.dip }
    sliderStep("Skew X", -60f, 60f, 0f, step = 1f, format = ::degrees) { component.skewX = it }
    sliderStep("Skew Y", -60f, 60f, 0f, step = 1f, format = ::degrees) { component.skewY = it }

    stepLabel("Corners")
    val corners = FloatArray(4)
    fun applyRadius() {
        component.radius = CornerRadius(corners[0].dip, corners[1].dip, corners[2].dip, corners[3].dip)
    }

    var cornerSteps = emptyList<UITestSliderStep>()
    sliderStep("Radius", 0f, 200f, 0f, step = 1f, format = ::dips) { radius -> cornerSteps.forEach { it.value = radius } }
    cornerSteps = listOf("Top left", "Top right", "Bottom right", "Bottom left").mapIndexed { index, name ->
        sliderStep("Radius: $name", 0f, 200f, 0f, step = 1f, format = ::dips) {
            corners[index] = it
            applyRadius()
        }
    }

    stepLabel("Border")
    var borderWidth = 0f
    var borderColors = BORDERS.first()
    fun applyBorder() {
        component.border = if (borderWidth <= 0f) Border.None else borderColors.second(borderWidth)
    }
    sliderStep("Border width", 0f, 40f, 0f, step = 1f, format = ::dips) { borderWidth = it; applyBorder() }
    optionStep("Border colors", BORDERS, label = { it.first }) { borderColors = it; applyBorder() }

    stepLabel("Shadow")
    var shadowBlur = 0f
    var shadowOffset = 0f
    var shadowCutout = false
    var shadowColor = SHADOWS.first()
    fun applyShadow() {
        component.shadow = if (shadowBlur <= 0f) Shadow.None else Shadow(shadowColor.second, shadowOffset.dip, shadowBlur.dip, shadowCutout)
    }
    sliderStep("Shadow blur", 0f, 80f, 0f, step = 1f, format = ::dips) { shadowBlur = it; applyShadow() }
    sliderStep("Shadow offset", -40f, 40f, 0f, step = 1f, format = ::dips) { shadowOffset = it; applyShadow() }
    optionStep("Shadow color", SHADOWS, label = { it.first }) { shadowColor = it; applyShadow() }
    toggleStep("Shadow outside only") { shadowCutout = it; applyShadow() }
}

private fun degrees(value: Float) = "${value.roundToInt()}°"

private fun dips(value: Float) = "${value.roundToInt()} dip"


private val COLORS = listOf(
    "Red" to Colors.Red400,
    "Orange" to Colors.Orange400,
    "Yellow" to Colors.Yellow400,
    "Green" to Colors.Green400,
    "Blue" to Colors.Blue400,
    "Purple" to Colors.Purple400,
    "Pink" to Colors.Pink400,
    "White" to Colors.White,
)

private val RED = Colors.Red400.alpha(1f)
private val GREEN = Colors.Green400.alpha(1f)
private val BLUE = Colors.Blue400.alpha(1f)
private val YELLOW = Colors.Yellow400.alpha(1f)

private val BORDERS = listOf<Pair<String, (Float) -> Border>>(
    "White" to { Border(it.dip, Color4.White) },
    "A color per side" to { Border(it.dip, top = RED, right = GREEN, bottom = BLUE, left = YELLOW) },
    "Bottom only" to { Border(it.dip, bottom = Color4.White) },
    // Left and right fade from the top color to the bottom one, the gradient of a bezel.
    "Fading top to bottom" to { fadingBorder(it.dip, top = RED, bottom = BLUE) },
    "Fading left to right" to { fadingBorder(it.dip, right = GREEN, left = YELLOW) },
    // Only the left side fades, between the top and bottom colors.
    "Fading left side" to { fadingBorder(it.dip, top = RED, right = GREEN, bottom = BLUE) },
    // A button's bezel, of the theme's own width.
    "Themed" to { themed { buttonStyle.elevation.border } },
)

private val SHADOWS = listOf(
    "Black" to Color4(0f, 0f, 0f, 0.6f),
    "Glow" to Colors.Pink400.alpha(0.8f),
    "White" to Color4(1f, 1f, 1f, 0.5f),
)

private val BACKGROUNDS = listOf<Pair<String, Background>>(
    "Dark" to Background.Color(Color4(0.2f, 0.22f, 0.3f)),
    "Translucent" to Background.Color(Color4(1f, 1f, 1f, 0.15f)),
    "Themed surface" to Background.Color(themed { palette.surface }),
    "None" to Background.None,
)
