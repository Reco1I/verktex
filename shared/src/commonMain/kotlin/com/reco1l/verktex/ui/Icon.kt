package com.reco1l.verktex.ui

import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.ui.text.codePointToString
import com.reco1l.verktex.*
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.text.GlyphIcon
import com.reco1l.verktex.ui.text.IconSource
import com.reco1l.verktex.ui.text.TextureIcon

fun Container.icon(builder: Icon.() -> Unit) = Icon().apply(builder).also { +it }

/**
 * A UI component that displays an icon from a font family, such as Font Awesome, or from a [texture].
 *
 * It's white by default, as [com.reco1l.verktex.ui.text.Text] is: set its color for the theme's,
 * e.g. `color = themed { palette.accent }`.
 */
open class Icon(iconCode: Int = FAIcon.Question) : Canvas() {

    /**
     * The code point of the icon to display.
     */
    var iconCode = iconCode
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The font family to use for this text.
     */
    var iconFamily: FontFamily = BuiltIn.Fonts.FontAwesomeIconSolid
        set(value) {
            if (field == value) return
            field = value
            fontSettingsChanged = true
            invalidateMeasure()
        }

    /**
     * The icon drawn from a texture instead of [iconCode], null to draw that one.
     */
    var texture: TextureIcon? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * What this shows: its [texture], or [iconCode] of [iconFamily].
     */
    var source: IconSource
        get() = texture ?: GlyphIcon(iconCode, iconFamily)
        set(value) {
            when (value) {
                is GlyphIcon -> {
                    texture = null
                    iconCode = value.code
                    iconFamily = value.family
                }
                is TextureIcon -> texture = value
            }
        }

    /**
     * The size of the icon: its font size, or the height of its texture.
     */
    var iconSize: Dimension.Fixed by themeable(themed { typography.body.size }) {
        fontSettingsChanged = true
        invalidateMeasure()
    }


    private var font = iconFamily[iconSize]
    private var fontSettingsChanged = true


    override fun onThemeChanged() {
        // The font scale changes the resolved font even if the settings stay the same.
        fontSettingsChanged = true
        super.onThemeChanged()
    }


    init {
        width = wrap()
        height = wrap()
    }


    // The width the texture was measured with.
    private var textureWidth = 0f

    override fun onUpdate(clock: FrameClock) {
        // The image of its region may have changed, or have been loaded, since.
        val texture = texture
        if (texture != null && texture.widthFor(iconSize.toPixels()) != textureWidth) {
            invalidateMeasure()
        }
        super.onUpdate(clock)
    }

    override fun onMeasure(
        parentConstraints: LayoutConstraints,
        contentConstraints: LayoutConstraints
    ): Vec2 {
        val texture = texture
        if (texture != null) {
            val size = iconSize.toPixels()
            textureWidth = texture.widthFor(size)
            return parentConstraints.constrain(Vec2(textureWidth, size).expand(measurePadding))
        }

        val font = iconFamily[iconSize]
        val measuredWidth = font[iconCode].advance
        val measuredHeight = font.metrics.lineHeight
        val measuredSize = Vec2(measuredWidth, measuredHeight)
        return parentConstraints.constrain(measuredSize.expand(measurePadding))
    }

    override fun onDraw(renderer: Renderer) {

        // Centered inside the content area, so rotations around the center keep the icon in place.
        val contentWidth = bounds.width - layoutPadding.x - layoutPadding.z
        val contentHeight = bounds.height - layoutPadding.y - layoutPadding.w

        val texture = texture
        if (texture != null) {
            val region = texture.texture.region ?: return
            val height = iconSize.toPixels()
            val width = texture.widthFor(height)

            renderer.drawTexture(
                region = region,
                x = layoutPadding.x + (contentWidth - width) / 2f,
                y = layoutPadding.y + (contentHeight - height) / 2f,
                width = width,
                height = height,
                color = color
            )
            return
        }

        if (fontSettingsChanged) {
            fontSettingsChanged = false

            val newFont = iconFamily[iconSize]

            font = newFont
        }

        val font = font

        renderer.drawText(
            font = font,
            text = codePointToString(iconCode),
            x = layoutPadding.x + (contentWidth - font[iconCode].advance) / 2f,
            y = layoutPadding.y + (contentHeight - font.metrics.lineHeight) / 2f,
            color = color
        )
    }



    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Icon") {
            add("Code", "0x" + iconCode.toString(16))
            add("Family", iconFamily.name)
            add("Size", iconSize)
        }
    }

    override fun collectDrawnTextures(out: MutableCollection<Texture>) {
        super.collectDrawnTextures(out)
        val texture = texture
        if (texture != null) {
            texture.texture.region?.let { out += it.texture }
            return
        }
        out += font.pages
    }
}
