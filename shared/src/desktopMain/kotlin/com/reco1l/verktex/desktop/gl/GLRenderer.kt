package com.reco1l.verktex.desktop.gl

import com.reco1l.verktex.desktop.DesktopWindow
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.graphics.Renderer
import org.lwjgl.opengl.GL33.*

/**
 * The OpenGL 3.3 implementation of [Renderer], a port of the OpenGL ES 3 one.
 *
 * Unlike on Android, nothing here may call GL before the context is current on the draw thread (see
 * [GLContext]), so the version and the capabilities are read once it is.
 */
class GLRenderer(
    override val context: GLContext,
    override val device: GLDevice,
) : Renderer() {

    override val window: DesktopWindow
        get() = context.window

    override val backend: GPUBackend
        get() = GPUBackend.OpenGL

    override var version: String = "OpenGL"

    // glCopyTexSubImage2D copies the framebuffer, which starts at the bottom.
    override val framebufferOrigin: FramebufferOrigin
        get() = FramebufferOrigin.BottomLeft

    override val supportsRenderTargets: Boolean
        get() = true

    private val executor = GLCommandExecutor()


    init {
        // Only creates the shader objects, they're compiled when first bound on the draw thread.
        createBuiltInShaders()

        context.onCurrent = {
            device.refreshCapabilities()
            version = context.version
        }
    }


    override fun prepareFrame(): Boolean {
        return context.acquireFrame()
    }

    override fun begin() {
        super.begin()

        glViewport(0, 0, window.windowWidth, window.windowHeight)
    }

    override fun end() {
        // Something reads the frame back before it's presented.
        if (skipFrame(mustDraw = context.onBeforePresent != null)) return

        val redrawn = findRedrawn()

        // Textures and glyphs were uploaded while recording, the cached state is stale.
        executor.resetState()

        // Cleared once the frame was recorded, with the color the scrims folded into it left, see Renderer.foldScrim.
        val clear = frameClearColor
        glClearColor(clear[0], clear[1], clear[2], clear[3])
        // The executor sets its state again from its first command, a clear only follows these two.
        glDisable(GL_SCISSOR_TEST)
        glDepthMask(true)
        if (redrawn == null) {
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
        } else if (redrawn.isNotEmpty()) {
            glEnable(GL_SCISSOR_TEST)
            for (i in redrawn.indices step 4) {
                glScissor(redrawn[i], window.windowHeight - redrawn[i + 3], redrawn[i + 2] - redrawn[i], redrawn[i + 3] - redrawn[i + 1])
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
            }
            glDisable(GL_SCISSOR_TEST)
        }

        super.end()
        executor.finishFrame(window.windowWidth, window.windowHeight)

        context.present()
    }

    override fun drawCommand(command: DrawCommand) {
        executor.execute(command, window.windowWidth, window.windowHeight)
    }
}
