package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.web.WebWindow
import org.khronos.webgl.Uint8Array
import org.w3c.dom.HTMLCanvasElement

/**
 * The WebGL 2 context of the canvas. Frames are presented by the browser once the animation frame
 * that drew them returns, so [present] has nothing to do.
 */
class WebGLContext private constructor(val window: WebWindow, context: WebGL2RenderingContext) : GPUContext {

    override val version: String = "WebGL 2 (" + ((context.getParameter(GL.VERSION) as? JsString)?.toString() ?: "?") + ")"

    override val sampleCount: Int = (context.getParameter(GL.SAMPLES) as? JsNumber)?.toInt()?.coerceAtLeast(1) ?: 1

    /**
     * Called after a frame was drawn, before the browser presents it. Used to read the frame back
     * with [readPixels], e.g. for screenshots.
     */
    var onBeforePresent: (() -> Unit)? = null

    /**
     * Ignored: the browser presents a frame per animation frame, which follows the display's refresh.
     */
    override var vsyncMode = VSyncMode.On


    init {
        gl = context

        // Draws need a vertex array bound. One is enough, the attribute pointers are set for every
        // draw anyway, as with OpenGL ES.
        context.bindVertexArray(context.createVertexArray())
    }


    override fun acquireFrame(): Boolean {
        if (gl.isContextLost()) return false
        return window.windowWidth > 0 && window.windowHeight > 0
    }

    override fun present() {
        onBeforePresent?.invoke()
    }

    /**
     * The frame drawn so far as RGBA rows from the bottom, the window's size.
     */
    fun readPixels(): Uint8Array {
        val pixels = Uint8Array(window.windowWidth * window.windowHeight * 4)
        gl.pixelStorei(GL.PACK_ALIGNMENT, 1)
        gl.readPixels(0, 0, window.windowWidth, window.windowHeight, GL.RGBA, GL.UNSIGNED_BYTE, pixels)
        return pixels
    }

    override fun destroy() {
        // The context goes away with the page.
    }


    companion object {

        /**
         * Creates the WebGL 2 context of [canvas], or null where the browser has no WebGL 2.
         * It's multisampled with any [antiAliasing] but [AntiAliasing.Off], the browser chooses the samples.
         */
        fun create(canvas: HTMLCanvasElement, antiAliasing: AntiAliasing = AntiAliasing.Off): WebGLContext? {
            val context = getWebGL2Context(canvas, antiAliasing != AntiAliasing.Off) ?: return null
            return WebGLContext(WebWindow(canvas), context)
        }
    }
}

// Opaque, as a window: the page doesn't show through. The depth and stencil buffers are what the
// other backends ask for.
private fun getWebGL2Context(canvas: HTMLCanvasElement, antialias: Boolean): WebGL2RenderingContext? =
    js("canvas.getContext('webgl2', { alpha: false, antialias: antialias, depth: true, stencil: true, premultipliedAlpha: true, powerPreference: 'high-performance' })")
