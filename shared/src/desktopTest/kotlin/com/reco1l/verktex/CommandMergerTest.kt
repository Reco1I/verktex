package com.reco1l.verktex

import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.ClipSplitter
import com.reco1l.verktex.graphics.CommandMerger
import com.reco1l.verktex.graphics.CompareFunction
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.Occluders
import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.ShaderClip
import com.reco1l.verktex.graphics.Texture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * Commands join an earlier one with their state only when it can't be seen.
 */
class CommandMergerTest {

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

    private class FakeTexture : Texture() {
        override val width = 16f
        override val height = 16f
        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) = Unit
        override fun onUnload() = Unit
    }

    private val a = FakeShader()
    private val b = FakeShader()
    private val ui = FakeShader()
    private var previousUI: Shader? = null

    private val merger = CommandMerger()
    private val occluders = Occluders()
    private var released = 0

    @Before
    fun setUp() {
        previousUI = try { BuiltIn.Shaders.UI } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.UI = ui
    }

    @After
    fun tearDown() {
        previousUI?.let { BuiltIn.Shaders.UI = it }
    }

    private fun box(
        shader: Shader, x: Float, y: Float, size: Float = 10f, texture: Texture? = null, scissor: Vec4? = null,
        clip: ShaderClip? = null, depthState: DepthState = DepthState.Default,
    ): DrawCommand {
        val buffer = FakeBuffer()
        for ((dx, dy) in listOf(0f to 0f, size to 0f, size to size, 0f to 0f, size to size, 0f to size)) {
            buffer.putVertex(x + dx, y + dy, 0f, 0f, -1)
        }
        return DrawCommand(buffer = buffer, shader = shader, texture = texture, scissor = scissor, clip = clip, depthState = depthState)
    }

    private fun merge(vararg commands: DrawCommand): List<DrawCommand> {
        val batch = ArrayDeque(commands.toList())
        merger.merge(batch, occluders, ClipSplitter(), null, FramebufferOrigin.TopLeft, 1000, 1000) { released++ }
        return batch
    }

    private fun DrawCommand.boxes() = drawnVertexCount() / 6

    private fun clip(x: Float, y: Float, size: Float, scrim: Vec4 = Vec4.Zero) =
        ShaderClip(Vec4(1f, 0f, 0f, 1f), Vec4(-x, -y, 0f, 1f), Vec4(0f, 0f, size, size), Vec4(8f, 8f, 8f, 8f), scrim)

    @Test
    fun alternatingCommandsApartFromEachOtherAreOneOfEach() {
        val merged = merge(box(a, 0f, 0f), box(b, 20f, 0f), box(a, 0f, 20f), box(b, 20f, 20f))
        assertEquals(listOf(a, b), merged.map { it.shader })
        assertEquals(listOf(2, 2), merged.map { it.boxes() })
        assertEquals(2, released)
        assertEquals(listOf(20, 0, 30, 30), (0..3).map { merger.boundsOf(1, it) })
    }

    @Test
    fun theLayersOfEachCardJoinThoseOfTheFirst() {
        val cards = (0 until 5).flatMap {
            val y = it * 100f
            listOf(box(a, 0f, y, 90f), box(b, 10f, y + 10f, 50f), box(a, 20f, y + 20f, 10f))
        }
        // The background, the image over it and what's over the image.
        val merged = merge(*cards.toTypedArray())
        assertEquals(listOf(a, b, a), merged.map { it.shader })
        assertEquals(listOf(5, 5, 5), merged.map { it.boxes() })
    }

    @Test
    fun aBackgroundThatJoinsNoneDoesNotKeepWhatIsOverItApart() {
        val cards = (0 until 5).flatMap {
            val y = it * 100f
            val scissor = Vec4(0f, y, 90f, 90f)
            val clip = clip(0f, y, 90f)
            listOf(box(a, 0f, y, 90f, scissor = scissor, clip = clip), box(b, 20f, y + 20f, 50f, scissor = scissor, clip = clip), box(a, 30f, y + 30f, scissor = scissor, clip = clip))
        }
        val merged = merge(*cards.toTypedArray())
        assertEquals(listOf(1, 1, 1, 1, 1, 5, 5), merged.map { it.boxes() })
        assertEquals(listOf(20, 20, 70, 470), (0..3).map { merger.boundsOf(5, it) })
    }

    @Test
    fun aCommandDoesNotGoUnderWhatItWasDrawnOver() {
        assertEquals(listOf(a, b, a), merge(box(a, 0f, 0f), box(b, 5f, 5f), box(a, 9f, 9f)).map { it.shader })
        // Side by side they share no pixel, unless one of them has a part of it.
        assertEquals(2, merge(box(a, 0f, 0f), box(b, 10f, 0f), box(a, 20f, 0f)).size)
        assertEquals(3, merge(box(a, 0f, 0f), box(b, 10f, 0f), box(a, 19.5f, 0f)).size)
    }

    @Test
    fun nothingCrossesACommandThatDependsOnWhatWasDrawn() {
        val depth = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        for (barrier in listOf(DrawCommand(clearDepth = true), DrawCommand(captureTexture = FakeTexture()), box(b, 500f, 500f, depthState = depth))) {
            assertEquals(3, merge(box(a, 0f, 0f), barrier, box(a, 20f, 0f)).size)
        }
    }

    @Test
    fun scissorsAndClipsThatCutNothingDoNotKeepCommandsApart() {
        val merged = merge(
            box(a, 40f, 40f, scissor = Vec4(0f, 0f, 100f, 100f), clip = clip(0f, 0f, 100f)),
            box(a, 240f, 40f, scissor = Vec4(200f, 0f, 100f, 100f), clip = clip(200f, 0f, 100f)),
        )
        assertEquals(1, merged.size)
        assertNull(merged[0].scissor)
        assertNull(merged[0].clip)
    }

    @Test
    fun aClipCutsNothingBetweenItsCornersOnEitherSide() {
        val scissor = Vec4(0f, 0f, 100f, 100f)
        for ((x, y, isCut) in listOf(Triple(0f, 40f, false), Triple(40f, 0f, false), Triple(40f, 90f, false), Triple(5f, 5f, true), Triple(90f, 90f, true))) {
            val merged = merge(box(a, x, y, scissor = scissor, clip = clip(0f, 0f, 100f)), box(a, 240f, 40f))
            assertEquals("$x, $y", if (isCut) 2 else 1, merged.size)
        }
    }

    @Test
    fun scissorsAndClipsThatCutDo() {
        val scissored = box(a, 95f, 40f, scissor = Vec4(0f, 0f, 100f, 100f))
        assertEquals(2, merge(scissored, box(a, 240f, 40f, scissor = Vec4(200f, 0f, 100f, 100f))).size)

        // On a corner of the clip. It's left as it was.
        val scissor = Vec4(0f, 0f, 100f, 100f)
        val clip = clip(0f, 0f, 100f)
        val merged = merge(box(a, 0f, 0f, scissor = scissor, clip = clip), box(a, 240f, 40f))
        assertEquals(2, merged.size)
        assertSame(clip, merged[0].clip)
        assertSame(scissor, merged[0].scissor)
    }

    @Test
    fun aScrimIsKept() {
        val scrim = Vec4(0f, 0f, 0f, 0.5f)
        val area = Vec4(0f, 0f, 100f, 100f)
        val merged = merge(
            box(a, 40f, 40f, scissor = area, clip = clip(0f, 0f, 100f, scrim)),
            box(a, 240f, 40f, clip = ShaderClip.NONE.withScrim(0f, 0f, 0f, 0.5f)),
            box(a, 340f, 40f),
        )
        assertEquals(2, merged.size)
        assertEquals(scrim, merged[0].clip!!.scrim)
        assertNull(merged[1].clip)
    }

    @Test
    fun boxesJoinTextWithAnyTextureButTextOnlyItsOwn() {
        val page = FakeTexture()
        val merged = merge(box(ui, 0f, 0f), box(ui, 20f, 0f, texture = page), box(ui, 40f, 0f, texture = FakeTexture()))
        assertEquals(2, merged.size)
        assertSame(page, merged[0].texture)
        assertEquals(2, merge(box(a, 0f, 0f), box(a, 20f, 0f, texture = page)).size)
    }

    @Test
    fun occludersGoWithTheirCommands() {
        // The box of the third is joined to the first, and the second's stays over it in order.
        occluders.add(1, 200f, 0f, 210f, 10f)
        occluders.add(2, 0f, 20f, 10f, 30f)
        merge(box(a, 0f, 0f), box(b, 200f, 0f), box(a, 0f, 20f))
        assertEquals(listOf(1, 0), (0 until occluders.count).map(occluders::commandAt))

        // One over what it would join has to stay after it to hide it.
        occluders.clear()
        occluders.add(1, 0f, 0f, 10f, 10f)
        assertEquals(2, merge(box(a, 0f, 0f), box(a, 0f, 0f)).size)
    }
}
