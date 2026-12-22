package com.reco1l.verktex.ui.text

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.reference

/**
 * An icon shown by a component, e.g. next to the text of a button: a glyph of an icon font ([GlyphIcon]) or a
 * texture ([TextureIcon]). Both take the color of the text they're shown with.
 */
sealed interface IconSource

/**
 * An icon of an icon font.
 */
data class GlyphIcon(
    /**
     * The Unicode code point of the icon character.
     */
    val code: Int,

    /**
     * The font family to use for the icon.
     */
    val family: FontFamily = BuiltIn.Fonts.FontAwesomeIconRegular
) : IconSource {

    fun getGlyph(size: Dimension.Fixed, weight: Font.Weight, style: Font.Style): Font.Glyph {
        return family[size, weight, style][code]
    }
}

/**
 * An icon drawn from a texture, as high as the icons it's shown as and as wide as its proportions say. A white one takes
 * the color it's tinted with.
 */
data class TextureIcon(val texture: TextureReference) : IconSource {

    constructor(region: Texture.Region) : this(region.reference)

    /**
     * The width of the icon when it's [height] high, 0 while its texture isn't loaded.
     */
    internal fun widthFor(height: Float): Float {
        val region = texture.resolve() ?: return 0f
        return if (region.height > 0f) height * region.width / region.height else 0f
    }
}
