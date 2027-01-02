package com.reco1l.verktex.android

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.FontFamily
import kotlin.math.min

/**
 * An implementation of [FontFamily.Source] that creates [Font] instances using Android's [Typeface].
 *
 * A variable font with a `wght` axis (API 26 and up) draws every [Font.Weight] on that axis. Other
 * fonts pick the closest weight of their family, which Android fakes when the family has no
 * bold enough one.
 *
 * The axis is never set through `Paint.setFontVariationSettings`: it applies to every font the typeface
 * falls back to as well, the system's, which are all made again, and crashes natively on devices where one of them
 * can't be (e.g. a Galaxy A05s with Android 15).
 *
 * @param createWeight Makes the typeface of a weight of a variable font, with the axis set on that font alone, or
 * null if it can't. Not given for the other fonts.
 */
class AndroidFontSource(
    private val baseTypeface: Typeface,
    private val createWeight: ((Font.Weight) -> Typeface?)? = null,
) : FontFamily.Source {

    private val paint = Paint().apply {
        typeface = baseTypeface
        isAntiAlias = true
    }

    // The typefaces of a variable font, each used in every size.
    private val weights = mutableMapOf<Font.Weight, Typeface>()


    override fun onCreateFont(descriptor: Font.Descriptor): Font {

        val isItalic = descriptor.style == Font.Style.Italic

        val typeface = when {
            // The axis gives the weight: asking Typeface for one would fake a bold over it.
            createWeight != null -> {
                val typeface = weights.getOrPut(descriptor.weight) { createWeight(descriptor.weight) ?: baseTypeface }
                if (isItalic) Typeface.create(typeface, Typeface.ITALIC) else typeface
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                Typeface.create(baseTypeface, descriptor.weight.toAndroidTypefaceWeight(), isItalic)

            else -> {
                Logger.w(
                    "AndroidFontSource",
                    "Typeface weight is not supported on this Android version. Using default weight."
                )
                Typeface.create(baseTypeface, descriptor.style.toAndroidTypefaceStyle(descriptor.weight))
            }
        }

        paint.typeface = typeface
        paint.textSize = descriptor.size.toPixels()
        // Oblique is a skew, as Typeface has no oblique style.
        paint.textSkewX = if (descriptor.style == Font.Style.Oblique) OBLIQUE_SKEW else 0f

        val androidMetrics = paint.fontMetrics
        val metrics = Font.Metrics(
            ascent = androidMetrics.ascent,
            descent = androidMetrics.descent,
            leading = androidMetrics.leading,
        )

        // Pages are created as the font needs them, every page of this size.
        val pageSize = min(PAGE_SIZE, Verktex.graphics.device.capabilities.maxTextureSize)

        return AndroidFont(typeface, descriptor, metrics, pageSize)
    }


    companion object {

        /**
         * The width and height of a glyph atlas page. Each font variant (size, weight, style) has its
         * own pages and a page is only allocated once a glyph needs it, so this is kept small.
         */
        private const val PAGE_SIZE = 1024f

        internal const val OBLIQUE_SKEW = -0.25f
    }

}
