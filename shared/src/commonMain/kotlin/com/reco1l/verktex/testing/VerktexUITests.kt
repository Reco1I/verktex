package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.data.Background
import kotlin.math.max
import kotlin.math.min
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import com.reco1l.verktex.ui.PerformanceOverlay
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.PathShape
import com.reco1l.verktex.math.Path
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.fadingBorder
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Proxy
import com.reco1l.verktex.ui.proxy
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.badge
import com.reco1l.verktex.ui.card
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Checkbox
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.control.seekBar
import com.reco1l.verktex.ui.control.textInput
import com.reco1l.verktex.ui.control.IntegerTextInput
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormContainer
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.gradientBox
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.labeledBadge
import com.reco1l.verktex.ui.loadingIndicator
import com.reco1l.verktex.ui.rotateTo
import com.reco1l.verktex.ui.shape.arc
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.shape.circle
import com.reco1l.verktex.ui.shape.line
import com.reco1l.verktex.ui.shape.triangle
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.text.TextEffect
import com.reco1l.verktex.ui.text.TextGradient
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import com.reco1l.verktex.ui.colorTo
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.transitions
import com.reco1l.verktex.ui.container.clickableContainer
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.roundToInt

/**
 * Tests for the components built into Verktex.
 */
object VerktexUITests : UITestSuite("Verktex") {

    init {
        addTextTests()

        test("Buttons") {
            column {
                for (density in Button.Density.entries) {
                    section("Density: $density") {
                        for (variant in Button.Variant.entries) {
                            textButton {
                                text = variant.name
                                this.variant = variant
                                this.density = density
                                onActionUp = { log("Clicked $variant ($density)") }
                            }
                        }
                    }
                }

                section("States") {
                    textButton { text = "Disabled"; isEnabled = false }
                    textButton { text = "Selected"; isSelected = true }
                    textButton { text = "Leading icon"; leadingIcon = faSolidIcon(FAIcon.Play) }
                    textButton { text = "Trailing icon"; trailingIcon = faSolidIcon(FAIcon.Plus) }
                    textButton {
                        text = "Long press"
                        onActionLongPress = { log("Long pressed") }
                    }
                }

                section("Icon buttons") {
                    for (variant in Button.Variant.entries) {
                        iconButton {
                            icon = FAIcon.Gear
                            this.variant = variant
                            onActionUp = { log("Clicked icon $variant") }
                        }
                    }
                }
            }
        }

        test("Badges") {
            column {
                for (density in Badge.Density.entries) {
                    section("Density: $density") {
                        for (variant in Badge.Variant.entries) {
                            badge {
                                text = variant.name
                                this.variant = variant
                                this.density = density
                            }
                        }
                        badge {
                            text = "Icon"
                            leadingIcon = faSolidIcon(FAIcon.Star)
                            this.density = density
                        }
                    }
                }

                section("Labeled") {
                    for (variant in Badge.Variant.entries) {
                        labeledBadge {
                            label = "Label"
                            value = variant.name
                            this.variant = variant
                        }
                    }
                }
            }
        }

        addControlTests()

        test("Cards") {
            column {
                card {
                    width = 400f.dip
                    title = "Card"
                    content { text { color = themed { palette.accent }; text = "The content of a card." } }
                }
                card {
                    width = 400f.dip
                    title = "Collapsible card"
                    isCollapsible = true
                    onExpandStatusChange = { log("Expanded: $it") }
                    content {
                        text { color = themed { palette.accent }; text = "Tap the title to collapse it." }
                        textButton { text = "A button" }
                    }
                }
            }
        }

        addShapeTests()

        test("Color scaling") {
            column {
                val factors = listOf(1.2f, 1f, 0.93f, 0.87f, 0.8f, 0.72f, 0.65f, 0.5f, 0.37f, 0.3f, 0.24f, 0.17f, 0.09f)

                fun Container.ramp(title: String, accent: Color3) = section(title) {
                    for (factor in factors) {
                        linearContainer {
                            orientation = Orientation.Vertical
                            spacing = 4f.dip
                            box {
                                width = 64f.dip
                                height = 64f.dip
                                radius = CornerRadius(8f.dip)
                                color = accent.scale(factor)
                            }
                            text { text = "$factor"; color = Colors.White; alpha = 0.6f }
                        }
                    }
                }

                val palette = com.reco1l.verktex.Verktex.theme.palette
                section("Theme palette") {
                    for ((name, color) in listOf(
                        "inset" to palette.inset,
                        "surface" to palette.surface,
                        "surfaceRaised" to palette.surfaceRaised,
                        "surfaceHigh" to palette.surfaceHigh,
                        "surfaceBright" to palette.surfaceBright,
                        "divider" to palette.divider,
                        "border" to palette.border,
                        "contentSubtle" to palette.contentSubtle,
                        "contentMuted" to palette.contentMuted,
                        "contentTertiary" to palette.contentTertiary,
                        "contentSecondary" to palette.contentSecondary,
                        "contentPrimary" to palette.contentPrimary,
                    )) {
                        linearContainer {
                            orientation = Orientation.Vertical
                            spacing = 4f.dip
                            box {
                                width = 64f.dip
                                height = 64f.dip
                                radius = CornerRadius(8f.dip)
                                this.color = color
                            }
                            text { text = name; this.color = Colors.White; alpha = 0.6f }
                        }
                    }
                }

                ramp("Theme accent", palette.accent)
                ramp("Default accent", com.reco1l.verktex.ui.Theme.DEFAULT_ACCENT_COLOR)
                for (hue in listOf(25f, 90f, 150f, 210f, 300f)) {
                    ramp("Pastel, hue $hue", com.reco1l.verktex.data.oklch(0.85f, 0.09f, hue))
                }
                ramp("Saturated red", Colors.Red500)
                ramp("Gray", Color3(0.8f, 0.8f, 0.8f))
            }
        }

        test("Clipping") {
            // Content larger than its clipping container, drawn by several shaders: a gradient (color),
            // a triangle (quad), boxes and text (UI).
            fun Container.overflowingContent() {
                gradientBox {
                    width = 220f.dip
                    height = 160f.dip
                    x = (-30f).dip
                    y = (-30f).dip
                    gradientAngle = 45f
                    colorStart = Colors.Pink400.alpha(1f)
                    colorEnd = Colors.Blue600.alpha(1f)
                }
                triangle { width = 90f.dip; height = 90f.dip; x = 90f.dip; y = 40f.dip; color = Colors.Yellow400 }
                box { width = 60f.dip; height = 60f.dip; x = (-20f).dip; y = 60f.dip; color = Colors.Green400 }
                text { color = themed { palette.accent }; text = "Clipped text that overflows"; x = 8f.dip; y = 8f.dip }
            }

            fun Container.clipped(builder: Container.() -> Unit) = container {
                width = 160f.dip
                height = 100f.dip
                clipping = ClipMode.Bounds
                background = Background.Color(Color4(0.2f, 0.22f, 0.3f))
                overflowingContent()
                builder()
            }

            column {
                section("Scissor and rounded corners") {
                    clipped { }
                    clipped { radius = CornerRadius(24f.dip) }
                    clipped { radius = CornerRadius(40f.dip, 0f.dip, 40f.dip, 0f.dip) }
                }

                section("Transformed") {
                    clipped { rotationZ = 12f }
                    clipped { skewX = -15f; radius = CornerRadius(16f.dip) }
                    clipped { scale = 0.8f; rotationZ = -20f; radius = CornerRadius(1000f.dip) }
                }

                section("Padding and nesting") {
                    clipped {
                        clipping = ClipMode.Padding
                        padding = Padding(12f.dip)
                        radius = CornerRadius(24f.dip)
                    }

                    // The inner clip is applied by the shaders, the outer one by its bounding box.
                    clipped {
                        radius = CornerRadius(24f.dip)
                        container {
                            width = 100f.dip
                            height = 70f.dip
                            x = 30f.dip
                            y = 15f.dip
                            clipping = ClipMode.Bounds
                            radius = CornerRadius(16f.dip)
                            rotationZ = 10f
                            overflowingContent()
                        }
                    }
                }
            }
        }

        test("Paths") {
            // A wave and a loop crossing itself, in the colours of a slider body.
            fun wave() = Path.Builder().apply {
                for (i in 0..40) add(i * 6f, 40f + sin(i / 40f * 2f * PI.toFloat()) * 30f)
            }.build()

            fun loop() = Path.Builder().apply {
                for (i in 0..60) {
                    val t = i / 60f * 2f * PI.toFloat()
                    add(110f + cos(t) * 70f - t * 12f, 50f + sin(t) * 40f)
                }
            }.build()

            fun Container.path(path: Path, block: PathShape.() -> Unit = {}) = PathShape().apply {
                this.path = path
                halfWidth = 14f
                borderWidth = 2.5f
                hintWidth = 4f
                bodyColor = Colors.Pink400.alpha(0.7f)
                borderColor = Color4.White
                hintColor = Colors.Pink200.alpha(0.5f)
                block()
            }.also { this += it }

            fun Container.pathCell(block: Container.() -> Unit) = container {
                width = 260f.dip
                height = 110f.dip
                padding = Padding(12f.dip)
                block()
            }

            val snakingIn = mutableListOf<PathShape>()
            val snakingOut = mutableListOf<PathShape>()
            val snakingBoth = mutableListOf<PathShape>()

            column {
                section("Static") {
                    pathCell { path(wave()) }
                    pathCell { path(loop()) { hintWidth = 0f } }
                    pathCell { path(Path.of(20f, 40f)) }
                    pathCell { path(Path.of(0f, 40f, 200f, 40f)) { borderWidth = 14f } }
                }

                section("Gradient and shadow") {
                    pathCell {
                        path(wave()) {
                            hintWidth = 0f
                            shadowWidth = 3f
                            bodyColor = Colors.Pink600.alpha(0.7f)
                            bodyCenterColor = Colors.Pink200.alpha(0.7f)
                        }
                    }
                    pathCell {
                        path(loop()) {
                            hintWidth = 0f
                            shadowWidth = 3f
                            bodyColor = Colors.Blue600.alpha(0.7f)
                            bodyCenterColor = Colors.Blue200.alpha(0.7f)
                        }
                    }
                }

                section("Snaking") {
                    pathCell { snakingIn += path(wave()) }
                    pathCell { snakingOut += path(wave()) }
                    pathCell { snakingBoth += path(loop()) }
                }
            }

            var time = 0f
            onEachFrame { clock ->
                time = (time + clock.elapsedFrameTime) % 2f
                val progress = min(1f, time)

                snakingIn.forEach { it.endLength = it.length * progress }
                snakingOut.forEach { it.startLength = it.length * progress }
                snakingBoth.forEach {
                    it.startLength = it.length * max(0f, progress - 0.4f)
                    it.endLength = it.length * min(1f, progress + 0.2f)
                }
            }
        }

        test("Performance overlay") {
            val overlay = PerformanceOverlay()
            overlay.isExpanded = true
            // The browser's own is at the corner.
            overlay.anchor = Anchor.Center
            overlay.origin = Anchor.Center
            +overlay

            step("Collapse or expand it") { input.click(overlay) }
        }

        test("Loading indicators") {
            column {
                section("Sizes") {
                    loadingIndicator { width = 24f.dip; height = 24f.dip }
                    loadingIndicator { width = 48f.dip; height = 48f.dip; thickness = 5f.dip }
                    loadingIndicator { width = 96f.dip; height = 96f.dip; thickness = 8f.dip; arcColor = Colors.Pink400.alpha(1f) }
                }
            }
        }

        addTransformTests()

        addScene3DTests()

        test("Proxies") {
            // Each card owns a dot overlapping the next card, which draws over it unless the dot is proxied into
            // the layer above every card.
            val colors = listOf(Colors.Pink400, Color3(0.4f, 0.6f, 1f), Color3(0.4f, 0.85f, 0.6f), Color3(1f, 0.75f, 0.3f))
            val dots = mutableListOf<Component>()

            val cards = container {
                anchor = Anchor.Center
                origin = Anchor.Center

                colors.forEachIndexed { i, cardColor ->
                    container {
                        x = (i * 100f).dip
                        width = 120f.dip
                        height = 120f.dip
                        radius = CornerRadius(12f.dip)
                        background = Background.Color(cardColor)

                        dots += circle {
                            anchor = Anchor.CenterRight
                            origin = Anchor.Center
                            width = 36f.dip
                            height = 36f.dip
                            color = Colors.White
                        }
                    }
                }
            }

            val above = container {
                width = fill()
                height = fill()
            }
            var proxies = emptyList<Proxy>()

            fun setProxied(proxied: Boolean) {
                proxies.forEach { above -= it }
                proxies = if (proxied) dots.map { above.proxy(it) } else emptyList()
                log(if (proxied) "Dots drawn above every card" else "Dots drawn in their card")
            }
            toggleStep("Dots proxied above the cards", true) { setProxied(it) }
            step("Fade cards") { cards.fadeTo(if (cards.alpha > 0.5f) 0.3f else 1f, 0.3f) }
        }

        test("Hover and transitions") {
            column {
                section("Buttons") {
                    textButton {
                        text = "Grows on hover"
                        transitions {
                            idle { scaleTo(1f, 0.15f, Easing.OutQuad) }
                            hovered { scaleTo(1.08f, 0.15f, Easing.OutQuad) }
                            pressed { scaleTo(0.94f, 0.08f, Easing.OutQuad) }
                        }
                        onActionUp = { log("Clicked") }
                    }
                    textButton {
                        text = "Built-in feedback"
                        interaction.onHoverEnter = { log("Hover enter") }
                        interaction.onHoverExit = { log("Hover exit") }
                    }
                    textButton {
                        text = "Disabled"
                        isEnabled = false
                        transitions {
                            idle { fadeTo(1f, 0.2f) }
                            disabled { fadeTo(0.3f, 0.2f) }
                        }
                    }
                }

                section("Containers") {
                    for (i in 0 until 3) {
                        clickableContainer {
                            width = 96f.dip
                            height = 96f.dip
                            radius = CornerRadius(12f.dip)
                            background = Background.Color(Colors.Pink400)
                            transitions {
                                idle { rotateTo(0f, 0.3f, Easing.OutBack); colorTo(Colors.White, 0.2f) }
                                hovered { rotateTo(8f, 0.3f, Easing.OutBack); colorTo(Color3(0.7f, 0.7f, 1f), 0.2f) }
                            }
                            interaction.onStateChange = { log("Box $i: $it") }
                        }
                    }
                }
            }
        }

        test("Audio") {
            audioTest()
        }

        test("Embedded scenes") {
            allowsNavigation = true
            var depth = 0

            fun sceneAt(level: Int): Scene = object : Scene() {
                init {
                    // Drawn over the whole scene and not affected by its layout.
                    background = Background.Component(Box().apply {
                        color = BACKGROUND_COLORS[level % BACKGROUND_COLORS.size]
                    })

                    linearContainer {
                        orientation = Orientation.Vertical
                        anchor = Anchor.Center
                        origin = Anchor.Center
                        spacing = 8f.dip

                        text { color = themed { palette.accent }; text = "Scene $level" }
                        textButton {
                            text = "Push"
                            onActionUp = { com.reco1l.verktex.Verktex.pushScene(sceneAt(++depth)) }
                        }
                        textButton {
                            text = "Pop"
                            onActionUp = { com.reco1l.verktex.Verktex.popScene()?.let { depth-- } }
                        }
                    }
                }

                override fun onEnter() = log("Scene $level entered")
                override fun onLeave() = log("Scene $level left")
            }

            scene(sceneAt(0))

            // Pressing the buttons of the scene on top.
            fun press(text: String) = input.click { currentScene?.let { scene -> findComponent<TextButton>(scene) { it.text.toString() == text } } }
            step("Push a scene") { press("Push") }
            step("Pop a scene") { press("Pop") }
        }

        addLayoutTests()
        addDebugToolsTests()
    }

    private val BACKGROUND_COLORS = arrayOf(
        Color3(0.2f, 0.25f, 0.4f),
        Color3(0.35f, 0.2f, 0.3f),
        Color3(0.2f, 0.35f, 0.25f),
    )
}
