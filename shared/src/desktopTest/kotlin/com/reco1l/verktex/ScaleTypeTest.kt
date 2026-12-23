package com.reco1l.verktex

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.graphics.PixelsSource
import com.reco1l.verktex.graphics.Texture
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ScaleTypeTest {

    // 40x20 pixels in the middle of a 80x80 texture, shown at half of it.
    private val region = Texture.Region(TEXTURE, PixelsSource(1, 1, ByteArray(4)), 20f, 40f, 40f, 20f, density = 2f)

    private fun place(width: Float, height: Float, gravity: Vec2) = FloatArray(8).also {
        ScaleType.None.place(region, width, height, gravity, false, false, it)
    }

    @Test
    fun noneKeepsTheSizeWhereItFits() {
        assertArrayEquals(floatArrayOf(5f, 5f, 20f, 10f, 0.25f, 0.5f, 0.75f, 0.75f), place(30f, 20f, Anchor.Center), 0.0001f)
    }

    @Test
    fun noneCropsWhatDoesNotFit() {
        // 10 of its 20 of width, the middle ones.
        assertArrayEquals(floatArrayOf(0f, 0f, 10f, 10f, 0.375f, 0.5f, 0.625f, 0.75f), place(10f, 10f, Anchor.Center), 0.0001f)
        // Both axes, from the bottom left.
        assertArrayEquals(floatArrayOf(0f, 0f, 10f, 5f, 0.25f, 0.625f, 0.5f, 0.75f), place(10f, 5f, Anchor.BottomLeft), 0.0001f)
    }

    private companion object {
        val TEXTURE = object : Texture() {
            override val width = 80f
            override val height = 80f
            override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: com.reco1l.verktex.graphics.PixelBuffer) = Unit
            override fun onCreateTexture() = Unit
            override fun onBindTexture() = Unit
            override fun onUnload() = Unit
        }
    }
}
