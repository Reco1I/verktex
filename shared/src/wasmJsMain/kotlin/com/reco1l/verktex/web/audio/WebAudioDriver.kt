package com.reco1l.verktex.web.audio

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.audio.AudioBackend
import com.reco1l.verktex.audio.AudioDuration
import com.reco1l.verktex.audio.AudioDevice
import com.reco1l.verktex.audio.AudioDriver
import com.reco1l.verktex.audio.AudioPlayback
import com.reco1l.verktex.audio.AudioSample
import com.reco1l.verktex.audio.AudioStream
import com.reco1l.verktex.web.toFloatArray
import com.reco1l.verktex.web.toUint8Array
import org.khronos.webgl.Float32Array
import org.khronos.webgl.Uint8Array

/**
 * The Web Audio driver, over the page's `AudioContext`:
 *
 * - Samples are decoded whole by the browser, in the background (one played before it's decoded
 *   plays nothing), and each play is a buffer source node.
 * - Streams are media elements routed through the context, for their filters, analyser and volume.
 *   The element changes the speed keeping the pitch, and its position is extrapolated between the
 *   element's updates, see `docs/web-platform.md`. Streams over a URL play on the element alone, as
 *   a server without CORS gives the context silence.
 *
 * The browser only lets the context start after the user interacts with the page: until then nothing
 * is heard and streams don't advance.
 */
class WebAudioDriver : AudioDriver() {

    override val backend = AudioBackend.WebAudio

    override val outputLatency: Double
        get() = audioOutputLatency()

    private val device = object : AudioDevice() {
        override val name = "Web Audio"
        override val isDefault = true
        override fun onInitialize() = initializeAudio()
    }


    override fun createSampleSource(path: String, isExternal: Boolean): AudioSample.Source? {
        val bytes = Platform.provider.read(path, isExternal) ?: return null
        return object : AudioSample.Source {
            override fun createSample(): AudioSample = WebAudioSample(createSampleJs(bytes.toUint8Array()) { error ->
                Logger.w("WebAudioDriver", "Couldn't decode the sample $path: $error")
            })
        }
    }

    override fun createStreamSource(path: String, isExternal: Boolean): AudioStream.Source? {
        val bytes = Platform.provider.read(path, isExternal) ?: return null
        // The element only knows its duration once it read the file, after the stream is made.
        val duration = AudioDuration.of(bytes) ?: 0.0
        return object : AudioStream.Source {
            override fun createStream(): AudioStream = WebAudioStream(createStreamJs(bytes.toUint8Array(), null), duration)
        }
    }

    override fun createUrlStreamSource(url: String): AudioStream.Source = object : AudioStream.Source {
        override fun createStream(): AudioStream = WebAudioStream(createStreamJs(null, url), 0.0)
    }

    override fun onEnumerateDevices(): List<AudioDevice> = if (isAudioSupported()) listOf(device) else emptyList()
}


private class WebAudioSample(private val handle: JsAny) : AudioSample() {

    override fun createPlayback(): AudioPlayback = Playback(createSamplePlaybackJs(handle))

    override fun dispose() = disposeSampleJs(handle)


    class Playback(private val handle: JsAny) : AudioPlayback {

        override val isPlaying get() = playbackState(handle) == 1
        override val isPaused get() = playbackState(handle) == 2
        override val isStalled get() = false
        override val length get() = playbackLength(handle)

        override var position: Double
            get() = playbackPosition(handle)
            set(value) = setPlaybackPosition(handle, value)

        override var volume = 1f
            set(value) {
                field = value
                setPlaybackVolume(handle, value)
            }

        override var pitch = 1f
            set(value) {
                field = value
                setPlaybackRate(handle, value)
            }

        // As BASS's samples, a sample's speed is its pitch.
        override var speed = 1f
        override var adjustPitch = true

        override var looping = false
            set(value) {
                field = value
                setPlaybackLooping(handle, value)
            }

        override fun play(restart: Boolean) = playPlayback(handle, restart)
        override fun pause() = pausePlayback(handle)
        override fun stop() = stopPlayback(handle)
    }
}


// knownDuration: its duration as read from the file's headers, until the element knows it.
private class WebAudioStream(private val handle: JsAny, private val knownDuration: Double) : AudioStream() {

    override val isPlaying get() = streamState(handle) == 1
    override val isPaused get() = streamState(handle) == 2
    override val isStalled get() = streamState(handle) == 3
    override val length get() = streamLength(handle).takeIf { it > 0.0 } ?: knownDuration

    override var position: Double
        get() = streamPosition(handle)
        set(value) {
            require(value >= 0.0) { "Position cannot be negative" }
            setStreamPosition(handle, value)
        }

    override var volume = 1f
        set(value) {
            field = value
            setStreamVolume(handle, value)
        }

    override var pitch = 1f
        set(value) {
            field = value
            updateRate()
        }

    override var speed = 1f
        set(value) {
            field = value
            updateRate()
        }

    override var adjustPitch = false
        set(value) {
            field = value
            updateRate()
        }

    override var looping = false
        set(value) {
            field = value
            setStreamLooping(handle, value)
        }

    // The rate over the sample rate media elements are taken to play at.
    override var frequency = BASE_FREQUENCY
        set(value) {
            field = value
            setStreamRate(handle, value / BASE_FREQUENCY, false)
        }

    override var onEnd: (() -> Unit)? = null

    override var lowPassCutoff = MAX_LOW_PASS_CUTOFF
        set(value) {
            field = value
            setStreamFilter(handle, true, value, value < MAX_LOW_PASS_CUTOFF)
        }

    override var highPassCutoff = 0f
        set(value) {
            field = value
            setStreamFilter(handle, false, value, value > 0f)
        }


    init {
        setStreamOnEnd(handle) { onEnd?.invoke() }
    }


    // As BASS: the pitch always changes the frequency, the speed too when adjusting the pitch, and the
    // tempo otherwise. A media element can't shift the pitch while keeping a tempo, so the pitch is
    // only kept at a pitch of 1.
    private fun updateRate() {
        setStreamRate(handle, pitch * speed, !adjustPitch && pitch == 1f)
    }

    override fun readFFT(): FloatArray? {
        if (!isPlaying) return null
        return streamFFT(handle)?.toFloatArray()
    }

    override fun play(restart: Boolean) = playStream(handle, restart)
    override fun pause() = pauseStream(handle)
    override fun stop() = stopStream(handle)
    override fun dispose() = disposeStream(handle)


    private companion object {
        const val BASE_FREQUENCY = 44100f
    }
}


//region JavaScript

private fun isAudioSupported(): Boolean = js("typeof AudioContext !== 'undefined'")

// The context, resumed on the first interaction the browser allows audio after.
private fun initializeAudio(): Unit = js("""{
    if (globalThis.__verktexAudio) return;
    const context = new AudioContext({ latencyHint: 'interactive' });
    globalThis.__verktexAudio = context;
    const resume = () => { if (context.state !== 'running') context.resume().catch(() => {}); };
    for (const type of ['pointerdown', 'pointerup', 'keydown', 'touchend']) {
        window.addEventListener(type, resume, { capture: true });
    }
    resume();
}""")

private fun audioOutputLatency(): Double = js("""{
    const context = globalThis.__verktexAudio;
    return context ? (context.outputLatency || 0) + (context.baseLatency || 0) : 0;
}""")

private fun createSampleJs(bytes: Uint8Array, onFailed: (JsString) -> Unit): JsAny = js("""{
    const context = globalThis.__verktexAudio;
    const sample = { buffer: null };
    context.decodeAudioData(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength))
        .then(buffer => { sample.buffer = buffer; })
        .catch(error => onFailed(String(error)));
    return sample;
}""")

private fun disposeSampleJs(sample: JsAny): Unit = js("{ sample.buffer = null; }")

// state: 0 stopped, 1 playing, 2 paused. A source node plays once, a new one is made for each play.
private fun createSamplePlaybackJs(sample: JsAny): JsAny = js("""{
    const context = globalThis.__verktexAudio;
    const gain = context.createGain();
    gain.connect(context.destination);
    const playback = {
        sample, gain, source: null, state: 0, offset: 0, startedAt: 0, rate: 1, loop: false,
        duration() { return sample.buffer ? sample.buffer.duration : 0; },
        position() {
            if (playback.state !== 1) return playback.offset;
            const position = playback.offset + (context.currentTime - playback.startedAt) * playback.rate;
            const duration = playback.duration();
            return playback.loop && duration > 0 ? position % duration : Math.min(position, duration);
        },
        halt() {
            if (playback.source) {
                playback.source.onended = null;
                try { playback.source.stop(); } catch (e) {}
                playback.source.disconnect();
                playback.source = null;
            }
        },
        start() {
            playback.halt();
            if (!sample.buffer) { playback.state = 0; return; }
            const source = context.createBufferSource();
            source.buffer = sample.buffer;
            source.loop = playback.loop;
            source.playbackRate.value = playback.rate;
            source.connect(gain);
            source.onended = () => {
                if (playback.source !== source) return;
                playback.source = null;
                playback.state = 0;
                playback.offset = 0;
            };
            source.start(0, Math.min(playback.offset, sample.buffer.duration));
            playback.source = source;
            playback.startedAt = context.currentTime;
            playback.state = 1;
        },
    };
    return playback;
}""")

private fun playbackState(playback: JsAny): Int = js("playback.state")
private fun playbackLength(playback: JsAny): Double = js("playback.duration()")
private fun playbackPosition(playback: JsAny): Double = js("playback.position()")

private fun setPlaybackPosition(playback: JsAny, position: Double): Unit = js("""{
    playback.offset = position;
    if (playback.state === 1) playback.start();
}""")

private fun setPlaybackVolume(playback: JsAny, volume: Float): Unit = js("{ playback.gain.gain.value = volume; }")

private fun setPlaybackRate(playback: JsAny, rate: Float): Unit = js("""{
    if (playback.state === 1) { playback.offset = playback.position(); playback.startedAt = globalThis.__verktexAudio.currentTime; }
    playback.rate = rate;
    if (playback.source) playback.source.playbackRate.value = rate;
}""")

private fun setPlaybackLooping(playback: JsAny, looping: Boolean): Unit = js("""{
    playback.loop = looping;
    if (playback.source) playback.source.loop = looping;
}""")

private fun playPlayback(playback: JsAny, restart: Boolean): Unit = js("""{
    if (playback.state === 1 && !restart) return;
    if (restart) playback.offset = 0;
    playback.start();
}""")

private fun pausePlayback(playback: JsAny): Unit = js("""{
    if (playback.state !== 1) return;
    playback.offset = playback.position();
    playback.halt();
    playback.state = 2;
}""")

private fun stopPlayback(playback: JsAny): Unit = js("""{
    playback.halt();
    playback.state = 0;
    playback.offset = 0;
}""")

// A media element, through high and low pass filters (all-pass while off), an analyser and a gain.
// Over a URL, the element plays on its own. state: 0 stopped, 1 playing, 2 paused, 3 stalled.
private fun createStreamJs(bytes: Uint8Array?, url: String?): JsAny = js("""{
    const context = globalThis.__verktexAudio;
    const element = new Audio();
    element.preload = 'auto';
    element.preservesPitch = false;
    const stream = {
        element, state: 0, waiting: false, onEnd: null, objectUrl: null, graph: null,
        // The element's time only moves every few milliseconds: the position is extrapolated from
        // when it last moved, by at most a tenth of a second.
        lastTime: 0, lastNow: 0,
        position() {
            const time = element.currentTime;
            const now = performance.now();
            if (time !== stream.lastTime || stream.state !== 1 || stream.waiting) {
                stream.lastTime = time;
                stream.lastNow = now;
                return time;
            }
            return time + Math.min((now - stream.lastNow) / 1000 * element.playbackRate, 0.1);
        },
    };

    if (bytes) {
        stream.objectUrl = URL.createObjectURL(new Blob([bytes]));
        element.src = stream.objectUrl;

        const source = context.createMediaElementSource(element);
        const highPass = context.createBiquadFilter();
        const lowPass = context.createBiquadFilter();
        const analyser = context.createAnalyser();
        const gain = context.createGain();
        highPass.type = 'allpass';
        lowPass.type = 'allpass';
        analyser.fftSize = 1024;
        analyser.smoothingTimeConstant = 0;
        source.connect(highPass).connect(lowPass).connect(analyser).connect(gain).connect(context.destination);
        stream.graph = { source, highPass, lowPass, analyser, gain, spectrum: new Float32Array(analyser.frequencyBinCount) };
    } else {
        element.src = url;
    }

    element.addEventListener('waiting', () => { stream.waiting = true; });
    element.addEventListener('playing', () => { stream.waiting = false; });
    element.addEventListener('ended', () => {
        if (element.loop) return;
        stream.state = 0;
        if (stream.onEnd) stream.onEnd();
    });
    return stream;
}""")

private fun streamState(stream: JsAny): Int = js("stream.state === 1 && stream.waiting ? 3 : stream.state")
private fun streamLength(stream: JsAny): Double = js("isFinite(stream.element.duration) ? stream.element.duration : 0")
private fun streamPosition(stream: JsAny): Double = js("stream.position()")

private fun setStreamPosition(stream: JsAny, position: Double): Unit = js("""{
    stream.element.currentTime = position;
    stream.lastTime = position;
    stream.lastNow = performance.now();
}""")

private fun setStreamVolume(stream: JsAny, volume: Float): Unit = js("""{
    if (stream.graph) stream.graph.gain.gain.value = volume; else stream.element.volume = Math.min(Math.max(volume, 0), 1);
}""")

private fun setStreamRate(stream: JsAny, rate: Float, preservesPitch: Boolean): Unit = js("""{
    stream.element.preservesPitch = preservesPitch;
    stream.element.playbackRate = Math.min(Math.max(rate, 0.0625), 16);
}""")

private fun setStreamLooping(stream: JsAny, looping: Boolean): Unit = js("{ stream.element.loop = looping; }")

// Web Audio's Q of the low and high pass filters is in decibels: -3.01 dB is BASS's Butterworth Q.
private fun setStreamFilter(stream: JsAny, isLowPass: Boolean, cutoff: Float, enabled: Boolean): Unit = js("""{
    if (!stream.graph) return;
    const filter = isLowPass ? stream.graph.lowPass : stream.graph.highPass;
    if (!enabled) { filter.type = 'allpass'; return; }
    filter.type = isLowPass ? 'lowpass' : 'highpass';
    filter.frequency.value = Math.min(Math.max(cutoff, 1), globalThis.__verktexAudio.sampleRate / 2 - 1);
    filter.Q.value = -3.0103;
}""")

private fun setStreamOnEnd(stream: JsAny, onEnd: () -> Unit): Unit = js("{ stream.onEnd = onEnd; }")

// The analyser's decibels as BASS's linear magnitudes, half the FFT's size.
private fun streamFFT(stream: JsAny): Float32Array? = js("""{
    if (!stream.graph) return null;
    const spectrum = stream.graph.spectrum;
    stream.graph.analyser.getFloatFrequencyData(spectrum);
    for (let i = 0; i < spectrum.length; i++) spectrum[i] = Math.pow(10, spectrum[i] / 20);
    return spectrum;
}""")

private fun playStream(stream: JsAny, restart: Boolean): Unit = js("""{
    if (stream.state === 1 && !restart) return;
    if (restart) stream.element.currentTime = 0;
    stream.state = 1;
    stream.lastNow = performance.now();
    stream.element.play().catch(() => {});
}""")

private fun pauseStream(stream: JsAny): Unit = js("""{
    if (stream.state !== 1) return;
    stream.element.pause();
    stream.state = 2;
}""")

private fun stopStream(stream: JsAny): Unit = js("""{
    stream.element.pause();
    stream.element.currentTime = 0;
    stream.state = 0;
}""")

private fun disposeStream(stream: JsAny): Unit = js("""{
    stream.element.pause();
    stream.state = 0;
    if (stream.graph) { stream.graph.source.disconnect(); stream.graph.gain.disconnect(); }
    stream.element.removeAttribute('src');
    stream.element.load();
    if (stream.objectUrl) URL.revokeObjectURL(stream.objectUrl);
}""")

//endregion
