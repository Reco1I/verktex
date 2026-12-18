package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.debug.ComponentTreeTab
import com.reco1l.verktex.ui.debug.DebugTools
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed

internal fun UITestSuite.addDebugToolsTests() {

    test("Debug tools") {
        lateinit var rotated: Box
        lateinit var label: Text

        // The tools show this tree alone, not the browser's.
        val sample = Container().apply {
            width = fill()
            height = fill()

            linearContainer {
                orientation = Orientation.Vertical
                x = 24f.dip
                y = 24f.dip
                spacing = 12f.dip
                padding = Padding(12f.dip)
                background = Background.Color(themed { palette.surface.alpha(1f) })

                label = text {
                    color = themed { palette.accent }
                    text = "A sample tree"
                }
                textButton { text = "A button" }
                rotated = box {
                    width = 80f.dip
                    height = 40f.dip
                    rotationZ = 20f
                    radius = CornerRadius(6f.dip)
                    color = Colors.Red400
                }
            }
        }

        val tools = DebugTools { listOf("Sample" to sample) }
        +sample
        +tools
        tools.open()

        step("Pick the rotated box") {
            input.click(findComponent<IconButton>(tools) { it.icon == FAIcon.Crosshairs }!!)
        }
        step("Press the rotated box") { input.click(rotated) }
        untilStep("The box is selected") { tools.selected === rotated }

        step("Select the text in the tree") {
            input.click { findComponent<ComponentTreeTab.Row>(tools) { it.boundData?.component === label } }
        }
        untilStep("The text is selected") { tools.selected === label }

        step("Show the textures") {
            input.click(findComponent<TextButton>(tools) { it.text.toString() == "Textures" }!!)
        }
        step("Select the first texture") {
            input.click { findComponent<com.reco1l.verktex.ui.container.ClickableContainer>(tools) { it.parent?.parent is com.reco1l.verktex.ui.container.ScrollableContainer && it !is TextButton } }
        }
    }
}
