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

    private val executor = GLCommandExecutor()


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
        gl.clearColor(0f, 0f, 0f, 1f)
        gl.depthMask(true)
        gl.clear(GL.COLOR_BUFFER_BIT or GL.DEPTH_BUFFER_BIT or GL.STENCIL_BUFFER_BIT)
    }

    override fun end() {
        // Textures and glyphs were uploaded while recording, the cached state is stale.
        executor.resetState()
        super.end()

        context.present()
    }

    override fun drawCommand(command: DrawCommand) {
        executor.execute(command, window.windowWidth, window.windowHeight)
    }
}
