package com.reco1l.verktex

import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.ClipSplitter
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.ShaderClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipSplitterTest {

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

    private val shader = FakeShader().also {
        it.plain = FakeShader().apply { load() }
        it.withoutClip = FakeShader().apply { load() }
    }

    // A clip and its scissor, of the same corners, scaled from its own space.
    private fun clip(x: Float, y: Float, width: Float, height: Float, radius: Float, scale: Float = 1f, skew: Float = 0f) = ShaderClip(
        Vec4(1f / scale, skew, 0f, 1f / scale),
        Vec4(-x / scale, -y / scale, WINDOW_HEIGHT.toFloat(), 1f),
        Vec4(0f, 0f, width / scale, height / scale),
        Vec4(radius / scale, radius / scale, radius / scale, radius / scale),
    )

    private fun command(left: Float, top: Float, right: Float, bottom: Float, clip: ShaderClip, scissor: Vec4) = DrawCommand(
        buffer = FakeBuffer().apply {
            putVertex(left, top, 0f, 0f, 0)
            putVertex(right, top, 0f, 0f, 0)
            putVertex(right, bottom, 0f, 0f, 0)
        },
        shader = shader,
        clip = clip,
        scissor = scissor,
    )

    private fun split(command: DrawCommand, origin: FramebufferOrigin = FramebufferOrigin.TopLeft): List<DrawCommand> {
        val pieces = mutableListOf<DrawCommand>()
        ClipSplitter().draw(command, origin, WINDOW_WIDTH, WINDOW_HEIGHT) { pieces += it }
        return pieces
    }

    private val panel = Vec4(100f, 100f, 800f, 500f)
    private val panelClip = clip(100f, 100f, 800f, 500f, radius = 20f)

    @Test
    fun aDrawBetweenTheCornersIsDrawnOnceWithoutTheClip() {
        val command = command(100f, 200f, 900f, 260f, panelClip, panel)
        val pieces = split(command)

        assertSame(command, pieces.single())
        assertNull(pieces[0].clip)
        assertEquals(panel, pieces[0].scissor)
    }

    @Test
    fun aLargeDrawIsSplitInTheMiddleAndWhatIsAroundIt() {
        // The corners reach 20 * 1.528 pixels in.
        val pieces = split(command(100f, 100f, 900f, 600f, panelClip, panel))

        assertEquals(listOf(null, panelClip, panelClip), pieces.map { it.clip })
        assertEquals(
            listOf(Vec4(100f, 131f, 800f, 438f), Vec4(100f, 100f, 800f, 31f), Vec4(100f, 569f, 800f, 31f)),
            pieces.map { it.scissor }
        )
    }

    @Test
    fun thePiecesCoverEveryPixelOnce() {
        // Between pixels, so its left side is clipped too: the scissor already leaves out what's cut at the right.
        for (origin in FramebufferOrigin.entries) {
            val scissor = Vec4(100.4f, 100.3f, 799.7f, 500.6f)
            val clip = clip(scissor.x, scissor.y, scissor.z, scissor.w, radius = 20f, scale = 1.5f)
            val pieces = split(command(0f, 0f, 1280f, 720f, clip, scissor), origin)
            assertEquals(4, pieces.size)

            val times = IntArray(WINDOW_WIDTH * WINDOW_HEIGHT)
            for (piece in pieces) {
                val s = piece.scissor!!
                for (y in s.y.toInt() until (s.y + s.w).toInt()) for (x in s.x.toInt() until (s.x + s.z).toInt()) times[y * WINDOW_WIDTH + x]++
            }
            assertTrue(times.all { it <= 1 })

            // As many as the scissor alone, rounded as the backends do.
            assertEquals(799 * 500, times.sum())
            val first = times.indexOfFirst { it > 0 }
            assertEquals(100, first % WINDOW_WIDTH)
            val bottom = WINDOW_HEIGHT - (WINDOW_HEIGHT - scissor.y - scissor.w).toInt()
            assertEquals(if (origin == FramebufferOrigin.TopLeft) 100 else bottom - 500, first / WINDOW_WIDTH)
        }
    }

    @Test
    fun theScrimOfAClipIsKept() {
        val clip = panelClip.withScrim(0f, 0f, 0f, 0.5f)
        val piece = split(command(100f, 200f, 900f, 260f, clip, panel)).single()

        assertEquals(clip.scrim, piece.clip!!.scrim)
        assertTrue(!piece.clip!!.isClipping)
        assertSame(shader.withoutClip, piece.executedShader)
    }

    @Test
    fun whatIsNotWorthOrCannotBeSplitIsDrawnAsItIs() {
        // Small and at a corner, under a skewed clip, and with a shader without variants.
        val small = command(100f, 100f, 200f, 180f, panelClip, panel)
        val skewed = command(100f, 200f, 900f, 260f, clip(100f, 100f, 800f, 500f, 20f, skew = 0.1f), panel)
        val alone = command(100f, 200f, 900f, 260f, panelClip, panel).copy(shader = FakeShader())

        for (command in listOf(small, skewed, alone)) {
            val clip = command.clip
            assertSame(command, split(command).single())
            assertSame(clip, command.clip)
        }
    }

    private companion object {
        const val WINDOW_WIDTH = 1280
        const val WINDOW_HEIGHT = 720
    }
}
