package com.reco1l.verktex.android.gles

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture

/**
 * The OpenGL ES implementation of [Device]. Textures and buffers are the same in every
 * version, shaders depend on the backend.
 */
abstract class ESDevice : Device {

    // Written on the draw thread once a context is current, read from the update thread.
    @Volatile
    final override var capabilities: Device.Capabilities = Device.Capabilities(maxTextureSize = 2048f)
        private set


    init {
        refreshCapabilities()
    }


    /**
     * Re-reads the capabilities from the current GL context, or from a temporary one when none is current.
     */
    fun refreshCapabilities() {
        // No context is current yet when the device is created, in which case the query returns 0. The limit is read
        // from a temporary context then: textures loaded before the first frame are checked against it.
        val maxTextureSize = GLESHelper.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE).takeIf { it > 0 }?.toFloat()
            ?: queryMaxTextureSizeOffscreen()
        if (maxTextureSize > 0f) {
            capabilities = Device.Capabilities(maxTextureSize = maxTextureSize)
        }
    }


    /**
     * Reads the maximum texture size from a context of its own over a 1x1 offscreen surface, released afterwards.
     * Returns 0 if it can't be created.
     */
    private fun queryMaxTextureSizeOffscreen(): Float {
        if (EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT) {
            return 0f
        }

        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )

        if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) {
            return 0f
        }

        val context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
        )

        return try {
            if (EGL14.eglMakeCurrent(display, surface, surface, context)) {
                GLESHelper.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE).toFloat()
            } else {
                0f
            }
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        }
    }


    override fun createTexture(width: Float, height: Float): Texture {
        return ESTexture(width, height)
    }

    override fun createExternalTexture(width: Float, height: Float): ESExternalTexture {
        return ESExternalTexture(width, height)
    }

    override fun createBuffer(): ESBuffer {
        return ESBuffer()
    }

    abstract override fun createShader(source: Shader.Source): ESShader
}
