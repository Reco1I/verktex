package com.reco1l.verktex.data

import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmField
import kotlin.math.*
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.ThemeDependent
import com.reco1l.verktex.ui.themed

/**
 * Represents a color with red, green, blue, and alpha components: what is drawn with an opacity of
 * its own, such as backgrounds, borders, shadows and vertex colors. A component's color is a
 * [Color3] instead, its opacity being the component's alpha. [rgb] is its color without the alpha.
 *
 * It's open only for colors taken from the theme, see [themed].
 */
open class Color4 @JvmOverloads constructor(
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
    val alpha: Float = 1f
) : ThemeDependent<Color4> {

    /**
     * Constructs a Color4 instance from a hexadecimal color value of the form 0xAARRGGBB.
     */
    constructor(hex: Long): this(
        (hex ushr 16 and 0xFF) / 255f,
        (hex ushr 8 and 0xFF) / 255f,
        (hex and 0xFF) / 255f,
        (hex ushr 24 and 0xFF) / 255f
    )

    /**
     * Constructs a Color4 instance from a hexadecimal color value of the form 0xAARRGGBB, where the
     * input is an [Int].
     */
    constructor(hex: Int): this(hex.toLong())

    /**
     * Constructs a Color4 instance from individual red, green, blue, and alpha components in the range 0..255.
     */
    @JvmOverloads
    constructor(red: Int, green: Int, blue: Int, alpha: Int = 255): this(
        (alpha shl 24)
            .or(red shl 16)
            .or(green shl 8)
            .or(blue)
    )

    /**
     * Constructs a Color4 instance from a hexadecimal color string of the form `#RRGGBB`, `#AARRGGBB`
     * or `#RGB`. The string can optionally be prefixed with a `#` character.
     *
     * Might throw a [IllegalArgumentException] if the string is not in a valid format.
     */
    constructor(value: String) : this(value.removePrefix("#").let { hex ->
        when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("").toLong(16).or(0xFF000000)
            6 -> hex.toLong(16).or(0xFF000000)
            8 -> hex.toLong(16)
            else -> throw IllegalArgumentException("Invalid color hex string: $value")
        }
    })


    override val isThemed: Boolean
        get() = false

    override fun resolve(theme: Theme): Color4 = this


    /**
     * Returns a copy of this color with the given channels changed.
     */
    open fun copy(
        red: Float = this.red,
        green: Float = this.green,
        blue: Float = this.blue,
        alpha: Float = this.alpha
    ): Color4 = Color4(red, green, blue, alpha)

    operator fun component1() = red
    operator fun component2() = green
    operator fun component3() = blue
    operator fun component4() = alpha

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Color4 || other.isThemed) return false
        return red == other.red && green == other.green && blue == other.blue && alpha == other.alpha
    }

    override fun hashCode(): Int {
        var result = red.hashCode()
        result = 31 * result + green.hashCode()
        result = 31 * result + blue.hashCode()
        result = 31 * result + alpha.hashCode()
        return result
    }

    override fun toString() = "Color4(red=$red, green=$green, blue=$blue, alpha=$alpha)"

    private var rgbCache: Color3? = null

    /**
     * This color without its alpha. A themed color gives a themed one.
     */
    open val rgb: Color3
        get() = rgbCache ?: Color3(red, green, blue).also { rgbCache = it }

    /**
     * Returns the alpha channel in 8 bits representation (0..255)
     */
    val alpha8
        get() = (alpha * 255f).roundToInt().coerceIn(0, 255)

    // Cached as vertices of a shape usually share their color object, see packedRGBA.
    private var packedCache = 0
    private var isPacked = false

    /**
     * The color as 8-bit red, green, blue and alpha channels in this order in memory, the way vertex
     * colors are stored, as a little-endian int (red in the lowest byte).
     */
    val packedRGBA: Int
        get() {
            if (!isPacked) {
                packedCache = red8 or (green8 shl 8) or (blue8 shl 16) or (alpha8 shl 24)
                isPacked = true
            }
            return packedCache
        }

    private var premultipliedCache = 0
    private var isPremultipliedPacked = false

    /**
     * [packedRGBA] with the red, green and blue multiplied by the alpha, the way shaders take vertex colours.
     */
    val packedPremultipliedRGBA: Int
        get() {
            if (!isPremultipliedPacked) {
                premultipliedCache = channel8(red * alpha) or (channel8(green * alpha) shl 8) or
                    (channel8(blue * alpha) shl 16) or (alpha8 shl 24)
                isPremultipliedPacked = true
            }
            return premultipliedCache
        }

    private fun channel8(value: Float) = (value * 255f).roundToInt().coerceIn(0, 255)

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
     * This color with its red, green and blue multiplied by [factor], keeping its alpha: below 1 it
     * darkens, above 1 it lightens. Every channel scales alike, so the hue and saturation are kept
     * until a channel reaches 1 when lightening.
     */
    fun scale(factor: Float): Color4 {
        val factor = max(0f, factor)
        return Color4(
            red = (red * factor).coerceIn(0f, 1f),
            green = (green * factor).coerceIn(0f, 1f),
            blue = (blue * factor).coerceIn(0f, 1f),
            alpha = alpha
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

    /**
     * This color with the given alpha. Goes through [copy], so a themed color stays themed.
     */
    fun alpha(factor: Float): Color4 {
        return copy(alpha = factor.coerceIn(0f, 1f))
    }

    //endregion

    //region Conversions

    /**
     * Converts the color to an integer representation.
     */
    fun toHex() = (alpha8 shl 24) or (red8 shl 16) or (green8 shl 8) or blue8

    /**
     * Converts the color to a linear color space representation.
     */
    fun toLinear() = Color4(srgbToLinear(red), srgbToLinear(green), srgbToLinear(blue), alpha)

    /**
     * Converts the color to an sRGB color space representation.
     */
    fun toSRGB() = Color4(linearToSRGB(red), linearToSRGB(green), linearToSRGB(blue), alpha)

    //endregion

    companion object {

        /**
         * Opaque black. See [Colors] for the default colors as [Color3]s.
         */
        @JvmField
        val Black = Color4(0f, 0f, 0f, 1f)

        /**
         * Opaque white.
         */
        @JvmField
        val White = Color4(1f, 1f, 1f, 1f)

        /**
         * Fully transparent black.
         */
        @JvmField
        val Transparent = Color4(0f, 0f, 0f, 0f)
    }
}
