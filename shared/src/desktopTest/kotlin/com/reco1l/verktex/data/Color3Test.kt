package com.reco1l.verktex.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Color3Test {

    @Test
    fun `Hex values ignore any alpha byte`() {
        assertEquals(Color3(0x11, 0x22, 0x33), Color3(0x112233))
        assertEquals(Color3(0x11, 0x22, 0x33), Color3(0x80112233L))
        assertEquals(0x112233, Color3(0x80112233L).toHex())
    }

    @Test
    fun `Strings are of the form RRGGBB or RGB`() {
        assertEquals(Color3(0x112233), Color3("#112233"))
        assertEquals(Color3(0x112233), Color3("112233"))
        assertEquals(Color3(0xAABBCC), Color3("#ABC"))
        assertThrows(IllegalArgumentException::class.java) { Color3("#80112233") }
    }

    @Test
    fun `Alpha gives a Color4 and rgb gives it back`() {
        val color = Color3(0.1f, 0.2f, 0.3f)
        val withAlpha = color.alpha(0.4f)

        assertEquals(Color4(0.1f, 0.2f, 0.3f, 0.4f), withAlpha)
        assertEquals(color, withAlpha.rgb)
        assertEquals(1f, color.alpha(2f).alpha)
    }

    @Test
    fun `A Color3 never equals a Color4`() {
        assertNotEquals(Color3(1f, 1f, 1f), Color4(1f, 1f, 1f, 1f) as Any)
        assertNotEquals(Color4(1f, 1f, 1f, 1f), Color3(1f, 1f, 1f) as Any)
    }

    @Test
    fun `Transformations match the ones of Color4`() {
        val color = Color3(0.2f, 0.4f, 0.6f)
        val withAlpha = color.alpha(0.5f)

        assertEquals(withAlpha.scale(1.5f).rgb, color.scale(1.5f))
        assertEquals(withAlpha.toLinear().rgb, color.toLinear())
        assertEquals(withAlpha.toLinear().toSRGB().rgb, color.toLinear().toSRGB())
        assertEquals(0.5f, withAlpha.scale(0.5f).alpha)
    }

    @Test
    fun `Default colors are opaque Color3s`() {
        assertEquals(Color3(1f, 1f, 1f), Colors.White)
        assertEquals(Color4.White, Colors.White.alpha(1f))
        assertEquals(oklch(0.637f, 0.237f, 25.331f), Colors.Red500)
    }
}
