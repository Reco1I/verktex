package com.reco1l.verktex.ui.text

import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.*
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.localization.Localized
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.isThemed
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.px
import com.reco1l.verktex.fonts.Fonts
import com.reco1l.verktex.fonts.GlyphEffect
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.data.Color4
import kotlin.math.abs
import kotlin.math.max


// The key of the locale binding of a text.
private object TextLocaleBinding

inline fun Container.text(builder: Text.() -> Unit): Text {
    return Text().apply(builder).also(::plusAssign)
}

/**
 * A component that can handle text rendering with various font settings, alignment, wrapping, and
 * auto-scrolling capabilities.
 *
 * This class also allows to add leading and trailing icons to the text.
 *
 * It's white by default, as every component, so it takes the color of the containers it's in (see
 * `Component.color`): text that should be in the theme's color sets it, e.g.
 * `color = themed { palette.accent }`.
 */
open class Text : Canvas() {

    /**
     * The text to be displayed, without styles. Setting it replaces the [spannedText].
     *
     * A [Localized] text, such as a [com.reco1l.verktex.localization.LocalizedString], is shown in
     * the current locale and again whenever it changes. Reading it gives back the text as it was set.
     */
    var text: CharSequence
        get() = localizedText ?: spannedText.text
        set(value) {
            if (value is Localized) {
                localizedText = value
                locale.bind(TextLocaleBinding) { setPlainText(value.toString()) }
            } else {
                clearLocalizedText()
                setPlainText(value.toString())
            }
        }

    /**
     * The text to be displayed, made of spans with their own color, font and background, see
     * [spans] to build one.
     */
    var spannedText: SpannedText = SpannedText.Empty
        set(value) {
            clearLocalizedText()
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    // The text as set when it's localized, which the spanned text is resolved from.
    private var localizedText: Localized? = null


    private fun setPlainText(value: String) {
        if (spannedText.isPlain && spannedText.text == value) return
        val localized = localizedText
        spannedText = SpannedText.of(value)
        // Setting the spanned text clears it.
        localizedText = localized
    }

    private fun clearLocalizedText() {
        if (localizedText != null) {
            localizedText = null
            locale.unbind(TextLocaleBinding)
        }
    }


    //region Icons

    /**
     * The leading icon to be displayed before the text. If set to null, no leading icon will be displayed.
     */
    var leadingIcon: IconSource? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The trailing icon to be displayed after the text. If set to null, no trailing icon will be displayed.
     */
    var trailingIcon: IconSource? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The size of the leading and trailing icons, the font size when it's null.
     */
    var iconSize: Dimension.Fixed? by themeable(null) { invalidateMeasure() }

    var iconSpacing: Dimension.Fixed by themeable(0f.px) { invalidateMeasure() }

    /**
     * Whether the icons are centered in cells of the same width, [FIXED_ICON_WIDTH] times their size,
     * as Font Awesome's fixed width icons, so texts with different icons start at the same position.
     */
    var fixedWidthIcons = false
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    //endregion

    //region Font settings

    /**
     * The font family to use for this text.
     */
    var fontFamily: FontFamily = BuiltIn.Fonts.Default
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The font size to use for this text.
     */
    var fontSize: Dimension.Fixed by themeable(themed { typography.body.size }) { invalidateMeasure() }

    /**
     * The font weight to use for this text.
     */
    var fontWeight = Verktex.theme.typography.body.weight
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The font style to use for this text.
     */
    var fontStyle = Verktex.theme.typography.body.style
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The font settings for this text, represented as a [Theme.FontSettings] object.
     */
    var fontSettings
        get() = Theme.FontSettings(
            family = fontFamily.name,
            size = fontSize,
            weight = fontWeight,
            style = fontStyle
        )
        set(value) {
            if (value.isThemed) {
                // The size is themed on its own, so it can be themed differently after.
                fontSize = themed { value.resolve(this).size }
                theme.bind(FontSettingsBinding, { value.resolve(this) }) { applyFontSettings(it) }
            } else {
                theme.unbind(FontSettingsBinding)
                fontSize = value.size
                applyFontSettings(value)
            }
        }

    private fun applyFontSettings(value: Theme.FontSettings) {
        fontFamily = Fonts[value.family]
        fontWeight = value.weight
        fontStyle = value.style
    }

    private object FontSettingsBinding


    //endregion

    //region Text settings

    /**
     * The alignment of the text.
     */
    var alignment = Anchor.TopLeft

    /**
     * Whether to wrap text that exceeds the width of the component.
     */
    var wrapText = true
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The maximum number of lines to display. If the text exceeds this number, it will be truncated
     * and an ellipsis will be added.
     */
    var maxLines = Int.MAX_VALUE
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    //endregion

    //region Effects

    /**
     * The effects drawn under the glyphs, the first one lowest: shadows, outlines and glows, see
     * [TextEffect]. They're drawn around the glyphs without changing the measured size, so they go
     * past the bounds (give the text a padding for them to stay inside) and are cut by a clipping
     * ancestor. They follow the text's alpha, but overlapping copies show through each other while
     * the text is translucent.
     */
    var effects: List<TextEffect> = emptyList()

    /**
     * How opaque the [effects] are, multiplying their colors' alpha, e.g. to animate a glow.
     */
    var effectsAlpha = 1f

    /**
     * A vertical gradient filling the glyphs instead of their color, the text's or their span's. Null
     * to fill them with their color.
     */
    var fillGradient: TextGradient? = null

    //endregion

    //region Auto scroll

    /**
     * Which axes to scroll the text automatically when it overflows.
     */
    var autoScrollAxes = Axis.None
        set(value) {
            if (value == Axis.Both)
                throw IllegalArgumentException("Auto scroll cannot be enabled for both axes at the same time.")

            field = value
        }

    /**
     * The speed of the auto scroll animation in pixels per second.
     */
    var autoScrollSpeed = 15f

    /**
     * The time to wait before re-starting the auto scroll animation in seconds
     */
    var autoScrollTimeout = 3f


    private var scrollProgress = 0f
    private var timeoutProgress = 0f

    // Overflowing size along the auto scroll axis, updated when drawing.
    private var autoScrollDistance = 0f

    //endregion



    //region Measurement

    /**
     * A run of a span laid out on a line, drawn with a single font and color.
     */
    private class Fragment(
        val text: String,
        val font: Font,
        val color: Color4?,
        val backgroundColor: Color4?,
        val verticalAlign: SpanStyle.VerticalAlign,
        val x: Float,
        val width: Float,
        val icon: TextureIcon? = null,
        val iconHeight: Float = 0f,
    )

    /**
     * A laid out line, [ascent] is the distance from its top to the baseline shared by its text.
     */
    private class TextLine(
        val fragments: List<Fragment>,
        val width: Float,
        val height: Float,
        val ascent: Float,
    )

    /**
     * A span with its style resolved against this text's settings.
     */
    private class ResolvedSpan(
        val text: String,
        val font: Font,
        val color: Color4?,
        val backgroundColor: Color4?,
        val verticalAlign: SpanStyle.VerticalAlign,
        val spaceWidth: Float,
        val isSpace: Boolean,
        val icon: TextureIcon?,
        val iconHeight: Float,
    )

    private var lines = listOf<TextLine>()
        set(value) {
            field = value
            iconFragments = value.flatMap { line -> line.fragments.filter { it.icon != null } }
        }
    private var iconFragments = listOf<Fragment>()
    private var lineGap = 0f
    private var textHeight = 0f


    // The icons around the text are spans as well.
    private fun buildSpans(): List<Span> {
        val leadingIcon = leadingIcon
        val trailingIcon = trailingIcon

        if (leadingIcon == null && trailingIcon == null) {
            return spannedText.spans
        }

        return buildSpannedText {
            if (leadingIcon != null) {
                size(iconSize ?: fontSize) { fixedWidthIcon(leadingIcon) }
                space(iconSpacing)
            }
            +spannedText
            if (trailingIcon != null) {
                space(iconSpacing)
                size(iconSize ?: fontSize) { fixedWidthIcon(trailingIcon) }
            }
        }.spans
    }

    // With fixed width icons, the space the glyph leaves in its cell is split on both sides.
    private fun SpannedTextBuilder.fixedWidthIcon(icon: IconSource) {
        if (!fixedWidthIcons) {
            icon(icon)
            return
        }

        val iconSize = iconSize ?: fontSize
        val size = iconSize.toPixels()
        val advance = when (icon) {
            is GlyphIcon -> icon.getGlyph(iconSize, fontWeight, fontStyle).advance
            is TextureIcon -> icon.widthFor(size)
        }
        val margin = ((size * FIXED_ICON_WIDTH - advance) / 2f).coerceAtLeast(0f)

        space(margin.px)
        icon(icon)
        space(margin.px)
    }

    private fun resolve(span: Span): ResolvedSpan {
        val style = span.style
        val family = style.fontFamily ?: fontFamily

        return ResolvedSpan(
            text = span.text,
            font = family[style.fontSize ?: fontSize, style.fontWeight ?: fontWeight, style.fontStyle ?: fontStyle],
            color = style.color,
            backgroundColor = style.backgroundColor,
            verticalAlign = style.verticalAlign ?: SpanStyle.VerticalAlign.Baseline,
            spaceWidth = span.spaceWidth?.toPixels() ?: 0f,
            isSpace = span.spaceWidth != null,
            icon = span.icon,
            iconHeight = if (span.icon != null) (style.fontSize ?: fontSize).toPixels() else 0f,
        )
    }

    override fun onMeasure(
        parentConstraints: LayoutConstraints,
        contentConstraints: LayoutConstraints
    ): Vec2 {

        val baseFont = fontFamily[fontSize, fontWeight, fontStyle]
        val spans = buildSpans().map(::resolve)

        // Every code point is a cell, so lines can break anywhere across spans.
        val cellSpan = mutableListOf<Int>()
        val cellStart = mutableListOf<Int>()
        val cellEnd = mutableListOf<Int>()
        val cellAdvance = mutableListOf<Float>()
        // Kerning with the previous cell of the same span, ignored at the start of a line.
        val cellKerning = mutableListOf<Float>()
        val cellKind = mutableListOf<Int>()

        spans.forEachIndexed { spanIndex, span ->
            if (span.isSpace || span.icon != null) {
                cellSpan += spanIndex; cellStart += 0; cellEnd += 0
                cellAdvance += span.icon?.widthFor(span.iconHeight) ?: span.spaceWidth; cellKerning += 0f; cellKind += CELL_TEXT
                return@forEachIndexed
            }

            var charIndex = 0
            var previousCodePoint = -1

            while (charIndex < span.text.length) {
                val codePoint = span.text.codePointAt(charIndex)
                val charCount = charCountOf(codePoint)

                cellSpan += spanIndex
                cellStart += charIndex
                cellEnd += charIndex + charCount

                if (codePoint == '\n'.code) {
                    cellAdvance += 0f; cellKerning += 0f; cellKind += CELL_NEWLINE
                    previousCodePoint = -1
                } else {
                    cellAdvance += span.font[codePoint].advance
                    cellKerning += if (previousCodePoint != -1) span.font.getKerning(previousCodePoint, codePoint) else 0f
                    cellKind += if (codePoint == ' '.code) CELL_SPACE else CELL_TEXT
                    previousCodePoint = codePoint
                }

                charIndex += charCount
            }
        }

        val cellCount = cellSpan.size
        val maxWidth = if (wrapText && width is Dimension.ConstraintDriven) contentConstraints.availableWidth else Float.POSITIVE_INFINITY

        // Breaks into lines of cells, [start, end) each, at spaces when possible.
        val lineRanges = mutableListOf<IntArray>()
        var lineStart = 0
        var lineWidth = 0f
        var lastSpace = -1
        var index = 0

        while (index < cellCount) {
            if (cellKind[index] == CELL_NEWLINE) {
                lineRanges += intArrayOf(lineStart, index)
                lineStart = index + 1
                lineWidth = 0f
                lastSpace = -1
                index++
                continue
            }

            if (cellKind[index] == CELL_SPACE) {
                lastSpace = index
            }

            val kerning = if (index > lineStart && cellSpan[index] == cellSpan[index - 1]) cellKerning[index] else 0f
            val newWidth = lineWidth + kerning + cellAdvance[index]

            // The tolerance absorbs float error: a container wrapping this text gives back its width
            // after adding and removing its padding, which can come out slightly smaller.
            if (newWidth > maxWidth + LINE_BREAK_TOLERANCE && index > lineStart) {
                if (lastSpace > lineStart) {
                    // The space itself is dropped.
                    lineRanges += intArrayOf(lineStart, lastSpace)
                    lineStart = lastSpace + 1
                } else {
                    lineRanges += intArrayOf(lineStart, index)
                    lineStart = index
                }
                index = lineStart
                lineWidth = 0f
                lastSpace = -1
                continue
            }

            lineWidth = newWidth
            index++
        }
        lineRanges += intArrayOf(lineStart, cellCount)

        fun buildLine(start: Int, end: Int, ellipsis: Boolean): TextLine {
            val fragments = mutableListOf<Fragment>()
            var x = 0f
            var cell = start

            while (cell < end) {
                val spanIndex = cellSpan[cell]
                val span = spans[spanIndex]
                val fragmentStart = cell
                var width = 0f

                while (cell < end && cellSpan[cell] == spanIndex) {
                    if (cell > fragmentStart) width += cellKerning[cell]
                    width += cellAdvance[cell]
                    cell++
                }

                val text = if (span.isSpace || span.icon != null) "" else span.text.substring(cellStart[fragmentStart], cellEnd[cell - 1])
                fragments += Fragment(text, span.font, span.color, span.backgroundColor, span.verticalAlign, x, width, span.icon, span.iconHeight)
                x += width
            }

            if (ellipsis) {
                // Truncated lines end with an ellipsis in the style of their last text.
                val last = fragments.lastOrNull { it.text.isNotEmpty() && it.verticalAlign == SpanStyle.VerticalAlign.Baseline }
                val font = last?.font ?: baseFont
                val dots = "..."
                val dotsWidth = dots.sumOf { font[it.code].advance.toDouble() }.toFloat()

                fragments += Fragment(dots, font, last?.color, last?.backgroundColor, SpanStyle.VerticalAlign.Baseline, x, dotsWidth)
                x += dotsWidth
            }

            // Text shares a baseline, so the line fits the tallest ascent and descent. Centered
            // spans only need the line to be as tall as them.
            var ascent = 0f
            var descent = 0f
            var centeredHeight = 0f
            var hasBaselineText = false

            for (fragment in fragments) {
                centeredHeight = max(centeredHeight, fragment.iconHeight)

                if (fragment.text.isEmpty()) continue
                val metrics = fragment.font.metrics

                if (fragment.verticalAlign == SpanStyle.VerticalAlign.Center) {
                    centeredHeight = max(centeredHeight, metrics.lineHeight)
                } else {
                    hasBaselineText = true
                    ascent = max(ascent, -metrics.ascent)
                    descent = max(descent, metrics.lineHeight + metrics.ascent)
                }
            }

            if (!hasBaselineText) {
                ascent = -baseFont.metrics.ascent
                descent = baseFont.metrics.lineHeight + baseFont.metrics.ascent
            }

            val height = max(ascent + descent, centeredHeight)
            // Centered spans taller than the text push it down to stay centered too.
            val textOffset = (height - (ascent + descent)) / 2f

            return TextLine(fragments, x, height, ascent + textOffset)
        }

        val truncated = lineRanges.size > maxLines
        val visibleRanges = if (truncated) lineRanges.take(maxLines) else lineRanges

        lines = visibleRanges.mapIndexed { i, range ->
            var end = range[1]
            val ellipsis = truncated && i == visibleRanges.lastIndex

            // Trailing spaces before the ellipsis are dropped.
            if (ellipsis) {
                while (end > range[0] && cellKind[end - 1] == CELL_SPACE) end--
            }
            buildLine(range[0], end, ellipsis)
        }

        lineGap = baseFont.metrics.lineGap
        textHeight = lines.sumOf { it.height.toDouble() }.toFloat() + lineGap * (lines.size - 1).coerceAtLeast(0)

        val measuredSize = Vec2(
            x = lines.maxOfOrNull { it.width } ?: 0f,
            y = textHeight
        )

        return parentConstraints.constrain(measuredSize.expand(measurePadding))
    }

    //endregion

    //region Draw & Update

    // The lines fit, and nothing is drawn around them.
    override fun needsClipping(): Boolean {
        val width = bounds.width - layoutPadding.x - layoutPadding.z
        val height = bounds.height - layoutPadding.y - layoutPadding.w

        return effects.isNotEmpty() || textHeight > height + CLIP_TOLERANCE || lines.any { it.width > width + CLIP_TOLERANCE }
    }

    override fun onDraw(renderer: Renderer) {

        if (lines.isEmpty()) {
            return
        }

        val contentLeft = layoutPadding.x
        val contentTop = layoutPadding.y
        val contentWidth = bounds.width - contentLeft - layoutPadding.z
        val contentHeight = bounds.height - contentTop - layoutPadding.w

        val offset = if (autoScrollAxes != Axis.None) {
            val scrollableSize = when (autoScrollAxes) {
                Axis.X -> (lines.maxOfOrNull { it.width } ?: 0f) - contentWidth
                Axis.Y -> textHeight - contentHeight
                else -> 0f
            }
            autoScrollDistance = scrollableSize.coerceAtLeast(0f)
            autoScrollDistance * scrollProgress
        } else {
            0f
        }

        val offsetX = if (autoScrollAxes == Axis.X) offset else 0f
        val offsetY = if (autoScrollAxes == Axis.Y) offset else 0f

        val left = contentLeft - offsetX
        val top = contentTop + (contentHeight - textHeight) * alignment.y - offsetY

        // Every background first, then every effect and the glyphs over them, so the effects of a
        // fragment never cover the glyphs of another.
        forEachFragment(left, top, contentWidth) { fragment, x, lineY, lineHeight, _ ->
            if (fragment.backgroundColor != null) {
                renderer.drawRect(x, lineY, fragment.width, lineHeight, fragment.backgroundColor)
            }
        }

        if (effectsAlpha > 0f) {
            for (effect in effects) {
                drawEffect(renderer, effect, left, top, contentWidth)
            }
        }

        val gradient = fillGradient

        forEachFragment(left, top, contentWidth) { fragment, x, lineY, lineHeight, y ->
            if (fragment.text.isNotEmpty()) {
                // A gradient and a fragment's own color have an alpha, the text's color doesn't.
                val fragmentColor = gradient?.top ?: fragment.color
                if (fragmentColor != null) {
                    renderer.drawText(fragment.text, fragment.font, x, y, fragmentColor, gradient?.bottom)
                } else {
                    renderer.drawText(fragment.text, fragment.font, x, y, color)
                }
            } else {
                val region = fragment.icon?.texture?.region
                if (region != null) {
                    val iconY = lineY + (lineHeight - fragment.iconHeight) / 2f
                    val iconColor = fragment.color
                    if (iconColor != null) {
                        renderer.drawTexture(region, x, iconY, fragment.width, fragment.iconHeight, iconColor)
                    } else {
                        renderer.drawTexture(region, x, iconY, fragment.width, fragment.iconHeight, color)
                    }
                }
            }
        }
    }

    /**
     * Calls [block] with each fragment, where it's drawn ([x], and [y], where the renderer is given
     * its text), and its line's top and height, for the text laid out from [left] and [top].
     */
    private inline fun forEachFragment(
        left: Float,
        top: Float,
        contentWidth: Float,
        block: (fragment: Fragment, x: Float, lineY: Float, lineHeight: Float, y: Float) -> Unit
    ) {
        var lineY = top

        for (line in lines) {
            val lineX = left + (contentWidth - line.width) * alignment.x

            for (fragment in line.fragments) {
                val metrics = fragment.font.metrics

                val y = when (fragment.verticalAlign) {
                    SpanStyle.VerticalAlign.Center -> lineY + (line.height - metrics.lineHeight) / 2f
                    // The renderer places the baseline at y minus the ascent (which is negative).
                    SpanStyle.VerticalAlign.Baseline -> lineY + line.ascent + metrics.ascent
                }

                block(fragment, lineX + fragment.x, lineY, line.height, y)
            }

            lineY += line.height + lineGap
        }
    }

    /**
     * Draws the glyphs of every fragment changed by [effect] (as they are without one) in [color],
     * moved by [dx] and [dy].
     */
    private fun drawCopy(renderer: Renderer, effect: GlyphEffect?, color: Color4, dx: Float, dy: Float, left: Float, top: Float, contentWidth: Float) {
        forEachFragment(left, top, contentWidth) { fragment, x, _, _, y ->
            if (fragment.text.isNotEmpty()) {
                val font = if (effect != null) fragment.font.withEffect(effect) else fragment.font
                renderer.drawText(fragment.text, font, x + dx, y + dy, color)
            }
        }
    }

    // Each effect is one copy of the text, in a font whose glyphs were changed once, see Font.withEffect.
    private fun drawEffect(renderer: Renderer, effect: TextEffect, left: Float, top: Float, contentWidth: Float) {
        when (effect) {
            is TextEffect.Shadow -> {
                val softness = effect.softness.toPixels()
                val color = effect.color.alpha(effect.color.alpha * effectsAlpha)
                val blur = if (softness > 0f) GlyphEffect.blur(softness) else null

                drawCopy(renderer, blur, color, effect.offsetX.toPixels(), effect.offsetY.toPixels(), left, top, contentWidth)
            }

            is TextEffect.Outline -> {
                val width = effect.width.toPixels()
                if (width <= 0f) return

                drawCopy(renderer, GlyphEffect.dilate(width), effect.color.alpha(effect.color.alpha * effectsAlpha), 0f, 0f, left, top, contentWidth)
            }

            is TextEffect.Glow -> {
                val radius = effect.radius.toPixels()
                if (radius <= 0f) return

                // Strong near the glyphs, where a plain blur is half as opaque as them.
                val blur = GlyphEffect.blur(radius, GLOW_GAIN * effect.intensity)
                drawCopy(renderer, blur, effect.color.alpha(effect.color.alpha * effectsAlpha), 0f, 0f, left, top, contentWidth)
            }
        }
    }

    // The image of an icon's region may have changed, or have been loaded, since the text was measured with it.
    private fun isAnyIconResized() = iconFragments.any { abs(it.icon!!.widthFor(it.iconHeight) - it.width) > ICON_WIDTH_TOLERANCE }

    override fun onUpdate(clock: FrameClock) {

        if (iconFragments.isNotEmpty() && isAnyIconResized()) {
            invalidateMeasure()
        }

        // Waits at the start, scrolls to the end, waits there and starts over.
        if (autoScrollAxes != Axis.None && autoScrollDistance > 0f) {
            when {
                timeoutProgress < 1f -> {
                    timeoutProgress += clock.elapsedFrameTime / autoScrollTimeout
                }
                scrollProgress < 1f -> {
                    scrollProgress = (scrollProgress + autoScrollSpeed * clock.elapsedFrameTime / autoScrollDistance).coerceAtMost(1f)
                    if (scrollProgress == 1f) {
                        timeoutProgress = 0f
                    }
                }
                else -> {
                    scrollProgress = 0f
                    timeoutProgress = 0f
                }
            }
        }

        super.onUpdate(clock)
    }

    //endregion

    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Text") {
            text("Text", text)
            add("Font family", fontFamily.name)
            add("Font size", fontSize)
            add("Font weight", fontWeight)
            add("Font style", fontStyle)
            anchor("Alignment", alignment)
            add("Wrap", wrapText)
            if (maxLines != Int.MAX_VALUE) add("Max lines", maxLines)
            add("Lines", lines.size)
            if (effects.isNotEmpty()) add("Effects", effects.size)
        }
    }

    override fun collectDrawnTextures(out: MutableCollection<Texture>) {
        super.collectDrawnTextures(out)
        for (line in lines) {
            for (fragment in line.fragments) {
                val icon = fragment.icon
                if (icon != null) {
                    icon.texture.region?.let { out += it.texture }
                    continue
                }
                out += fragment.font.pages
                if (effects.isNotEmpty()) {
                    for (effectFont in fragment.font.effectFonts()) out += effectFont.pages
                }
            }
        }
    }
}

// The width of a fixed width icon's cell, relative to the font size (Font Awesome's `fa-fw`).
private const val FIXED_ICON_WIDTH = 1.25f

private const val CELL_TEXT = 0
private const val CELL_SPACE = 1
private const val CELL_NEWLINE = 2

// How far, in pixels, a line can go past the available width before it breaks.
private const val LINE_BREAK_TOLERANCE = 0.01f

// The rounding of a fragment's width, taken from where it starts and ends.
private const val ICON_WIDTH_TOLERANCE = 0.01f

// How much a glow multiplies the coverage of the blurred glyphs.
private const val GLOW_GAIN = 2f

fun faRegularIcon(code: Int) = GlyphIcon(code, BuiltIn.Fonts.FontAwesomeIconRegular)
fun faSolidIcon(code: Int) = GlyphIcon(code, BuiltIn.Fonts.FontAwesomeIconSolid)
fun faBrandsIcon(code: Int) = GlyphIcon(code, BuiltIn.Fonts.FontAwesomeIconBrands)

// How much, in pixels, a text can pass its bounds without being clipped: what rounding its size leaves.
private const val CLIP_TOLERANCE = 0.5f
