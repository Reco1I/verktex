package com.reco1l.verktex.ui.control

import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.InteractionController
import com.reco1l.verktex.ui.InteractionState
import com.reco1l.verktex.ui.Interactive
import com.reco1l.verktex.ui.StateHighlight
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.themed

/**
 * A rounded square showing a [swatchColor] over a checkerboard, so its transparency shows, as big as a
 * [Checkbox]. It's highlighted while hovered or pressed when [isHighlightable].
 */
open class ColorSwatch(initialColor: Color4 = Color4.White) : Container(), Interactive {

    override val interaction = InteractionController(this)

    /**
     * The color shown.
     */
    var swatchColor = initialColor
        set(value) {
            field = value
            colorLayer.color = value.rgb
            colorLayer.alpha = value.alpha
        }

    /**
     * Whether the swatch is highlighted while hovered or pressed, as a control is.
     */
    var isHighlightable = false

    /**
     * The size of the swatch, as a [Checkbox]'s: [Button.Density.Small] is as big as a small button, the
     * others as a control.
     */
    var density = Button.Density.Medium
        set(value) {
            if (field == value) return
            field = value
            theme.reapply()
            overlay.theme.reapply()
        }


    private val colorLayer = Box().apply {
        width = fill()
        height = fill()
        color = initialColor.rgb
        alpha = initialColor.alpha
    }

    /**
     * The layer highlighting the swatch while hovered or pressed.
     */
    val highlight = StateHighlight(this)

    // Drawn above the color, which would cover the swatch's own border and highlight.
    private val overlay = object : Canvas() {
        override fun onDraw(renderer: Renderer) {
            if (isHighlightable) highlight.draw(renderer, theme.resolved.palette.accent)
        }
    }.apply {
        width = fill()
        height = fill()
        radius = themed { swatchRadius(density) }
        border = themed { Border(1f.dip, palette.border) }
    }

    override val isHoverable
        get() = isHighlightable

    override val tracksInteractionState
        get() = isHighlightable

    override fun onInteractionStateChanged(state: InteractionState) {
        highlight.onStateChanged(state)
    }


    init {
        width = themed { if (density == Button.Density.Small) buttonStyle.small.height else controlStyle.minimumHeight }
        height = themed { if (density == Button.Density.Small) buttonStyle.small.height else controlStyle.minimumHeight }
        radius = themed { swatchRadius(density) }
        clipping = ClipMode.Bounds

        +Checkerboard().apply {
            width = fill()
            height = fill()
        }
        +colorLayer
        +overlay
    }
}

private fun Theme.swatchRadius(density: Button.Density) =
    CornerRadius(if (density == Button.Density.Small) buttonStyle.small.radius else radius.lg)

/**
 * A checkerboard of light and dark greys, drawn behind translucent colors so their transparency shows.
 */
internal class Checkerboard : Canvas() {

    /**
     * The size of each square.
     */
    var cellSize = 6f.dip

    override fun onDraw(renderer: Renderer) {
        val width = bounds.width
        val height = bounds.height
        val cell = cellSize.toPixels().coerceAtLeast(1f)

        renderer.drawRect(0f, 0f, width, height, LIGHT)

        var row = 0
        var y = 0f
        while (y < height) {
            var x = if (row % 2 == 0) 0f else cell
            while (x < width) {
                renderer.drawRect(x, y, minOf(cell, width - x), minOf(cell, height - y), DARK)
                x += cell * 2f
            }
            y += cell
            row++
        }
    }

    companion object {
        private val LIGHT = Color3(0xCCCCCC)
        private val DARK = Color3(0x999999)
    }
}
