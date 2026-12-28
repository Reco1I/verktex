package com.reco1l.verktex.android.gles

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import com.reco1l.verktex.Logger
import com.reco1l.verktex.android.AndroidWindow
import com.reco1l.verktex.android.VSyncWaiter
import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.VSyncMode

/**
 * The EGL context the OpenGL ES backends draw with.
 *
 * @param preferredVersion The version to create the context with. When ES 3 is preferred but
 * unavailable, an ES 2 context is created instead, see [esVersion].
 * @param antiAliasing The samples to look for in the window's configuration, the most below them the device has
 * otherwise, see [sampleCount].
 */
class ESContext(
    private val window: AndroidWindow,
    preferredVersion: ESVersion = ESVersion.ES3,
    private val antiAliasing: AntiAliasing = AntiAliasing.Off,
) : GPUContext {

    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)

    private val config: EGLConfig
    private val context: EGLContext

    /**
     * The OpenGL ES version the context was created with, which decides the backend to use.
     */
    val esVersion: ESVersion

    override val sampleCount: Int

    // The window surface only exists while the Android surface is valid, so it is created lazily on
    // the draw thread instead of when the context is constructed.
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    /**
     * Changes each time the surface is made again, as an application comes back to the foreground or it's resized.
     */
    var surfaceGeneration = -1
        private set

    override val version: String
        get() = EGL14.eglQueryString(display, EGL14.EGL_VERSION)

    @Volatile
    override var vsyncMode = VSyncMode.On

    /**
     * Whether frames can be given a presentation time (`EGL_ANDROID_presentation_time`), which every mode but
     * [VSyncMode.On] gives them so the display shows the newest one.
     */
    private val hasPresentationTime: Boolean

    // Whether the age of the surface's buffer can be read, EGL_EXT_buffer_age's, which EGL_KHR_partial_update has too.
    private val hasBufferAge: Boolean

    // Made the first time a part of the window is drawn, null where the device doesn't have it.
    private val damageRegion: EGLDamageRegion? by lazy(LazyThreadSafetyMode.NONE) {
        if (hasPartialUpdate) EGLDamageRegion.create() else null
    }
    private val hasPartialUpdate: Boolean
    private var damageRegionFailed = false

    private val queried = IntArray(1)

    override val bufferAge: Int
        get() {
            if (!hasBufferAge || sampleCount > 1 || !EGL14.eglQuerySurface(display, surface, EGL_BUFFER_AGE, queried, 0)) return 0
            return queried[0].coerceAtLeast(0)
        }

    /**
     * Tells the GPU that the frame draws only in [rects], after reading [bufferAge] and before drawing, see
     * [EGLDamageRegion]. Where it can't be told nothing changes, drawing is limited to them anyway.
     */
    fun setDamageRegion(rects: IntArray, windowHeight: Int) {
        val region = damageRegion ?: return
        if (rects.isNotEmpty() && !region.set(display, surface, rects, windowHeight) && !damageRegionFailed) {
            damageRegionFailed = true
            Logger.w("ESContext", "Couldn't set the damage region, error: ${EGL14.eglGetError()}")
        }
    }

    override val supportsLowLatencyVSync: Boolean
        get() = hasPresentationTime

    // The mode of the frame being drawn, read once in acquireFrame so a frame is presented as it was started.
    private var frameMode = VSyncMode.On

    /**
     * Whether the last [present] could show its frame.
     */
    var isPresented = false
        private set

    // The swap interval set on the surface, -1 until one is set on it.
    private var swapInterval = -1

    // Whether the surface stamps frames with the presentation time it was last given, rather than the time
    // they're queued at.
    private var isPresentationTimeSet = false

    // Paces drawing under low latency vsync, made the first time it's used.
    private var vsyncWaiter: VSyncWaiter? = null


    init {
        EGL14.eglInitialize(display, null, 0, null, 0)
        EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API)

        val candidates = ESVersion.entries.filter { it.clientVersion <= preferredVersion.clientVersion }
        var created: Pair<EGLConfig, EGLContext>? = null
        var createdVersion = preferredVersion

        for (candidate in candidates) {
            created = tryCreate(candidate)

            if (created != null) {
                createdVersion = candidate
                break
            }
            Logger.w("ESContext", "Couldn't create an OpenGL ES ${candidate.clientVersion} context, error: ${EGL14.eglGetError()}")
        }

        if (created == null) {
            throw IllegalStateException("Failed to create an EGL context, the device may not support OpenGL ES 2.0.")
        }

        config = created.first
        context = created.second
        esVersion = createdVersion

        EGL14.eglGetConfigAttrib(display, config, EGL14.EGL_SAMPLES, queried, 0)
        sampleCount = queried[0].coerceAtLeast(1)
        Logger.i("ESContext", "Samples per pixel: $sampleCount")

        val extensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS)?.split(' ').orEmpty()
        hasPresentationTime = "EGL_ANDROID_presentation_time" in extensions
        hasPartialUpdate = "EGL_KHR_partial_update" in extensions
        hasBufferAge = hasPartialUpdate || "EGL_EXT_buffer_age" in extensions
        Logger.i("ESContext", "Buffer age: $hasBufferAge, partial update: $hasPartialUpdate")
    }

    private fun tryCreate(version: ESVersion): Pair<EGLConfig, EGLContext>? {
        val renderableType = when (version) {
            ESVersion.ES3 -> EGLExt.EGL_OPENGL_ES3_BIT_KHR
            ESVersion.ES2 -> EGL14.EGL_OPENGL_ES2_BIT
        }

        // From the samples asked for down to none.
        var samples = antiAliasing.samples
        var config = chooseConfig(renderableType, samples)
        while (config == null && samples > 1) {
            samples /= 2
            config = chooseConfig(renderableType, samples)
        }
        if (config == null) return null

        val context = EGL14.eglCreateContext(
            display,
            config,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, version.clientVersion, EGL14.EGL_NONE),
            0
        )

        if (context == null || context == EGL14.EGL_NO_CONTEXT) {
            return null
        }

        return config to context
    }

    private fun chooseConfig(renderableType: Int, samples: Int): EGLConfig? {
        val configAttributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, renderableType,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            // No stencil: nothing draws with it, and a tiler would keep it for every pixel. EGL prefers the
            // configurations with the smallest stencil and depth that satisfy these.
            EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_SAMPLE_BUFFERS, if (samples > 1) 1 else 0,
            EGL14.EGL_SAMPLES, if (samples > 1) samples else 0,
            EGL14.EGL_NONE
        )

        val configs = arrayOfNulls<EGLConfig>(1)
        val configsAvailable = IntArray(1)

        val chosen = EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, configs.size, configsAvailable, 0)
        val config = configs[0]

        return if (chosen && configsAvailable[0] > 0) config else null
    }


    /**
     * Makes the context current on the calling thread, (re)creating the window surface if needed.
     *
     * @return `false` if there is no valid surface to render to, in which case the frame should be skipped.
     */
    override fun acquireFrame(): Boolean {
        if (!window.hasSurface) {
            releaseSurface()
            return false
        }

        if (surface == EGL14.EGL_NO_SURFACE || surfaceGeneration != window.surfaceGeneration) {
            releaseSurface()

            surfaceGeneration = window.surfaceGeneration
            // Both belong to the surface, a new one starts with the defaults.
            swapInterval = -1
            isPresentationTimeSet = false
            surface = EGL14.eglCreateWindowSurface(
                display,
                config,
                window.holder.surface,
                intArrayOf(EGL14.EGL_NONE),
                0
            )

            if (surface == EGL14.EGL_NO_SURFACE) {
                Logger.w("ESContext", "Failed to create EGL surface, error: ${EGL14.eglGetError()}")
                return false
            }
        }

        makeCurrent()

        var mode = vsyncMode
        if (mode == VSyncMode.LowLatency && !hasPresentationTime) {
            mode = VSyncMode.On
        }
        frameMode = mode

        // Low latency vsync keeps the interval of 1: the presentation time stops it from blocking each swap, but
        // the display still shows at most a frame per refresh, without tearing.
        val interval = if (mode == VSyncMode.Off) 0 else 1
        if (interval != swapInterval) {
            EGL14.eglSwapInterval(display, interval)
            swapInterval = interval
        }
        return true
    }

    private fun releaseSurface() {
        if (surface == EGL14.EGL_NO_SURFACE) return

        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        surface = EGL14.EGL_NO_SURFACE
    }


    private fun makeCurrent() {
        EGL14.eglMakeCurrent(
            display,
            surface,
            surface,
            context
        )
    }

    override fun present() {
        val mode = frameMode

        // Every mode but plain vsync stamps the frame with now, so the display shows the newest frame at its next
        // refresh and drops the older queued ones, instead of showing every queued frame in turn.
        if (mode != VSyncMode.On && hasPresentationTime) {
            // In CLOCK_MONOTONIC's time base, which System.nanoTime is on Android.
            EGLExt.eglPresentationTimeANDROID(display, surface, System.nanoTime())
            isPresentationTimeSet = true
        } else if (isPresentationTimeSet) {
            // The surface keeps stamping frames with the last time it was given until told otherwise.
            EGLExt.eglPresentationTimeANDROID(display, surface, NATIVE_WINDOW_TIMESTAMP_AUTO)
            isPresentationTimeSet = false
        }

        isPresented = EGL14.eglSwapBuffers(display, surface)

        if (mode == VSyncMode.LowLatency) {
            val waiter = vsyncWaiter ?: VSyncWaiter().also { vsyncWaiter = it }
            waiter.waitForVSync()
        }
    }

    override fun destroy() {
        vsyncWaiter?.quit()
        vsyncWaiter = null
        releaseSurface()
        EGL14.eglDestroyContext(display, context)
    }

    private companion object {

        /**
         * `EGL_BUFFER_AGE_KHR`, the same value as `EGL_BUFFER_AGE_EXT`.
         */
        const val EGL_BUFFER_AGE = 0x313D

        /**
         * `NATIVE_WINDOW_TIMESTAMP_AUTO` of `system/window.h`: frames are stamped with the time they're queued at,
         * the default.
         */
        const val NATIVE_WINDOW_TIMESTAMP_AUTO = Long.MIN_VALUE
    }
}
