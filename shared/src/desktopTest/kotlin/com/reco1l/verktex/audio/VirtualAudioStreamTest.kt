package com.reco1l.verktex.audio

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class VirtualAudioStreamTest {

    private val time = TestTimeSource()
    private val stream = VirtualAudioStream(10.0, time)

    @Test
    fun `It advances only while playing`() {
        time += 1.seconds
        assertEquals(0.0, stream.position, 1e-9)

        stream.play()
        time += 2.seconds
        assertEquals(2.0, stream.position, 1e-9)

        stream.pause()
        time += 3.seconds
        assertEquals(2.0, stream.position, 1e-9)
        assertTrue(stream.isPaused)

        stream.play()
        time += 500.milliseconds
        assertEquals(2.5, stream.position, 1e-9)
    }

    @Test
    fun `Its speed, pitch and frequency change how fast it advances`() {
        stream.play()
        stream.speed = 1.5f
        time += 2.seconds
        assertEquals(3.0, stream.position, 1e-9)

        // The frequency at half the base one halves the rate, as a stream slowed down to a stop does.
        stream.frequency = VirtualAudioStream.BASE_FREQUENCY / 2
        time += 2.seconds
        assertEquals(4.5, stream.position, 1e-6)

        // The pitch replaces the frequency set.
        stream.pitch = 1f
        time += 1.seconds
        assertEquals(6.0, stream.position, 1e-6)
    }

    @Test
    fun `It seeks while playing or paused`() {
        stream.play()
        time += 1.seconds
        stream.position = 7.0
        time += 1.seconds
        assertEquals(8.0, stream.position, 1e-9)

        stream.position = 20.0
        assertEquals(10.0, stream.position, 1e-9)
    }

    @Test
    fun `It ends at its length, once`() {
        var ends = 0
        stream.onEnd = { ends++ }

        stream.play()
        time += 12.seconds

        assertFalse(stream.isPlaying)
        assertEquals(10.0, stream.position, 1e-9)
        assertEquals(1, ends)

        time += 1.seconds
        assertFalse(stream.isPlaying)
        assertEquals(1, ends)
    }

    @Test
    fun `Looping, it starts over`() {
        var ends = 0
        stream.onEnd = { ends++ }
        stream.looping = true

        stream.play()
        time += 12.seconds

        assertTrue(stream.isPlaying)
        assertEquals(2.0, stream.position, 1e-9)
        assertEquals(1, ends)
    }

    @Test
    fun `Played again once ended or stopped, it starts over`() {
        stream.play()
        time += 4.seconds
        stream.stop()
        stream.play()
        time += 1.seconds
        assertEquals(1.0, stream.position, 1e-9)

        time += 20.seconds
        assertFalse(stream.isPlaying)
        stream.play()
        assertEquals(0.0, stream.position, 1e-9)
    }

    @Test
    fun `It plays from where it was seeked to before playing, and from the start once it ended`() {
        stream.position = 4.0
        stream.play()
        time += 1.seconds
        assertEquals(5.0, stream.position, 1e-9)

        // Past its end, it ended.
        time += 6.seconds
        assertEquals(10.0, stream.position, 1e-9)
        assertFalse(stream.isPlaying)

        stream.play()
        time += 1.seconds
        assertEquals(1.0, stream.position, 1e-9)
    }
}
