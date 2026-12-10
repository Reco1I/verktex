package com.reco1l.verktex.testing

import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.TextEffect
import com.reco1l.verktex.ui.text.TextGradient
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.text.text
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Adds the "Text" test: text and fonts, a subsection each for the typography, the effects, the
 * variable fonts and the spans.
 */
internal fun UITestSuite.addTextTests() {
    test("Text") {
        subsection("Typography") { typography() }
        subsection("Effects") { textEffects() }
        subsection("Variable fonts") { variableFonts() }
        subsection("Spans") { spannedText() }
    }
}


private fun UITestStage.typography() {
    lateinit var paragraph: Text
    val fixedWidthIcons = mutableListOf<Text>()

    column {
        val typography = Verktex.theme.typography

        section("Typography") {
            orientation = Orientation.Vertical
            text { color = themed { palette.accent }; text = "Heading 1"; fontSettings = typography.h1 }
            text { color = themed { palette.accent }; text = "Heading 2"; fontSettings = typography.h2 }
            text { color = themed { palette.accent }; text = "Heading 3"; fontSettings = typography.h3 }
            text { color = themed { palette.accent }; text = "Body text"; fontSettings = typography.body }
            text { color = themed { palette.accent }; text = "Small body text"; fontSettings = typography.smallBody }
            text { color = themed { palette.accent }; text = "Caption"; fontSettings = typography.caption }
        }

        section("Icons") {
            text { color = themed { palette.accent }; text = "Leading"; leadingIcon = faSolidIcon(FAIcon.Star) }
            text { color = themed { palette.accent }; text = "Trailing"; trailingIcon = faSolidIcon(FAIcon.Heart) }
            icon { color = themed { palette.accent }; iconCode = FAIcon.Gear }
            icon { color = themed { palette.accent }; iconCode = FAIcon.Music }
        }

        // Icons of different widths: with fixed width icons, the texts after them line up.
        section("Fixed width icons") {
            orientation = Orientation.Vertical
            listOf(FAIcon.Gears to "Gears", FAIcon.User to "User", FAIcon.Book to "Book", FAIcon.ScrewdriverWrench to "Screwdriver wrench").forEach { (icon, name) ->
                fixedWidthIcons += text {
                    color = themed { palette.accent }
                    text = name
                    leadingIcon = faSolidIcon(icon)
                    iconSpacing = 8f.dip
                }
            }
        }

        section("Wrapping") {
            orientation = Orientation.Vertical
            paragraph = text {
                color = themed { palette.accent }
                text = "A long paragraph that should wrap inside a fixed width, breaking between words. " +
                    "Change the width and the lines it may take with the steps."
            }
        }
    }

    stepLabel("Icons")
    toggleStep("Fixed width icons", true) { enabled -> fixedWidthIcons.forEach { it.fixedWidthIcons = enabled } }

    stepLabel("Wrapping")
    sliderStep("Width", 80f, 600f, 300f, step = 10f, format = { "${it.roundToInt()} dip" }) { paragraph.width = it.dip }
    sliderStep("Max lines", 0f, 5f, 0f, step = 1f, format = { if (it == 0f) "No limit" else "${it.roundToInt()}" }) {
        paragraph.maxLines = if (it == 0f) Int.MAX_VALUE else it.roundToInt()
    }
}

private fun UITestStage.textEffects() {
    val gold = Color4("#FFCC22")

    fun Container.sample(label: String, size: Float = 56f, block: Text.() -> Unit) {
        linearContainer {
            orientation = Orientation.Vertical
            spacing = 4f.dip
            text { text = label; color = Colors.White; alpha = 0.6f }
            text {
                text = "SS 98.7%"
                fontFamily = BuiltIn.Fonts.Fredoka
                fontWeight = Font.Weight.Bold
                fontSize = size.dip
                color = Colors.White
                // Room for the effects, which don't change the measured size.
                padding = Padding(12f.dip)
                block()
            }
        }
    }

    column {
        section("Each effect") {
            sample("Shadow") { effects = listOf(TextEffect.Shadow(offsetY = 4f.dip)) }
            sample("Soft shadow") { effects = listOf(TextEffect.Shadow(Color4(0f, 0f, 0f, 0.8f), offsetY = 4f.dip, softness = 6f.dip)) }
            sample("Outline") { effects = listOf(TextEffect.Outline(Color4("#2B1A00"), 3f.dip)) }
            sample("Glow") { effects = listOf(TextEffect.Glow(gold, 14f.dip)) }
            sample("Gradient") { fillGradient = TextGradient(Color4("#FFF3B0"), gold) }
        }

        section("Combined") {
            sample("All of them", 96f) {
                fillGradient = TextGradient(Color4("#FFF3B0"), gold)
                effects = listOf(
                    TextEffect.Shadow(Color4(0f, 0f, 0f, 0.6f), offsetY = 6f.dip, softness = 8f.dip),
                    TextEffect.Glow(gold, 20f.dip),
                    TextEffect.Outline(Color4("#2B1A00"), 3f.dip),
                )
            }

            // The glow pulses through effectsAlpha.
            sample("Pulsing glow", 96f) {
                color = Color3("#88DA20")
                effects = listOf(TextEffect.Glow(Color4("#88DA20"), 24f.dip, 1.5f))
                var time = 0f
                onEachFrame {
                    time += it.elapsedFrameTime
                    effectsAlpha = 0.6f + 0.4f * sin(time * 3f)
                }
            }
        }

        section("Small sizes") {
            for (size in listOf(14f, 20f, 28f)) {
                sample("$size dip", size) {
                    effects = listOf(TextEffect.Shadow(offsetY = 1f.dip), TextEffect.Outline(Color4.Black, 1f.dip))
                }
            }
        }
    }
}

private fun UITestStage.variableFonts() {
    lateinit var sample: Text

    column {
        // Nunito and Fredoka are variable on their weight, Anta is static and keeps its own.
        section("Weights") {
            for ((name, family) in listOf("Nunito" to BuiltIn.Fonts.Default, "Fredoka" to BuiltIn.Fonts.Fredoka, "Anta" to BuiltIn.Fonts.Anta)) {
                linearContainer {
                    orientation = Orientation.Vertical
                    spacing = 4f.dip
                    text { text = name; color = Colors.White; alpha = 0.6f }
                    for (weight in 100..900 step 100) {
                        text {
                            color = themed { palette.accent }
                            text = "Weight $weight"
                            fontFamily = family
                            fontWeight = Font.Weight(weight)
                        }
                    }
                }
            }
        }

        // Anta has a single upright weight and Nunito no italics: what they lack is synthesised.
        section("Synthesised bold and italic") {
            for ((name, family) in listOf("Anta" to BuiltIn.Fonts.Anta, "Nunito" to BuiltIn.Fonts.Default)) {
                linearContainer {
                    orientation = Orientation.Vertical
                    spacing = 4f.dip
                    text { text = name; color = Colors.White; alpha = 0.6f }
                    for ((label, weight, style) in listOf(
                        Triple("Regular", Font.Weight.Normal, Font.Style.Normal),
                        Triple("Bold", Font.Weight.Bold, Font.Style.Normal),
                        Triple("Italic", Font.Weight.Normal, Font.Style.Italic),
                        Triple("Bold italic", Font.Weight.Bold, Font.Style.Italic),
                    )) {
                        text {
                            color = themed { palette.accent }
                            text = label
                            fontFamily = family
                            fontWeight = weight
                            fontStyle = style
                        }
                    }
                }
            }
        }

        section("Any weight") {
            sample = text {
                color = themed { palette.accent }
                text = "The quick brown fox"
                fontSize = 24f.dip
            }
        }
    }

    stepLabel("Any weight")
    optionStep("Family", listOf("Nunito" to BuiltIn.Fonts.Default, "Fredoka" to BuiltIn.Fonts.Fredoka, "Anta" to BuiltIn.Fonts.Anta), label = { it.first }) {
        sample.fontFamily = it.second
    }
    sliderStep("Weight", Font.Weight.MIN.toFloat(), Font.Weight.MAX.toFloat(), Font.Weight.Normal.value.toFloat(), step = 50f, format = { "${it.roundToInt()}" }) {
        sample.fontWeight = Font.Weight(it.roundToInt())
    }
    toggleStep("Italic") { sample.fontStyle = if (it) Font.Style.Italic else Font.Style.Normal }
    sliderStep("Size", 8f, 96f, 24f, step = 1f, format = { "${it.roundToInt()} dip" }) { sample.fontSize = it.dip }
}

private fun UITestStage.spannedText() {
    column {
        section("Styles") {
            orientation = Orientation.Vertical
            text {
                color = themed { palette.accent }
                spans {
                    +"Plain, "
                    color(Colors.Red400) { +"colored, " }
                    bold { +"bold, " }
                    italic { +"italic, " }
                    bold { italic { +"both, " } }
                    size(24f.dip) { +"bigger, " }
                    background(Color4(0.3f, 0.3f, 0.6f)) { +" highlighted " }
                    +" and "
                    font(Verktex.theme.typography.h3) { +"another font" }
                }
            }
        }

        section("Icons") {
            orientation = Orientation.Vertical
            text {
                color = themed { palette.accent }
                spans {
                    icon(FAIcon.Star)
                    space(6f.dip)
                    bold { +"5.00" }
                }
            }
            text {
                color = themed { palette.accent }
                spans {
                    +"Icons "
                    color(Colors.Red400) { icon(FAIcon.Heart) }
                    +" in the middle "
                    icon(FAIcon.Music)
                    +" of a text"
                }
            }
            text {
                color = themed { palette.accent }
                spans {
                    size(32f.dip) { icon(FAIcon.CircleInfo) }
                    space(12f.dip)
                    +"A big icon centered with the text"
                }
            }
            text {
                color = themed { palette.accent }
                text = "Leading and trailing icons"
                leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                trailingIcon = faSolidIcon(FAIcon.ArrowRight)
                iconSpacing = 8f.dip
            }
        }

        section("Mixed sizes share a baseline") {
            text {
                color = themed { palette.accent }
                spans {
                    size(32f.dip) { bold { +"128" } }
                    size(14f.dip) { color(Color4(1f, 1f, 1f, 0.6f)) { +" ms" } }
                }
            }
        }

        section("Wrapping across spans") {
            orientation = Orientation.Vertical
            text {
                color = themed { palette.accent }
                width = 300f.dip
                spans {
                    +"A paragraph with "
                    bold { +"bold words" }
                    +" and "
                    color(Colors.Red400) { +"colored ones" }
                    +" that wraps between words, even "
                    icon(FAIcon.Star)
                    +" around icons and "
                    size(22f.dip) { +"bigger text" }
                    +" inside a fixed width."
                }
            }
            text {
                color = themed { palette.accent }
                width = 300f.dip
                maxLines = 2
                spans {
                    bold { +"Truncated: " }
                    +"a long text limited to two lines that ends with an ellipsis once it doesn't fit anymore."
                }
            }
        }
    }
}
