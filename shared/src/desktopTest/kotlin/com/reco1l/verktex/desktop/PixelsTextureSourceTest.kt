package com.reco1l.verktex.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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


    private fun png(width: Int, height: Int, opaque: Boolean = false): ByteArray {
        val image = BufferedImage(width, height, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        image.setRGB(width / 2, height / 2, 0x80FF4020.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
