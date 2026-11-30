package com.reco1l.verktex.data

import kotlin.jvm.JvmOverloads
import kotlin.math.*
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.ThemeDependent
import com.reco1l.verktex.ui.themed

/**
 * Represents a color with red, green and blue components, without an alpha: a component's color,
 * whose opacity is its own (`Component.alpha`), and the colors of a palette ([Colors],
 * `Theme.ColorPalette`). [alpha] gives a [Color4] of it.
 *
 * It's open only for colors taken from the theme, see [themed].
 */
open class Color3 @JvmOverloads constructor(
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
) : ThemeDependent<Color3> {

    /**
     * Constructs a Color3 instance from a hexadecimal color value of the form 0xRRGGBB. Any bits above
     * them (e.g. an alpha) are ignored.
     */
    constructor(hex: Long): this(
        (hex ushr 16 and 0xFF) / 255f,
        (hex ushr 8 and 0xFF) / 255f,
        (hex and 0xFF) / 255f,
    )

    /**
     * Constructs a Color3 instance from a hexadecimal color value of the form 0xRRGGBB, where the
     * input is an [Int].
     */
    constructor(hex: Int): this(hex.toLong())

    /**
     * Constructs a Color3 instance from individual red, green and blue components in the range 0..255.
     */
    constructor(red: Int, green: Int, blue: Int): this(red / 255f, green / 255f, blue / 255f)

    /**
     * Constructs a Color3 instance from a hexadecimal color string of the form `#RRGGBB` or `#RGB`. The
     * string can optionally be prefixed with a `#` character.
     *
     * Might throw a [IllegalArgumentException] if the string is not in a valid format.
     */
    constructor(value: String) : this(value.removePrefix("#").let { hex ->
        when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("").toLong(16)
            6 -> hex.toLong(16)
            else -> throw IllegalArgumentException("Invalid color hex string: $value")
        }
    })


    override val isThemed: Boolean
        get() = false

    override fun resolve(theme: Theme): Color3 = this


    /**
     * Returns a copy of this color with the given channels changed.
     */
    open fun copy(
        red: Float = this.red,
        green: Float = this.green,
        blue: Float = this.blue,
    ): Color3 = Color3(red, green, blue)

    /**
     * This color with the given alpha, as a [Color4]. A themed color gives a themed one.
     */
    open fun alpha(value: Float): Color4 = Color4(red, green, blue, value.coerceIn(0f, 1f))

    operator fun component1() = red
    operator fun component2() = green
    operator fun component3() = blue

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Color3 || other.isThemed) return false
        return red == other.red && green == other.green && blue == other.blue
    }

    override fun hashCode(): Int {
        var result = red.hashCode()
        result = 31 * result + green.hashCode()
        result = 31 * result + blue.hashCode()
        return result
    }

    override fun toString() = "Color3(red=$red, green=$green, blue=$blue)"

    // Cached as a component draws with its color every frame, see packedRGBA.
    private var packedCache = 0
    private var isPacked = false

    /**
     * The color with an opaque alpha as 8-bit red, green, blue and alpha channels in this order in
     * memory, the way vertex colors are stored, as a little-endian int (red in the lowest byte), as
     * [Color4.packedRGBA].
     */
    val packedRGBA: Int
        get() {
            if (!isPacked) {
                packedCache = red8 or (green8 shl 8) or (blue8 shl 16) or (255 shl 24)
                isPacked = true
            }
            return packedCache
        }

    /**
     * Returns the red channel in 8 bits representation (0..255)
     */
    val red8
        get() = (red * 255f).roundToInt().coerceIn(0, 255)

    /**
     * Returns the green channel in 8 bits representation (0..255)
     */
    val green8
        get() = (green * 255f).roundToInt().coerceIn(0, 255)

    /**
     * Returns the blue channel in 8 bits representation (0..255)
     */
    val blue8
        get() = (blue * 255f).roundToInt().coerceIn(0, 255)


    //region Transformations

    /**
     * This color with its red, green and blue multiplied by [factor]: below 1 it darkens, above 1 it
     * lightens. Every channel scales alike, so the hue and saturation are kept until a channel reaches 1
     * when lightening.
     */
    fun scale(factor: Float): Color3 {
        val factor = max(0f, factor)
        return Color3(
            red = (red * factor).coerceIn(0f, 1f),
            green = (green * factor).coerceIn(0f, 1f),
            blue = (blue * factor).coerceIn(0f, 1f),
        )
    }

    /**
     * Lightens the color by the given factor: [scale] by `1 + factor`, so 1 doubles it.
     */
    fun lighten(factor: Float) = scale(max(1f, 1f + factor))

    /**
     * Darkens the color by the given factor: [scale] by `1 / (1 + factor)`, so 1 halves it.
     */
    fun darken(factor: Float) = scale(1f / max(1f, 1f + factor))

    //endregion

    //region Conversions

    /**
     * Converts the color to an integer of the form 0xRRGGBB.
     */
    fun toHex() = (red8 shl 16) or (green8 shl 8) or blue8

    /**
     * Converts the color to a linear color space representation.
     */
    fun toLinear() = Color3(srgbToLinear(red), srgbToLinear(green), srgbToLinear(blue))

    /**
     * Converts the color to an sRGB color space representation.
     */
    fun toSRGB() = Color3(linearToSRGB(red), linearToSRGB(green), linearToSRGB(blue))

    //endregion
}


internal fun srgbToLinear(v: Float): Float {
    if (v == 1f) return 1f
    return if (v <= 0.04045) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
}

internal fun linearToSRGB(v: Float): Float {
    if (v == 1f) return 1f
    return if (v < 0.0031308f) 12.92f * v else 1.055f * v.pow(1f / 2.4f) - 0.055f
}
