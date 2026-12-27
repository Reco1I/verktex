package com.reco1l.verktex

import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.ShaderClip
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.Window
import com.reco1l.verktex.data.Color4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A frame that would draw what the window already shows is dropped, any other is drawn.
 */
class FrameRepeatTest {

    private class FakeBuffer : Buffer() {
        override fun uploadDataToGPU() = Unit
        override fun onBind() = Unit
        override fun onLoad() = Unit
        override fun onUnload() = Unit
    }

    private class FakeShader : Shader() {
        override val source = Source("", "")
        override fun applyUniforms(uniformSet: UniformSet) = Unit
        override fun onBind() = Unit
        override fun onLoad() = Unit
        override fun onUnload() = Unit
    }

    private class FakeTexture(override val isExternal: Boolean = false) : Texture() {
        override val width = 64f
        override val height = 64f
        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) = Unit
        override fun onUnload() = Unit
    }

    private class FakeSource(override var isReady: Boolean = true) : Texture.Source {
        override val width = 8f
        override val height = 8f
        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }

    private object FakeDevice : Device {
        override val capabilities = Device.Capabilities(maxTextureSize = 4096f)
        override fun createBuffer(): Buffer = FakeBuffer()
        override fun createShader(source: Shader.Source): Shader = FakeShader()
        override fun createTexture(width: Float, height: Float): Texture = FakeTexture()
        override fun createExternalTexture(width: Float, height: Float): Texture = FakeTexture(isExternal = true)
    }

    private class SkippingRenderer : Renderer() {
        override val device: Device = FakeDevice
        override val context: GPUContext get() = throw UnsupportedOperationException()
        override val window: Window = object : Window {
            override var windowWidth = 1280
            override var windowHeight = 720
            override var insets = Window.Insets(Vec4(0f, 0f, 1280f, 720f), Vec2(0f, 0f))
            override fun shouldClose() = false
            override fun pollEvents() = Unit
        }
        override var version = "fake"

        var mustDraw = false
        var executed = 0

        override fun drawCommand(command: DrawCommand) {
            executed++
        }

        override fun end() {
            if (!skipFrame(mustDraw)) super.end()
        }

        /** Whether a frame drawing [draw] was drawn. */
        fun frame(draw: Renderer.() -> Unit): Boolean {
            executed = 0
            begin()
            draw()
            end()
            assertFalse(isFrameSkipped && executed > 0)
            return !isFrameSkipped
        }
    }

    private val renderer = SkippingRenderer()
    private val shader = FakeShader()

    private fun box(x: Float = 10f): Renderer.() -> Unit = { drawRect(x, 10f, 50f, 50f, Color4(1f, 0f, 0f, 1f)) }

    // Whether a frame of the command given by changed is drawn after one of the command given by first.
    private fun isDrawn(first: () -> DrawCommand, changed: () -> DrawCommand): Boolean {
        val renderer = SkippingRenderer()
        assertTrue(renderer.frame { drawCommandBatch(first()) })
        assertFalse(renderer.frame { drawCommandBatch(first()) })
        return renderer.frame { drawCommandBatch(changed()) }
    }

    private fun Renderer.drawCommandBatch(command: DrawCommand) {
        val field = Renderer::class.java.getDeclaredField("commandBatch").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(this) as ArrayDeque<DrawCommand>).addLast(command)
    }

    private fun uniforms(value: FloatArray) = Shader.UniformSet().also { it["u"] = value }
    private fun uniforms(value: Vec4) = Shader.UniformSet().also { it["u"] = value }

    private fun clip(transform: Vec4) = ShaderClip(transform, Vec4(0f, 0f, 0f, 1f), Vec4(0f, 0f, 9f, 9f), Vec4(1f, 1f, 1f, 1f))


    // The built-in shaders are lateinit, reading one that was never set throws.
    private val previousUI = try { BuiltIn.Shaders.UI } catch (_: UninitializedPropertyAccessException) { null }
    private val previousColor = try { BuiltIn.Shaders.Color } catch (_: UninitializedPropertyAccessException) { null }

    @Before
    fun setUp() {
        BuiltIn.Shaders.UI = FakeShader()
        BuiltIn.Shaders.Color = FakeShader()
    }

    @After
    fun tearDown() {
        previousUI?.let { BuiltIn.Shaders.UI = it }
        previousColor?.let { BuiltIn.Shaders.Color = it }
    }

    @Test
    fun `a frame that repeats is dropped and one that changes is drawn at once`() {
        assertTrue(renderer.frame(box()))
        repeat(100) { assertFalse(renderer.frame(box())) }
        assertTrue(renderer.frame(box(11f)))
        assertFalse(renderer.frame(box(11f)))
        assertTrue(renderer.frame(box()))
    }

    @Test
    fun `no change is missed after frames that changed`() {
        var x = 0f
        repeat(50) { assertTrue(renderer.frame(box(x++))) }

        // It settles within a few frames, and stays so.
        val drawn = (0 until 40).map { renderer.frame(box(x)) }
        assertTrue("${drawn.count { it }} drawn", drawn.count { it } <= 10)
        assertFalse(drawn.last())
        assertTrue(renderer.frame(box(x + 1f)))
    }

    @Test
    fun `an invalidated frame, a resized window and a frame that must be drawn are drawn`() {
        renderer.frame(box())
        assertFalse(renderer.frame(box()))

        renderer.invalidateFrame()
        assertTrue(renderer.frame(box()))
        assertFalse(renderer.frame(box()))

        renderer.window.windowWidth = 1000
        assertTrue(renderer.frame(box()))
        assertFalse(renderer.frame(box()))

        renderer.mustDraw = true
        repeat(3) { assertTrue(renderer.frame(box())) }
        renderer.mustDraw = false
        assertTrue(renderer.frame(box()))
        assertFalse(renderer.frame(box()))

        renderer.skipsRepeatedFrames = false
        repeat(3) { assertTrue(renderer.frame(box())) }
    }

    @Test
    fun `an empty frame repeats, until its clear color changes`() {
        assertTrue(renderer.frame { })
        assertFalse(renderer.frame { })
        assertTrue(renderer.frame { drawRect(0f, 0f, 1280f, 720f, Color4(1f, 1f, 1f, 0.5f)) })
    }

    @Test
    fun `whatever a command draws with counts`() {
        val base = { DrawCommand(shader = shader) }
        assertFalse(isDrawn(base, base))
        assertTrue(isDrawn(base) { DrawCommand(shader = FakeShader()) })
        assertTrue(isDrawn(base) { DrawCommand(shader = shader, scissor = Vec4(0f, 0f, 1f, 1f)) })
        assertTrue(isDrawn(base) { DrawCommand(shader = shader, vertexCount = 3) })
        assertTrue(isDrawn(base) { DrawCommand(shader = shader, clearDepth = true) })

        // A buffer filled again with the same data is the same, whichever buffer it is.
        fun buffer(last: Float) = { DrawCommand(shader = shader, buffer = FakeBuffer().apply { repeat(8) { putFloat(it.toFloat()) }; putFloat(last) }) }
        assertFalse(isDrawn(buffer(1f), buffer(1f)))
        assertTrue(isDrawn(buffer(1f), buffer(2f)))

        // An array changed in place, and signs flipped as a rotation by half a turn does.
        val array = floatArrayOf(1f, 2f)
        assertTrue(isDrawn({ DrawCommand(shader = shader, uniformSet = uniforms(array)) }) { array[1] = 3f; DrawCommand(shader = shader, uniformSet = uniforms(array)) })
        assertTrue(isDrawn({ DrawCommand(shader = shader, uniformSet = uniforms(Vec4(1f, 0f, 0f, 1f))) }) { DrawCommand(shader = shader, uniformSet = uniforms(Vec4(-1f, 0f, 0f, -1f))) })
        assertTrue(isDrawn({ DrawCommand(shader = shader, clip = clip(Vec4(1f, 0f, 0f, 1f))) }) { DrawCommand(shader = shader, clip = clip(Vec4(-1f, 0f, 0f, -1f))) })
    }

    @Test
    fun `a texture written to is drawn, and one that may change always is`() {
        val texture = FakeTexture().apply { load() }
        val command = { DrawCommand(shader = shader, texture = texture) }

        fun isDrawn() = renderer.frame { drawCommandBatch(command()) }
        assertTrue(isDrawn())
        assertFalse(isDrawn())

        // Not uploaded until something makes it: drawn each frame, and once more after it's written.
        val source = FakeSource(isReady = false)
        texture.addSource(source)
        repeat(20) { assertTrue(isDrawn()); texture.flushUploads() }
        source.isReady = true
        assertTrue(isDrawn())
        texture.flushUploads()
        assertTrue(isDrawn())
        repeat(12) { isDrawn() }
        assertFalse(isDrawn())

        val video = FakeTexture(isExternal = true).apply { load() }
        repeat(20) { assertTrue(renderer.frame { drawCommandBatch(DrawCommand(shader = shader, texture = video)) }) }
    }

    @Test
    fun `a texture drawn into is only known when it's written before it's read`() {
        val texture = FakeTexture().apply { load() }
        val write = DrawCommand(captureTexture = texture)
        val read = DrawCommand(shader = shader, texture = texture)

        renderer.frame { drawCommandBatch(write); drawCommandBatch(read) }
        assertFalse(renderer.frame { drawCommandBatch(write); drawCommandBatch(read) })
        repeat(20) { assertTrue(renderer.frame { drawCommandBatch(read); drawCommandBatch(write) }) }
    }
}
