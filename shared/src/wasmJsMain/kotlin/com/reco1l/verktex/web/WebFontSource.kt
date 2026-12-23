package com.reco1l.verktex.web

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.fonts.GlyphCoverage
import com.reco1l.verktex.graphics.JsPixelBuffer
import com.reco1l.verktex.graphics.Texture
import org.khronos.webgl.Uint8Array
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * A [FontFamily.Source] drawn by the browser on a 2D canvas: a font file registered as a `FontFace`,
 * or a family the page already has (e.g. `system-ui` for the system font).
 *
 * The browser draws every [Font.Weight] of a variable font on its `wght` axis, and synthesises a bold
 * or a slant for a font without them, as the other platforms do. The metrics are the font's `hhea`
 * ones, as on Android and desktop, when they can be read from the file.
 */
class WebFontSource private constructor(
    private val cssFamily: String,
    private val hhea: HorizontalMetrics?,
) : FontFamily.Source {

    override fun onCreateFont(descriptor: Font.Descriptor): Font {
        val size = descriptor.size.toPixels()
        val style = when (descriptor.style) {
            Font.Style.Normal -> "normal"
            Font.Style.Italic -> "italic"
            Font.Style.Oblique -> "oblique"
        }
        val cssFont = "$style ${descriptor.weight.value} ${size}px $cssFamily"

        val metrics = if (hhea != null) {
            val scale = size / hhea.unitsPerEm
            Font.Metrics(ascent = -hhea.ascent * scale, descent = -hhea.descent * scale, leading = hhea.lineGap * scale)
        } else {
            val measured = measureFontBox(cssFont)
            Font.Metrics(ascent = -measured.ascent.toFloat(), descent = measured.descent.toFloat(), leading = 0f)
        }

        val pageSize = min(PAGE_SIZE, Verktex.graphics.device.capabilities.maxTextureSize)
        return WebFont(descriptor, metrics, cssFont, pageSize)
    }


    private class WebFont(
        override val descriptor: Font.Descriptor,
        override val metrics: Metrics,
        private val cssFont: String,
        private val pageSize: Float,
    ) : Font() {

        // Off as on Android and desktop, so text is laid out the same everywhere.
        override val isKerningSupported = false

        override fun getKerning(first: Int, second: Int) = 0f

        override fun onCreatePage(): Texture = Verktex.graphics.createTexture(pageSize, pageSize)

        override fun onCreateGlyph(codePoint: Int): Glyph {
            val glyph = rasterizeGlyph(cssFont, codePoint.toCodePointString(), BORDER)
            val advance = glyph.advance.toFloat()

            if (glyph.width <= 0 || glyph.height <= 0) {
                return Glyph(codePoint = codePoint, advance = advance)
            }

            val source = object : Texture.Source {
                override val width = glyph.width.toFloat()
                override val height = glyph.height.toFloat()
                private val pixels = glyph.pixels

                override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) {
                    target.write(x, y, glyph.width, glyph.height, JsPixelBuffer(pixels))
                }
            }

            // The bitmap already has its transparent border, see BORDER.
            return Glyph(
                codePoint = codePoint,
                advance = advance,
                width = glyph.width.toFloat(),
                height = glyph.height.toFloat(),
                bearingX = (glyph.left - BORDER).toFloat(),
                bearingY = (glyph.top - BORDER).toFloat(),
                reference = addGlyphSource(source),
            )
        }

        override fun createCoverage(codePoint: Int): GlyphCoverage? {
            val glyph = rasterizeGlyph(cssFont, codePoint.toCodePointString(), 0)
            if (glyph.width <= 0 || glyph.height <= 0) return null
            return GlyphCoverage(glyph.width, glyph.height, glyph.left, glyph.top, alphaOf(glyph.pixels).toByteArray())
        }
    }


    /**
     * The `hhea` metrics of a font, in its units.
     */
    private class HorizontalMetrics(val unitsPerEm: Int, val ascent: Int, val descent: Int, val lineGap: Int)


    companion object {

        // As the other platforms' font pages.
        private const val PAGE_SIZE = 1024f

        // The transparent pixels around every glyph, so linear filtering never reads the next glyph of
        // the atlas, as on desktop.
        private const val BORDER = 1

        private var registeredFonts = 0

        /**
         * Registers the font file [data] with the page, or returns null when it's not a TrueType or
         * OpenType font. Its glyphs can be drawn once [awaitFonts] says the page loaded it.
         */
        fun create(data: ByteArray): WebFontSource? {
            val hhea = readHorizontalMetrics(data)
            if (hhea == null && !isFontCollection(data)) return null

            val name = "verktex-font-${registeredFonts++}"
            registerFontFace(name, data.toUint8Array())
            return WebFontSource("\"$name\"", hhea)
        }

        /**
         * A source over a family the browser already has, [family] or its system font.
         */
        fun system(family: String?): WebFontSource {
            return WebFontSource(family?.let { "\"$it\", system-ui" } ?: "system-ui, sans-serif", null)
        }

        /**
         * Calls [onLoaded] once the page loaded every font registered so far.
         */
        fun awaitFonts(onLoaded: () -> Unit) = awaitFontsJs(onLoaded)


        private fun isFontCollection(data: ByteArray) =
            data.size >= 4 && data[0] == 't'.code.toByte() && data[1] == 't'.code.toByte() && data[2] == 'c'.code.toByte() && data[3] == 'f'.code.toByte()

        // The head and hhea tables of a TrueType or OpenType font.
        private fun readHorizontalMetrics(data: ByteArray): HorizontalMetrics? {
            fun u8(i: Int) = data[i].toInt() and 0xFF
            fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
            fun s16(i: Int) = u16(i).toShort().toInt()
            fun u32(i: Int) = (u16(i) shl 16) or u16(i + 2)

            return try {
                val version = u32(0)
                // TrueType (1.0 or 'true') and OpenType with CFF outlines ('OTTO').
                if (version != 0x00010000 && version != 0x74727565 && version != 0x4F54544F) return null

                var head = -1
                var hhea = -1
                for (table in 0 until u16(4)) {
                    val record = 12 + table * 16
                    when (u32(record)) {
                        0x68656164 -> head = u32(record + 8)
                        0x68686561 -> hhea = u32(record + 8)
                    }
                }
                if (head < 0 || hhea < 0) return null

                HorizontalMetrics(unitsPerEm = u16(head + 18), ascent = s16(hhea + 4), descent = s16(hhea + 6), lineGap = s16(hhea + 8))
                    .takeIf { it.unitsPerEm > 0 }
            } catch (_: IndexOutOfBoundsException) {
                null
            }
        }
    }
}


private fun Int.toCodePointString(): String = if (this < 0x10000) {
    this.toChar().toString()
} else {
    val offset = this - 0x10000
    charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
}


private external interface FontBox : JsAny {
    val ascent: Double
    val descent: Double
}

private external interface RasterizedGlyph : JsAny {
    val advance: Double
    val left: Int
    val top: Int
    val width: Int
    val height: Int
    val pixels: Uint8Array
}

// A variable font takes every weight on its axis, and synthesis fills in what a static one lacks.
private fun registerFontFace(name: String, data: Uint8Array): Unit = js("""{
    const face = new FontFace(name, data, { weight: '1 1000' });
    document.fonts.add(face);
    face.load().catch(error => console.error('Couldn\'t load the font ' + name + ': ' + error));
}""")

private fun awaitFontsJs(onLoaded: () -> Unit): Unit = js("document.fonts.ready.then(() => onLoaded())")

private fun measureFontBox(font: String): FontBox = js("""{
    const context = (globalThis.__verktexMeasure ??= new OffscreenCanvas(1, 1).getContext('2d'));
    context.font = font;
    const metrics = context.measureText('Hg');
    return { ascent: metrics.fontBoundingBoxAscent, descent: metrics.fontBoundingBoxDescent };
}""")

// The glyph drawn white, premultiplied as textures are, inside a transparent border. Its box is the
// pixels its outline covers around the pen position: above the baseline (top) is negative.
private fun rasterizeGlyph(font: String, text: String, border: Int): RasterizedGlyph = js("""{
    const canvas = (globalThis.__verktexGlyphs ??= new OffscreenCanvas(64, 64));
    const context = canvas.getContext('2d', { willReadFrequently: true });
    context.font = font;
    const metrics = context.measureText(text);
    const left = Math.floor(-metrics.actualBoundingBoxLeft);
    const top = Math.floor(-metrics.actualBoundingBoxAscent);
    const right = Math.ceil(metrics.actualBoundingBoxRight);
    const bottom = Math.ceil(metrics.actualBoundingBoxDescent);
    const width = right - left, height = bottom - top;
    if (!(width > 0 && height > 0)) {
        return { advance: metrics.width, left: 0, top: 0, width: 0, height: 0, pixels: new Uint8Array(0) };
    }
    const outerWidth = width + 2 * border, outerHeight = height + 2 * border;
    if (canvas.width < outerWidth || canvas.height < outerHeight) {
        canvas.width = Math.max(canvas.width, outerWidth);
        canvas.height = Math.max(canvas.height, outerHeight);
    }
    context.clearRect(0, 0, outerWidth, outerHeight);
    context.font = font;
    context.fillStyle = '#fff';
    context.textBaseline = 'alphabetic';
    context.fillText(text, border - left, border - top);
    const data = context.getImageData(0, 0, outerWidth, outerHeight).data;
    for (let i = 0; i < data.length; i += 4) {
        const a = data[i + 3];
        data[i] = a; data[i + 1] = a; data[i + 2] = a;
    }
    return { advance: metrics.width, left: left, top: top, width: outerWidth, height: outerHeight, pixels: new Uint8Array(data.buffer) };
}""")

private fun alphaOf(pixels: Uint8Array): Uint8Array = js("""{
    const alpha = new Uint8Array(pixels.length / 4);
    for (let i = 0; i < alpha.length; i++) alpha[i] = pixels[i * 4 + 3];
    return alpha;
}""")
