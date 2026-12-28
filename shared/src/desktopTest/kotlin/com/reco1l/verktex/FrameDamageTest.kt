package com.reco1l.verktex

import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.DamageRects
import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.graphics.VertexLayout
import com.reco1l.verktex.graphics.Window
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Drawing only what changed over the buffers of a swap chain gives the same pixels as drawing every frame whole.
 */
class FrameDamageTest {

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

    private object FakeDevice : Device {
        override val capabilities = Device.Capabilities(maxTextureSize = 4096f)
        override fun createBuffer(): Buffer = FakeBuffer()
        override fun createShader(source: Shader.Source): Shader = FakeShader()
        override fun createTexture(width: Float, height: Float): Texture = FakeTexture()
        override fun createExternalTexture(width: Float, height: Float): Texture = FakeTexture(isExternal = true)
    }

    /** Draws quads and triangles' boxes in arrays, each pixel being a hash of all that was drawn on it, in order. */
    private class SoftwareRenderer(bufferCount: Int) : Renderer() {
        val buffers = Array(bufferCount) { IntArray(WIDTH * HEIGHT) { -1 } }
        var frame = 0
        var pixels = buffers[0]
        var drawnPixels = 0
        var executed = 0

        override val device: Device = FakeDevice
        override val context: GPUContext = object : GPUContext {
            override val version = "fake"
            override var vsyncMode = VSyncMode.On
            override fun acquireFrame() = true
            override fun present() = Unit
            override fun destroy() = Unit
            override val bufferAge get() = if (frame >= buffers.size) buffers.size else 0
        }
        override val window: Window = object : Window {
            override var windowWidth = WIDTH
            override var windowHeight = HEIGHT
            override var insets = Window.Insets(Vec4(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), Vec2(0f, 0f))
            override fun shouldClose() = false
            override fun pollEvents() = Unit
        }
        override var version = "fake"

        override fun end() {
            pixels = buffers[frame % buffers.size]
            drawnPixels = 0
            executed = 0
            val redrawn = findRedrawn()
            if (redrawn == null) pixels.fill(0) else for (i in redrawn.indices step 4) {
                for (y in redrawn[i + 1] until redrawn[i + 3]) for (x in redrawn[i] until redrawn[i + 2]) pixels[y * WIDTH + x] = 0
            }
            super.end()
            frame++
        }

        override fun drawCommand(command: DrawCommand) {
            executed++
            if (command.clearDepth || command.captureTexture != null) return
            drawnPixels += draw(command, pixels)
        }
    }

    private val path = FakeShader()
    private val shader = FakeShader()
    private var previousPath: Shader? = null

    @Before
    fun setUp() {
        previousPath = try { BuiltIn.Shaders.Path } catch (_: UninitializedPropertyAccessException) { null }
        BuiltIn.Shaders.Path = path
    }

    @After
    fun tearDown() {
        previousPath?.let { BuiltIn.Shaders.Path = it }
    }

    private class Item(var x: Float, var y: Float, var w: Float, var h: Float, var color: Int)
    private class Layer(val kind: Int, var scissor: Vec4?, val items: MutableList<Item>)

    private fun item(random: Random) = Item(random.nextFloat() * WIDTH, random.nextFloat() * HEIGHT, 1f + random.nextFloat() * 14f, 1f + random.nextFloat() * 14f, random.nextInt())

    private fun layer(random: Random) = Layer(
        random.nextInt(4),
        if (random.nextBoolean()) null else Vec4(random.nextInt(WIDTH).toFloat() + 0.4f, random.nextInt(HEIGHT).toFloat() + 0.3f, random.nextInt(60) + 0.5f, random.nextInt(60) + 0.6f),
        MutableList(random.nextInt(6)) { item(random) }
    )

    private fun commands(layer: Layer): List<DrawCommand> {
        val buffer = FakeBuffer()
        if (layer.kind == 3) {
            // A path: placed by its transformation, under a depth clear of its own.
            val item = layer.items.firstOrNull() ?: return emptyList()
            for ((x, y) in listOf(0f to 0f, 1f to 0f, 1f to 1f)) { buffer.putFloat(x); buffer.putFloat(y); buffer.putPackedBytes(item.color) }
            val uniforms = Shader.UniformSet().also {
                it["uTransform"] = FloatArray(16).also { m -> m[0] = item.w; m[5] = -item.h; m[12] = item.x; m[13] = item.y; m[15] = 1f }
            }
            return listOf(DrawCommand(clearDepth = true), DrawCommand(buffer = buffer, shader = path, vertexLayout = PATH_LAYOUT, scissor = layer.scissor, uniformSet = uniforms))
        }
        for (item in layer.items) {
            val corners = listOf(item.x to item.y, item.x + item.w to item.y, item.x + item.w to item.y + item.h, item.x to item.y + item.h)
            for ((x, y) in if (layer.kind == 1) corners.take(3) else corners) {
                if (layer.kind == 2) buffer.putVertex(x, y, 0f, 0f, item.color, IntArray(16)) else buffer.putVertex(x, y, 0f, 0f, item.color)
            }
        }
        return listOf(DrawCommand(buffer = buffer, shader = shader, scissor = layer.scissor, isQuads = layer.kind != 1,
            vertexLayout = if (layer.kind == 2) VertexLayout.UI else VertexLayout.Default))
    }

    private fun Renderer.record(commands: List<DrawCommand>) {
        val field = Renderer::class.java.getDeclaredField("commandBatch").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(this) as ArrayDeque<DrawCommand>).addAll(commands)
    }

    private fun change(layers: MutableList<Layer>, random: Random) {
        when (random.nextInt(12)) {
            0 -> layers.add(random.nextInt(layers.size + 1), layer(random))
            1 -> if (layers.isNotEmpty()) layers.removeAt(random.nextInt(layers.size))
            2 -> layers.randomOrNull(random)?.scissor = layer(random).scissor
            3 -> layers.randomOrNull(random)?.items?.let { it.add(random.nextInt(it.size + 1), item(random)) }
            4 -> layers.randomOrNull(random)?.items?.let { if (it.isNotEmpty()) it.removeAt(random.nextInt(it.size)) }
            5 -> layers.shuffle(random)
            6 -> layers.randomOrNull(random)?.items?.shuffle(random)
            7 -> layers.randomOrNull(random)?.items?.randomOrNull(random)?.color = random.nextInt()
            8 -> Unit
            else -> layers.randomOrNull(random)?.items?.randomOrNull(random)?.let { it.x += random.nextFloat() * 6 - 3; it.y += random.nextFloat() * 6 - 3 }
        }
    }

    @Test
    fun `drawing only what changed gives the same pixels as drawing it all`() {
        var drawn = 0L
        var whole = 0L
        var executed = 0
        var recorded = 0
        for (seed in 0 until 400) {
            val random = Random(seed)
            val renderer = SoftwareRenderer(bufferCount = 1 + seed % 4)
            val layers = MutableList(random.nextInt(8)) { layer(random) }

            for (frame in 0 until 60) {
                repeat(random.nextInt(3)) { change(layers, random) }
                if (random.nextInt(40) == 0) renderer.invalidateFrame()
                val commands = layers.flatMap(::commands)

                // Before it's drawn, commands joined to others are written to the buffers of those.
                val expected = IntArray(WIDTH * HEIGHT)
                var all = 0
                for (command in commands) if (!command.clearDepth) all += draw(command, expected)

                renderer.begin()
                renderer.record(commands)
                renderer.end()
                executed += renderer.executed
                recorded += commands.size

                assertArrayEquals("seed $seed, frame $frame", expected, renderer.pixels)
                drawn += renderer.drawnPixels
                whole += all
            }
        }
        // The test means nothing if everything is drawn whole.
        assertTrue("$drawn pixels of $whole", drawn < whole * 0.7)
    }

    private fun SoftwareRenderer.drawnBy(vararg commands: DrawCommand): Int {
        begin()
        record(commands.toList())
        end()
        return drawnPixels
    }

    private fun box(x: Float, size: Float, texture: Texture? = null) = DrawCommand(
        buffer = FakeBuffer().apply {
            putVertex(x, 0f, 0f, 0f, 1); putVertex(x + size, 0f, 0f, 0f, 1); putVertex(x + size, size, 0f, 0f, 1); putVertex(x, size, 0f, 0f, 1)
        },
        shader = shader, texture = texture, isQuads = true,
    )

    @Test
    fun `a video is always drawn, and a frame with a capture is whole, as is the next`() {
        val still = box(0f, 20f)
        val video = box(30f, 5f, FakeTexture(isExternal = true))

        val renderer = SoftwareRenderer(1)
        repeat(3) { renderer.drawnBy(still, video) }
        assertEquals(25, renderer.drawnBy(still, video))

        renderer.drawnBy(still)
        assertEquals(0, renderer.drawnBy(still))
        val capture = DrawCommand(captureTexture = FakeTexture())
        assertEquals(400, renderer.drawnBy(still, capture))
        assertEquals(400, renderer.drawnBy(still))
        assertEquals(0, renderer.drawnBy(still))

        renderer.redrawsChangesOnly = false
        repeat(3) { assertEquals(400, renderer.drawnBy(still)) }
        // What was drawn meanwhile isn't known.
        renderer.redrawsChangesOnly = true
        assertEquals(400, renderer.drawnBy(still))
    }

    @Test
    fun `a texture written to is drawn again`() {
        val texture = FakeTexture().apply { load() }
        val renderer = SoftwareRenderer(1)
        repeat(3) { renderer.drawnBy(box(0f, 20f), box(30f, 5f, texture)) }
        assertEquals(0, renderer.drawnBy(box(0f, 20f), box(30f, 5f, texture)))

        texture.addSource(object : Texture.Source {
            override val width = 4f
            override val height = 4f
            override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
        })
        assertEquals(25, renderer.drawnBy(box(0f, 20f), box(30f, 5f, texture)))
        texture.flushUploads()
        assertEquals(25, renderer.drawnBy(box(0f, 20f), box(30f, 5f, texture)))
        assertEquals(0, renderer.drawnBy(box(0f, 20f), box(30f, 5f, texture)))
    }

    @Test
    fun `rectangles cover what's added and never overlap`() {
        for (seed in 0 until 2000) {
            val random = Random(seed)
            val rects = DamageRects()
            val covered = BooleanArray(400 * 400)
            repeat(random.nextInt(1, 12)) {
                val x = random.nextInt(380); val y = random.nextInt(380)
                val right = min(400, x + random.nextInt(60)); val bottom = min(400, y + random.nextInt(60))
                rects.add(x, y, right, bottom)
                for (py in y until bottom) for (px in x until right) covered[py * 400 + px] = true
            }
            assertTrue(rects.count <= DamageRects.MAX_RECTS)
            val times = IntArray(400 * 400)
            for (i in 0 until rects.count) for (y in rects.top(i) until rects.bottom(i)) for (x in rects.left(i) until rects.right(i)) times[y * 400 + x]++
            for (i in times.indices) assertTrue("seed $seed", times[i] <= 1 && (!covered[i] || times[i] == 1))
        }
    }

    private companion object {
        const val WIDTH = 300
        const val HEIGHT = 200

        val PATH_LAYOUT = VertexLayout(listOf(VertexLayout.Attribute(0, 2), VertexLayout.Attribute(1, 1)))

        /** Draws the box of each quad or triangle, as many pixels as it returns. */
        fun draw(command: DrawCommand, pixels: IntArray): Int {
            val buffer = command.buffer ?: return 0
            val stride = command.vertexLayout.stride / 4
            val group = if (command.isQuads) 4 else 3
            val matrix = command.uniformSet.entries["uTransform"] as? FloatArray
            val scissor = command.scissor
            val left = scissor?.x?.toInt() ?: 0
            val top = scissor?.y?.toInt() ?: 0
            val right = if (scissor != null) left + scissor.z.toInt() else WIDTH
            val bottom = if (scissor != null) top + scissor.w.toInt() else HEIGHT
            var count = 0

            for (first in 0 until buffer.wordCount / stride / group) {
                var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
                for (vertex in 0 until group) {
                    val at = (first * group + vertex) * stride
                    var x = Float.fromBits(buffer.words[at]); var y = Float.fromBits(buffer.words[at + 1])
                    if (matrix != null) { x = x * matrix[0] + matrix[12]; y = y * matrix[5] + matrix[13] }
                    x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y)
                }
                val color = buffer.words[first * group * stride + if (stride == 3) 2 else 4]
                for (y in max(max(top, 0), y0.toInt() - 1)..min(min(bottom, HEIGHT) - 1, y1.toInt() + 1)) {
                    for (x in max(max(left, 0), x0.toInt() - 1)..min(min(right, WIDTH) - 1, x1.toInt() + 1)) {
                        if (x + 0.5f < x0 || x + 0.5f >= x1 || y + 0.5f < y0 || y + 0.5f >= y1) continue
                        pixels[y * WIDTH + x] = pixels[y * WIDTH + x] * 31 + color
                        count++
                    }
                }
            }
            return count
        }
    }
}
