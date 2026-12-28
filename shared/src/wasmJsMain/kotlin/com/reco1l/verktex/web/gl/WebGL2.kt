package com.reco1l.verktex.web.gl

import org.khronos.webgl.ArrayBufferView
import org.khronos.webgl.WebGLActiveInfo
import org.khronos.webgl.WebGLBuffer
import org.khronos.webgl.WebGLProgram
import org.khronos.webgl.WebGLShader
import org.khronos.webgl.WebGLTexture
import org.khronos.webgl.WebGLUniformLocation

/**
 * The part of the WebGL 2 context the renderer uses. kotlinx-browser only declares WebGL 1's.
 */
external class WebGL2RenderingContext : JsAny {
    fun getParameter(pname: Int): JsAny?
    fun getExtension(name: String): JsAny?
    fun isContextLost(): Boolean

    fun viewport(x: Int, y: Int, width: Int, height: Int)
    fun clearColor(red: Float, green: Float, blue: Float, alpha: Float)
    fun clear(mask: Int)
    fun enable(cap: Int)
    fun disable(cap: Int)
    fun scissor(x: Int, y: Int, width: Int, height: Int)
    fun blendFuncSeparate(srcRGB: Int, dstRGB: Int, srcAlpha: Int, dstAlpha: Int)
    fun depthFunc(func: Int)
    fun depthMask(flag: Boolean)
    fun depthRange(zNear: Float, zFar: Float)
    fun colorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean)

    fun createFramebuffer(): JsAny?
    fun isFramebuffer(framebuffer: JsAny?): Boolean
    fun blitFramebuffer(srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int, filter: Int)
    fun bindFramebuffer(target: Int, framebuffer: JsAny?)
    fun createRenderbuffer(): JsAny?
    fun bindRenderbuffer(target: Int, renderbuffer: JsAny?)
    fun renderbufferStorage(target: Int, internalFormat: Int, width: Int, height: Int)
    fun framebufferRenderbuffer(target: Int, attachment: Int, renderbufferTarget: Int, renderbuffer: JsAny?)
    fun framebufferTexture2D(target: Int, attachment: Int, textarget: Int, texture: WebGLTexture?, level: Int)

    fun pixelStorei(pname: Int, param: Int)

    fun createBuffer(): WebGLBuffer?
    fun deleteBuffer(buffer: WebGLBuffer?)
    fun bindBuffer(target: Int, buffer: WebGLBuffer?)
    fun bufferData(target: Int, data: ArrayBufferView, usage: Int)
    fun isBuffer(buffer: WebGLBuffer?): Boolean

    fun createVertexArray(): JsAny?
    fun bindVertexArray(array: JsAny?)
    fun enableVertexAttribArray(index: Int)
    fun disableVertexAttribArray(index: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun vertexAttribDivisor(index: Int, divisor: Int)

    fun drawArrays(mode: Int, first: Int, count: Int)
    fun drawElements(mode: Int, count: Int, type: Int, offset: Int)
    fun drawArraysInstanced(mode: Int, first: Int, count: Int, instanceCount: Int)

    fun createShader(type: Int): WebGLShader?
    fun shaderSource(shader: WebGLShader, source: String)
    fun compileShader(shader: WebGLShader)
    fun getShaderParameter(shader: WebGLShader, pname: Int): JsAny?
    fun getShaderInfoLog(shader: WebGLShader): String?
    fun deleteShader(shader: WebGLShader?)
    fun createProgram(): WebGLProgram?
    fun attachShader(program: WebGLProgram, shader: WebGLShader)
    fun linkProgram(program: WebGLProgram)
    fun getProgramParameter(program: WebGLProgram, pname: Int): JsAny?
    fun getProgramInfoLog(program: WebGLProgram): String?
    fun deleteProgram(program: WebGLProgram?)
    fun useProgram(program: WebGLProgram?)
    fun getActiveUniform(program: WebGLProgram, index: Int): WebGLActiveInfo?
    fun getUniformLocation(program: WebGLProgram, name: String): WebGLUniformLocation?

    fun uniform1f(location: WebGLUniformLocation?, x: Float)
    fun uniform1i(location: WebGLUniformLocation?, x: Int)
    fun uniform2f(location: WebGLUniformLocation?, x: Float, y: Float)
    fun uniform3f(location: WebGLUniformLocation?, x: Float, y: Float, z: Float)
    fun uniform4f(location: WebGLUniformLocation?, x: Float, y: Float, z: Float, w: Float)
    fun uniform2i(location: WebGLUniformLocation?, x: Int, y: Int)
    fun uniform3i(location: WebGLUniformLocation?, x: Int, y: Int, z: Int)
    fun uniform4i(location: WebGLUniformLocation?, x: Int, y: Int, z: Int, w: Int)
    fun uniformMatrix4fv(location: WebGLUniformLocation?, transpose: Boolean, data: ArrayBufferView)

    fun createTexture(): WebGLTexture?
    fun deleteTexture(texture: WebGLTexture?)
    fun bindTexture(target: Int, texture: WebGLTexture?)
    fun activeTexture(texture: Int)
    fun texParameteri(target: Int, pname: Int, param: Int)
    fun texStorage2D(target: Int, levels: Int, internalformat: Int, width: Int, height: Int)
    fun texSubImage2D(target: Int, level: Int, xoffset: Int, yoffset: Int, width: Int, height: Int, format: Int, type: Int, pixels: ArrayBufferView?)
    fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: ArrayBufferView?)
}

/**
 * The WebGL constants the renderer uses, the values of OpenGL ES 3.
 */
object GL {
    const val DEPTH_BUFFER_BIT = 0x0100
    const val STENCIL_BUFFER_BIT = 0x0400
    const val COLOR_BUFFER_BIT = 0x4000

    const val TRIANGLES = 0x0004

    const val ZERO = 0
    const val ONE = 1
    const val SRC_COLOR = 0x0300
    const val ONE_MINUS_SRC_COLOR = 0x0301
    const val SRC_ALPHA = 0x0302
    const val ONE_MINUS_SRC_ALPHA = 0x0303
    const val DST_ALPHA = 0x0304
    const val ONE_MINUS_DST_ALPHA = 0x0305
    const val DST_COLOR = 0x0306
    const val ONE_MINUS_DST_COLOR = 0x0307

    const val NEVER = 0x0200
    const val LESS = 0x0201
    const val EQUAL = 0x0202
    const val LEQUAL = 0x0203
    const val GREATER = 0x0204
    const val NOTEQUAL = 0x0205
    const val GEQUAL = 0x0206
    const val ALWAYS = 0x0207

    const val CULL_FACE = 0x0B44
    const val DEPTH_TEST = 0x0B71
    const val BLEND = 0x0BE2
    const val SCISSOR_TEST = 0x0C11

    const val UNPACK_ALIGNMENT = 0x0CF5
    const val PACK_ALIGNMENT = 0x0D05
    const val SAMPLES = 0x80A9
    const val MAX_TEXTURE_SIZE = 0x0D33

    const val UNSIGNED_BYTE = 0x1401
    const val UNSIGNED_INT = 0x1405
    const val FLOAT = 0x1406

    const val RGBA = 0x1908
    const val RGBA8 = 0x8058
    const val RGB8 = 0x8051

    const val VERSION = 0x1F02

    const val NEAREST = 0x2600
    const val LINEAR = 0x2601
    const val TEXTURE_MAG_FILTER = 0x2800
    const val TEXTURE_MIN_FILTER = 0x2801
    const val TEXTURE_WRAP_S = 0x2802
    const val TEXTURE_WRAP_T = 0x2803
    const val CLAMP_TO_EDGE = 0x812F

    const val TEXTURE_2D = 0x0DE1
    const val TEXTURE0 = 0x84C0

    const val COLOR_ATTACHMENT0 = 0x8CE0
    const val FRAMEBUFFER = 0x8D40
    const val DRAW_FRAMEBUFFER = 0x8CA9
    const val READ_FRAMEBUFFER = 0x8CA8
    const val RENDERBUFFER = 0x8D41

    const val ARRAY_BUFFER = 0x8892
    const val ELEMENT_ARRAY_BUFFER = 0x8893
    const val STATIC_DRAW = 0x88E4
    const val DYNAMIC_DRAW = 0x88E8

    const val FRAGMENT_SHADER = 0x8B30
    const val VERTEX_SHADER = 0x8B31
    const val COMPILE_STATUS = 0x8B81
    const val LINK_STATUS = 0x8B82
    const val ACTIVE_UNIFORMS = 0x8B86
}
