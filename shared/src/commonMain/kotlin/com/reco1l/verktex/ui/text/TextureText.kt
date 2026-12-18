package com.reco1l.verktex.ui.text

import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.localization.Localized
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Canvas
import kotlin.math.*

/**
 * A text component that uses textures for each character, each one a [TextureReference] followed as it changes
 * (e.g. a skin's, see [com.reco1l.verktex.texture.TextureReference.Lookup]).
 */
open class TextureText(private val references: Map<Char, TextureReference?>) : Canvas() {

    /**
     * The regions the characters resolved to, the ones the text is measured and drawn with.
     */
    val characters: Map<Char, Texture.Region?>
        field = HashMap<Char, Texture.Region?>().also { map ->
            for ((char, reference) in references) {
                map[char] = reference?.resolve()
            }
        }

    /**
     * The spacing between glyphs.
     */
    var spacing = 0f
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * The text to display. A [Localized] text is shown in the current locale and again whenever it
     * changes.
     */
    var text: CharSequence
        get() = localizedText ?: displayedText
        set(value) {
            if (value is Localized) {
                localizedText = value
                locale.bind(this) { setDisplayedText(value.toString()) }
            } else {
                if (localizedText != null) {
                    localizedText = null
                    locale.unbind(this)
                }
                setDisplayedText(value.toString())
            }
        }

    private var displayedText = ""

    private var localizedText: Localized? = null

    /**
     * The scale of the textures on the x-axis.
     */
    var textureScaleX = 1f
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * The scale of the textures on the y-axis.
     */
    var textureScaleY = 1f
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * When set, each character is placed in a fixed-width cell (unscaled pixels) looked up by
     * character. Characters absent from the map use their natural texture width. Useful for
     * preventing layout shifts when glyphs in the same role have varying widths.
     */
    var fixedCharWidths: Map<Char, Float>? = null
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * When set, content size (width/height) is measured from this string instead of [text].
     * The rendered text is still [text]. Use this to give the component a stable bounding box
     * sized for the widest value it can display, so surrounding elements don't shift.
     */
    var measureText: String? = null
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * Horizontal alignment of the rendered text within the component bounds.
     */
    var textAlign = TextAlign.Left


    init {
        width = wrap()
        height = wrap()
    }


    // Resolves the characters again, measuring the text again if a region changed.
    private fun refresh() {
        var changed = false

        for ((char, reference) in references) {
            val region = reference?.resolve()

            if (region !== characters[char]) {
                characters[char] = region
                changed = true
            }
        }

        if (changed) {
            invalidateMeasure()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        refresh()
        super.onUpdate(clock)
    }

    private fun setDisplayedText(value: String) {
        if (displayedText != value) {
            displayedText = value
            invalidateMeasure()
        }
    }

    fun setTextureScale(scale: Float) {
        textureScaleX = scale
        textureScaleY = scale
    }


    private fun cellWidth(char: Char, region: Texture.Region) =
        (fixedCharWidths?.get(char) ?: region.displayWidth) * textureScaleX

    private fun measureWidth(text: String): Float {
        var width = 0f
        var glyphs = 0

        for (char in text) {
            val region = characters[char] ?: continue
            width += cellWidth(char, region)
            glyphs++
        }

        return width + spacing * max(0, glyphs - 1)
    }


    override fun onMeasure(parentConstraints: LayoutConstraints, contentConstraints: LayoutConstraints): Vec2 {
        val measured = measureText ?: displayedText
        val height = measured.maxOfOrNull { char -> characters[char]?.displayHeight ?: 0f } ?: 0f

        return parentConstraints.constrain(Vec2(measureWidth(measured), height * textureScaleY))
    }

    override fun onDraw(renderer: Renderer) {
        var offsetX = when (textAlign) {
            TextAlign.Left -> 0f
            TextAlign.Center -> 0.5f
            TextAlign.Right -> 1f
        } * (bounds.width - measureWidth(displayedText))

        for (char in displayedText) {
            val region = characters[char] ?: continue
            val textureWidth = region.displayWidth * textureScaleX
            val cellWidth = cellWidth(char, region)

            renderer.drawTexture(
                region.texture,
                region,
                offsetX + (cellWidth - textureWidth) / 2f,
                0f,
                textureWidth,
                region.displayHeight * textureScaleY,
                color = color
            )

            offsetX += cellWidth + spacing
        }
    }

    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Text") {
            text("Text", text)
            add("Characters", characters.size)
            add("Texture scale", com.reco1l.verktex.data.Vec2(textureScaleX, textureScaleY))
            add("Spacing", spacing)
            add("Align", textAlign)
        }
    }

    override fun collectDrawnTextures(out: MutableCollection<Texture>) {
        super.collectDrawnTextures(out)
        for (region in characters.values) {
            if (region != null) out += region.texture
        }
    }
}
