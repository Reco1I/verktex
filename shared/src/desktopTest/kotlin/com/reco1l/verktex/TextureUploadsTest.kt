package com.reco1l.verktex

import com.reco1l.verktex.graphics.GPUResource
import com.reco1l.verktex.graphics.Texture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.reco1l.verktex.graphics.PixelBuffer

/**
 * Sources write their pixels when the texture flushes its uploads, either through bind() or
 * flushUploads(), and only once until they are added or moved again.
 */
class TextureUploadsTest {

    private class RecordingTexture : Texture() {
        override val width = 64f
        override val height = 64f

        val writes = mutableListOf<List<Int>>()
        var binds = 0

        override fun onCreateTexture() = Unit
        override fun onBindTexture() {
            binds++
        }
        override fun onUnload() = Unit

        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) {
            writes += listOf(x, y, width, height, pixels.remaining())
        }
    }

    private class SolidSource(size: Int) : Texture.Source {
        override val width = size.toFloat()
        override val height = size.toFloat()

        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) {
            val size = width.toInt()
            target.write(x, y, size, size, java.nio.ByteBuffer.allocate(size * size * 4))
        }
    }

    @Test
    fun flushUploadsLoadsAndWritesWithoutBinding() {
        val texture = RecordingTexture()
        val region = texture.addSource(SolidSource(8))!!.region!!

        texture.flushUploads()

        assertEquals(GPUResource.State.Loaded, texture.state)
        assertEquals(0, texture.binds)
        // The region is written with its one pixel gutter.
        assertEquals(listOf(listOf(region.x.toInt() - 1, region.y.toInt() - 1, 10, 10, 10 * 10 * 4)), texture.writes)
    }

    @Test
    fun regionsKeepAGutterAndItRepeatsTheirEdges() {
        val texture = RecordingTexture()
        val first = texture.addSource(SolidSource(8))!!.region!!
        val second = texture.addSource(SolidSource(8))!!.region!!

        val gap = maxOf(second.x - (first.x + first.width), second.y - (first.y + first.height), first.x - (second.x + second.width), first.y - (second.y + second.height))
        assertEquals(2f, gap)

        // Two by two pixels, 1 2 / 3 4, extruded by one pixel.
        val pixels = java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pixels.asIntBuffer().put(intArrayOf(1, 2, 3, 4))

        val extruded = com.reco1l.verktex.graphics.extrudePixels(pixels, 2, 2, 1).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val result = IntArray(16).also { extruded.get(it) }

        assertEquals(listOf(1, 1, 2, 2, 1, 1, 2, 2, 3, 3, 4, 4, 3, 3, 4, 4), result.toList())
        assertEquals(0, pixels.position())
    }

    @Test
    fun extrusionCanPadEachSideDifferently() {
        // 1 2 / 3 4, padded by one pixel on the left and the bottom only.
        val pixels = java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pixels.asIntBuffer().put(intArrayOf(1, 2, 3, 4))

        val extruded = com.reco1l.verktex.graphics.extrudePixels(pixels, 2, 2, 1, 0, 0, 1).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val result = IntArray(9).also { extruded.get(it) }

        assertEquals(listOf(1, 1, 2, 3, 3, 4, 3, 3, 4), result.toList())
    }

    @Test
    fun aSourceWrittenInPartsGetsAWholeGutter() {
        val texture = RecordingTexture()

        // Two 8 x 4 halves, one over the other.
        val halves = object : Texture.Source {
            override val width = 8f
            override val height = 8f
            override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) {
                target.write(x, y, 8, 4, java.nio.ByteBuffer.allocateDirect(8 * 4 * 4))
                target.write(x, y + 4, 8, 4, java.nio.ByteBuffer.allocateDirect(8 * 4 * 4))
            }
        }
        val region = texture.addSource(halves)!!.region!!
        texture.flushUploads()

        val x = region.x.toInt()
        val y = region.y.toInt()

        // Each half fills the gutter on its sides of the region: the top one above, the bottom one below.
        assertEquals(listOf(listOf(x - 1, y - 1, 10, 5, 10 * 5 * 4), listOf(x - 1, y + 4, 10, 5, 10 * 5 * 4)), texture.writes)
    }

    @Test
    fun sourcesAreWrittenOnce() {
        val texture = RecordingTexture()
        texture.addSource(SolidSource(8))

        texture.flushUploads()
        texture.flushUploads()
        texture.bind()

        assertEquals(1, texture.writes.size)
        assertEquals(1, texture.binds)
    }

    @Test
    fun bindWritesPendingSources() {
        val texture = RecordingTexture()
        texture.addSource(SolidSource(8))
        texture.addSource(SolidSource(4))

        texture.bind()

        assertEquals(2, texture.writes.size)
    }

    @Test
    fun removingARegionKeepsTheOthers() {
        val texture = RecordingTexture()
        val first = texture.addSource(SolidSource(8))!!
        val second = texture.addSource(SolidSource(8))!!
        val region = second.region

        texture.removeRegion(first)

        assertNull(first.region)
        assertSame(region, second.region)
    }

    @Test
    fun aSourceFittingOnlyOnceRepackedMovesTheRegions() {
        val texture = RecordingTexture()
        // Four 30 pixel regions (32 with their gutter) fill the 64 pixel texture.
        val references = List(4) { texture.addSource(SolidSource(30))!! }

        // Two diagonal ones removed leave two 32 pixel holes, too small for a 62 pixel wide source, unless the
        // two left are packed side by side.
        val removed = listOf(references[0], references[3])
        removed.forEach(texture::removeRegion)
        val kept = references - removed.toSet()

        val wide = object : Texture.Source {
            override val width = 62f
            override val height = 30f
            override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
        }
        assertNull(texture.addSource(wide))

        texture.flushUploads()
        texture.writes.clear()
        val before = kept.map { it.region!! }

        val added = texture.addSourceRepacking(wide)!!

        val after = kept.map { it.region!! }
        assertEquals(before.map { it.source }, after.map { it.source })
        val moved = before.zip(after).count { (old, new) -> old !== new }
        assertTrue(moved > 0)

        // The moved ones are written again where they are now.
        texture.flushUploads()
        assertEquals(moved, texture.writes.size)

        // None is over another.
        val all = after + added.region!!
        for (a in all) for (b in all) {
            assertTrue(a === b || a.x + a.width <= b.x || b.x + b.width <= a.x || a.y + a.height <= b.y || b.y + b.height <= a.y)
        }
    }

    @Test
    fun removingAllRegionsEmptiesThem() {
        val texture = RecordingTexture()
        val reference = texture.addSource(SolidSource(8))!!

        texture.removeAllRegions()

        assertNull(reference.region)
        texture.flushUploads()
        assertEquals(0, texture.writes.size)
    }
}
