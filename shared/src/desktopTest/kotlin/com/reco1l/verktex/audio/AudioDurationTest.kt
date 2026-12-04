package com.reco1l.verktex.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Files of 2.5 seconds (2.56 for MP3, whole frames), made with ffmpeg.
class AudioDurationTest {

    private fun durationOf(name: String): Double? {
        val bytes = javaClass.getResourceAsStream("/audio-duration/$name")!!.use { it.readBytes() }
        return AudioDuration.of(bytes)
    }

    @Test
    fun readsMp3() {
        assertEquals(2.56, durationOf("cbr.mp3")!!, 0.03)
        assertEquals(2.56, durationOf("cbr-noxing.mp3")!!, 0.03)
        assertEquals(2.56, durationOf("vbr.mp3")!!, 0.03)
    }

    @Test
    fun readsOgg() {
        assertEquals(2.5, durationOf("vorbis.ogg")!!, 0.01)
        assertEquals(2.5, durationOf("opus.ogg")!!, 0.01)
    }

    @Test
    fun readsWavAndFlac() {
        assertEquals(2.5, durationOf("pcm.wav")!!, 0.001)
        assertEquals(2.5, durationOf("lossless.flac")!!, 0.001)
    }

    @Test
    fun knowsNothingOfOtherFiles() {
        assertNull(AudioDuration.of(ByteArray(0)))
        assertNull(AudioDuration.of("not audio at all".encodeToByteArray()))
    }
}
