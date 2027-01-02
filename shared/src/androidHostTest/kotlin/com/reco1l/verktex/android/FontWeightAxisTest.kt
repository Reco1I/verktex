package com.reco1l.verktex.android

import android.content.Context
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The variable fonts are told from their file, never by setting the axis to a typeface, which crashes some devices.
 */
@RunWith(RobolectricTestRunner::class)
class FontWeightAxisTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun read(file: String) = context.assets.open("fonts/$file").use { it.readBytes() }


    @Test
    fun `the built-in fonts with a weight axis are told apart`() {
        val fonts = listOf(
            "nunito-variable-wght.ttf", "fredoka-variable-wdth-wght.ttf", "anta-regular-static.ttf",
            "fa-regular.otf", "fa-solid.otf", "fa-brands.otf"
        )

        assertEquals(
            listOf("nunito-variable-wght.ttf", "fredoka-variable-wdth-wght.ttf"),
            fonts.filter { hasWeightAxis(ByteArrayInputStream(read(it))) }
        )
    }

    @Test
    fun `a file cut short or that isn't a font has no axis`() {
        assertFalse(hasWeightAxis(ByteArrayInputStream(ByteArray(0))))
        assertFalse(hasWeightAxis(ByteArrayInputStream(read("nunito-variable-wght.ttf").copyOf(100))))
        assertFalse(hasWeightAxis(ByteArrayInputStream(ByteArray(64) { 0xFF.toByte() })))
    }
}
