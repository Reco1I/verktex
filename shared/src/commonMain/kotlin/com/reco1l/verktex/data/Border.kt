package com.reco1l.verktex.data

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.ThemeDependent
import com.reco1l.verktex.ui.isThemed
import com.reco1l.verktex.ui.themed

fun fadingBorder(
    width: Dimension.Fixed,
    top: Color4? = null,
    right: Color4? = null,
    bottom: Color4? = null,
    left: Color4? = null
) = Border(width, top, right, bottom, left)


/**
 * A border drawn along the inner edge of a component, following its shape.
 *
 * Each side has its own color, which defaults to the one given as `color`: `Border(width, color)`
 * is a border of a single color. A side whose color is null has none of its own and fades between
 * the sides next to it: with no color on the left and the right, the whole border fades from the
 * [top] color to the [bottom] one (e.g. a bezel lighter on top and darker at the bottom, as
 * `Border(width, top = light, bottom = dark)`), and likewise from [left] to [right]. Sides with
 * colors meet on the diagonals from the corners.
 *
 * The border can be taken from the theme with `themed { cardStyle.elevation.border }`, see [Themed].
 */
open class Border(

    /**
     * The width of the border, the same on every side.
     */
    open val width: Dimension.Fixed,

    /**
     * The color of the top side, or null to fade between the left and right ones.
     */
    open val top: Color4? = Color4.Transparent,

    /**
     * The color of the right side, or null to fade between the top and bottom ones.
     */
    open val right: Color4? = Color4.Transparent,

    /**
     * The color of the bottom side, or null to fade between the left and right ones.
     */
    open val bottom: Color4? = Color4.Transparent,

    /**
     * The color of the left side, or null to fade between the top and bottom ones.
     */
    open val left: Color4? = Color4.Transparent,

    /**
     * How the border is blended with what's behind, the component's background included, e.g.
     * [BlendMode.Additive] for one adding light.
     */
    open val blendMode: BlendMode = BlendMode.Alpha,

) : ThemeDependent<Border> {

    /**
     * An opaque border of [color] on every side, which stays [themed] if it is.
     */
    constructor(width: Dimension.Fixed, color: Color3, blendMode: BlendMode = BlendMode.Alpha) : this(width, color.alpha(1f), blendMode)

    /**
     * A border of [color] on every side.
     */
    constructor(width: Dimension.Fixed, color: Color4, blendMode: BlendMode = BlendMode.Alpha) : this(width, color, color, color, color, blendMode)


    /**
     * The color of the border, the one of the top side.
     */
    val color: Color4
        get() = top ?: left ?: right ?: bottom ?: Color4.Transparent


    /**
     * Whether the border is visible at all.
     */
    val isVisible: Boolean
        get() = width.value > 0f && (isVisible(top) || isVisible(right) || isVisible(bottom) || isVisible(left))

    private fun isVisible(color: Color4?) = color != null && color.alpha > 0f


    /**
     * This border with every side of the given [color].
     */
    open fun withColor(color: Color4): Border = Border(width, color, blendMode)

    /**
     * This border with the given [width].
     */
    open fun withWidth(width: Dimension.Fixed): Border = Border(width, top, right, bottom, left, blendMode)


    override val isThemed: Boolean
        get() = width.isThemed || top.isThemed || right.isThemed || bottom.isThemed || left.isThemed

    override fun resolve(theme: Theme): Border {
        if (!isThemed) return this
        return Border(
            width.resolve(theme),
            top = top?.resolve(theme),
            right = right?.resolve(theme),
            bottom = bottom?.resolve(theme),
            left = left?.resolve(theme),
            blendMode = blendMode,
        )
    }


    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is Border && other !is Themed && this !is Themed
            && width == other.width
            && top == other.top
            && right == other.right
            && bottom == other.bottom
            && left == other.left
            && blendMode == other.blendMode
    }

    override fun hashCode(): Int {
        var result = width.hashCode()
        result = 31 * result + top.hashCode()
        result = 31 * result + right.hashCode()
        result = 31 * result + bottom.hashCode()
        result = 31 * result + left.hashCode()
        result = 31 * result + blendMode.hashCode()
        return result
    }

    override fun toString() = "Border(width=$width, top=$top, right=$right, bottom=$bottom, left=$left)"


    /**
     * A border taken from the theme, see [themed]. Themeable properties resolve it with the theme of
     * their component, elsewhere its values are the ones in [Verktex.theme].
     */
    class Themed(val block: Theme.() -> Border) : Border(0f.px) {

        override val width get() = Verktex.theme.block().width
        override val top get() = Verktex.theme.block().top
        override val right get() = Verktex.theme.block().right
        override val bottom get() = Verktex.theme.block().bottom
        override val left get() = Verktex.theme.block().left
        override val blendMode get() = Verktex.theme.block().blendMode

        override val isThemed get() = true

        override fun resolve(theme: Theme): Border = theme.block().resolve(theme)

        // Kept themed: the color or width replaces the one of the theme's border.
        override fun withColor(color: Color4): Border = Themed { block().withColor(color) }

        override fun withWidth(width: Dimension.Fixed): Border = Themed { block().withWidth(width) }

        override fun equals(other: Any?) = this === other || other is Themed && block == other.block

        override fun hashCode() = block.hashCode()

        override fun toString() = "Themed(${Verktex.theme.block()})"
    }


    companion object {
        val None = Border(0f.px, Color4.Transparent)
    }
}
