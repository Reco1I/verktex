package com.reco1l.verktex

import com.reco1l.verktex.data.Lookup
import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureStore
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.texture.lookupTexture
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.AnimatedSprite
import com.reco1l.verktex.ui.Sprite
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A region lasts as long as its store and shows whatever its key has now, and the ones following other regions (looked
 * up, cropped, the frames of an animation) show what those do.
 */
class TextureReferenceTest {

    private class Atlas : Texture() {
        override val width = 64f
        override val height = 64f

        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onUnload() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) = Unit
    }

    private class SolidSource(size: Int) : Texture.Source {
        override val width = size.toFloat()
        override val height = size.toFloat()

        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }

    private class FixedClock : FrameClock() {
        override val time = 0f
        override val isRunning = true
        override val elapsedFrameTime = 0.25f
        override val lastFrameTime = 0f
    }

    private val atlas = Atlas()
    private val store = Textures.store("texture-reference-test")

    private fun TextureStore.load(key: String, size: Int, density: Float = 1f) =
        load(key, SolidSource(size), destinationAtlas = atlas, density = density)

    @After
    fun remove() {
        Textures.remove(store.name)
    }


    //region Stores

    @Test
    fun aKeyKeepsItsRegion() {
        val reference = store.reference("a")
        assertNull(reference.region)
        assertNull(store["a"])
        assertFalse("a" in store)

        assertSame(reference, store.load("a", 8))
        assertSame(reference, store["a"])
        assertEquals(8f, reference.region!!.width)

        // Another texture under the same key.
        assertSame(reference, store.load("a", 4, density = 2f))
        assertEquals(4f, reference.region!!.width)
        assertEquals(2f, reference.region!!.displayWidth)

        store.unload("a")
        assertNull(reference.region)
        assertNull(store["a"])
        assertEquals(emptySet<String>(), store.getTextureKeys())

        // And back.
        assertSame(reference, store.load("a", 6))
        assertNotNull(reference.region)
        assertEquals(setOf("a"), store.getTextureKeys())
    }

    @Test
    fun unloadingAStoreEmptiesItsRegionsOnly() {
        val other = Textures.store("texture-reference-test-other")
        val reference = store.load("a", 8)!!
        val kept = other.load("a", 8)!!
        assertNotSame(reference, kept)
        val revision = Textures.revision

        store.unloadAll()

        assertNull(reference.region)
        assertNotNull(kept.region)
        assertTrue(Textures.revision != revision)

        assertSame(reference, store.load("a", 8))
        Textures.remove(other.name)
        assertNull(kept.region)
    }

    @Test
    fun aTextureThatDoesNotFitLeavesItsRegionEmpty() {
        val reference = store.load("a", 8)!!

        assertNull(store.load("a", 80))
        assertNull(reference.region)
    }

    @Test
    fun theSpaceOfAReplacedTextureIsReused() {
        val reference = store.load("a", 40)!!

        // Two of them never fit the atlas.
        repeat(10) { assertSame(reference, store.load("a", 40)) }
        assertEquals(1, atlas.regionSnapshot().size)
    }

    @Test
    fun unloadingByRegionUnloadsItsKey() {
        val first = store.load("a", 8)!!
        val second = store.load("b", 8)!!

        store.unload(first)

        assertNull(first.region)
        assertNotNull(second.region)
    }

    @Test
    fun storesAreKeptByName() {
        assertSame(store, Textures.store(store.name))
        assertSame(Textures.default, Textures.store(Textures.default.name))
    }

    //endregion

    //region Followed regions

    @Test
    fun lookedUpRegionsFollowTheOneChosen() {
        var isSecond = false
        var revision = 0
        var lookups = 0

        val first = store.load("a", 8)!!
        val second = store.reference("b")
        val reference = lookupTexture({ revision }) { lookups++; if (isSecond) second else first }

        assertSame(first.region, reference.region)
        assertSame(first.region, reference.region)
        assertEquals(1, lookups)

        // What happens to the one chosen needs no lookup.
        store.load("a", 4)
        assertEquals(4f, reference.region!!.width)
        assertEquals(1, lookups)

        isSecond = true
        assertEquals(4f, reference.region!!.width)
        revision++
        assertNull(reference.region)
        store.load("b", 6)
        assertEquals(6f, reference.region!!.width)
        assertEquals(2, lookups)
    }

    @Test
    fun lookupsKeepTheirValueWhileItsEqual() {
        store.load("a", 8)
        val frames = Lookup({ Textures.revision }) { listOfNotNull(store["a"], store["b"]) }
        val found = frames.value

        // The stores changed, the frames didn't.
        store.load("c", 8)
        assertSame(found, frames.value)

        store.load("b", 8)
        assertEquals(2, frames.value.size)
    }

    //endregion

    //region Components

    @Test
    fun spritesAreMeasuredAgainAsTheirImageChanges() {
        val clock = FixedClock()
        val sprite = Sprite(store.reference("a"))

        fun measuredWidth(): Float {
            sprite.update(clock)
            sprite.measure(com.reco1l.verktex.data.LayoutConstraints.Unbounded)
            return sprite.measuredSize.x
        }
        assertEquals(0f, measuredWidth())

        store.load("a", 8)
        assertEquals(8f, measuredWidth())

        store.load("a", 16, density = 4f)
        assertEquals(4f, measuredWidth())

        store.unload("a")
        assertEquals(0f, measuredWidth())
    }

    @Test
    fun animatedSpritesFollowTheirFrames() {
        val clock = FixedClock()
        val frames = Lookup({ Textures.revision }) {
            generateSequence(0) { it + 1 }.map { store["frame-$it"] }.takeWhile { it != null }.filterNotNull().toList()
        }
        val sprite = AnimatedSprite(frames, 0f)
        assertNull(sprite.texture!!.region)

        val first = store.load("frame-0", 8)!!
        sprite.update(clock)
        assertNotNull(first.region)
        assertSame(first.region, sprite.texture!!.region)
        assertEquals(1f, sprite.duration)

        val second = store.load("frame-1", 8)!!
        // A second frame halves the frame time, so the animation still takes one second.
        sprite.update(clock)
        sprite.update(clock)
        assertEquals(0.5f, sprite.frameTime)
        assertSame(second.region, sprite.texture!!.region)

        // Its current frame going away, the sprite falls back to the last one left.
        store.unload("frame-1")
        assertSame(first.region, sprite.texture!!.region)

        // Frames given directly replace the lookup.
        sprite.frames = listOf(second)
        assertNull(sprite.framesLookup)
        assertNull(sprite.texture!!.region)
        store.load("frame-1", 8)
        assertNotNull(sprite.texture!!.region)
    }

    //endregion
}
