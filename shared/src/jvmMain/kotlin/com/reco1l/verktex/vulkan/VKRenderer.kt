package com.reco1l.verktex.vulkan

import com.reco1l.verktex.Logger
import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.graphics.BlendFactor
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.DefaultUniforms
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.GPUResource
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.Window
import com.reco1l.verktex.shaders.GLSL450VulkanTranslator

/**
 * The Vulkan implementation of [Renderer]. Each command's vertices, instances and uniform
 * blocks are written into the frame's ring and a draw is encoded for them, the native side records
 * and submits the whole frame at once when it's presented.
 *
 * Captures have the top-left origin of the rest of the engine, so [framebufferOrigin] is the default.
 * External (video) textures of a platform that imports their frames ([VKExternalFrames]) are sampled
 * through a YCbCr conversion, their pipelines are made for it. Where they aren't supported their draws
 * are skipped, see [skippedCommands].
 */
class VKRenderer(
    override val context: VKContext,
    override val device: VKDevice,
    override val window: Window,
) : Renderer() {

    override var version: String = context.version

    override val backend: GPUBackend
        get() = GPUBackend.Vulkan

    /**
     * The commands of the last frame that were skipped as their features aren't supported yet.
     */
    var skippedCommands = 0
        private set

    /**
     * Called once, on the draw thread, after the first frame was presented.
     */
    var onFirstFramePresented: (() -> Unit)? = null

    private val defaultUniforms = DefaultUniforms()
    private val pipelines = HashMap<VKPipelineKey, Long>()
    private val pipelineCache = VKPipelineCache(context)
    private var skipsLogged = false

    // The depth the draws are being encoded with, see DrawCommand.depth.
    private var encodedDepth = -1f


    init {
        context.onRenderPassRecreated = ::destroyPipelines
        context.onDestroy = pipelineCache::saveNow
        pipelineCache.load()

        val start = System.nanoTime()
        createBuiltInShaders()
        Logger.i("VKRenderer", "Built-in shaders ready in ${(System.nanoTime() - start) / 1_000_000} ms.")
    }


    override fun prepareFrame(): Boolean = context.acquireFrame()

    override fun begin() {
        super.begin()
        skippedCommands = 0
        encodedDepth = -1f
        copiedBuffer = null
    }

    // The vertices last written to the frame's ring and where.
    private var copiedBuffer: Buffer? = null
    private var copiedFirstVertex = 0
    private var copiedVertexCount = 0
    private var copiedOffset = 0

    override fun drawCommand(command: DrawCommand) {
        if (command.clearDepth) {
            context.encoder.clearDepth()
            return
        }

        val captureTexture = command.captureTexture
        if (captureTexture != null) {
            capture(captureTexture)
            return
        }

        val buffer = command.buffer ?: return
        val shader = command.executedShader as? VKShader ?: return

        if (buffer.isEmpty()) {
            return
        }

        val texture = command.texture

        if (shader.state == GPUResource.State.Unloaded) {
            shader.load()
        }

        // A command can carry the texture of an earlier draw while its shader doesn't sample it
        // (setState keeps the active one), it's only bound when sampled. Without a texture, a shader
        // that samples gets a white one, e.g. UI boxes, which don't read it.
        var ycbcrSampler = 0L
        val textureHandle = when {
            texture is VKExternalFrames -> {
                // A video frame, imported when a new one arrived. Nothing is drawn until the first.
                texture.load()
                texture.latch()
                if (texture.handle == 0L) {
                    if (!texture.hasSurface) skippedCommands++
                    return
                }
                ycbcrSampler = texture.ycbcrSampler
                texture.handle
            }
            shader.usesSamplers && texture is VKTexture -> {
                // Loads the texture and stages what was added to it since the last frame.
                texture.flushUploads()
                texture.handle
            }
            else -> 0L
        }

        val ring = context.ring
        // Only the drawn vertices are copied, a range draw then starts at the ring offset.
        val vertexCount = command.drawnVertexCount()
        val strideWords = command.vertexLayout.stride / 4
        // The pieces of a command (see ClipSplitter) come one after the other and share their copy.
        val vertexOffset = when {
            buffer === copiedBuffer && command.firstVertex == copiedFirstVertex && vertexCount == copiedVertexCount -> copiedOffset
            command.vertexCount >= 0 -> ring.writeWords(buffer.words, command.firstVertex * strideWords, vertexCount * strideWords)
            else -> ring.writeWords(buffer.words, buffer.wordCount)
        }
        copiedBuffer = buffer
        copiedFirstVertex = command.firstVertex
        copiedVertexCount = vertexCount
        copiedOffset = vertexOffset

        val instanceBuffer = command.instanceBuffer
        val instanceOffset = if (instanceBuffer != null) ring.writeWords(instanceBuffer.words, instanceBuffer.wordCount) else 0

        val vertexUniforms = writeUniforms(shader.vertexStage, command)
        val fragmentUniforms = writeUniforms(shader.fragmentStage, command)

        if (vertexOffset < 0 || instanceOffset < 0 || vertexUniforms < 0 || fragmentUniforms < 0) {
            Logger.w("VKRenderer", "The frame ring is full, the rest of the frame isn't drawn.")
            skippedCommands++
            return
        }

        val blendMode = if (command.isDepthOnly) KEEP_COLORS else command.blendMode
        val pipeline = pipeline(VKPipelineKey(shader, command.vertexLayout, command.instanceLayout, blendMode, command.depthState, ycbcrSampler))
        if (pipeline == 0L) {
            skippedCommands++
            return
        }

        if (command.depth != encodedDepth) {
            encodedDepth = command.depth
            context.encoder.depth(command.depth)
        }

        val scissor = command.scissor

        context.encoder.draw(
            pipeline = pipeline,
            scissorX = scissor?.x?.toInt() ?: 0,
            scissorY = scissor?.y?.toInt() ?: 0,
            scissorWidth = scissor?.z?.toInt() ?: window.windowWidth,
            scissorHeight = scissor?.w?.toInt() ?: window.windowHeight,
            vertexOffset = vertexOffset,
            count = if (command.isQuads) vertexCount / 4 else vertexCount,
            vertexUniformsOffset = vertexUniforms,
            fragmentUniformsOffset = fragmentUniforms,
            texture = textureHandle,
            instanceOffset = instanceOffset,
            instanceCount = if (instanceBuffer != null) command.instanceCount else 0,
            indexed = command.isQuads,
        )
    }

    private fun capture(texture: Texture) {
        if (texture !is VKTexture) {
            skippedCommands++
            return
        }

        // Creates the texture if it's new, it's cleared before the frame draws.
        texture.flushUploads()
        context.encoder.capture(texture.handle)
        encodedDepth = -1f
    }

    // Returns the offset of the stage's block in the ring, 0 for a stage without one (the descriptor
    // still needs a valid offset), or -1 when the ring is full.
    private fun writeUniforms(stage: GLSL450VulkanTranslator.Result, command: DrawCommand): Int {
        if (stage.uniformBlockSize == 0) {
            return 0
        }

        val ring = context.ring
        val offset = ring.allocate(context.uniformRange, context.uniformAlignment)
        if (offset < 0) {
            return -1
        }

        VKUniformPacker.pack(
            target = ring.buffer,
            offset = offset,
            blockSize = stage.uniformBlockSize,
            uniforms = stage.uniforms,
            values = command.uniformSet.entries,
            defaults = defaultUniforms.forViewport(window.windowWidth, window.windowHeight).entries,
            clip = command.clip,
        )
        return offset
    }

    private fun pipeline(key: VKPipelineKey): Long {
        return pipelines.getOrPut(key) {
            VKNative.createPipeline(
                context.handle,
                key.shader.vertexModule,
                key.shader.fragmentModule,
                VKPipelineState.vertexInput(key.vertexLayout, key.instanceLayout),
                VKPipelineState.blendFactors(key.blendMode),
                VKPipelineState.depth(key.depthState),
                key.ycbcrSampler
            ).also { pipelineCache.onPipelineCreated() }
        }
    }

    private fun destroyPipelines() {
        for (pipeline in pipelines.values) {
            if (pipeline != 0L) VKNative.destroyPipeline(context.handle, pipeline)
        }
        pipelines.clear()
    }

    override fun end() {
        // The scrims folded into the frame color what was cleared, see Renderer.foldScrim.
        val clear = frameClearColor
        if (clear[0] != 0f || clear[1] != 0f || clear[2] != 0f) {
            context.encoder.clearColor(clear[0], clear[1], clear[2], clear[3])
        }

        super.end()

        if (skippedCommands > 0 && !skipsLogged) {
            skipsLogged = true
            Logger.i("VKRenderer", "$skippedCommands draw commands were skipped, their features aren't supported by the Vulkan backend yet.")
        }

        // Recording the command buffer happens here instead of while executing the commands as on
        // OpenGL ES, it's counted in the submit time so both backends measure the same work. Presenting
        // isn't, it waits for the display as eglSwapBuffers does.
        val submitStartNanos = System.nanoTime()
        context.submit()
        PerformanceStats.submitTime += (System.nanoTime() - submitStartNanos) / 1_000_000f
        PerformanceStats.onFrameDrawn()

        context.present()

        onFirstFramePresented?.let {
            onFirstFramePresented = null
            it()
        }

        PerformanceStats.gpuTime = VKNative.gpuTime(context.handle)
        pipelineCache.update()
    }


    private companion object {
        // What a draw writing only depth blends with, see DrawCommand.isDepthOnly.
        val KEEP_COLORS = BlendMode.Custom(BlendFactor.Zero, BlendFactor.One)
    }
}
