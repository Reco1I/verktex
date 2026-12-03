package com.reco1l.verktex.audio

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleTest {

    private class FakePlayback : AudioPlayback {
        override var isPlaying = false
        override val isPaused = false
        override val isStalled = false
        override val length = 1.0
        override var position = 0.0
        override var volume = 1f
        override var pitch = 1f
        override var speed = 1f
        override var adjustPitch = true
        override var looping = false
        var plays = 0

        override fun play(restart: Boolean) {
            isPlaying = true
            plays++
        }

        override fun pause() = Unit

        override fun stop() {
            isPlaying = false
        }
    }

    private class FakeSample : AudioSample() {
        val playbacks = mutableListOf<FakePlayback>()
        override fun createPlayback(): AudioPlayback = FakePlayback().also(playbacks::add)
        override fun dispose() = Unit
    }

    private val resource = FakeSample()
    private val sample = Sample(resource)

    @After
    fun resetVolume() {
        Sounds.sampleVolume = 1f
    }


    @Test
    fun `A playback that ended is reused`() {
        val first = sample.play()
        resource.playbacks[0].isPlaying = false

        sample.play()

        assertEquals(1, resource.playbacks.size)
        assertFalse(first.isPlaying)
    }

    @Test
    fun `Plays overlap up to the concurrency`() {
        val first = sample.play()
        val second = sample.play()

        assertEquals(2, resource.playbacks.size)
        assertTrue(first.isPlaying)
        assertTrue(second.isPlaying)
    }

    @Test
    fun `A play past the concurrency stops the oldest`() {
        val first = sample.play()
        val second = sample.play()
        val third = sample.play()

        assertEquals(2, resource.playbacks.size)
        assertFalse(first.isPlaying)
        assertTrue(second.isPlaying)
        assertTrue(third.isPlaying)
    }

    @Test
    fun `A play started again is no longer the oldest`() {
        val first = sample.play()
        val second = sample.play()
        first.play()

        sample.play()

        assertTrue(first.isPlaying)
        assertFalse(second.isPlaying)
    }

    @Test
    fun `A channel whose playback was taken does nothing`() {
        val first = sample.play()
        sample.play()
        val third = sample.play()
        val playback = resource.playbacks[0]
        val plays = playback.plays

        first.pitch = 2f
        first.looping = true
        first.volume = 0.1f
        first.play()

        assertEquals(plays, playback.plays)
        assertEquals(1f, playback.pitch)
        assertFalse(playback.looping)
        assertTrue(third.isPlaying)
    }

    @Test
    fun `A channel starts with the defaults`() {
        val first = sample.play().apply { pitch = 2f; looping = true; volume = 0.5f }
        first.stop()

        sample.getChannel()
        val playback = resource.playbacks[0]

        assertEquals(1f, playback.pitch)
        assertFalse(playback.looping)
        assertEquals(1f, playback.volume)
        assertFalse(playback.isPlaying)
    }

    @Test
    fun `The sample volume multiplies the channel's`() {
        Sounds.sampleVolume = 0.5f
        val channel = sample.getChannel()
        channel.volume = 0.5f

        assertEquals(0.25f, resource.playbacks[0].volume)
    }

    @Test
    fun `Stopping the sample stops every play`() {
        val first = sample.play()
        val second = sample.play()

        sample.stop()

        assertFalse(first.isPlaying)
        assertFalse(second.isPlaying)
        assertSame(2, resource.playbacks.size)
    }
}
