package com.reco1l.verktex.android.gles.es2

import com.reco1l.verktex.android.AndroidWindow
import com.reco1l.verktex.android.gles.ESContext
import com.reco1l.verktex.android.gles.ESRenderer
import com.reco1l.verktex.graphics.GPUBackend

/**
 * The [ESRenderer] of OpenGL ES 2.0. It has no GPU timer, timer queries are only reachable through
 * extension entry points Android doesn't bind.
 */
class ES2Renderer(
    context: ESContext,
    device: ES2Device,
    window: AndroidWindow,
) : ESRenderer(context, device, window, ES2CommandExecutor()) {

    override val backend: GPUBackend
        get() = GPUBackend.OpenGLES2
}
