package com.reco1l.verktex.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HSVTest {

    private fun assertColor(expected: Color3, actual: Color3) {
        assertEquals(expected.red, actual.red, 1e-4f)
        assertEquals(expected.green, actual.green, 1e-4f)
        assertEquals(expected.blue, actual.blue, 1e-4f)
    }

    @Test
    fun `Primary and secondary hues convert to their colors`() {
        assertColor(Color3(1f, 0f, 0f), hsv(0f, 1f, 1f))
        assertColor(Color3(1f, 1f, 0f), hsv(60f, 1f, 1f))
        assertColor(Color3(0f, 1f, 0f), hsv(120f, 1f, 1f))
        assertColor(Color3(0f, 1f, 1f), hsv(180f, 1f, 1f))
        assertColor(Color3(0f, 0f, 1f), hsv(240f, 1f, 1f))
        assertColor(Color3(1f, 0f, 1f), hsv(300f, 1f, 1f))
    }

    @Test
    fun `Hues wrap around 360 degrees`() {
        assertColor(hsv(0f, 1f, 1f), hsv(360f, 1f, 1f))
        assertColor(hsv(300f, 1f, 1f), hsv(-60f, 1f, 1f))
    }

    @Test
    fun `Greys have no saturation nor hue`() {
        assertEquals(HSV(0f, 0f, 0.5f), Color3(0.5f, 0.5f, 0.5f).toHsv())
        assertEquals(HSV(0f, 0f, 0f), Color3(0f, 0f, 0f).toHsv())
        assertColor(Color3(0.5f, 0.5f, 0.5f), hsv(123f, 0f, 0.5f))
        assertColor(Color3(0f, 0f, 0f), hsv(123f, 1f, 0f))
    }

    @Test
    fun `Colors round trip through HSV`() {
        for (hex in listOf(0xFF8800, 0x66CCFF, 0x123456, 0xC2CAFF, 0x7F00FF, 0x010203)) {
            val color = Color3(hex)
            val (h, s, v) = color.toHsv()
            assertColor(color, hsv(h, s, v))
        }
    }

    @Test
    fun `Hex strings keep the alpha only when asked`() {
        val color = Color4(0x8066CCFFL)
        assertEquals("#8066CCFF", color.toHexString())
        assertEquals("#66CCFF", color.toHexString(withAlpha = false))
        assertEquals("#00000000", Color4.Transparent.toHexString())
        assertEquals(color, Color4(color.toHexString()))
    }
}
