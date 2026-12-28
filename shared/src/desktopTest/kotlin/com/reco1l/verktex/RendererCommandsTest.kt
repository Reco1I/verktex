package com.reco1l.verktex

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.graphics.CompareFunction
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.ShaderClip
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.Window
import com.reco1l.verktex.graphics.VertexLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A depth clear is recorded as its own command between draws, so the batch is never merged across it.
 */
class RendererCommandsTest {

    private class FakeBuffer : Buffer() {
        override fun uploadDataToGPU() = Unit
        override fun onBind() = Unit
        override fun onLoad() = Unit
        override fun onUnload() = Unit
    }

    private class FakeShader(fragment: String = "") : Shader() {
        override val source = Source("", fragment)
        override fun applyUniforms(uniformSet: UniformSet) = Unit
        override fun onBind() = Unit
        override fun onLoad() = Unit
        override fun onUnload() = Unit
    }

    private class FakeTexture(override val width: Float, override val height: Float) : Texture() {
        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: com.reco1l.verktex.graphics.PixelBuffer) = Unit
        override fun onUnload() = Unit
    }

    private class FakeExternalTexture : Texture() {
        override val width = 16f
        override val height = 16f
        override val isExternal get() = true
        override val transform = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: com.reco1l.verktex.graphics.PixelBuffer) = Unit
        override fun onUnload() = Unit
    }

    private object FakeDevice : Device {
        override val capabilities = Device.Capabilities(maxTextureSize = 4096f)
        override fun createBuffer(): Buffer = FakeBuffer()
        override fun createShader(source: Shader.Source): Shader = FakeShader()
        override fun createTexture(width: Float, height: Float): Texture = FakeTexture(width, height)
        override fun createExternalTexture(width: Float, height: Float): Texture = FakeTexture(width, height)
    }

    private class RecordingRenderer : Renderer() {
        override val device: Device = FakeDevice
        override val context: GPUContext get() = throw UnsupportedOperationException()
        override val window: Window = object : Window {
            override var windowWidth = 1280
            override var windowHeight = 720
            override var insets = Window.Insets(com.reco1l.verktex.data.Vec4(0f, 0f, 1280f, 720f), com.reco1l.verktex.data.Vec2(0f, 0f))
            override fun shouldClose() = false
            override fun pollEvents() = Unit
        }
        override var version = "fake"

        val commands = mutableListOf<DrawCommand>()

        val clearColor: List<Float>
            get() = frameClearColor.toList()

        override fun drawCommand(command: DrawCommand) {
            commands += command
        }
    }

    // A frame of four draws under a scrim and one over it, and the commands it executed, loading what it captured.
    private fun RecordingRenderer.scrimFrame(x: Float = 0f, dimsBackground: Boolean = false): List<DrawCommand> {
        commands.clear()
        // What's recorded is what's tested, and the draws are apart from each other.
        mergesCommands = false
        begin()
        if (dimsBackground) {
            drawRect(0f, 0f, 20f, 20f, Color4(1f, 1f, 1f, 1f))
            drawRect(0f, 0f, 1280f, 720f, Color4(0f, 0f, 0f, 0.3f))
        }
        for (i in 0 until 4) {
            // A scissor each, so they aren't merged.
            pushScissor(0f, 0f, 100f + i, 100f)
            drawRect(x, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
            popScissor()
        }
        drawRect(0f, 0f, 1280f, 720f, Color4(1f, 0f, 0f, 0.5f))
        drawRect(0f, 0f, 10f, 10f, Color4(0f, 1f, 0f, 1f))
        end()
        commands.forEach { it.captureTexture?.load() }
        return commands.toList()
    }

    private val solidQuad = FakeShader()
    private val video = FakeShader()
    private val ui = FakeShader()
    private var previousSolidQuad: Shader? = null
    private var previousVideo: Shader? = null
    private var previousUI: Shader? = null
    private var previousTextureQuad: Shader? = null
    private var previousColor: Shader? = null

    @Before
    fun setUp() {
        // The built-in shaders are lateinit, reading one that was never set throws.
        previousSolidQuad = try { BuiltIn.Shaders.SolidQuad } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.SolidQuad = solidQuad
        previousVideo = try { BuiltIn.Shaders.Video } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.Video = video
        previousUI = try { BuiltIn.Shaders.UI } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.UI = ui
        previousTextureQuad = try { BuiltIn.Shaders.TextureQuad } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.TextureQuad = FakeShader()
        previousColor = try { BuiltIn.Shaders.Color } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.Color = FakeShader()
    }

    @After
    fun tearDown() {
        previousSolidQuad?.let { BuiltIn.Shaders.SolidQuad = it }
        previousVideo?.let { BuiltIn.Shaders.Video = it }
        previousUI?.let { BuiltIn.Shaders.UI = it }
        previousTextureQuad?.let { BuiltIn.Shaders.TextureQuad = it }
        previousColor?.let { BuiltIn.Shaders.Color = it }
    }

    // A shader that applies folded scrims, as the built-in ones do once lib/scrim.glsl was imported.
    private val scrimUI = FakeShader("vec4 applyScrim(vec4 color) { return color; }\nvoid main() { fragColor = applyScrim(color); }")
    // One importing it without applying it.
    private val importsScrim = FakeShader("vec4 applyScrim(vec4 color) { return color; }\nvoid main() { fragColor = color; }")

    @Test
    fun aBoxOverTheWindowIsFoldedIntoTheDrawsUnderItAndTheClear() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        renderer.drawRect(-10f, -10f, 1300f, 740f, Color4(1f, 0f, 0f, 0.5f))
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 1f, 0f, 1f))
        val clear = renderer.clearColor
        renderer.end()

        // The box wasn't drawn: the draw under it takes it, the one over it doesn't.
        val commands = renderer.commands
        assertEquals(2, commands.size)
        assertEquals(4 * Renderer.UI_VERTEX_STRIDE, commands[0].buffer!!.position)

        val alpha = 128 / 255f
        assertEquals(Vec4(alpha, 0f, 0f, alpha), commands[0].clip!!.scrim)
        // No clip but the scrim.
        assertEquals(0f, commands[0].clip!!.translation.w)
        assertNull(commands[1].clip)

        // The cleared pixels it covered: half red over black.
        assertEquals(listOf(alpha, 0f, 0f, 1f), clear)
    }

    @Test
    fun foldedScrimsCompose() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        renderer.drawRect(0f, 0f, 1280f, 720f, Color4(1f, 0f, 0f, 0.5f))
        renderer.drawRect(0f, 0f, 1280f, 720f, Color4(0f, 0f, 0f, 0.5f))
        renderer.end()

        // Half black over half red: a quarter red, three quarters covered.
        val alpha = 128 / 255f
        val keep = 1f - alpha
        assertEquals(1, renderer.commands.size)
        val scrim = renderer.commands[0].clip!!.scrim
        assertEquals(alpha * keep, scrim.x, 1e-6f)
        assertEquals(1f - keep * keep, scrim.w, 1e-6f)
    }

    @Test
    fun aBoxShortOfTheWindowByLessThanHalfAPixelIsFolded() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        // Every pixel's center is inside, so it fills them all.
        renderer.drawRect(0f, 0.2f, 1280f, 719.6f, Color4(1f, 0f, 0f, 0.5f))
        renderer.end()

        assertEquals(4 * Renderer.UI_VERTEX_STRIDE, renderer.commands.single().buffer!!.position)
    }

    @Test
    fun whatIsUnderAScrimIsDrawnFromAPictureWhileItStaysTheSame() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        // Drawn until it was the same for a while, then captured, with the scrim, before what's over it.
        var frames = 0
        var frame = renderer.scrimFrame()
        while (frame.none { it.captureTexture != null }) {
            assertEquals(5, frame.size)
            assertTrue("Never captured", ++frames < 100)
            frame = renderer.scrimFrame()
        }
        assertEquals(6, frame.size)
        val picture = frame[4].captureTexture

        repeat(3) {
            frame = renderer.scrimFrame()
            assertEquals(2, frame.size)
            assertSame(picture, frame[0].texture)
            assertSame(com.reco1l.verktex.graphics.BlendMode.Opaque, frame[0].blendMode)
            assertNull(frame[1].clip)
        }

        // Drawn again in the very frame something changes.
        frame = renderer.scrimFrame(x = 1f)
        assertEquals(5, frame.size)
        assertTrue(frame.none { it.texture === picture })
    }

    @Test
    fun aBackgroundWithItsOwnDimDoesNotKeepTheScrimOverItFromBeingAPicture() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()
        repeat(30) { renderer.scrimFrame(dimsBackground = true) }

        assertEquals(2, renderer.scrimFrame(dimsBackground = true).size)
    }

    @Test
    fun thePictureUnderAScrimIsTakenAgainAfterAContextLoss() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()
        repeat(30) { renderer.scrimFrame() }
        assertEquals(2, renderer.scrimFrame().size)

        renderer.markContextLoss()

        assertTrue(renderer.scrimFrame().size >= 5)
    }

    @Test
    fun aBoxNotCoveringTheWindowIsDrawn() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        renderer.drawRect(0f, 0f, 1280f, 700f, Color4(1f, 0f, 0f, 0.5f))
        renderer.drawRect(0f, 0f, 1280f, 720f, Color4(1f, 0f, 0f, 0.5f), radius = 8f)
        val clear = renderer.clearColor
        renderer.end()

        // Each large box is its edges, with what was drawn before, and its inside.
        assertEquals(4, renderer.commands.size)
        assertTrue(renderer.commands[0].buffer!!.position > 2 * 4 * Renderer.UI_VERTEX_STRIDE)
        assertTrue(renderer.commands.all { it.clip == null })
        assertEquals(listOf(0f, 0f, 0f, 1f), clear)
    }

    @Test
    fun aBoxOverACaptureOrAShaderWithoutScrimsIsDrawn() {
        BuiltIn.Shaders.UI = scrimUI
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        renderer.captureFramebuffer(FakeTexture(16f, 16f))
        renderer.drawRect(0f, 0f, 1280f, 720f, Color4(1f, 0f, 0f, 0.5f))
        renderer.end()

        // The box is its edges and its inside.
        assertEquals(4, renderer.commands.size)
        assertNull(renderer.commands[0].clip)

        renderer.begin()
        renderer.setState(shader = importsScrim, uniformSet = Shader.UniformSet())
        renderer.drawRect(0f, 0f, 1280f, 720f, Color4(1f, 0f, 0f, 0.5f))
        renderer.end()

        // The shader's command and the box.
        assertEquals(7, renderer.commands.size)
        assertNull(renderer.commands[4].clip)
        assertSame(BuiltIn.Shaders.UI, renderer.commands[5].shader)
        assertSame(BuiltIn.Shaders.Color, renderer.commands[6].shader)
    }

    @Test
    fun clearDepthSplitsTheBatchAndKeepsOrder() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.clearDepth()
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.end()

        val commands = renderer.commands
        assertEquals(3, commands.size)

        assertFalse(commands[0].clearDepth)
        assertTrue(commands[1].clearDepth)
        assertNull(commands[1].buffer)
        assertNull(commands[1].shader)
        assertFalse(commands[2].clearDepth)

        // The draw after the clear was not merged back into the first command.
        assertNotSame(commands[0].buffer, commands[2].buffer)
        // A rect is one quad of the UI layout.
        assertEquals(4 * Renderer.UI_VERTEX_STRIDE, commands[0].buffer!!.position)
        assertEquals(4 * Renderer.UI_VERTEX_STRIDE, commands[2].buffer!!.position)
    }

    @Test
    fun drawsWithTheSameStateMergeWithoutAClear() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.end()

        assertEquals(1, renderer.commands.size)
    }

    @Test
    fun additiveDrawsMergeWithAlphaOnesAndGiveTheirColoursWithoutAlpha() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(1f, 0f, 0f, 0.5f))
        renderer.pushBlendMode(com.reco1l.verktex.graphics.BlendMode.Additive)
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(1f, 0f, 0f, 0.5f))
        renderer.popBlendMode()
        renderer.drawRect(0f, 0f, 10f, 10f, Color4(1f, 0f, 0f, 0.5f))
        renderer.end()

        assertEquals(1, renderer.commands.size)
        assertEquals(com.reco1l.verktex.graphics.BlendMode.Alpha, renderer.commands[0].blendMode)
    }

    @Test
    fun coloursArePremultipliedAndHaveNoAlphaWhenAdditive() {
        val renderer = RecordingRenderer()
        val color = Color4(1f, 0.5f, 0f, 0.5f)

        // Red 128, green 64, blue 0, alpha 128, red in the lowest byte.
        assertEquals(128 or (64 shl 8) or (128 shl 24), renderer.transformColorPacked(color))

        renderer.pushBlendMode(com.reco1l.verktex.graphics.BlendMode.Additive)
        assertEquals(128 or (64 shl 8), renderer.transformColorPacked(color))
        val uniform = FloatArray(4)
        renderer.transformColorInto(1f, 0.5f, 0f, 0.5f, uniform)
        assertEquals(listOf(0.5f, 0.25f, 0f, 0f), uniform.toList())
        renderer.popBlendMode()

        assertEquals(128 or (64 shl 8) or (128 shl 24), renderer.transformColorPacked(color))
    }

    @Test
    fun clearDepthWithNoDrawsStillRecords() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.clearDepth()
        renderer.end()

        assertEquals(1, renderer.commands.size)
        assertTrue(renderer.commands[0].clearDepth)
        assertNull(renderer.commands[0].buffer)
    }

    @Test
    fun drawTrianglesEmitsTheGivenVertexCount() {
        val renderer = RecordingRenderer()
        val vertices = floatArrayOf(0f, 0f, 10f, 0f, 0f, 10f)

        renderer.begin()
        renderer.pushMatrix(Mat2(a = 2f, d = 2f, tx = 5f, ty = 7f))
        renderer.setState(shader = solidQuad)
        renderer.drawTriangles(vertices, 3, Color4.White)
        renderer.popMatrix()
        renderer.end()

        assertEquals(1, renderer.commands.size)

        val buffer = renderer.commands[0].buffer!!
        assertEquals(3 * Renderer.VERTEX_2D_STRIDE, buffer.position)

        // Every vertex writes x, y, u and v as floats and a packed color, the pushed matrix is applied to the positions.
        val written = buffer.words.copyOf(buffer.wordCount).toList().chunked(5).map { vertex ->
            vertex.take(4).map(java.lang.Float::intBitsToFloat)
        }
        val positions = written.map { (x, y) -> x to y }
        assertEquals(listOf(5f to 7f, 25f to 7f, 5f to 27f), positions)
        assertTrue(written.all { it[2] == 0.5f && it[3] == 0.5f })
    }

    @Test
    fun drawTrianglesUsesTheSolidStateAfterARect() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, radius = 4f)
        renderer.drawTriangles(floatArrayOf(0f, 0f, 10f, 0f, 0f, 10f), 3, Color4.White)
        renderer.end()

        // The mesh did not merge into the rect's command and does not inherit its uniforms.
        assertEquals(2, renderer.commands.size)

        val command = renderer.commands.last()
        assertSame(BuiltIn.Shaders.SolidQuad, command.shader)
        assertEquals(Shader.UniformSet(), command.uniformSet)
        assertNull(command.texture)
    }

    @Test
    fun externalTexturesDrawWithTheVideoShaderAndMerge() {
        val renderer = RecordingRenderer()
        val texture = FakeExternalTexture()
        val region = Texture.Region(texture, FakeSource, 0f, 0f, 16f, 16f)

        renderer.begin()
        renderer.drawTexture(region, 0f, 0f, 16f, 16f)
        renderer.drawTexture(region, 16f, 0f, 16f, 16f)
        renderer.end()

        assertEquals(1, renderer.commands.size)

        val command = renderer.commands[0]
        assertSame(video, command.shader)
        assertSame(texture.transform, command.uniformSet.entries["uTransform"])
        assertEquals(2 * VERTICES_PER_RECT * Renderer.VERTEX_2D_STRIDE, command.buffer!!.position)
    }

    private object FakeSource : Texture.Source {
        override val width = 16f
        override val height = 16f
        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }

    private companion object {
        const val VERTICES_PER_RECT = 6
    }

    @Test
    fun drawVerticesRecordsTheRangeAndIsNeverMerged() {
        val renderer = RecordingRenderer()
        val layout = VertexLayout(listOf(VertexLayout.Attribute(0, 3)))
        val buffer = FakeBuffer().apply { repeat(9 * 3) { putFloat(it.toFloat()) } }

        renderer.begin()
        renderer.drawVertices(solidQuad, buffer, layout, 3, 6, Shader.UniformSet())
        renderer.drawVertices(solidQuad, buffer, layout, 0, 3, Shader.UniformSet())
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.end()

        val commands = renderer.commands
        assertEquals(3, commands.size)
        assertEquals(3, commands[0].firstVertex)
        assertEquals(6, commands[0].drawnVertexCount())
        assertEquals(0, commands[1].firstVertex)
        assertEquals(3, commands[1].drawnVertexCount())
    }

    @Test
    fun clearingABufferChangesItsClearCount() {
        val buffer = FakeBuffer()
        val before = buffer.clearCount

        buffer.putFloat(1f)
        assertEquals(before, buffer.clearCount)

        buffer.clear()
        assertEquals(before + 1, buffer.clearCount)
    }

    @Test
    fun drawsUnderAClipCarryItAndMerge() {
        val renderer = RecordingRenderer()
        val radii = Vec4(8f, 8f, 8f, 8f)

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.pushClip(0f, 0f, 100f, 50f, radii)
        val clip = renderer.currentClip!!
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.drawRect(20f, 0f, 10f, 10f)
        renderer.popClip()
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.end()

        val commands = renderer.commands
        assertEquals(3, commands.size)

        assertNull(commands[0].clip)
        assertNull(commands[0].scissor)

        // Both rects under the clip share its command, scissored to its bounds.
        assertSame(clip, commands[1].clip)
        assertEquals(8 * Renderer.UI_VERTEX_STRIDE, commands[1].buffer!!.position)
        assertEquals(Vec4(0f, 0f, 100f, 50f), commands[1].scissor)
        assertEquals(radii, clip.radii)
        assertEquals(Vec4(0f, 0f, 100f, 50f), clip.rect)

        // Popping it removes its scissor too.
        assertNull(commands[2].clip)
        assertNull(commands[2].scissor)
        assertNull(renderer.currentClip)
    }

    @Test
    fun clipsWithEqualValuesMerge() {
        val renderer = RecordingRenderer()
        val radii = Vec4(4f, 4f, 4f, 4f)

        renderer.begin()
        renderer.pushClip(0f, 0f, 100f, 50f, radii)
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.popClip()
        renderer.pushClip(0f, 0f, 100f, 50f, radii)
        renderer.drawRect(0f, 0f, 10f, 10f)
        renderer.popClip()
        renderer.end()

        assertEquals(1, renderer.commands.size)
        assertEquals(radii, renderer.commands[0].clip!!.radii)
        assertEquals(8 * Renderer.UI_VERTEX_STRIDE, renderer.commands[0].buffer!!.position)
    }

    @Test
    fun clipMapsTheSceneBackToTheClippedSpace() {
        val renderer = RecordingRenderer()
        val matrix = Mat2().apply {
            skew(-15f, 0f)
            rotate(30f)
            translate(100f, 50f)
        }

        renderer.begin()
        renderer.pushMatrix(matrix)
        renderer.pushClip(0f, 0f, 100f, 50f, Vec4(0f, 0f, 0f, 0f))
        val clip = renderer.currentClip!!
        renderer.popClip()
        renderer.popMatrix()
        renderer.end()

        // A point of the clipped space, drawn in the scene, comes back to where it was.
        val scene = matrix.transform(10f, 20f)
        val t = clip.transform
        val o = clip.translation
        assertEquals(10f, t.x * scene.x + t.z * scene.y + o.x, 1e-3f)
        assertEquals(20f, t.y * scene.x + t.w * scene.y + o.y, 1e-3f)

        // Enabled, and no flip on a framebuffer whose origin is at the top left.
        assertEquals(1f, o.w, 0f)
        assertEquals(0f, o.z, 0f)
    }

    @Test
    fun componentsClipWithAScissorUnlessRoundedOrTransformed() {
        fun clipOf(builder: Container.() -> Unit): DrawCommand {
            val container = Container().apply {
                width = 100f.px
                height = 50f.px
                clipping = ClipMode.Bounds
                builder()
                +Box().apply { width = 10f.px; height = 10f.px }
            }
            container.measure(LayoutConstraints(0f, 800f, 0f, 600f))
            container.layout(Vec4(0f, 0f, 800f, 600f))

            val renderer = RecordingRenderer()
            renderer.begin()
            container.draw(renderer)
            renderer.end()

            // The box, the only draw.
            return renderer.commands.single()
        }

        val plain = clipOf { }
        assertNull(plain.clip)
        assertEquals(Vec4(0f, 0f, 100f, 50f), plain.scissor)

        val rounded = clipOf { radius = CornerRadius(8f.px) }
        assertEquals(Vec4(8f, 8f, 8f, 8f), rounded.clip!!.radii)

        val rotated = clipOf { rotationZ = 10f }
        assertEquals(Vec4(0f, 0f, 0f, 0f), rotated.clip!!.radii)

        val padded = clipOf {
            clipping = ClipMode.Padding
            padding = Padding(4f.px, 4f.px, 4f.px, 4f.px)
            radius = CornerRadius(10f.px)
        }
        // The inner corners, reduced by the padding.
        assertEquals(Vec4(6f, 6f, 6f, 6f), padded.clip!!.radii)
        assertEquals(Vec4(4f, 4f, 92f, 42f), padded.clip!!.rect)
    }

    // The vertices of a command of the UI layout: x, y, u, v, the packed color, and the mode.
    private data class UIVertex(val x: Float, val y: Float, val u: Float, val v: Float, val color: Int, val mode: Int)

    private fun uiVertices(command: DrawCommand): List<UIVertex> {
        val buffer = command.buffer!!
        return buffer.words.copyOf(buffer.wordCount).toList().chunked(Renderer.UI_VERTEX_STRIDE / 4).map { words ->
            val float = { i: Int -> java.lang.Float.intBitsToFloat(words[i]) }
            UIVertex(float(0), float(1), float(2), float(3), words[4], float(8).toInt() and 3)
        }
    }

    @Test
    fun aLargeRingIsDrawnAsABandAroundItsEmptyInside() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 200f, 200f, borderWidth = 6f, borderColor = Color4.White, radius = 100f)
        renderer.end()

        val vertices = uiVertices(renderer.commands.single())
        // 16 sides for a radius of 100 pixels, a quad each, and nothing inside.
        assertEquals(16 * 4, vertices.size)
        assertTrue(vertices.all { it.mode == 0 })

        // Inside the box, which it covers up to its edges, and no closer to the centre than the border.
        assertTrue(vertices.all { it.x in -0.001f..200.001f && it.y in -0.001f..200.001f })
        assertTrue(vertices.all { kotlin.math.hypot(it.x - 100f, it.y - 100f) >= 100f - 6f - 2f - 0.001f })
        assertEquals(200f, vertices.maxOf { it.x }, 0.001f)
        // The texture coordinates are those of the whole box.
        assertTrue(vertices.all { kotlin.math.abs(it.u - it.x / 200f) < 0.0001f && kotlin.math.abs(it.v - it.y / 200f) < 0.0001f })
    }

    @Test
    fun aLargeDiscFillsItsInsideWithoutTheShape() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 200f, 200f, color = Color4.White, radius = 100f)
        renderer.end()

        val vertices = uiVertices(renderer.commands.single())
        // The band's 16 quads, then the inside's 7.
        assertEquals((16 + 7) * 4, vertices.size)
        assertTrue(vertices.take(16 * 4).all { it.mode == 0 })
        assertTrue(vertices.drop(16 * 4).all { it.mode == 3 })
    }

    @Test
    fun smallCirclesAndRoundedBoxesAreOneQuad() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 20f, 20f, color = Color4.White, radius = 10f)
        // Not a circle: a pill.
        renderer.drawRect(0f, 0f, 200f, 100f, color = Color4.White, radius = 50f)
        renderer.end()

        assertEquals(2 * 4, uiVertices(renderer.commands.single()).size)
    }

    @Test
    fun aGlowAroundACircleSkipsTheShapeItIsCutOutOf() {
        val renderer = RecordingRenderer()

        // As Component.draw draws a cut out shadow of a 200 wide disc with a blur of 10.
        renderer.begin()
        renderer.drawRect(-10f, -10f, 220f, 220f, color = Color4.White, borderWidth = -1f, softness = 10f, inset = 10f, radius = 100f)
        renderer.end()

        val vertices = uiVertices(renderer.commands.single())
        // 16 sides for its 110 pixels, a quad each, and nothing inside.
        assertEquals(16 * 4, vertices.size)
        assertTrue(vertices.all { it.mode == 2 })
        assertTrue(vertices.all { kotlin.math.hypot(it.x - 100f, it.y - 100f) >= 100f - 2f - 0.001f })
    }

    @Test
    fun aGradientCircleKeepsItsColorsAtTheVertices() {
        val renderer = RecordingRenderer()
        val top = Color4(1f, 0f, 0f, 1f)
        val bottom = Color4(0f, 0f, 1f, 1f)

        renderer.begin()
        renderer.drawGradientRect(0f, 0f, 200f, 200f, top, top, bottom, bottom, radius = 100f)
        renderer.end()

        val vertices = uiVertices(renderer.commands.single())
        assertTrue(vertices.size > 4)
        for (vertex in vertices) {
            val red = vertex.color and 0xFF
            val blue = (vertex.color ushr 16) and 0xFF
            assertEquals((255 * (1f - vertex.v)).toDouble(), red.toDouble(), 1.0)
            assertEquals((255 * vertex.v).toDouble(), blue.toDouble(), 1.0)
        }
    }

    @Test
    fun linesShareTheBatchOfBoxes() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 10f, 10f, color = Color4.White, radius = 5f)
        renderer.drawLine(0f, 0f, 10f, 0f, 2f, Color4.White)
        renderer.drawRect(0f, 0f, 10f, 10f, color = Color4.White, radius = 5f)
        renderer.end()

        val command = renderer.commands.single()
        assertSame(ui, command.shader)

        // The line's quad, grown by a pixel around it.
        val line = uiVertices(command).subList(4, 8)
        assertEquals(listOf(-1f to -2f, 11f to -2f, 11f to 2f, -1f to 2f), line.map { it.x to it.y })
    }


    // A frame of an image, a panel over most of it and [after], executed.
    private fun RecordingRenderer.panelFrame(panelAlpha: Float = 1f, before: RecordingRenderer.() -> Unit = {}, after: RecordingRenderer.() -> Unit = {}): List<DrawCommand> {
        commands.clear()
        begin()
        drawTexture(Texture.Region(FakeTexture(16f, 16f), object : Texture.Source {
            override val width = 16f
            override val height = 16f
            override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
        }, 0f, 0f, 16f, 16f), 0f, 0f, 1280f, 720f)
        before()
        drawRect(100f, 100f, 1000f, 500f, Color4(1f, 0f, 0f, panelAlpha), radius = 20f)
        after()
        end()
        return commands.toList()
    }

    @Test
    fun whatAnOpaqueBoxCoversIsTestedAgainstItsDepth() {
        val commands = RecordingRenderer().panelFrame()

        assertEquals(4, commands.size)
        val (occluder, image, edges, panel) = commands
        assertTrue(occluder.isDepthOnly)
        assertTrue(occluder.depthState.enabled && occluder.depthState.writeEnabled)

        // The image is behind, then the panel's edges, its inside at its own depth, and none writes it.
        assertTrue(image.depth > edges.depth && edges.depth > occluder.depth)
        assertEquals(occluder.depth, panel.depth, 0f)
        assertTrue(image.depthState.enabled && !image.depthState.writeEnabled)
        assertTrue(panel.depthState.enabled && !panel.depthState.writeEnabled)
    }

    @Test
    fun aTranslucentBoxOrOneAtTheBackOccludesNothing() {
        assertTrue(RecordingRenderer().panelFrame(panelAlpha = 0.9f).none { it.isDepthOnly || it.depthState.enabled })

        val renderer = RecordingRenderer()
        renderer.begin()
        renderer.drawRect(100f, 100f, 1000f, 500f, Color4(1f, 0f, 0f, 1f))
        renderer.end()
        assertTrue(renderer.commands.none { it.isDepthOnly || it.depthState.enabled })
    }

    @Test
    fun cullingCanBeTurnedOff() {
        val renderer = RecordingRenderer().apply { cullsOccluded = false }
        assertTrue(renderer.panelFrame().none { it.isDepthOnly || it.depthState.enabled })
    }

    @Test
    fun occludersAreKeptWithinTheScissorAndTheClip() {
        val renderer = RecordingRenderer()
        renderer.commands.clear()
        renderer.begin()
        renderer.drawRect(0f, 0f, 1200f, 700f, Color4(0f, 0f, 1f, 0.5f))
        renderer.pushClip(200f, 200f, 400f, 300f, Vec4(50f, 50f, 50f, 50f))
        renderer.drawRect(100f, 100f, 1000f, 500f, Color4(1f, 0f, 0f, 1f))
        renderer.popClip()
        renderer.end()

        val occluder = renderer.commands.first()
        assertTrue(occluder.isDepthOnly)
        val words = occluder.buffer!!.words
        fun value(vertex: Int, index: Int) = Float.fromBits(words[vertex * 5 + index])
        assertTrue(value(0, 0) >= 200f && value(0, 1) >= 250f)
        assertTrue(value(2, 0) <= 600f && value(2, 1) <= 450f)
    }

    @Test
    fun commandsUsingTheDepthBufferGetItCleared() {
        val depth = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        val commands = RecordingRenderer().panelFrame(after = {
            pushDepthState(depth)
            drawRect(0f, 0f, 10f, 10f, Color4(0f, 1f, 0f, 1f))
            popDepthState()
        })

        // The occluder, the image, the panel's edges and inside, the clear and the draw, as it was recorded.
        assertEquals(6, commands.size)
        assertTrue(commands[4].clearDepth)
        assertEquals(depth, commands[5].depthState)
        assertTrue(commands[5].depth < 0f)
    }

    @Test
    fun aCaptureHasWhatTheBoxesDrawnAfterItCover() {
        val captured = FakeTexture(1280f, 720f)
        assertTrue(RecordingRenderer().panelFrame(before = { captureFramebuffer(captured) }).none { it.isDepthOnly || it.depthState.enabled })

        // One drawn before is in it.
        val commands = RecordingRenderer().panelFrame(after = { captureFramebuffer(captured) })
        assertTrue(commands.first().isDepthOnly)
    }

    @Test
    fun anOpaqueBoxOverTheWindowDropsWhatIsUnderIt() {
        val renderer = RecordingRenderer()
        val commands = renderer.panelFrame(after = {
            drawRect(0f, 0f, 1280f, 720f, Color4(0f, 1f, 0f, 1f))
            drawRect(0f, 0f, 10f, 10f, Color4(0f, 0f, 1f, 1f))
        })

        assertEquals(1, commands.size)
        assertEquals(listOf(0f, 1f, 0f, 1f), renderer.clearColor)
    }

    @Test
    fun theInsideOfALargeBoxIsDrawnByTheColorShader() {
        val renderer = RecordingRenderer()

        renderer.begin()
        renderer.drawRect(0f, 0f, 800f, 600f, Color4(0f, 0f, 1f, 0.5f), radius = 20f)
        renderer.drawRect(0f, 0f, 200f, 200f, Color4(0f, 0f, 1f, 0.5f), radius = 20f)
        renderer.end()

        // The edges, the inside, then the small box, all of it in the UI shader.
        assertEquals(listOf(BuiltIn.Shaders.UI, BuiltIn.Shaders.Color, BuiltIn.Shaders.UI), renderer.commands.map { it.shader })
        // A column between the corners and one at each side.
        assertEquals(3 * 6 * Renderer.VERTEX_2D_STRIDE, renderer.commands[1].buffer!!.position)
    }

    @Test
    fun commandsTakeTheVariantWithoutWhatTheyDoNotUseOnceItIsLoaded() {
        val shader = FakeShader()
        val withoutClip = FakeShader()
        val plain = FakeShader()
        shader.withoutClip = withoutClip
        shader.plain = plain

        val scrim = ShaderClip.NONE.withScrim(0f, 0f, 0f, 0.5f)
        val clip = ShaderClip(Vec4(1f, 0f, 0f, 1f), Vec4(0f, 0f, 0f, 1f), Vec4(0f, 0f, 9f, 9f), Vec4.Zero)
        fun executed() = listOf(null, scrim, clip).map { DrawCommand(shader = shader, clip = it).executedShader }

        // Not used yet, neither are its variants loaded.
        assertFalse(shader.loadNextVariant())
        shader.load()
        assertEquals(listOf(shader, shader, shader), executed())

        assertTrue(shader.loadNextVariant())
        assertEquals(listOf(plain, shader, shader), executed())
        assertTrue(shader.loadNextVariant())
        assertEquals(listOf(plain, withoutClip, shader), executed())
        assertFalse(shader.loadNextVariant())

        // Lost with the context, it's drawn by the whole shader again.
        plain.markContextLost()
        assertEquals(listOf(shader, withoutClip, shader), executed())
    }
}
