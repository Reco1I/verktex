package com.reco1l.verktex.data

import kotlin.math.*

/**
 * Converts the cylindrical form of an [Oklab](https://bottosson.github.io/posts/oklab/) color space to the sRGB color space.
 *
 * @param l The perceived lightness of the color (0 to 1).
 * @param c The chroma of the color (0 to ~0.4).
 * @param h The hue angle in degrees (0 to 360).
 * @return A [Color3] representing the color in sRGB, see [Color3.alpha] for one with an alpha.
 */
fun oklch(l: Float, c: Float, h: Float): Color3 {
    // OKLAB
    val hRad = h * PI / 180.0
    val a = c * cos(hRad)
    val b = c * sin(hRad)

    // Linear RGB
    val lm = l + 0.3963377774 * a + 0.2158037573 * b
    val mm = l - 0.1055613458 * a - 0.0638541728 * b
    val sm = l - 0.0894841775 * a - 1.2914855480 * b

    val l3 = lm * lm * lm
    val m3 = mm * mm * mm
    val s3 = sm * sm * sm

    val lr = +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3
    val lg = -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3
    val lb = -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3

    // RGB to SRGB
    fun linearToSRGB(c: Double): Float {
        return if (c <= 0.0031308) (12.92 * c).toFloat() else (1.055 * c.pow(1.0 / 2.4) - 0.055).toFloat()
    }

    return Color3(
        linearToSRGB(lr).coerceIn(0f, 1f),
        linearToSRGB(lg).coerceIn(0f, 1f),
        linearToSRGB(lb).coerceIn(0f, 1f),
    )
}

/**
 * Creates a [Color3] from RGB values in the range of 0-255.
 */
fun rgb(r: Int, g: Int, b: Int) = Color3(r, g, b)

/**
 * Creates a [Color3] from RGB values in the range of 0.0-1.0.
 */
fun rgb(r: Float, g: Float, b: Float) = Color3(r, g, b)
