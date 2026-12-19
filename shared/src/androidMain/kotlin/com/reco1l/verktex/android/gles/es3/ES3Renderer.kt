package com.reco1l.verktex.android.gles.es3

import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.android.gles.ESContext
import com.reco1l.verktex.android.gles.ESRenderer
import com.reco1l.verktex.android.AndroidWindow
import com.reco1l.verktex.graphics.GPUBackend

/**
 * The [ESRenderer] of OpenGL ES 3.0 and up, which also measures the GPU time of each frame.
 */
class ES3Renderer(
    context: ESContext,
    device: ES3Device,
    window: AndroidWindow,
) : ESRenderer(context, device, window, ES3CommandExecutor()) {

    override val backend: GPUBackend
        get() = GPUBackend.OpenGLES3

    private val gpuTimer = ES3GpuTimer()


    override fun onFrameBegin() {
        // Its queries and the reads of the disjoint flag cost every frame, they're only made while the overlay shows
        // the GPU's time. The results still pending are read anyway.
        if (Verktex.isPerformanceOverlayShown) {
            gpuTimer.begin()
        }
    }

    override fun onFrameExecuted() {
        gpuTimer.end()
        PerformanceStats.gpuTime = gpuTimer.gpuTime
    }
}
