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

/**
 * A color in the HSV (hue, saturation, value) color space, the one color pickers show.
 *
 * @param hue The hue angle in degrees (0 to 360).
 * @param saturation How colorful it is (0 to 1), 0 being a grey.
 * @param value How bright it is (0 to 1), 0 being black.
 */
data class HSV(val hue: Float, val saturation: Float, val value: Float)

/**
 * Converts a color in the HSV color space to sRGB.
 *
 * @param hue The hue angle in degrees, wrapped into 0 to 360.
 * @param saturation The saturation (0 to 1).
 * @param value The value (0 to 1).
 */
fun hsv(hue: Float, saturation: Float, value: Float): Color3 {
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val h = ((hue % 360f + 360f) % 360f) / 60f

    val chroma = v * s
    val x = chroma * (1f - abs(h % 2f - 1f))
    val m = v - chroma

    val (r, g, b) = when (h.toInt()) {
        0 -> Triple(chroma, x, 0f)
        1 -> Triple(x, chroma, 0f)
        2 -> Triple(0f, chroma, x)
        3 -> Triple(0f, x, chroma)
        4 -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }

    return Color3(r + m, g + m, b + m)
}

/**
 * Converts the color to the HSV color space. A grey has no hue and gives 0.
 */
fun Color3.toHsv(): HSV {
    val r = red.coerceIn(0f, 1f)
    val g = green.coerceIn(0f, 1f)
    val b = blue.coerceIn(0f, 1f)

    val max = max(r, max(g, b))
    val min = min(r, min(g, b))
    val chroma = max - min

    val hue = when {
        chroma <= 0f -> 0f
        max == r -> 60f * (((g - b) / chroma) % 6f)
        max == g -> 60f * ((b - r) / chroma + 2f)
        else -> 60f * ((r - g) / chroma + 4f)
    }

    return HSV(
        hue = (hue + 360f) % 360f,
        saturation = if (max > 0f) chroma / max else 0f,
        value = max
    )
}

/**
 * The color as a hexadecimal string, `#AARRGGBB` with its alpha or `#RRGGBB` without, in upper case,
 * as [Color4]'s string constructor reads it.
 */
fun Color4.toHexString(withAlpha: Boolean = true): String {
    val hex = toHex().toLong() and 0xFFFFFFFFL
    return if (withAlpha) {
        "#" + hex.toString(16).uppercase().padStart(8, '0')
    } else {
        "#" + (hex and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')
    }
}
