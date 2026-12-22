package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.AnimatableFloat
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.TransformSequence
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.resetAnimatedState
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.transformSequence

/**
 * Adds the "Transforms" test: a box and a row of smaller ones animated by the steps, one property at a
 * time, several at once, chained, staggered and interrupted, with the easing and the duration chosen
 * in the sidebar.
 */
internal fun UITestSuite.addTransformTests() {
    test("Transforms") {
        lateinit var target: Container
        val row = mutableListOf<Container>()

        container {
            anchor = Anchor.Center
            origin = Anchor.Center
            y = (-60f).dip

            target = container {
                anchor = Anchor.Center
                origin = Anchor.Center
                width = 100f.dip
                height = 100f.dip
                radius = CornerRadius(12f.dip)
                background = Background.Color(Colors.Pink400)

                text {
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    text = "Target"
                    color = Colors.Black
                }
            }
        }

        linearContainer {
            anchor = Anchor.BottomCenter
            origin = Anchor.BottomCenter
            y = (-48f).dip
            spacing = 12f.dip

            repeat(8) {
                row += container {
                    width = 40f.dip
                    height = 40f.dip
                    radius = CornerRadius(8f.dip)
                    background = Background.Color(Colors.Blue400)
                }
            }
        }

        var easing = EASINGS.first().second
        var duration = 0.5f

        // The other way around, so a step with an easing out comes back with an easing in.
        val back = { EASINGS.firstOrNull { it.second == easing }?.let { reverseOf(it.first) } ?: easing }

        stepLabel("Timing")
        optionStep("Easing", EASINGS, label = { it.first }) { easing = it.second }
        sliderStep("Duration", 0.1f, 3f, 0.5f, format = { "${it.toString().take(4)} s" }) { duration = it }

        stepLabel("One property")
        step("Scale") {
            target.transformSequence {
                scaleTo(1.6f, duration, easing)
                then()
                scaleTo(1f, duration, back())
            }
        }
        step("Fade") {
            target.transformSequence {
                fadeTo(0.1f, duration, easing)
                then()
                fadeTo(1f, duration, back())
            }
        }
        step("Rotate") {
            target.transformSequence { rotateTo(target.rotationZ + 90f, duration, easing) }
        }
        step("Move") {
            target.transformSequence {
                translateToX((-200f).dip.toPixels(), duration, easing)
                then()
                translateToX(200f.dip.toPixels(), duration * 2f, easing)
                then()
                translateToX(0f, duration, back())
            }
        }
        step("Color") {
            target.transformSequence {
                colorTo(Color3(0.4f, 0.6f, 1f), duration, easing)
                then()
                colorTo(Colors.White, duration, back())
            }
        }

        stepLabel("Through any property")
        step("Flip on X") { target.transformSequence { flip(rotationX(target), duration, easing) } }
        step("Flip on Y") { target.transformSequence { flip(rotationY(target), duration, easing) } }
        step("Skew back and forth") {
            val skew = animatableFloat({ target.skewX }, { target.skewX = it })
            target.transformSequence {
                animate(skew, 25f, duration / 2f, easing)
                then()
                animate(skew, -25f, duration, easing)
                then()
                animate(skew, 0f, duration / 2f, back())
            }
        }

        stepLabel("Combined")
        step("All at once") {
            target.transformSequence {
                scaleTo(1.4f, duration, easing)
                rotateTo(target.rotationZ + 180f, duration, easing)
                colorTo(Color3(1f, 0.8f, 0.3f), duration, easing)
                translateTo(0f, (-60f).dip.toPixels(), duration, easing)
                then()
                scaleTo(1f, duration, back())
                colorTo(Colors.White, duration, back())
                translateTo(0f, 0f, duration, back())
            }
        }
        step("Around a square") {
            val side = 160f.dip.toPixels()
            target.transformSequence {
                translateTo(-side, -side / 2f, duration, easing)
                then()
                translateTo(side, -side / 2f, duration, easing)
                then()
                translateTo(side, side / 2f, duration, easing)
                then()
                translateTo(-side, side / 2f, duration, easing)
                then()
                translateTo(0f, 0f, duration, easing)
            }
        }
        step("Chain with delays") {
            target.transformSequence {
                scaleTo(1.3f, duration, easing)
                then(0.3f)
                rotateTo(target.rotationZ + 45f, duration, easing)
                then(0.3f)
                fadeTo(0.3f, duration, easing)
                then(0.3f)
                scaleTo(1f, duration, back())
                fadeTo(1f, duration, back())
            }
        }
        step("Callback once finished") {
            target.transformSequence {
                scaleTo(0.6f, duration, easing)
                then()
                scaleTo(1f, duration, back())
                after { log("Finished") }
            }
        }

        stepLabel("Several components")
        step("Wave") {
            row.forEachIndexed { index, box ->
                box.transformSequence(delay = index * 0.06f) {
                    translateToY((-40f).dip.toPixels(), duration / 2f, easing)
                    then()
                    translateToY(0f, duration / 2f, back())
                }
            }
        }
        step("Cascade") {
            row.forEachIndexed { index, box ->
                box.transformSequence(delay = index * 0.1f) {
                    rotateTo(box.rotationZ + 180f, duration, easing)
                    colorTo(Colors.Green400, duration / 2f, easing)
                    then()
                    colorTo(Colors.White, duration / 2f, back())
                }
            }
        }
        step("Shuffle") {
            val offsets = row.indices.shuffled()
            row.forEachIndexed { index, box ->
                val offset = (offsets[index] - index) * 52f.dip.toPixels()
                box.transformSequence {
                    translateToX(offset, duration, easing)
                    then(0.4f)
                    translateToX(0f, duration, back())
                }
            }
        }

        stepLabel("Interruptions")
        // The latest transform on a property replaces the running one, from where it is.
        step("Retarget halfway") {
            target.transformSequence { translateToX(240f.dip.toPixels(), duration * 2f, easing) }
            target.transformSequence(delay = duration) { translateToX((-240f).dip.toPixels(), duration * 2f, easing) }
        }
        step("Start in the past") {
            target.transformSequence(delay = -duration / 2f) { rotateTo(target.rotationZ + 180f, duration, easing) }
        }
        step("Stop") {
            target.clearTransforms()
            row.forEach { it.clearTransforms() }
        }
        step("Reset") {
            reset(target)
            row.forEach(::reset)
        }
    }
}


private fun rotationX(target: Component) = animatableFloat({ target.rotationX }, { target.rotationX = it })

private fun rotationY(target: Component) = animatableFloat({ target.rotationY }, { target.rotationY = it })

private fun TransformSequence.flip(property: AnimatableFloat, duration: Float, easing: Easing) {
    // A turn from wherever it is, then put back without animation.
    animate(property, property.value + 180f, duration, easing)
    then()
    animate(property, property.value + 360f, duration, easing)
    then()
    animate(property, 0f)
}

private fun reset(component: Component) {
    component.resetAnimatedState()
    component.rotationX = 0f
    component.rotationY = 0f
    component.skewX = 0f
}

private val EASINGS = listOf(
    "OutQuad" to Easing.OutQuad,
    "InOutQuad" to Easing.InOutQuad,
    "OutCubic" to Easing.OutCubic,
    "OutQuint" to Easing.OutQuint,
    "OutExpo" to Easing.OutExpo,
    "OutBack" to Easing.OutBack,
    "OutElastic" to Easing.OutElastic,
    "OutBounce" to Easing.OutBounce,
    "Linear" to Easing.None,
)

private fun reverseOf(name: String): Easing = when (name) {
    "OutQuad" -> Easing.InQuad
    "OutCubic" -> Easing.InCubic
    "OutQuint" -> Easing.InQuint
    "OutExpo" -> Easing.InExpo
    "OutBack" -> Easing.InBack
    "OutElastic" -> Easing.InElastic
    "OutBounce" -> Easing.InBounce
    "InOutQuad" -> Easing.InOutQuad
    else -> Easing.None
}
