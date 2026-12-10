package com.reco1l.verktex

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.getSystemService
import com.reco1l.verktex.android.AndroidGameHost
import com.reco1l.verktex.android.AndroidHaptics
import com.reco1l.verktex.android.AndroidProvider
import com.reco1l.verktex.android.WebPageActivity
import com.reco1l.verktex.android.isVulkanAvailable
import com.reco1l.verktex.android.video.ExoPlayerVideoDecoder
import com.reco1l.verktex.audio.AudioBackend
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.io.systemFileSystem
import com.reco1l.verktex.video.VideoDecoder
import com.reco1l.verktex.worker.LoopWorker
import com.reco1l.verktex.worker.ThreadLoopWorker
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.time.Duration
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

/**
 * The Android platform, over the activity that hosts the engine, see [attach].
 */
actual object Platform {

    @Volatile
    private var host: Host? = null

    private val attached: Host
        get() = host ?: throw IllegalStateException("The platform isn't attached to a host yet")

    // The application's context, for what doesn't need the activity.
    private val context: Context
        get() = attached.context

    // The activity hosting the engine, null once it's gone.
    private val activity: AndroidGameHost?
        get() = attached.activity

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }


    /**
     * Attaches the platform to the [activity] that hosts the engine. It's only weakly referenced,
     * so a destroyed activity isn't kept alive by the platform.
     */
    internal fun attach(activity: AndroidGameHost) {
        host = Host(activity)
    }


    actual val target = PlatformTarget.Android

    actual val provider: Provider
        get() = attached.provider

    actual val uptimeMillis: Long
        get() = SystemClock.uptimeMillis()

    actual val processorCount: Int
        get() = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    actual val fileSystem: FileSystem
        get() = systemFileSystem

    actual val storage: PlatformStorage
        get() {
            val isMounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED

            @Suppress("DEPRECATION")
            return PlatformStorage(
                dataDirectory = context.filesDir.toOkioPath(),
                cacheDirectory = context.cacheDir.toOkioPath(),
                externalDirectory = if (isMounted) Environment.getExternalStorageDirectory().toOkioPath() else null,
                downloadsDirectory = if (isMounted) {
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.toOkioPath()
                } else null,
            )
        }

    // Oboe, over the engine's native audio core, is opted into: see createAudioDriver.
    actual val availableAudioBackends: List<AudioBackend> = listOf(AudioBackend.BASS, AudioBackend.Oboe)

    @Volatile
    actual var resolutionScale = 1f

    // The whole display, system bars included: the engine draws edge to edge.
    actual val currentDisplay: PlatformDisplay
        get() = attached.display

    actual val usesVirtualKeyboard = true

    actual val systemLocale: String
        get() = if (host != null) Locale.getDefault().toLanguageTag() else "en"

    actual val application: PlatformApplication
        get() = host?.application ?: PlatformApplication()

    actual val isInForeground: Boolean
        get() = activity?.isInForeground ?: false

    // Without OpenGL ES 3 or with less than 2 GB of memory.
    actual val isLowEndDevice: Boolean
        get() = attached.isLowEndDevice

    actual val availableGraphicsBackends: List<GPUBackend>
        get() = listOfNotNull(
            GPUBackend.Auto,
            GPUBackend.OpenGLES3,
            GPUBackend.OpenGLES2,
            GPUBackend.Vulkan.takeIf { isVulkanAvailable(context) },
        )

    actual val haptics: Haptics?
        get() = attached.haptics

    // The alternative refresh rates of the display are only known from Android 12.
    actual val canForceMaxRefreshRate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    actual val canScaleResolution = true

    actual var forceMaxRefreshRate = false
        set(value) {
            field = value
            applyForceMaxRefreshRate(value)
        }

    actual val canPickFiles: Boolean
        get() = activity != null

    // The thread's handler ends the application, reporting the crash.
    actual var onUncaughtException: (Throwable) -> Unit = { throwable ->
        val thread = Thread.currentThread()
        val handler = if (host != null) thread.uncaughtExceptionHandler else null

        handler?.uncaughtException(thread, throwable) ?: throw throwable
    }

    // External textures are what the decoder draws into, some backends can't show them (e.g. Vulkan before Android 10).
    actual val canPlayVideos: Boolean
        get() {
            context
            return Verktex.graphics.device.capabilities.supportsExternalTextures
        }


    actual fun openWebPage(url: String, userAgent: String?) {
        WebPageActivity.open(activity ?: context, url, userAgent)
    }

    actual fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    actual fun createLoopWorker(name: String, minimumInterval: Duration, onLoop: () -> Unit): LoopWorker {
        context
        return object : ThreadLoopWorker(name, minimumInterval) {
            override fun onLoop() = onLoop()
        }
    }

    actual fun runOnMainThread(block: () -> Unit) {
        context
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    actual fun exit() {
        activity?.finish()
    }

    actual fun copyToClipboard(text: String, label: String) {
        context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    actual fun pickFiles(filter: FileFilter, onPicked: (List<Path>) -> Unit) {
        val activity = activity ?: return

        // Most extensions (e.g. .osz) have no registered type: every file is offered, the picked ones checked.
        val mimeTypes = if (filter.extensions.isNotEmpty() || filter.mimeTypes.isEmpty()) arrayOf("*/*") else filter.mimeTypes.toTypedArray()

        runOnMainThread {
            // Registered when needed, since the engine's scenes aren't tied to the activity's lifecycle.
            var launcher: ActivityResultLauncher<Array<String>>? = null
            launcher = activity.activityResultRegistry.register("verktex.pickFiles", ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                launcher?.unregister()
                if (uris.isEmpty()) return@register

                Thread({
                    val folder = File(activity.cacheDir, "picked/${System.nanoTime()}")

                    val files = uris.mapIndexedNotNull { i, uri ->
                        try {
                            val name = FileFilter.safeName(displayName(activity, uri), "picked-$i")
                            if (!filter.accepts(name)) {
                                Logger.w("Platform", "Skipping the picked file $name, not one of ${filter.extensions}")
                                return@mapIndexedNotNull null
                            }

                            val file = File(File(folder, "$i").apply { mkdirs() }, name)
                            activity.contentResolver.openInputStream(uri)!!.use { input ->
                                file.outputStream().use { input.copyTo(it) }
                            }
                            file.toOkioPath()
                        } catch (e: Exception) {
                            Logger.e("Platform", "Couldn't read the picked file $uri", e)
                            null
                        }
                    }
                    if (files.isNotEmpty()) {
                        onPicked(files)
                    }
                }, "pickFiles").start()
            }
            launcher.launch(mimeTypes)
        }
    }

    // The name the provider shows for [uri], null if it doesn't tell.
    private fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: Exception) {
        Logger.e("Platform", "Couldn't query the name of $uri", e)
        null
    }

    actual fun createVideoDecoder(path: String): VideoDecoder? {
        return if (canPlayVideos) ExoPlayerVideoDecoder(context, path) else null
    }


    private fun applyForceMaxRefreshRate(enabled: Boolean) {
        val activity = activity ?: return

        activity.runOnUiThread {
            @Suppress("DEPRECATION")
            val display = activity.windowManager.defaultDisplay
            val fastestMode = display.supportedModes.maxByOrNull { it.refreshRate }

            val attributes = activity.window.attributes
            attributes.preferredDisplayModeId = if (enabled && fastestMode != null) fastestMode.modeId else 0

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                attributes.preferMinimalPostProcessing = enabled && display.isMinimalPostProcessingSupported
            }

            activity.window.attributes = attributes
        }
    }


    /**
     * What's read from the activity hosting the engine, once per host. It keeps the application's
     * context, and the activity only weakly: the platform is a singleton, which outlives activities.
     */
    private class Host(activity: AndroidGameHost) {

        private val activityReference = WeakReference(activity)

        val activity: AndroidGameHost?
            get() = activityReference.get()?.takeUnless { it.isDestroyed }

        val context: Context = activity.applicationContext

        val provider = AndroidProvider(context)

        val haptics: Haptics? by lazy { AndroidHaptics.create(context) }

        val display: PlatformDisplay = run {
            val metrics = DisplayMetrics()
            val windowManager = activity.getSystemService<WindowManager>()

            if (windowManager != null) {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(metrics)
            } else {
                metrics.setTo(activity.resources.displayMetrics)
            }

            PlatformDisplay(density = activity.resources.displayMetrics.density, width = metrics.widthPixels, height = metrics.heightPixels)
        }

        val application = activity.platformApplication

        val isLowEndDevice: Boolean by lazy {
            val activityManager = context.getSystemService<ActivityManager>() ?: return@lazy false

            if (activityManager.deviceConfigurationInfo.reqGlEsVersion < 0x30000) {
                return@lazy true
            }

            val memory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
            memory.totalMem / (1024 * 1024) < 2000
        }
    }
}
