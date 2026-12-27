package com.reco1l.verktex.android.gles

import android.opengl.GLES20
import com.reco1l.verktex.Logger
import com.reco1l.verktex.android.AndroidWindow
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.Renderer

/**
 * The OpenGL ES implementation of [Renderer], common to every version. Each backend
 * provides the [executor] running the draw commands.
 */
abstract class ESRenderer(
    override val context: ESContext,
    override val device: ESDevice,
    override val window: AndroidWindow,
    protected val executor: ESCommandExecutor,
) : Renderer() {

    final override var version: String

    // glCopyTexSubImage2D copies the framebuffer, which starts at the bottom.
    override val framebufferOrigin: FramebufferOrigin
        get() = FramebufferOrigin.BottomLeft

    override val supportsRenderTargets: Boolean
        get() = true


    init {
        createBuiltInShaders()

        version = GLES20.glGetString(GLES20.GL_VERSION) ?: run {
            Logger.w("ESRenderer", "Couldn't retrieve OpenGL ES version.")
            "Unknown OpenGL ES version"
        }
    }

    private var capabilitiesRefreshed = false

    private var drawnSurfaceGeneration = -1

    override fun prepareFrame(): Boolean {
        if (!context.acquireFrame()) return false

        // A new surface has nothing to show yet.
        if (context.surfaceGeneration != drawnSurfaceGeneration) {
            drawnSurfaceGeneration = context.surfaceGeneration
            invalidateFrame()
        }

        // The context is current on the draw thread from here on, the device was created without one.
        if (!capabilitiesRefreshed) {
            capabilitiesRefreshed = true
            device.refreshCapabilities()
            onContextReady()
        }
        return true
    }

    override fun begin() {
        super.begin()

        GLES20.glViewport(0, 0, window.windowWidth, window.windowHeight)
    }

    override fun end() {
        if (skipFrame()) return

        onFrameBegin()

        val redrawn = findRedrawn()
        if (redrawn != null) context.setDamageRegion(redrawn, window.windowHeight)

        // Textures and glyphs were uploaded while recording, the cached state is stale.
        executor.resetState()

        // Cleared once the frame was recorded, with the color the scrims folded into it left, see Renderer.foldScrim.
        val clear = frameClearColor
        GLES20.glClearColor(clear[0], clear[1], clear[2], clear[3])
        // The executor sets its state again from its first command, a clear only follows these two.
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glDepthMask(true)
        if (redrawn == null) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT or GLES20.GL_STENCIL_BUFFER_BIT)
        } else if (redrawn.isNotEmpty()) {
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            for (i in redrawn.indices step 4) {
                GLES20.glScissor(redrawn[i], window.windowHeight - redrawn[i + 3], redrawn[i + 2] - redrawn[i], redrawn[i + 3] - redrawn[i + 1])
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT or GLES20.GL_STENCIL_BUFFER_BIT)
            }
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        }

        super.end()
        executor.finishFrame(window.windowWidth, window.windowHeight)

        onFrameExecuted()

        context.present()
        if (!context.isPresented) invalidateFrame()
    }

    override fun drawCommand(command: DrawCommand) {
        executor.execute(command, window.windowWidth, window.windowHeight)
    }


    /**
     * Called on the draw thread the first time the context is current.
     */
    protected open fun onContextReady() = Unit

    /**
     * Called before a frame's commands are executed and the window is cleared, not for skipped ones.
     */
    protected open fun onFrameBegin() = Unit

    /**
     * Called once the frame's commands were executed, before the buffers are swapped.
     */
    protected open fun onFrameExecuted() = Unit
}
