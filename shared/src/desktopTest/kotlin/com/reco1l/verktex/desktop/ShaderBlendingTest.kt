package com.reco1l.verktex.desktop

import com.reco1l.verktex.desktop.gl.GLSL330Translator
import com.reco1l.verktex.desktop.gl.toGL
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.shaders.expandShaderImports
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_TRUE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwTerminate
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL33.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Draws with the built-in shaders through OpenGL 3.3, translated as the desktop backend translates them, and
 * reads the pixels back: a translucent colour or texture blended over a known background must give what
 * premultiplied blending gives, so a shader that premultiplies the colours the renderer already premultiplied,
 * or forgets a texture is premultiplied, fails.
 * Skipped where no OpenGL context can be made (no display).
 */
class ShaderBlendingTest {

    // The background every draw goes over, opaque blue.
    private val background = intArrayOf(0, 0, 255, 255)

    @Test
    fun colorShaderBlendsAPremultipliedColour() {
        // Half transparent red, premultiplied as the renderer gives it, over blue: half of each.
        val pixel = draw("color.frag", vertexColor = intArrayOf(128, 0, 0, 128), mode = BlendMode.Alpha)
        assertPixel(intArrayOf(128, 0, 127, 255), pixel)
    }

    @Test
    fun textureShaderMultipliesAPremultipliedTextureByAPremultipliedColour() {
        // The texture is (255, 64, 32) at half alpha, premultiplied; the colour halves it again.
        val pixel = draw(
            "texture.frag",
            vertexColor = intArrayOf(128, 128, 128, 128),
            texture = intArrayOf(128, 32, 16, 128),
            mode = BlendMode.Alpha
        )
        // A quarter of the texture's colour, over three quarters of the blue.
        assertPixel(intArrayOf(64, 16, 8 + 191, 255), pixel)
    }

    @Test
    fun quadShaderBlendsItsFillAsPremultiplied() {
        val pixel = draw("quad.frag", vertexColor = intArrayOf(255, 255, 255, 255), uColor = floatArrayOf(0f, 0.5f, 0f, 0.5f), mode = BlendMode.Alpha)
        assertPixel(intArrayOf(0, 128, 127, 255), pixel)
    }

    @Test
    fun anAdditiveColourBlendedAsAlphaAddsItsLightAndKeepsTheDestinationAlpha() {
        // As the renderer gives an additive draw's colour: premultiplied, with an alpha of 0.
        val pixel = draw("color.frag", vertexColor = intArrayOf(128, 0, 0, 0), mode = BlendMode.Alpha)
        assertPixel(intArrayOf(128, 0, 255, 255), pixel)
    }

    @Test
    fun aFoldedScrimGivesWhatTheBoxOverTheDrawWouldGive() {
        // Half red over blue, then a half white box over both: (191, 128, 191). Folded, the clear took the box,
        // blue becoming (128, 128, 255), and the draw applies it through applyScrim.
        val pixel = draw(
            "color.frag", vertexColor = intArrayOf(128, 0, 0, 128), mode = BlendMode.Alpha,
            background = intArrayOf(128, 128, 255, 255), uScrim = floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f)
        )
        assertPixel(intArrayOf(191, 128, 191, 255), pixel)
    }

    private fun assertPixel(expected: IntArray, actual: IntArray) {
        val near = expected.indices.all { abs(expected[it] - actual[it]) <= 2 }
        assertTrue("expected ${expected.toList()}, got ${actual.toList()}", near)
    }

    /**
     * Clears to [background], draws a quad covering the viewport with [fragment] (over main.vert) under [mode],
     * and returns the pixel in its middle, checking that the shader's variants give the same one, see
     * [Shader.variantFor].
     */
    private fun draw(
        fragment: String,
        vertexColor: IntArray,
        mode: BlendMode,
        texture: IntArray? = null,
        uColor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
        background: IntArray = this.background,
        uScrim: FloatArray = floatArrayOf(0f, 0f, 0f, 0f),
    ): IntArray {
        val pixel = drawVariant(fragment, vertexColor, mode, texture, uColor, background, uScrim)
        assertPixel(pixel, drawVariant(fragment, vertexColor, mode, texture, uColor, background, uScrim, "NO_CLIP"))
        if (uScrim.all { it == 0f }) {
            assertPixel(pixel, drawVariant(fragment, vertexColor, mode, texture, uColor, background, uScrim, "NO_CLIP", "NO_SCRIM"))
        }
        return pixel
    }

    private fun drawVariant(
        fragment: String,
        vertexColor: IntArray,
        mode: BlendMode,
        texture: IntArray?,
        uColor: FloatArray,
        background: IntArray,
        uScrim: FloatArray,
        vararg defines: String,
    ): IntArray {
        val program = program("main.vert", fragment, defines)
        glUseProgram(program)
        glUniform2f(glGetUniformLocation(program, "uViewportSize"), SIZE.toFloat(), SIZE.toFloat())
        glUniform4f(glGetUniformLocation(program, "uColor"), uColor[0], uColor[1], uColor[2], uColor[3])
        glUniform2f(glGetUniformLocation(program, "uSize"), SIZE.toFloat(), SIZE.toFloat())
        glUniform4f(glGetUniformLocation(program, "uScrim"), uScrim[0], uScrim[1], uScrim[2], uScrim[3])

        var textureId = 0
        if (texture != null) {
            textureId = glGenTextures()
            glBindTexture(GL_TEXTURE_2D, textureId)
            val pixels = ByteBuffer.allocateDirect(4).put(ByteArray(4) { texture[it].toByte() }).flip()
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glUniform1i(glGetUniformLocation(program, "uTexture"), 0)
        }

        // Two triangles over the viewport: position, UV and a normalized RGBA8 colour, as VertexLayout.Default.
        val corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 0f, 1f to 1f, 0f to 1f)
        val vertices = ByteBuffer.allocateDirect(corners.size * STRIDE).order(ByteOrder.nativeOrder())
        for ((u, v) in corners) {
            vertices.putFloat(u * SIZE).putFloat(v * SIZE).putFloat(u).putFloat(v)
            vertexColor.forEach { vertices.put(it.toByte()) }
        }
        vertices.flip()

        val vao = glGenVertexArrays()
        glBindVertexArray(vao)
        val vbo = glGenBuffers()
        glBindBuffer(GL_ARRAY_BUFFER, vbo)
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, STRIDE, 0L)
        glEnableVertexAttribArray(1)
        glVertexAttribPointer(1, 2, GL_FLOAT, false, STRIDE, 8L)
        glEnableVertexAttribArray(2)
        glVertexAttribPointer(2, 4, GL_UNSIGNED_BYTE, true, STRIDE, 16L)

        glViewport(0, 0, SIZE, SIZE)
        glDisable(GL_BLEND)
        glClearColor(background[0] / 255f, background[1] / 255f, background[2] / 255f, background[3] / 255f)
        glClear(GL_COLOR_BUFFER_BIT)

        glEnable(GL_BLEND)
        glBlendFuncSeparate(mode.sourceRGB.toGL(), mode.destinationRGB.toGL(), mode.sourceAlpha.toGL(), mode.destinationAlpha.toGL())
        glDrawArrays(GL_TRIANGLES, 0, corners.size)

        val read = ByteBuffer.allocateDirect(4)
        glReadPixels(SIZE / 2, SIZE / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, read)
        val error = glGetError()

        glDeleteBuffers(vbo)
        glDeleteVertexArrays(vao)
        if (textureId != 0) glDeleteTextures(textureId)
        glDeleteProgram(program)

        assertTrue("GL error $error", error == GL_NO_ERROR)
        return IntArray(4) { read.get(it).toInt() and 0xFF }
    }

    private fun program(vertex: String, fragment: String, defines: Array<out String>): Int {
        val program = glCreateProgram()
        for ((name, stage) in listOf(vertex to GL_VERTEX_SHADER, fragment to GL_FRAGMENT_SHADER)) {
            var expanded = expandShaderImports(SHADERS, File(SHADERS, name)).source
            if (stage == GL_FRAGMENT_SHADER && defines.isNotEmpty()) {
                expanded = Shader.Source("", expanded).defining(*defines).fragment
            }
            val source = GLSL330Translator.translate(expanded)
            val shader = glCreateShader(stage)
            glShaderSource(shader, source)
            glCompileShader(shader)
            assertTrue("$name: ${glGetShaderInfoLog(shader)}", glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE)
            glAttachShader(program, shader)
            glDeleteShader(shader)
        }
        glLinkProgram(program)
        assertTrue(glGetProgramInfoLog(program), glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE)
        return program
    }

    companion object {
        private const val SIZE = 8
        private const val STRIDE = 20

        // Tests run from the module's directory.
        private val SHADERS = File("assets/shaders")

        private var window = 0L

        @JvmStatic
        @BeforeClass
        fun createContext() {
            val initialized = glfwInit()
            if (!initialized) println("Skipped, GLFW can't be initialized (no display).")
            assumeTrue(initialized)

            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            window = glfwCreateWindow(SIZE, SIZE, "ShaderBlendingTest", 0L, 0L)
            if (window == 0L) {
                println("Skipped, no OpenGL 3.3 context.")
                glfwTerminate()
            }
            assumeTrue(window != 0L)

            glfwMakeContextCurrent(window)
            GL.createCapabilities()
        }

        @JvmStatic
        @AfterClass
        fun destroyContext() {
            if (window != 0L) {
                glfwDestroyWindow(window)
                window = 0L
            }
            glfwTerminate()
        }
    }
}
