package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture

/**
 * The WebGL implementation of [Device].
 */
class GLDevice : Device {

    override var capabilities = Device.Capabilities(maxTextureSize = 2048f, supportsExternalTextures = false)
        private set


    /**
     * Reads the capabilities from the context, once it's created.
     */
    fun refreshCapabilities() {
        val maxTextureSize = (gl.getParameter(GL.MAX_TEXTURE_SIZE) as? JsNumber)?.toDouble()?.toFloat() ?: 0f
        if (maxTextureSize > 0f) {
            capabilities = capabilities.copy(maxTextureSize = maxTextureSize)
        }
    }


    override fun createBuffer() = GLBuffer()

    override fun createShader(source: Shader.Source) = GLShader(source)

    override fun createTexture(width: Float, height: Float): Texture = GLTexture(width, height)

    // The web has no external textures, videos are uploaded into a plain texture. This one is never
    // fed, which callers know from the capabilities.
    override fun createExternalTexture(width: Float, height: Float): Texture = GLTexture(width, height)
}
