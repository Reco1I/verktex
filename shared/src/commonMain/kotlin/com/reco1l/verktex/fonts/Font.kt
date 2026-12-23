package com.reco1l.verktex.fonts

import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.jvm.JvmInline

/**
 * Represents a specific font with its associated metrics, atlas pages, and glyphs.
 * This class is responsible for managing the rendering of individual glyphs and their corresponding
 * texture regions.
 */
abstract class Font {

    /**
     * The descriptor that defines the characteristics of this font, including its family, size,
     * weight, and style.
     */
    abstract val descriptor: Descriptor

    /**
     * The metrics of the font, which provide information about the font's vertical layout and spacing.
     */
    abstract val metrics: Metrics

    /**
     * The atlas pages that contain the rendered glyphs of the font, in creation order. A page is
     * added when the current one has no room left for a glyph, so placed glyphs never move.
     * Each glyph's [Glyph.region] names its page.
     */
    val pages: List<Texture>
        get() = mutablePages

    private val mutablePages = mutableListOf<Texture>()

    /**
     * Indicates whether kerning is supported for this font. Kerning is the adjustment of space
     * between specific pairs of characters to improve visual appearance.
     */
    abstract val isKerningSupported: Boolean


    // The glyphs of the Basic Multilingual Plane in pages of 256 made as they're first used, so that drawing text,
    // which looks every glyph up every frame, never boxes a code point; the rest in a map.
    private val glyphPages = arrayOfNulls<Array<Glyph?>>(GLYPH_PAGE_COUNT)
    private val otherGlyphs: MutableMap<Int, Glyph> = mutableMapOf()


    // Text can be measured on a thread other than the one drawing it, and both make the glyphs they're missing.
    private val glyphLock = SynchronizedObject()


    operator fun get(codePoint: Int): Glyph {
        if (codePoint !in 0 until GLYPH_PAGE_COUNT * GLYPH_PAGE_SIZE) {
            return synchronized(glyphLock) { otherGlyphs.getOrPut(codePoint) { onCreateGlyph(codePoint) } }
        }

        val pageIndex = codePoint shr GLYPH_PAGE_BITS
        val index = codePoint and (GLYPH_PAGE_SIZE - 1)
        glyphPages[pageIndex]?.get(index)?.let { return it }

        return synchronized(glyphLock) {
            val page = glyphPages[pageIndex] ?: arrayOfNulls<Glyph>(GLYPH_PAGE_SIZE).also { glyphPages[pageIndex] = it }
            page[index] ?: onCreateGlyph(codePoint).also { page[index] = it }
        }
    }


    /**
     * Places [source] on the current atlas page, or on a new page when it does not fit there.
     *
     * @throws IllegalStateException if the source does not fit on an empty page either.
     */
    protected fun addGlyphSource(source: Texture.Source): TextureReference {
        mutablePages.lastOrNull()?.addSource(source)?.let { return it }

        val page = onCreatePage()
        val reference = page.addSource(source)

        if (reference == null) {
            page.dispose()
            throw IllegalStateException(
                "Glyph source (${source.width}x${source.height}) does not fit on an empty " +
                "${page.width}x${page.height} font atlas page."
            )
        }

        mutablePages += page
        return reference
    }

    private val effectFonts = mutableMapOf<GlyphEffect, Font>()

    /**
     * This font with its glyphs changed by [effect], e.g. grown for an outline or blurred for a glow,
     * with its own atlas pages: each glyph is changed once, when it's first drawn, so drawing text
     * with it costs the same as drawing it with this font. It lines up with this font's text.
     *
     * Its glyphs have no image where [createCoverage] gives none.
     */
    fun withEffect(effect: GlyphEffect): Font {
        return effectFonts.getOrPut(effect) { EffectFont(this, effect) }
    }

    /**
     * The fonts [withEffect] made of this one, for the debug tools.
     */
    internal fun effectFonts(): List<Font> = effectFonts.values.toList()

    /**
     * The coverage of the glyph of [codePoint], which [withEffect] changes. Null when it has no
     * visible representation, or when the font can't give it.
     */
    open fun createCoverage(codePoint: Int): GlyphCoverage? = null


    /**
     * Disposes every atlas page, of its effects' fonts as well, and forgets the glyphs. The font must
     * not be drawn afterwards.
     */
    fun dispose() {
        for (page in mutablePages) {
            page.dispose()
        }
        mutablePages.clear()
        glyphPages.fill(null)
        otherGlyphs.clear()

        for (font in effectFonts.values) {
            font.dispose()
        }
        effectFonts.clear()
    }


    /**
     * This function should be implemented to render a single glyph into an atlas page (see
     * [addGlyphSource]) and return it with its corresponding texture region.
     */
    abstract fun onCreateGlyph(codePoint: Int): Glyph

    /**
     * Creates a new, empty atlas page. Every page of a font has the same size.
     */
    protected abstract fun onCreatePage(): Texture

    /**
     * Provides the kerning value between two characters, which is the additional adjustment of space
     * between them.
     */
    abstract fun getKerning(first: Int, second: Int): Float


    /**
     * Represents the descriptor of a font, which includes its family, size, weight, and style.
     */
    data class Descriptor(
        /**
         * The font family to which this font belongs.
         */
        val family: FontFamily,

        /**
         * The size of the font in points. This determines how large the text will appear when rendered.
         */
        val size: Dimension.Fixed,

        /**
         * The weight of the font, which indicates the thickness of the characters.
         */
        val weight: Weight = Weight.Normal,

        /**
         * The style of the font, which can be normal, italic, or oblique.
         */
        val style: Style = Style.Normal
    )

    /**
     * Represents the style of a font.
     */
    enum class Style {
        Normal,
        Italic,
        Oblique
    }

    /**
     * The weight of a font, the thickness of its characters: the value of the OpenType `wght` axis,
     * from 1 to 1000 as CSS's `font-weight`, with the usual names as constants ([Normal] is 400,
     * [Bold] 700).
     *
     * A variable font draws any weight on its `wght` axis, where the platform applies it. Every
     * distinct weight is a font of its own, with its own atlas pages, so an animated weight should
     * step through a few values rather than every one.
     */
    @JvmInline
    value class Weight private constructor(val value: Int) : Comparable<Weight> {

        override fun compareTo(other: Weight) = value.compareTo(other.value)

        override fun toString() = "Weight($value)"

        companion object {

            /**
             * The weight of [value], clamped to 1..1000.
             */
            operator fun invoke(value: Int) = Weight(value.coerceIn(MIN, MAX))

            const val MIN = 1
            const val MAX = 1000

            val Thin = Weight(100)
            val ExtraLight = Weight(200)
            val Light = Weight(300)
            val Normal = Weight(400)
            val Medium = Weight(500)
            val SemiBold = Weight(600)
            val Bold = Weight(700)
            val ExtraBold = Weight(800)
            val Black = Weight(900)
        }
    }

    /**
     * Represents a single glyph (character) in the font, including its character representation,
     * advance width, and texture region.
     */
    data class Glyph(
        /**
         * The Unicode code point of the character represented by this glyph.
         * This uniquely identifies the character in the Unicode standard.
         */
        val codePoint: Int,

        /**
         * The horizontal distance to advance the cursor position after rendering this glyph, in pixels.
         */
        val advance: Float,

        /**
         * The horizontal offset from the cursor position to the left edge of the glyph's image,
         * in pixels.
         */
        val bearingX: Float = 0f,

        /**
         * The vertical offset from the baseline to the top edge of the glyph's image, in pixels.
         */
        val bearingY: Float = 0f,

        /**
         * The width of the glyph's image in pixels.
         */
        val width: Float = 0f,

        /**
         * The height of the glyph's image in pixels.
         */
        val height: Float = 0f,

        /**
         * The region of the font texture that contains the glyph's image. This is used for rendering the glyph.
         *
         * When the glyph is not yet rendered, this value may be null, indicating that the glyph'
         * s texture region has not been defined.
         */
        val reference: TextureReference? = null,

        )

    /**
     * Represents the font metrics, which provide information about the font's vertical layout and spacing.
     */
    data class Metrics(

        /**
         * The recommended distance above the baseline for singled spaced text.
         */
        val ascent: Float,

        /**
         * The recommended distance below the baseline for singled spaced text.
         */
        val descent: Float,

        /**
         * The recommended additional space to add between lines of text.
         */
        val leading: Float,
    ) {

        val lineHeight
            // Ascent is negative (above the baseline) while descent is positive.
            get() = descent - ascent + leading

        val lineGap
            get() = leading
    }

    private companion object {
        const val GLYPH_PAGE_BITS = 8
        const val GLYPH_PAGE_SIZE = 1 shl GLYPH_PAGE_BITS
        const val GLYPH_PAGE_COUNT = 0x10000 / GLYPH_PAGE_SIZE
    }
}
