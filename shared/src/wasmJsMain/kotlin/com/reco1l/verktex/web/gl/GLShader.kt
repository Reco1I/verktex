package com.reco1l.verktex.web.gl

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Shader
import org.khronos.webgl.Float32Array
import org.khronos.webgl.WebGLProgram
import org.khronos.webgl.WebGLShader
import org.khronos.webgl.WebGLUniformLocation
import org.khronos.webgl.set

/**
 * The WebGL implementation of [Shader]. The built-in shaders are GLSL ES 3.00, WebGL 2's language,
 * and compile as they are, but for external textures, which the web doesn't have: videos are uploaded
 * to plain 2D textures, so they're sampled as those.
 */
class GLShader(override val source: Source) : Shader() {

    private var program: WebGLProgram? = null
    private val uniformLocations = HashMap<String, WebGLUniformLocation>()

    // The values the program holds, uniforms keep them between draws. Arrays may be changed in
    // place, so they're always applied.
    private val appliedUniforms = HashMap<String, Any>()

    private val matrix = Float32Array(16)


    override fun onBind() {
        val program = program ?: throw IllegalStateException("Shader program is not loaded.")
        gl.useProgram(program)
    }

    override fun onLoad() {
        if (program != null) {
            unload()
        }

        val vertex = compile(GL.VERTEX_SHADER, translate(source.vertex), "Vertex")
        val fragment = compile(GL.FRAGMENT_SHADER, translate(source.fragment), "Fragment")

        val program = gl.createProgram() ?: throw IllegalStateException("Couldn't create a shader program.")
        gl.attachShader(program, vertex)
        gl.attachShader(program, fragment)
        gl.linkProgram(program)

        if (!isTrue(gl.getProgramParameter(program, GL.LINK_STATUS))) {
            throw IllegalStateException("Shader program linking failed:\n${gl.getProgramInfoLog(program)}")
        }

        gl.deleteShader(vertex)
        gl.deleteShader(fragment)

        uniformLocations.clear()
        appliedUniforms.clear()

        val count = (gl.getProgramParameter(program, GL.ACTIVE_UNIFORMS) as? JsNumber)?.toInt() ?: 0
        for (i in 0 until count) {
            val info = gl.getActiveUniform(program, i) ?: continue
            val location = gl.getUniformLocation(program, info.name) ?: continue
            uniformLocations[info.name] = location
        }

        this.program = program
    }

    private fun compile(stage: Int, text: String, stageName: String): WebGLShader {
        val shader = gl.createShader(stage) ?: throw IllegalStateException("Couldn't create a shader.")
        gl.shaderSource(shader, text)
        gl.compileShader(shader)

        if (!isTrue(gl.getShaderParameter(shader, GL.COMPILE_STATUS))) {
            val files = source.describeFiles(isVertex = stage == GL.VERTEX_SHADER)
            throw IllegalStateException("$stageName shader compilation failed:\n${gl.getShaderInfoLog(shader)}$files")
        }
        return shader
    }

    override fun onUnload() {
        if (program != null) {
            gl.deleteProgram(program)
            program = null
        }
        uniformLocations.clear()
        appliedUniforms.clear()
    }

    override fun onContextLost() {
        program = null
        super.onContextLost()
    }


    override fun applyUniforms(uniformSet: UniformSet) {
        for ((name, value) in uniformSet.entries) {
            applyUniform(name, value)
        }
    }

    /**
     * Sets a uniform of the program, unless it already holds the value.
     */
    fun applyUniform(name: String, value: Any) {
        val location = uniformLocations[name] ?: return

        if (value !is FloatArray && value !is IntArray) {
            if (appliedUniforms[name] == value) return
            appliedUniforms[name] = value
        }

        when (value) {
            is Float -> gl.uniform1f(location, value)
            is Int -> gl.uniform1i(location, value)
            is Vec2 -> gl.uniform2f(location, value.x, value.y)
            is Vec4 -> gl.uniform4f(location, value.x, value.y, value.z, value.w)
            is Color4 -> gl.uniform4f(location, value.red, value.green, value.blue, value.alpha)
            is FloatArray -> when (value.size) {
                2 -> gl.uniform2f(location, value[0], value[1])
                3 -> gl.uniform3f(location, value[0], value[1], value[2])
                4 -> gl.uniform4f(location, value[0], value[1], value[2], value[3])
                16 -> {
                    for (i in 0 until 16) matrix[i] = value[i]
                    gl.uniformMatrix4fv(location, false, matrix)
                }
                else -> throw IllegalArgumentException("Unsupported float array size: ${value.size}")
            }
            is IntArray -> when (value.size) {
                2 -> gl.uniform2i(location, value[0], value[1])
                3 -> gl.uniform3i(location, value[0], value[1], value[2])
                4 -> gl.uniform4i(location, value[0], value[1], value[2], value[3])
                else -> throw IllegalArgumentException("Unsupported int array size: ${value.size}")
            }
            else -> throw IllegalArgumentException("Unsupported uniform type: ${value::class.simpleName}")
        }
    }


    private companion object {
        val externalImageExtension = Regex("""^\s*#extension\s+GL_OES_EGL_image_external\w*\s*:\s*\w+\s*$\n?""", RegexOption.MULTILINE)
        val externalSampler = Regex("""\bsamplerExternalOES\b""")

        fun translate(text: String) = text.replace(externalImageExtension, "").replace(externalSampler, "sampler2D")

        fun isTrue(value: JsAny?) = (value as? JsBoolean)?.toBoolean() == true
    }
}
