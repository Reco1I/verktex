package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Texture
import org.khronos.webgl.WebGLTexture

/**
 * The WebGL implementation of [Texture], an RGBA8 texture.
 */
class GLTexture(
    override val width: Float,
    override val height: Float,
) : Texture() {

    /**
     * The WebGL texture, null until it's loaded.
     */
    internal var id: WebGLTexture? = null
        private set


    override fun onBindTexture() {
        gl.bindTexture(GL.TEXTURE_2D, id)
    }

    override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) {
        gl.bindTexture(GL.TEXTURE_2D, id)
        gl.texSubImage2D(GL.TEXTURE_2D, 0, x, y, width, height, GL.RGBA, GL.UNSIGNED_BYTE, pixels.array)
    }

    override fun onCreateTexture() {
        // Immutable storage can't be resized, a new texture is made instead.
        if (id != null) {
            gl.deleteTexture(id)
        }
        id = gl.createTexture()

        gl.bindTexture(GL.TEXTURE_2D, id)
        gl.texStorage2D(GL.TEXTURE_2D, 1, GL.RGBA8, width.toInt(), height.toInt())

        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MIN_FILTER, GL.LINEAR)
        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_MAG_FILTER, GL.LINEAR)
        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_WRAP_S, GL.CLAMP_TO_EDGE)
        gl.texParameteri(GL.TEXTURE_2D, GL.TEXTURE_WRAP_T, GL.CLAMP_TO_EDGE)
    }

    override fun onContextLost() {
        id = null
        super.onContextLost()
    }

    override fun onUnload() {
        if (id != null) {
            gl.deleteTexture(id)
            id = null
        }
    }
}
