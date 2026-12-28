package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.web.WebWindow

/**
 * The WebGL 2 implementation of [Renderer], a port of the desktop's OpenGL 3.3 one.
 */
class GLRenderer(
    override val context: WebGLContext,
    override val device: GLDevice,
) : Renderer() {

    override val window: WebWindow
        get() = context.window

    override val backend: GPUBackend
        get() = GPUBackend.WebGL2

    override var version: String = context.version

    // copyTexSubImage2D copies the framebuffer, which starts at the bottom.
    override val framebufferOrigin: FramebufferOrigin
        get() = FramebufferOrigin.BottomLeft

    override val supportsRenderTargets: Boolean
        get() = true

    private val executor = GLCommandExecutor(isMultisampled = context.sampleCount > 1)


    init {
        device.refreshCapabilities()
        // Only creates the shader objects, they're compiled when first bound.
        createBuiltInShaders()
    }


    override fun prepareFrame(): Boolean {
        return context.acquireFrame()
    }

    override fun begin() {
        super.begin()

        gl.viewport(0, 0, window.windowWidth, window.windowHeight)
    }

    override fun end() {
        // The canvas keeps what it shows when nothing is drawn to it in an animation frame.
        if (skipFrame(mustDraw = context.onBeforePresent != null)) return

        // Textures and glyphs were uploaded while recording, the cached state is stale.
        executor.resetState()

        // Cleared once the frame was recorded, with the color the scrims folded into it left, see Renderer.foldScrim.
        val clear = frameClearColor
        gl.clearColor(clear[0], clear[1], clear[2], clear[3])
        // The executor sets its state again from its first command, a clear only follows these two.
        gl.disable(GL.SCISSOR_TEST)
        gl.depthMask(true)
        gl.clear(GL.COLOR_BUFFER_BIT or GL.DEPTH_BUFFER_BIT or GL.STENCIL_BUFFER_BIT)

        super.end()
        executor.finishFrame(window.windowWidth, window.windowHeight)

        context.present()
    }

    override fun drawCommand(command: DrawCommand) {
        executor.execute(command, window.windowWidth, window.windowHeight)
    }
}
