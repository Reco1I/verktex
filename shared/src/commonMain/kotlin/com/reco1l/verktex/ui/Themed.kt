@file:OptIn(ExperimentalTypeInference::class)

package com.reco1l.verktex.ui

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Shadow
import kotlin.experimental.ExperimentalTypeInference
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * A value that can depend on a [Theme], such as a [themed] dimension or color, or a value made of
 * them like a padding.
 *
 * Themeable properties of a component (see [Component.themeable]) resolve these values with the
 * component's theme, and again whenever it changes.
 */
interface ThemeDependent<out T> {

    /**
     * Whether this value depends on the theme, i.e. it's or contains a [themed] value.
     */
    val isThemed: Boolean

    /**
     * Resolves this value with the given theme into one that doesn't depend on it.
     */
    fun resolve(theme: Theme): T
}

/**
 * Something applied with a theme, then again whenever the theme of its component changes.
 */
fun interface ThemeBinding {
    fun apply(theme: Theme)
}


/**
 * A dimension taken from the theme, e.g. `height = themed { buttonStyle.medium.height }`. Inside
 * the block, `this` is the theme of the component it's assigned to.
 *
 * Used outside a themeable property it resolves with [Verktex.theme].
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Dimension.Fixed): Dimension.Fixed = Dimension.Fixed.Themed(block)

/**
 * A color taken from the theme, e.g. `color = themed { palette.accent }`. Inside the block, `this`
 * is the theme of the component it's assigned to.
 *
 * Used outside a themeable property it takes the channels of the color in [Verktex.theme] when
 * created.
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Color3): Color3 = ThemedColor3(block)

/**
 * A color with an alpha taken from the theme, e.g. `background = Background.Color(themed { palette.surface.alpha(0.5f) })`.
 * Inside the block, `this` is the theme of the component it's assigned to.
 *
 * Used outside a themeable property it takes the channels of the color in [Verktex.theme] when
 * created.
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Color4): Color4 = ThemedColor4(block)

/**
 * Font settings taken from the theme, e.g. `fontSettings = themed { typography.caption }`. Inside
 * the block, `this` is the theme of the component it's assigned to.
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Theme.FontSettings): Theme.FontSettings = ThemedFontSettings(block)


/**
 * A padding taken from the theme, e.g. `padding = themed { badgeStyle.medium.padding }`, made of
 * [themed] dimensions.
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Padding): Padding = Padding(
    left = themed { block().left },
    top = themed { block().top },
    right = themed { block().right },
    bottom = themed { block().bottom },
)

/**
 * A border taken from the theme, e.g. `border = themed { cardStyle.elevation.border }`, see
 * [Border.Themed].
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Border): Border = Border.Themed(block)

/**
 * A background taken from the theme, e.g. `background = themed { Background.Color(palette.surface) }`,
 * see [Background.Themed].
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Background): Background = Background.Themed(block)

/**
 * A corner radius taken from the theme, e.g. `radius = themed { CornerRadius(radius.md) }`, see
 * [CornerRadius.Themed].
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> CornerRadius): CornerRadius = CornerRadius.Themed(block)

/**
 * A shadow taken from the theme, made of [themed] dimensions and colors. Whether it's a cutout and its
 * blend mode are taken from [Verktex.theme] when created.
 */
@OverloadResolutionByLambdaReturnType
fun themed(block: Theme.() -> Shadow): Shadow = Shadow(
    color = themed { block().color },
    offsetY = themed { block().offsetY },
    blur = themed { block().blur },
    cutout = Verktex.theme.block().cutout,
    blendMode = Verktex.theme.block().blendMode,
)


/**
 * Resolves [value] with [theme] if it depends on it, otherwise returns it as is.
 */
@Suppress("UNCHECKED_CAST")
fun <T> resolveThemed(value: T, theme: Theme): T {
    return if (value is ThemeDependent<*> && value.isThemed) value.resolve(theme) as T else value
}

/**
 * Whether this value depends on the theme.
 */
val Any?.isThemed: Boolean
    get() = this is ThemeDependent<*> && isThemed


/**
 * A [Color3] taken from the theme, see [themed]. Its channels are the ones of the color in
 * [Verktex.theme] when created, and [alpha] gives a [ThemedColor4].
 */
class ThemedColor3 private constructor(
    val block: Theme.() -> Color3,
    snapshot: Color3,
) : Color3(snapshot.red, snapshot.green, snapshot.blue) {

    constructor(block: Theme.() -> Color3) : this(block, Verktex.theme.block())

    override val isThemed get() = true

    override fun resolve(theme: Theme): Color3 = resolveThemed(theme.block(), theme)

    override fun alpha(value: Float): Color4 {
        val block = block
        return ThemedColor4 { resolveThemed(block(), this).alpha(value) }
    }

    override fun copy(red: Float, green: Float, blue: Float): Color3 {
        if (red == this.red && green == this.green && blue == this.blue) return this
        return Color3(red, green, blue)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is ThemedColor3 && block == other.block
    }

    override fun hashCode() = block.hashCode()

    override fun toString() = "ThemedColor3(${super.toString()})"
}

/**
 * A [Color4] taken from the theme, see [themed]. The channels set through [copy] override the ones
 * of the resolved color, so changing the alpha of a themed color keeps its channels themed.
 */
class ThemedColor4 private constructor(
    val block: Theme.() -> Color4,
    private val redOverride: Float?,
    private val greenOverride: Float?,
    private val blueOverride: Float?,
    private val alphaOverride: Float?,
    snapshot: Color4,
) : Color4(
    redOverride ?: snapshot.red,
    greenOverride ?: snapshot.green,
    blueOverride ?: snapshot.blue,
    alphaOverride ?: snapshot.alpha,
) {

    constructor(block: Theme.() -> Color4) : this(block, null, null, null, null, Verktex.theme.block())

    private constructor(
        block: Theme.() -> Color4,
        redOverride: Float?,
        greenOverride: Float?,
        blueOverride: Float?,
        alphaOverride: Float?,
    ) : this(block, redOverride, greenOverride, blueOverride, alphaOverride, Verktex.theme.block())

    override val isThemed get() = true

    override fun resolve(theme: Theme): Color4 {
        val color = resolveThemed(theme.block(), theme)
        if (redOverride == null && greenOverride == null && blueOverride == null && alphaOverride == null) {
            return color
        }
        return Color4(
            redOverride ?: color.red,
            greenOverride ?: color.green,
            blueOverride ?: color.blue,
            alphaOverride ?: color.alpha,
        )
    }

    override val rgb: Color3
        get() = ThemedColor3 { this@ThemedColor4.resolve(this).rgb }

    override fun copy(red: Float, green: Float, blue: Float, alpha: Float): Color4 {
        // Only the channels that change are overridden, the others keep following the theme.
        return ThemedColor4(
            block,
            if (red != this.red) red else redOverride,
            if (green != this.green) green else greenOverride,
            if (blue != this.blue) blue else blueOverride,
            if (alpha != this.alpha) alpha else alphaOverride,
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is ThemedColor4
            && block == other.block
            && redOverride == other.redOverride
            && greenOverride == other.greenOverride
            && blueOverride == other.blueOverride
            && alphaOverride == other.alphaOverride
    }

    override fun hashCode(): Int {
        var result = block.hashCode()
        result = 31 * result + redOverride.hashCode()
        result = 31 * result + greenOverride.hashCode()
        result = 31 * result + blueOverride.hashCode()
        result = 31 * result + alphaOverride.hashCode()
        return result
    }

    override fun toString() = "ThemedColor4(${super.toString()})"
}

/**
 * [Theme.FontSettings] taken from the theme, see [themed]. Its fields are the ones of the settings in
 * [Verktex.theme] when created.
 */
class ThemedFontSettings private constructor(
    val block: Theme.() -> Theme.FontSettings,
    snapshot: Theme.FontSettings,
) : Theme.FontSettings(
    size = snapshot.size,
    family = snapshot.family,
    weight = snapshot.weight,
    style = snapshot.style,
) {

    constructor(block: Theme.() -> Theme.FontSettings) : this(block, Verktex.theme.block())

    override val isThemed get() = true

    override fun resolve(theme: Theme): Theme.FontSettings = resolveThemed(theme.block(), theme)
}


/**
 * A property of a component that can be assigned [themed] values. It keeps the assigned value and
 * holds the one resolved with the component's theme, which is the one it returns.
 *
 * Assigning a value that doesn't depend on the theme replaces the binding.
 */
class ThemeableProperty<T> internal constructor(
    private val owner: Component,
    initial: T,
    private val onChanged: (old: T, new: T) -> Unit,
) : ReadWriteProperty<Component, T>, ThemeBinding {

    /**
     * The value as assigned, which might depend on the theme.
     */
    var raw: T = initial
        private set

    /**
     * The value resolved with the theme of the component.
     */
    var value: T = initial
        get() {
            // A themed initial value is resolved when first read rather than while the component is
            // constructed, which can happen while Verktex is.
            if (!isResolved) {
                isResolved = true
                field = resolveThemed(raw, owner.theme.resolved)
            }
            return field
        }
        private set

    private var isResolved = !initial.isThemed


    init {
        if (initial.isThemed) {
            owner.theme.setBinding(this, this)
        }
    }


    override fun getValue(thisRef: Component, property: KProperty<*>) = value

    override fun setValue(thisRef: Component, property: KProperty<*>, value: T) {
        raw = value
        if (value.isThemed) {
            owner.theme.setBinding(this, this)
            update(resolveThemed(value, owner.theme.resolved))
        } else {
            // Not reading the theme here, components are also constructed while Verktex is.
            owner.theme.setBinding(this, null)
            update(value)
        }
    }

    override fun apply(theme: Theme) {
        update(resolveThemed(raw, theme))
    }

    private fun update(resolved: T) {
        if (isResolved && value == resolved) return
        isResolved = true
        val old = value
        value = resolved
        onChanged(old, resolved)
    }
}
