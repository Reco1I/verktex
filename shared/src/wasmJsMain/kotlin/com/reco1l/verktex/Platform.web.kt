package com.reco1l.verktex

import com.reco1l.verktex.audio.AudioBackend
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.io.systemFileSystem
import com.reco1l.verktex.video.VideoDecoder
import com.reco1l.verktex.web.WebLoopWorker
import com.reco1l.verktex.web.WebProvider
import com.reco1l.verktex.web.toByteArray
import com.reco1l.verktex.worker.LoopWorker
import kotlin.time.Duration
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array

/**
 * The web platform, over the page that hosts the engine, see [attach]. Everything runs on the page's
 * single thread.
 */
actual object Platform {

    private var host: Host? = null

    private val attached: Host
        get() = host ?: throw IllegalStateException("The platform isn't attached to a host yet")


    /**
     * Attaches the platform to the page that hosts the engine.
     *
     * @param density The device pixel ratio of the page, which density independent sizes follow.
     * @param onExit What closing the application does, see [exit]. A page can't close itself.
     */
    internal fun attach(
        density: Float,
        width: Int,
        height: Int,
        application: PlatformApplication = PlatformApplication(),
        onExit: () -> Unit = {},
    ) {
        val storage = PlatformStorage(
            dataDirectory = "/data".toPath(),
            cacheDirectory = "/cache".toPath(),
            externalDirectory = null,
            downloadsDirectory = null,
        )

        fileSystem.createDirectories(storage.dataDirectory)
        fileSystem.createDirectories(storage.cacheDirectory)

        host = Host(
            display = PlatformDisplay(density = density, width = width, height = height),
            storage = storage,
            application = application,
            onExit = onExit,
        )
    }


    actual val target = PlatformTarget.Web

    actual val provider: Provider
        get() = attached.provider

    // The time base of the input events' timeStamp.
    actual val uptimeMillis: Long
        get() = performanceNow().toLong()

    actual val processorCount: Int
        get() = hardwareConcurrency().coerceAtLeast(1)

    actual val fileSystem: FileSystem
        get() = systemFileSystem

    actual val storage: PlatformStorage
        get() = attached.storage

    actual val availableAudioBackends: List<AudioBackend> = listOf(AudioBackend.WebAudio)

    actual var resolutionScale = 1f

    actual val currentDisplay: PlatformDisplay
        get() = attached.display

    // A phone's browser shows its keyboard for a focused text field, there's no way to tell which
    // keyboard the user has otherwise.
    actual val usesVirtualKeyboard: Boolean
        get() = isTouchDevice()

    actual val systemLocale: String
        get() = if (host != null) navigatorLanguage() else "en"

    actual val application: PlatformApplication
        get() = host?.application ?: PlatformApplication()

    actual val isInForeground: Boolean
        get() = isPageVisible()

    actual val isLowEndDevice: Boolean
        get() = false

    // WebGL 2 alone, there's nothing to choose.
    actual val availableGraphicsBackends: List<GPUBackend> = emptyList()

    actual val haptics: Haptics? by lazy {
        if (!canVibrate()) null else object : Haptics {
            override fun vibrate(milliseconds: Long, amplitude: Int) = vibrate(milliseconds.toInt())

            // The browser has no amplitudes, a vibration is on or off.
            override fun vibrate(timings: LongArray, amplitudes: IntArray) {
                vibratePattern(timings.joinToString(",") { it.toString() })
            }

            override fun cancel() = vibrate(0)
        }
    }

    actual val canForceMaxRefreshRate = false

    actual val canScaleResolution = false

    actual var forceMaxRefreshRate = false

    actual val canPickFiles: Boolean
        get() = host != null

    // Logged, a failed task doesn't end the application.
    actual var onUncaughtException: (Throwable) -> Unit = { throwable ->
        if (host != null) {
            Logger.e("Platform", "Uncaught exception in a task", throwable)
        } else {
            throw throwable
        }
    }

    actual val canPlayVideos: Boolean
        get() = false


    actual fun openWebPage(url: String, userAgent: String?) = openUrl(url)

    actual fun openUrl(url: String) = openWindow(url)

    // Every worker loops on the browser's animation frames, the draw after the rest.
    actual fun createLoopWorker(name: String, minimumInterval: Duration, onLoop: () -> Unit): LoopWorker {
        attached
        return WebLoopWorker(name, onLoop, order = if (name.startsWith("draw")) 1 else 0)
    }

    // There's a single thread, what runs on the main thread goes with the rest of the UI.
    actual fun runOnMainThread(block: () -> Unit) {
        attached
        Verktex.scheduleOnUpdate(block)
    }

    actual fun exit() = attached.onExit()

    actual fun copyToClipboard(text: String, label: String) = writeClipboard(text)

    // The files are copied into the cache, which lives in memory.
    actual fun pickFiles(filter: FileFilter, onPicked: (List<Path>) -> Unit) {
        val accept = (filter.extensions.map { ".$it" } + filter.mimeTypes).joinToString(",")
        pickFilesJs(accept) { names, contents ->
            copyPicked(names, contents).filter { filter.accepts(it.name) }.takeIf { it.isNotEmpty() }?.let(onPicked)
        }
    }

    /**
     * Calls [onDropped] with the files dropped on the page, copied into `/cache/picked` as the
     * picked ones are.
     */
    internal fun onFilesDropped(onDropped: (List<Path>) -> Unit) {
        installFileDropJs { names, contents -> copyPicked(names, contents).takeIf { it.isNotEmpty() }?.let(onDropped) }
    }

    // Each pick in a folder of its own, so files of the same name don't replace each other.
    private var pickCount = 0

    private fun copyPicked(names: JsStringArray, contents: JsBufferArray): List<Path> {
        val folder = attached.storage.cacheDirectory / "picked" / "${pickCount++}"
        val paths = ArrayList<Path>(names.length)
        fileSystem.createDirectories(folder)
        for (i in 0 until names.length) {
            val path = folder / FileFilter.safeName(names[i].toString(), "picked-$i")
            fileSystem.write(path) { write(Uint8Array(contents[i]).toByteArray()) }
            paths += path
        }
        return paths
    }

    actual fun createVideoDecoder(path: String): VideoDecoder? = null


    private class Host(
        val display: PlatformDisplay,
        val storage: PlatformStorage,
        val application: PlatformApplication,
        val onExit: () -> Unit,
    ) {
        val provider = WebProvider()
    }
}


private external interface JsStringArray : JsAny {
    val length: Int
}

private operator fun JsStringArray.get(index: Int): JsString = jsArrayGet(this, index)

private fun jsArrayGet(array: JsStringArray, index: Int): JsString = js("array[index]")

private external interface JsBufferArray : JsAny {
    val length: Int
}

private operator fun JsBufferArray.get(index: Int): ArrayBuffer = jsBufferGet(this, index)

private fun jsBufferGet(array: JsBufferArray, index: Int): ArrayBuffer = js("array[index]")


internal fun performanceNow(): Double = js("performance.now()")

private fun hardwareConcurrency(): Int = js("navigator.hardwareConcurrency || 1")

private fun navigatorLanguage(): String = js("navigator.language || 'en'")

private fun isPageVisible(): Boolean = js("document.visibilityState === 'visible'")

private fun isTouchDevice(): Boolean = js("window.matchMedia('(pointer: coarse)').matches")

private fun canVibrate(): Boolean = js("typeof navigator.vibrate === 'function'")

private fun vibrate(milliseconds: Int): Unit = js("{ navigator.vibrate(milliseconds); }")

private fun vibratePattern(pattern: String): Unit = js("{ navigator.vibrate(pattern.split(',').map(Number)); }")

private fun openWindow(url: String): Unit = js("{ window.open(url, '_blank', 'noopener'); }")

private fun writeClipboard(text: String): Unit = js("{ navigator.clipboard?.writeText(text).catch(() => {}); }")

// Files dropped anywhere on the page: dropping them doesn't open them in the tab.
private fun installFileDropJs(onDropped: (JsStringArray, JsBufferArray) -> Unit): Unit = js("""{
    window.addEventListener('dragover', event => { event.preventDefault(); event.dataTransfer.dropEffect = 'copy'; });
    window.addEventListener('drop', event => {
        event.preventDefault();
        const files = Array.from(event.dataTransfer.files || []);
        if (files.length === 0) return;
        Promise.all(files.map(file => file.arrayBuffer())).then(buffers => onDropped(files.map(file => file.name), buffers));
    });
}""")

private fun pickFilesJs(accept: String, onPicked: (JsStringArray, JsBufferArray) -> Unit): Unit = js("""{
    const input = document.createElement('input');
    input.type = 'file';
    input.multiple = true;
    if (accept) input.accept = accept;
    input.onchange = () => {
        const files = Array.from(input.files || []);
        Promise.all(files.map(file => file.arrayBuffer())).then(buffers => onPicked(files.map(file => file.name), buffers));
    };
    input.click();
}""")
