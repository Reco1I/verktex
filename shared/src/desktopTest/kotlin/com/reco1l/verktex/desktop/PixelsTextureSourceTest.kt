package com.reco1l.verktex.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import com.reco1l.verktex.graphics.Texture

class PixelsTextureSourceTest {

    @Test
    fun `Decodes a PNG with an alpha channel`() {
        // Encoded here, so the test needs no image file.
        val image = BufferedImage(37, 18, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(3, 4, 0x80FF4020.toInt())

        val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        val source = PixelsTextureSource.decode(bytes)

        assertNotNull(source)
        assertEquals(37f, source!!.width)
        assertEquals(18f, source.height)
    }

    @Test
    fun `Scales an image down to fit a size, keeping its aspect ratio`() {
        val source = PixelsTextureSource.decode(png(1920, 1080), maxWidth = 480, maxHeight = 480)

        assertNotNull(source)
        assertEquals(480f, source!!.width)
        assertEquals(270f, source.height)
    }

    @Test
    fun `Never scales an image up`() {
        val source = PixelsTextureSource.decode(png(100, 50), maxWidth = 480, maxHeight = 270)

        assertEquals(100f, source!!.width)
        assertEquals(50f, source.height)
    }

    @Test
    fun `Writes a JPEG that decodes back`() {
        val source = PixelsTextureSource.decode(png(64, 32, opaque = true))!!
        val file = File.createTempFile("verktex", ".jpg").apply { deleteOnExit() }

        assertTrue(DesktopProvider().writeImage(source, file.absolutePath, 80))

        val decoded = DesktopProvider().createTextureSource(file.absolutePath, true)
        assertEquals(64f, decoded!!.width)
        assertEquals(32f, decoded.height)
    }


    @Test
    fun `Decoded pixels are premultiplied`() {
        val image = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0x80FF4020.toInt())
        val source = PixelsTextureSource.decode(ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())!!

        // 0xFF, 0x40 and 0x20 times 128 / 255, rounded.
        assertEquals(listOf(128, 32, 16, 128), pixelsOf(source))
    }

    @Test
    fun `Glyphs are white with their coverage as alpha, premultiplied, inside a transparent border`() {
        val coverage = ByteBuffer.wrap(byteArrayOf(0x80.toByte(), 0xFF.toByte()))
        val source = glyphTextureSource(coverage, 2, 1)

        assertEquals(4f, source.width)
        assertEquals(3f, source.height)

        val pixels = pixelsOf(source).chunked(4)
        val transparent = listOf(0, 0, 0, 0)
        assertEquals(listOf(transparent, transparent, transparent, transparent), pixels.subList(0, 4))
        assertEquals(listOf(transparent, listOf(128, 128, 128, 128), listOf(255, 255, 255, 255), transparent), pixels.subList(4, 8))
        assertEquals(listOf(transparent, transparent, transparent, transparent), pixels.subList(8, 12))
    }


    // The bytes the source writes, as unsigned values.
    private fun pixelsOf(source: Texture.Source): List<Int> {
        var bytes = listOf<Int>()
        source.writePixels({ _, _, _, _, pixels ->
            bytes = List(pixels.remaining()) { pixels.get(pixels.position() + it).toInt() and 0xFF }
        }, 0, 0)
        return bytes
    }

    private fun png(width: Int, height: Int, opaque: Boolean = false): ByteArray {
        val image = BufferedImage(width, height, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        image.setRGB(width / 2, height / 2, 0x80FF4020.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
