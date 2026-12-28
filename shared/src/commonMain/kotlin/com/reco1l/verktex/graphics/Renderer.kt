package com.reco1l.verktex.graphics

import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.ui.text.charCountOf
import com.reco1l.verktex.ui.text.codePointAt
import com.reco1l.verktex.time.monotonicNanos
import kotlinx.atomicfu.locks.synchronized
import kotlinx.atomicfu.locks.SynchronizedObject
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Logger
import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.Platform
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.math.toRadians
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The main renderer class that handles drawing commands and manages the rendering state.
 */
abstract class Renderer {

    /**
     * The device associated with the renderer, which provides access to graphics hardware capabilities
     * and resource management.
     */
    abstract val device: Device

    /**
     * The context in which the renderer operates. This could represent the rendering context or environment.
     */
    abstract val context: GPUContext

    /**
     * The window associated with the renderer, which represents the display area for rendering.
     */
    abstract val window: Window


    /**
     * The backend the renderer draws with, null for one that isn't a [GPUBackend] (e.g. in tests).
     * It's the one actually used: when Vulkan can't be used, the OpenGL ES one it fell back to.
     */
    open val backend: GPUBackend?
        get() = null

    /**
     * The version of the graphics API being used by the renderer.
     */
    abstract var version: String


    private val commandBatch = ArrayDeque<DrawCommand>()

    // Vertex buffers are reused across frames, creating and deleting them per command is costly. Each
    // is used by one command per frame, so it is only rewritten once the frame was executed, see the
    // lifetime in Buffer.
    private val bufferPool = ArrayList<Buffer>()
    private var buffersUsed = 0

    /**
     * The draw commands recorded for the current frame so far.
     */
    val commandCount
        get() = commandBatch.size
    private val gpuResources = ArrayDeque<GPUResource>()
    private val gpuResourcesLock = SynchronizedObject()


    //region Stacks
    private val matrixStack = ArrayDeque<Mat2>()

    // The alpha pushed by pushAlpha at each level, multiplied with the parent ones. Plain floats so
    // that drawing a component doesn't allocate.
    private var alphaStack = FloatArray(16)
    private var alphaDepth = 0

    // The red, green and blue pushed by pushTint at each level, multiplied with the parent ones.
    private var tintStack = FloatArray(3 * 8)
    private var tintDepth = 0
    private val scissorStack = ArrayDeque<Vec4>()
    private val blendModeStack = ArrayDeque<BlendMode>()
    private val depthStateStack = ArrayDeque<DepthState>()
    private val shaderStack = ArrayDeque<Shader>()
    private val clipStack = ArrayDeque<ShaderClip>()
    //endregion

    //region State
    private var activeShader: Shader? = null
    private var activeBuffer: Buffer? = null
    private var activeTexture: Texture? = null
    private var activeScissor: Vec4? = null
    private var activeUniformSet: Shader.UniformSet = EMPTY_UNIFORMS

    // The uniforms of the last drawn external texture, reused so consecutive draws of it merge.
    private var externalUniformsTexture: Texture? = null
    private var externalUniforms: Shader.UniformSet = EMPTY_UNIFORMS

    // Transformed positions are written here instead of allocating a Vec2 per vertex. It is only
    // used within one draw helper call at a time, the renderer is driven by a single thread.
    private val points = FloatArray(8)


    /**
     * Sets the current rendering state, including shader, texture, scissor rectangle, blend mode,
     * depth state, and uniform set.
     *
     * If the last command in the batch can be reused with the new state, it will not create a new
     * command.
     */
    fun setState(
        shader: Shader? = activeShader,
        texture: Texture? = activeTexture,
        scissor: Vec4? = scissorStack.lastOrNull(),
        blendMode: BlendMode = blendModeStack.lastOrNull() ?: BlendMode.Alpha,
        depthState: DepthState = depthStateStack.lastOrNull() ?: DepthState.Default,
        uniformSet: Shader.UniformSet = activeUniformSet,
        vertexLayout: VertexLayout = VertexLayout.Default,
        isQuads: Boolean = false,
        clip: ShaderClip? = currentClip,
        target: Texture? = null,
    ) {
        // A pushed shader replaces the one the draw call asked for, see pushShader.
        val usedShader = shaderStack.lastOrNull() ?: shader
        val blendMode = recordedBlendMode(blendMode)

        val lastCommand = commandBatch.lastOrNull()
        if (lastCommand != null && !startsCommand &&
            lastCommand.canReuse(
                usedShader,
                texture,
                scissor,
                blendMode,
                depthState,
                uniformSet,
                vertexLayout,
                isQuads,
                clip,
                target,
            )
        ) return

        val vertexBuffer = bufferPool.getOrNull(buffersUsed) ?: createVertexBuffer().also(bufferPool::add)
        buffersUsed++
        vertexBuffer.clear()
        vertexBuffer.isRecorded = true

        activeTexture = texture
        activeShader = usedShader
        activeBuffer = vertexBuffer
        activeScissor = scissor
        activeUniformSet = uniformSet

        val command = DrawCommand(
            buffer = vertexBuffer,
            shader = usedShader,
            texture = texture,
            scissor = scissor,
            blendMode = blendMode,
            depthState = depthState,
            uniformSet = uniformSet,
            vertexLayout = vertexLayout,
            isQuads = isQuads,
            clip = clip,
            target = target,
        )

        commandBatch.addLast(command)
    }

    /**
     * Records an instanced draw, in which [vertexBuffer] is drawn [instanceCount] times advancing through
     * [instanceBuffer]. Both buffers are owned by the caller and must keep their data until the frame is
     * executed, i.e. they can't be rewritten for another draw of the same frame. See the lifetime in
     * [Buffer].
     */
    fun drawInstanced(
        shader: Shader,
        texture: Texture?,
        vertexBuffer: Buffer,
        vertexLayout: VertexLayout,
        vertexCount: Int,
        instanceBuffer: Buffer,
        instanceLayout: VertexLayout,
        instanceCount: Int,
        uniformSet: Shader.UniformSet
    ) {
        require(vertexBuffer.position == vertexCount * vertexLayout.stride) {
            "The vertex buffer doesn't hold $vertexCount vertices of the given layout."
        }

        vertexBuffer.isRecorded = true
        instanceBuffer.isRecorded = true

        commandBatch.addLast(DrawCommand(
            buffer = vertexBuffer,
            shader = shaderStack.lastOrNull() ?: shader,
            texture = texture,
            scissor = scissorStack.lastOrNull(),
            blendMode = recordedBlendMode(blendModeStack.lastOrNull() ?: BlendMode.Alpha),
            depthState = depthStateStack.lastOrNull() ?: DepthState.Default,
            uniformSet = uniformSet,
            vertexLayout = vertexLayout,
            instanceBuffer = instanceBuffer,
            instanceLayout = instanceLayout,
            instanceCount = instanceCount,
            clip = currentClip,
        ))
    }

    /**
     * Records a draw of [vertexCount] vertices of [buffer] from [firstVertex], as triangles. The
     * buffer is owned by the caller, and like for [drawInstanced] it must keep its data until the
     * frame is executed. A buffer that isn't written again between frames isn't uploaded again by
     * the backends that keep vertex data on the GPU.
     *
     * The vertices aren't transformed, the shader applies [currentTransform] if it needs it.
     */
    fun drawVertices(
        shader: Shader,
        buffer: Buffer,
        vertexLayout: VertexLayout,
        firstVertex: Int,
        vertexCount: Int,
        uniformSet: Shader.UniformSet,
        texture: Texture? = null
    ) {
        require(firstVertex >= 0 && vertexCount >= 0) { "Invalid vertex range $firstVertex, $vertexCount." }
        require((firstVertex + vertexCount) * vertexLayout.stride <= buffer.position) {
            "The buffer doesn't hold ${firstVertex + vertexCount} vertices of the given layout."
        }

        if (vertexCount == 0) {
            return
        }

        buffer.isRecorded = true

        commandBatch.addLast(DrawCommand(
            buffer = buffer,
            shader = shaderStack.lastOrNull() ?: shader,
            texture = texture,
            scissor = scissorStack.lastOrNull(),
            blendMode = recordedBlendMode(blendModeStack.lastOrNull() ?: BlendMode.Alpha),
            depthState = depthStateStack.lastOrNull() ?: DepthState.Default,
            uniformSet = uniformSet,
            vertexLayout = vertexLayout,
            firstVertex = firstVertex,
            vertexCount = vertexCount,
            clip = currentClip,
        ))
    }

    /**
     * The transformation currently applied to what gets drawn.
     */
    val currentTransform: Mat2
        get() = matrixStack.lastOrNull() ?: Mat2.Identity

    /**
     * Clears the depth buffer at this point of the frame. Draws recorded before stay before the clear
     * and the next draw starts a new command.
     */
    fun clearDepth() {
        commandBatch.addLast(DrawCommand(clearDepth = true))

        // A geometry draw without a new setState() would otherwise write into a buffer already queued before the clear.
        activeBuffer = null
    }

    /**
     * Where the framebuffer's rows start, which is also the orientation of [captureFramebuffer].
     */
    open val framebufferOrigin: FramebufferOrigin
        get() = FramebufferOrigin.TopLeft

    /**
     * Whether draws can go into a texture instead of the window, see [DrawCommand.target].
     */
    open val supportsRenderTargets: Boolean
        get() = false

    /**
     * Copies what was drawn so far in this frame into the texture, which must be the size of the
     * window. Its orientation follows the backend's [framebufferOrigin].
     */
    fun captureFramebuffer(texture: Texture) {
        commandBatch.addLast(DrawCommand(captureTexture = texture))

        // A geometry draw without a new setState() would otherwise write into a buffer already queued before the copy.
        activeBuffer = null
    }

    /**
     * Pushes a transformation matrix onto the matrix stack. This matrix will be applied to subsequent drawing operations.
     */
    fun pushMatrix(matrix: Mat2) {
        matrixStack.addLast(matrix)
    }

    /**
     * Pops a transformation matrix from the matrix stack.
     */
    fun popMatrix() {
        matrixStack.removeLastOrNull()
    }

    /**
     * The alpha the pushed alphas multiply everything drawn by.
     */
    val currentAlpha: Float
        get() = if (alphaDepth > 0) alphaStack[alphaDepth - 1] else 1f

    /**
     * Pushes an alpha onto the alpha stack: it's multiplied into the alpha of everything drawn until
     * the matching [popAlpha], on top of the alphas already pushed. See [pushTint] for the RGB.
     */
    fun pushAlpha(alpha: Float) {
        if (alphaDepth == alphaStack.size) {
            alphaStack = alphaStack.copyOf(alphaDepth * 2)
        }
        alphaStack[alphaDepth] = (alpha * currentAlpha).coerceIn(0f, 1f)
        alphaDepth++
    }

    /**
     * Pops the last alpha pushed with [pushAlpha].
     */
    fun popAlpha() {
        if (alphaDepth > 0) alphaDepth--
    }

    /**
     * Pushes a tint onto the tint stack: the RGB of [color] is multiplied
     * into the RGB of everything drawn until the matching [popTint], on top of the tints already pushed.
     */
    fun pushTint(color: Color3) {
        if (tintDepth * 3 == tintStack.size) {
            tintStack = tintStack.copyOf(tintStack.size * 2)
        }
        val i = tintDepth * 3
        tintStack[i] = tintRed * color.red
        tintStack[i + 1] = tintGreen * color.green
        tintStack[i + 2] = tintBlue * color.blue
        tintDepth++
    }

    /**
     * Pops the last tint pushed with [pushTint].
     */
    fun popTint() {
        if (tintDepth > 0) tintDepth--
    }

    private val tintRed: Float
        get() = if (tintDepth > 0) tintStack[tintDepth * 3 - 3] else 1f

    private val tintGreen: Float
        get() = if (tintDepth > 0) tintStack[tintDepth * 3 - 2] else 1f

    private val tintBlue: Float
        get() = if (tintDepth > 0) tintStack[tintDepth * 3 - 1] else 1f

    /**
     * The area drawing is currently limited to, in scene space as x, y, width and height: the
     * innermost scissor, or the window when nothing is clipped.
     */
    val clipBounds: Vec4
        get() = scissorStack.lastOrNull() ?: windowBounds()

    // The window's bounds, read by every container drawn outside a scissor: made again only when its size changes.
    private var windowBounds = Vec4.Zero

    private fun windowBounds(): Vec4 {
        val width = window.windowWidth.toFloat()
        val height = window.windowHeight.toFloat()
        val bounds = windowBounds
        if (bounds.z != width || bounds.w != height) {
            return Vec4(0f, 0f, width, height).also { windowBounds = it }
        }
        return bounds
    }

    /**
     * Pushes a shader onto the shader stack. It replaces the shader of subsequent drawing operations,
     * so it must use the built-in vertex layout: position at location 0, UV at 1 and color at 2.
     * Uniforms it does not declare are skipped.
     *
     * It also replaces `BuiltIn.Shaders.Video` for external textures, so a shader with a 2D sampler
     * must not be pushed while an external texture is drawn.
     */
    fun pushShader(shader: Shader) {
        shaderStack.addLast(shader)
    }

    /**
     * Pops a shader from the shader stack and returns it.
     */
    fun popShader(): Shader? {
        return shaderStack.removeLastOrNull()
    }

    /**
     * Pushes a blend mode onto the blend mode stack. It will be used for subsequent drawing operations.
     */
    fun pushBlendMode(blendMode: BlendMode) {
        blendModeStack.addLast(blendMode)
        isAdditive = blendMode == BlendMode.Additive
    }

    /**
     * Pops a blend mode from the blend mode stack and returns it.
     */
    fun popBlendMode(): BlendMode? {
        val popped = blendModeStack.removeLastOrNull()
        isAdditive = blendModeStack.lastOrNull() == BlendMode.Additive
        return popped
    }

    /**
     * Pushes a depth state onto the depth state stack. It will be used for subsequent drawing operations.
     */
    fun pushDepthState(depthState: DepthState) {
        depthStateStack.addLast(depthState)
    }

    /**
     * Pops a depth state from the depth state stack and returns it.
     */
    fun popDepthState(): DepthState? {
        return depthStateStack.removeLastOrNull()
    }

    /**
     * Pushes a scissor rectangle onto the scissor stack. This rectangle will be used to clip subsequent drawing operations.
     *
     * A scissor is axis aligned: under a rotated or skewed matrix it clips to the bounding box of the transformed
     * rectangle.
     */
    fun pushScissor(x: Float, y: Float, width: Float, height: Float) {

        val currentMatrix = matrixStack.lastOrNull() ?: Mat2.Identity

        // Every corner, a rotation or a skew moves the extremes to the other two.
        currentMatrix.transform(x, y, points, 0)
        currentMatrix.transform(x + width, y, points, 2)
        currentMatrix.transform(x + width, y + height, points, 4)
        currentMatrix.transform(x, y + height, points, 6)

        val x = min(min(points[0], points[2]), min(points[4], points[6]))
        val y = min(min(points[1], points[3]), min(points[5], points[7]))
        val width = max(max(points[0], points[2]), max(points[4], points[6])) - x
        val height = max(max(points[1], points[3]), max(points[5], points[7])) - y

        val intersectedX: Float
        val intersectedY: Float
        val intersectedWidth: Float
        val intersectedHeight: Float

        if (scissorStack.isEmpty()) {
            intersectedX = x
            intersectedY = y
            intersectedWidth = width
            intersectedHeight = height
        } else {
            val current = scissorStack.last()

            val minX = max(current.x, x)
            val minY = max(current.y, y)
            val maxX = min(current.x + current.z, x + width)
            val maxY = min(current.y + current.w, y + height)

            intersectedX = minX
            intersectedY = minY
            // Without overlap nothing must be drawn, a negative size would be rejected by GL.
            intersectedWidth = (maxX - minX).coerceAtLeast(0f)
            intersectedHeight = (maxY - minY).coerceAtLeast(0f)
        }

        val rect = Vec4(intersectedX, intersectedY, intersectedWidth, intersectedHeight)
        scissorStack.addLast(rect)
    }

    /**
     * Pops a scissor rectangle from the scissor stack and returns it.
     */
    fun popScissor(): Vec4? {
        return scissorStack.removeLastOrNull()
    }

    /**
     * The clip the shaders currently apply, see [pushClip], null without one.
     */
    val currentClip: ShaderClip?
        get() = clipStack.lastOrNull()

    /**
     * Clips subsequent drawing operations to a rectangle with rounded corners, in the space of the
     * current matrix ([pushMatrix]). Unlike [pushScissor] it follows the corners and any rotation or
     * skew of the matrix, antialiased: the shaders bring each fragment back to that space and cover it
     * by its distance to the rectangle (see `lib/clip.glsl`).
     *
     * It also pushes a scissor around it, so nothing is drawn past its bounding box and [clipBounds]
     * stays meaningful for culling. Only the innermost clip is applied by the shaders: an outer one
     * still limits what is drawn to its bounding box, not to its corners. Shaders pushed with
     * [pushShader] apply it only if they import `lib/clip.glsl`.
     *
     * The radii are of the top left, top right, bottom right and bottom left corners. Pop it with
     * [popClip].
     */
    fun pushClip(x: Float, y: Float, width: Float, height: Float, radii: Vec4) {
        val matrix = currentTransform
        val sceneToLocal = Mat2().apply {
            set(matrix)
            invertOrNaN()
        }

        val flipHeight = if (framebufferOrigin == FramebufferOrigin.BottomLeft) window.windowHeight.toFloat() else 0f

        val transform = Vec4(sceneToLocal.a, sceneToLocal.b, sceneToLocal.c, sceneToLocal.d)
        val translation = Vec4(sceneToLocal.tx, sceneToLocal.ty, flipHeight, 1f)
        val rect = Vec4(x, y, width, height)

        clipStack.addLast(ShaderClip(transform, translation, rect, radii))

        pushScissor(x, y, width, height)
    }

    /**
     * Pops the clip pushed with [pushClip], with its scissor.
     */
    fun popClip() {
        if (clipStack.removeLastOrNull() != null) {
            popScissor()
        }
    }

    /**
     * Transforms the given color as the components above it do: its alpha multiplied by the pushed alphas
     * ([pushAlpha]), its RGB by the pushed tints ([pushTint]), straight.
     *
     * Shaders get it premultiplied, through [transformColorInto] and [transformColorPacked]. Under
     * [BlendMode.Additive] its alpha is 0 there once premultiplied: the draw adds light without covering what's
     * behind, and blends as [BlendMode.Alpha] does, so additive and alpha draws share commands.
     */
    fun transformColor(color: Color4): Color4 {
        return Color4(
            color.red * tintRed,
            color.green * tintGreen,
            color.blue * tintBlue,
            color.alpha * currentAlpha
        )
    }

    /**
     * Writes [transformColor] of the color ([red], [green], [blue], [alpha]) into [out], from [offset], premultiplied
     * as shaders take it, without allocating a color: for uniforms, as a vec4.
     */
    fun transformColorInto(red: Float, green: Float, blue: Float, alpha: Float, out: FloatArray, offset: Int = 0) {
        val transformedAlpha = alpha * currentAlpha
        out[offset] = red * tintRed * transformedAlpha
        out[offset + 1] = green * tintGreen * transformedAlpha
        out[offset + 2] = blue * tintBlue * transformedAlpha
        out[offset + 3] = if (isAdditive) 0f else transformedAlpha
    }

    /**
     * [transformColor] premultiplied, as shaders take it, and packed as [Color4.packedRGBA], without allocating a
     * color. Without a tint or an alpha to apply it's the color's own cached packing.
     */
    fun transformColorPacked(color: Color4): Int {
        val alpha = currentAlpha
        if (tintDepth == 0 && alpha == 1f && !isAdditive) {
            return color.packedPremultipliedRGBA
        }

        return packPremultiplied(color.red * tintRed, color.green * tintGreen, color.blue * tintBlue, color.alpha * alpha)
    }

    /**
     * [transformColorPacked] of an opaque [color], packed with an alpha of 1 before the alpha
     * pushed is applied.
     */
    fun transformColorPacked(color: Color3): Int {
        val alpha = currentAlpha
        if (tintDepth == 0 && alpha == 1f && !isAdditive) {
            return color.packedRGBA
        }

        return packPremultiplied(color.red * tintRed, color.green * tintGreen, color.blue * tintBlue, alpha)
    }

    /**
     * [transformColorPacked] of the color [fraction] of the way from [from] to [to], clamped to
     * them, without allocating a color. The straight colours are interpolated, as before premultiplying.
     */
    fun transformColorPackedLerp(from: Color4, to: Color4, fraction: Float): Int {
        val t = fraction.coerceIn(0f, 1f)

        return packPremultiplied(
            (from.red + (to.red - from.red) * t) * tintRed,
            (from.green + (to.green - from.green) * t) * tintGreen,
            (from.blue + (to.blue - from.blue) * t) * tintBlue,
            (from.alpha + (to.alpha - from.alpha) * t) * currentAlpha
        )
    }

    // A straight colour premultiplied and packed, with an alpha of 0 under Additive, see transformColor.
    private fun packPremultiplied(red: Float, green: Float, blue: Float, alpha: Float): Int {
        return channel8(red * alpha) or
            (channel8(green * alpha) shl 8) or
            (channel8(blue * alpha) shl 16) or
            ((if (isAdditive) 0 else channel8(alpha)) shl 24)
    }

    // Whether the blend mode pushed last is Additive, which colours are transformed for, see transformColor.
    private var isAdditive = false

    // What a command blends with: additive draws give colours with an alpha of 0, blended as alpha ones.
    private fun recordedBlendMode(blendMode: BlendMode) = if (blendMode == BlendMode.Additive) BlendMode.Alpha else blendMode

    // A channel in 8 bits, as Color4's red8 and the others.
    private fun channel8(value: Float) = (value * 255f).roundToInt().coerceIn(0, 255)

    //endregion

    //region Resource Management

    /**
     * Registers a GPU resource with the renderer. This allows the renderer to manage the resource's
     * lifecycle and handle context loss events.
     */
    fun registerResource(resource: GPUResource) = synchronized(gpuResourcesLock) {
        gpuResources.addLast(resource)
    }

    /**
     * Unregisters a GPU resource from the renderer.
     */
    fun unregisterResource(resource: GPUResource) = synchronized(gpuResourcesLock) {
        gpuResources.remove(resource)
    }

    /**
     * Marks all registered GPU resources as lost due to a context loss event and should be recreated.
     *
     * Resources are registered from the update worker while the GL thread marks them, so the list is
     * locked while it is iterated.
     */
    fun markContextLoss() {
        synchronized(gpuResourcesLock) {
            for (resource in gpuResources) {
                resource.markContextLost()
            }
        }
        invalidateFrame()
    }

    /**
     * Creates a new shader instance with the specified source.
     */
    fun createShader(shaderSource: Shader.Source): Shader {
        val shader = device.createShader(shaderSource)
        registerResource(shader)
        return shader
    }

    /**
     * Creates every shader of [BuiltIn.Shaders.Programs] and stores it in its property.
     */
    protected fun createBuiltInShaders() {
        for (program in BuiltIn.Shaders.Programs) {
            val source = Platform.provider.createShaderSource(program.vertexPath, program.fragmentPath, isExternal = false)
                ?: throw IllegalStateException("Failed to load the built-in shader ${program.vertexPath} + ${program.fragmentPath}")

            val shader = createShader(source)
            if ("uniform vec4 ${ShaderClip.TRANSLATION}" in source.fragment) {
                shader.withoutClip = createShader(source.defining("NO_CLIP"))
                shader.plain = createShader(source.defining("NO_CLIP", "NO_SCRIM"))
                clippedShaders += shader
            }
            program.store(shader)
        }
    }

    // The built-in shaders with variants, see Shader.variantFor.
    private val clippedShaders = ArrayList<Shader>()

    // One a frame, as compiling them takes a while: until then the shaders themselves are used. After a context loss they
    // load again.
    private fun loadNextShaderVariant() {
        for (i in clippedShaders.indices) {
            if (clippedShaders[i].loadNextVariant()) return
        }
    }

    /**
     * Creates a new texture with the specified width and height.
     */
    fun createTexture(width: Float, height: Float): Texture {
        val texture = device.createTexture(width, height)
        registerResource(texture)
        return texture
    }

    /**
     * Creates a new external texture (such as one fed with video frames) with the specified width and
     * height, registered so that it is recreated after a context loss.
     */
    fun createExternalTexture(width: Float, height: Float): Texture {
        val texture = device.createExternalTexture(width, height)
        registerResource(texture)
        return texture
    }

    /**
     * Creates a new vertex buffer for storing vertex data.
     */
    fun createVertexBuffer(): Buffer {
        val buffer = device.createBuffer()
        registerResource(buffer)
        return buffer
    }

    //endregion

    //region Shape

    // The color premultiplied, as shaders take colours, but not transformed: see transformColorPacked for that.
    fun Buffer.addVertex(x: Float, y: Float, u: Float, v: Float, color: Color4) {
        putVertex(x, y, u, v, color.packedPremultipliedRGBA)
    }

    fun Buffer.addVertex(x: Float, y: Float, u: Float, v: Float, packedColor: Int) {
        putVertex(x, y, u, v, packedColor)
    }


    /**
     * Allows to draw custom geometry by providing a block that operates on the active vertex buffer,
     * given the current transformation and the alpha everything drawn is multiplied by ([currentAlpha]).
     */
    // Inline, so that drawing neither allocates the block nor boxes the alpha.
    inline fun drawGeometry(block: Buffer.(transform: Mat2, alpha: Float) -> Unit) {
        geometryBuffer().block(currentTransform, currentAlpha)
    }

    @PublishedApi
    internal fun geometryBuffer(): Buffer =
        activeBuffer ?: throw IllegalStateException("No active vertex buffer to draw geometry. Make sure to call setState() before drawing.")

    //region UI batches

    /**
     * Sets the state for the UI shader, which draws boxes and text in the same commands. Boxes
     * don't sample the texture, so they join the current command whatever its texture is, and
     * [texture] is only needed for text: it joins a command with the same texture or without one
     * yet, which then takes it. Its vertices are quads of four, see [DrawCommand.isQuads].
     */
    private fun setUIState(texture: Texture?) {
        val last = commandBatch.lastOrNull()

        if (shaderStack.isEmpty() && last != null && !startsCommand &&
            last.target == null &&
            last.shader === BuiltIn.Shaders.UI &&
            last.vertexLayout === VertexLayout.UI &&
            last.isQuads &&
            !last.clearDepth &&
            last.instanceBuffer == null &&
            last.uniformSet === EMPTY_UNIFORMS &&
            last.scissor == scissorStack.lastOrNull() &&
            last.clip === currentClip &&
            last.blendMode == recordedBlendMode(blendModeStack.lastOrNull() ?: BlendMode.Alpha) &&
            last.depthState == (depthStateStack.lastOrNull() ?: DepthState.Default)
        ) {
            if (texture == null || last.texture === texture) {
                activeBuffer = last.buffer
                return
            }

            if (last.texture == null) {
                commandBatch[commandBatch.lastIndex] = last.copy(texture = texture)
                activeTexture = texture
                activeBuffer = last.buffer
                return
            }
        }

        setState(
            shader = BuiltIn.Shaders.UI,
            texture = texture,
            uniformSet = EMPTY_UNIFORMS,
            vertexLayout = VertexLayout.UI,
            isQuads = true
        )
    }

    // A vertex of VertexLayout.UI, with the box parameters of its quad.
    private fun Buffer.addUIVertex(x: Float, y: Float, u: Float, v: Float, color: Int, box: IntArray) {
        putVertex(x, y, u, v, color, box)
    }

    // The box parameters shared by the vertices of a UI quad, see setUIBox.
    private val uiBox = FloatArray(UI_BOX_FLOATS)

    // The bits of uiBox, copied to each vertex, see updateUIBoxBits.
    private val uiBoxBits = IntArray(UI_BOX_FLOATS)

    // To be called once uiBox is set, before adding vertices with it.
    private fun updateUIBoxBits() {
        for (i in 0 until UI_BOX_FLOATS) uiBoxBits[i] = uiBox[i].toRawBits()
    }

    // Changes the mode and the flags of uiBox, see setUIBox.
    private fun setUIBoxMode(mode: Float) {
        uiBox[3] = mode
        uiBoxBits[3] = mode.toRawBits()
    }

    /**
     * Sets [uiBox]: width, height, border width, mode plus 4 times the fade flags, the four radii,
     * then the packed border colors, or the softness and the inset of a soft box. A null border
     * color sets its side's fade flag, see ui.frag.
     */
    private fun setUIBox(
        width: Float, height: Float, borderWidth: Float, mode: Int,
        radiusTopLeft: Float, radiusTopRight: Float, radiusBottomRight: Float, radiusBottomLeft: Float,
        borderTop: Color4?, borderRight: Color4?, borderBottom: Color4?, borderLeft: Color4?,
        softness: Float, inset: Float
    ) {
        val box = uiBox

        var flags = 0
        if (borderTop == null) flags = flags or 1
        if (borderRight == null) flags = flags or 2
        if (borderBottom == null) flags = flags or 4
        if (borderLeft == null) flags = flags or 8

        box[0] = width
        box[1] = height
        box[2] = borderWidth
        box[3] = (mode + 4 * flags).toFloat()
        box[4] = radiusTopLeft
        box[5] = radiusTopRight
        box[6] = radiusBottomRight
        box[7] = radiusBottomLeft

        if (mode == UI_MODE_SOFT_BOX) {
            box[8] = softness
            box[9] = inset
            for (i in 10 until UI_BOX_FLOATS) box[i] = 0f
        } else {
            packUIColor(borderTop, box, 8)
            packUIColor(borderRight, box, 10)
            packUIColor(borderBottom, box, 12)
            packUIColor(borderLeft, box, 14)
        }
        updateUIBoxBits()
    }

    // A color in two floats of 16 bits each, which floats hold exactly, unpacked by ui.vert.
    private fun packUIColor(color: Color4?, box: FloatArray, index: Int) {
        if (color == null) {
            box[index] = 0f
            box[index + 1] = 0f
            return
        }
        val packed = transformColorPacked(color)
        val red = packed and 0xFF
        val green = (packed ushr 8) and 0xFF
        val blue = (packed ushr 16) and 0xFF
        val alpha = packed ushr 24
        box[index] = ((red shl 8) or green).toFloat()
        box[index + 1] = ((blue shl 8) or alpha).toFloat()
    }

    // A quad of the UI shader with the box set by setUIBox and a fill color at each corner.
    private fun addUIQuad(x: Float, y: Float, width: Float, height: Float, c0: Int, c1: Int, c2: Int, c3: Int) {
        val buffer = activeBuffer ?: throw IllegalStateException("No active vertex buffer to draw geometry.")
        val transform = matrixStack.lastOrNull() ?: Mat2.Identity

        if (c0 == c1 && c1 == c2 && c2 == c3 && addSlicedUIBox(buffer, transform, x, y, width, height, c0)) {
            return
        }

        if (addSlicedUICircle(buffer, transform, x, y, width, height, c0, c1, c2, c3)) {
            return
        }

        val p = points
        transform.transform(x, y, p, 0)
        transform.transform(x + width, y, p, 2)
        transform.transform(x + width, y + height, p, 4)
        transform.transform(x, y + height, p, 6)

        // A quad: top left, top right, bottom right, bottom left.
        val boxBits = uiBoxBits
        buffer.addUIVertex(p[0], p[1], 0f, 0f, c0, boxBits)
        buffer.addUIVertex(p[2], p[3], 1f, 0f, c1, boxBits)
        buffer.addUIVertex(p[4], p[5], 1f, 1f, c2, boxBits)
        buffer.addUIVertex(p[6], p[7], 0f, 1f, c3, boxBits)
    }

    /**
     * Draws the box set by [uiBox] as its edges, where the corners, the border and the antialiasing
     * are, and its inside, filled with the color alone (UI_MODE_FILL) or not drawn at all when the
     * fill is transparent. The UI shader's shape costs most of its time on low end GPUs, and it's
     * the same for every pixel inside. The edges cover the same box, so they're drawn exactly as the
     * whole quad would.
     *
     * Returns false, without drawing, when the box isn't worth slicing: a small one, one with little
     * inside, or while writing depth, where the transparent inside must still write it.
     */
    private fun addSlicedUIBox(buffer: Buffer, transform: Mat2, x: Float, y: Float, width: Float, height: Float, color: Int): Boolean {
        val box = uiBox
        val boxFlags = box[3]
        val mode = boxFlags.toInt() and 3
        if (mode != UI_MODE_BOX && mode != UI_MODE_SOFT_BOX) {
            return false
        }

        val depthState = depthStateStack.lastOrNull() ?: DepthState.Default
        if (depthState.enabled && depthState.writeEnabled) {
            return false
        }

        // The antialiased edge is about a pixel wide whatever the scale, so the inside starts two
        // pixels in from the shape.
        val scale = pixelScale(transform)
        if (scale <= 0f || width * height * scale * scale < MIN_SLICED_UI_BOX_AREA) {
            return false
        }
        val margin = 2f / scale

        // A soft box (a shadow or a glow) is its shape inside the quad by the inset, faded over the
        // softness on both sides of the shape's edge, see ui.frag. Its border width isn't a border: a
        // negative one cuts the shape out of the soft edge, leaving nothing inside from the shape's
        // antialiased edge on, so only a shadow's inside fades over the softness.
        val isSoft = mode == UI_MODE_SOFT_BOX
        val isCutOut = isSoft && box[2] < 0f
        val inset = if (isSoft) box[9] else 0f
        val edgeWidth = when {
            isCutOut -> 0f
            isSoft -> box[8]
            else -> max(box[2], 0f)
        }
        val shapeWidth = width - 2f * inset
        val shapeHeight = height - 2f * inset
        if (shapeWidth <= 0f || shapeHeight <= 0f) {
            return false
        }

        // How far each corner's curve reaches along the sides, as the shader computes it: further
        // than the radius, the corners being squircles (lib/sdf.glsl), but at most half the shape.
        val maxRadius = min(shapeWidth, shapeHeight) / 2f
        val radiusTopLeft = min(box[4] * SQUIRCLE_EXTENT, maxRadius)
        val radiusTopRight = min(box[5] * SQUIRCLE_EXTENT, maxRadius)
        val radiusBottomRight = min(box[6] * SQUIRCLE_EXTENT, maxRadius)
        val radiusBottomLeft = min(box[7] * SQUIRCLE_EXTENT, maxRadius)

        // Every side has a band as thick as the border (or the soft edge) and the antialiasing, where the shader
        // draws the edge, and each corner the square its curve reaches over, where it draws the curve.
        val band = inset + edgeWidth + margin
        val top = inset + max(max(radiusTopLeft, radiusTopRight), edgeWidth) + margin
        val bottom = inset + max(max(radiusBottomLeft, radiusBottomRight), edgeWidth) + margin
        val left = inset + max(max(radiusTopLeft, radiusBottomLeft), edgeWidth) + margin
        val right = inset + max(max(radiusTopRight, radiusBottomRight), edgeWidth) + margin

        // Without alpha, or cut out of a glow, the inside adds nothing: skipping it is worth any
        // number of quads. A filled inside is only worth them when it's most of the box.
        val isInsideDrawn = color ushr 24 != 0 && !isCutOut

        val innerWidth = width - left - right
        val innerHeight = height - top - bottom
        if (innerWidth <= 0f || innerHeight <= 0f) {
            return false
        }

        // The inside: a column between the corners from band to band, and one at each side between the corners.
        val insideArea = innerWidth * (height - 2f * band) + (left - band + right - band) * innerHeight
        if (isInsideDrawn && insideArea < width * height * MIN_SLICED_UI_BOX_INSIDE) {
            return false
        }

        // The bands: the top and bottom ones across the box, then the left and right ones between them.
        addUIBoxPart(buffer, transform, x, y, width, height, 0f, 0f, width, band, color)
        addUIBoxPart(buffer, transform, x, y, width, height, 0f, height - band, width, height, color)
        addUIBoxPart(buffer, transform, x, y, width, height, 0f, band, band, height - band, color)
        addUIBoxPart(buffer, transform, x, y, width, height, width - band, band, width, height - band, color)

        // The rest of the corners' squares, inside the bands.
        addUIBoxPartIfAny(buffer, transform, x, y, width, height, band, band, left, top, color)
        addUIBoxPartIfAny(buffer, transform, x, y, width, height, width - right, band, width - band, top, color)
        addUIBoxPartIfAny(buffer, transform, x, y, width, height, width - right, height - bottom, width - band, height - band, color)
        addUIBoxPartIfAny(buffer, transform, x, y, width, height, band, height - bottom, left, height - band, color)

        if (isInsideDrawn) {
            if (isLargeFill(insideArea * scale * scale)) {
                setState(shader = BuiltIn.Shaders.Color, texture = null, uniformSet = EMPTY_UNIFORMS)
                addFill(transform, x + left, y + band, x + width - right, y + height - band, color)
                addFill(transform, x + band, y + top, x + left, y + height - bottom, color)
                addFill(transform, x + width - right, y + top, x + width - band, y + height - bottom, color)
            } else {
                setUIBoxMode(UI_MODE_FILL.toFloat())
                addUIBoxPart(buffer, transform, x, y, width, height, left, band, width - right, height - band, color)
                addUIBoxPartIfAny(buffer, transform, x, y, width, height, band, top, left, height - bottom, color)
                addUIBoxPartIfAny(buffer, transform, x, y, width, height, width - right, top, width - band, height - bottom, color)
                setUIBoxMode(boxFlags)
            }

            // Noted after what it could hide, in the order of the commands.
            addCovered(transform, x, y, width, height)
            if (color ushr 24 == 0xFF) {
                addOccluder(transform, x + left, y + band, x + width - right, y + height - band)
            }
        }
        return true
    }

    // How many boxes of this frame had their inside drawn by the color shader, see isLargeFill.
    private var largeFills = 0

    /**
     * Whether the inside of a box, of the given area in pixels, is so large that the color shader draws it: it costs
     * several times less a pixel than the UI one, which is worth the commands it splits the batch in.
     */
    private fun isLargeFill(area: Float): Boolean {
        if (shaderStack.isNotEmpty() || largeFills >= MAX_LARGE_FILLS) return false
        if (area < window.windowWidth.toFloat() * window.windowHeight * MIN_LARGE_FILL) return false
        largeFills++
        return true
    }

    // A rectangle of one color for the color shader, unless it's empty.
    private fun addFill(transform: Mat2, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        if (right <= left || bottom <= top) return

        val p = points
        transform.transform(left, top, p, 0)
        transform.transform(right, top, p, 2)
        transform.transform(right, bottom, p, 4)
        transform.transform(left, bottom, p, 6)

        geometryBuffer().apply {
            putVertex(p[0], p[1], 0f, 0f, color)
            putVertex(p[2], p[3], 1f, 0f, color)
            putVertex(p[4], p[5], 1f, 1f, color)

            putVertex(p[0], p[1], 0f, 0f, color)
            putVertex(p[4], p[5], 1f, 1f, color)
            putVertex(p[6], p[7], 0f, 1f, color)
        }
    }

    // A part of a box as addUIBoxPart, unless it's empty, as the corners' squares are without a radius.
    private fun addUIBoxPartIfAny(
        buffer: Buffer, transform: Mat2,
        x: Float, y: Float, width: Float, height: Float,
        left: Float, top: Float, right: Float, bottom: Float,
        color: Int
    ) {
        if (right > left && bottom > top) {
            addUIBoxPart(buffer, transform, x, y, width, height, left, top, right, bottom, color)
        }
    }

    // The part of a box from (left, top) to (right, bottom) in the box's space, with the texture
    // coordinates the whole box has there, which the UI shader computes the shape from.
    private fun addUIBoxPart(
        buffer: Buffer, transform: Mat2,
        x: Float, y: Float, width: Float, height: Float,
        left: Float, top: Float, right: Float, bottom: Float,
        color: Int
    ) {
        val p = points
        transform.transform(x + left, y + top, p, 0)
        transform.transform(x + right, y + top, p, 2)
        transform.transform(x + right, y + bottom, p, 4)
        transform.transform(x + left, y + bottom, p, 6)

        val u0 = left / width
        val v0 = top / height
        val u1 = right / width
        val v1 = bottom / height

        val boxBits = uiBoxBits
        buffer.addUIVertex(p[0], p[1], u0, v0, color, boxBits)
        buffer.addUIVertex(p[2], p[3], u1, v0, color, boxBits)
        buffer.addUIVertex(p[4], p[5], u1, v1, color, boxBits)
        buffer.addUIVertex(p[6], p[7], u0, v1, color, boxBits)
    }

    /**
     * Draws the box set by [uiBox] when it's a circle, whose corners leave no inside for
     * [addSlicedUIBox]: as a band of quads along its edge, where the shape, the border and the
     * antialiasing are, around a polygon inside it filled with the color alone (UI_MODE_FILL), or
     * not drawn at all when nothing is drawn there (a ring's transparent inside, the shape a glow
     * is cut out of). Soft circles (shadows, glows) are sliced likewise around their soft edge.
     * The polygons have more sides on larger circles, so the band stays thin: a ring scaled up on
     * screen otherwise runs the shape for every pixel of its square, most of them transparent.
     *
     * The outer polygon lies inside the box's quad and covers what the shader draws of it, and the
     * colors at the corners must be those of a linear gradient (or a single color), which the
     * polygons' vertices then take exactly, so it's drawn exactly as the whole quad would. Returns
     * false, without drawing, otherwise, for a small circle, or while writing depth.
     */
    private fun addSlicedUICircle(
        buffer: Buffer, transform: Mat2,
        x: Float, y: Float, width: Float, height: Float,
        c0: Int, c1: Int, c2: Int, c3: Int
    ): Boolean {
        val box = uiBox
        val boxFlags = box[3]
        val mode = boxFlags.toInt() and 3
        if (mode != UI_MODE_BOX && mode != UI_MODE_SOFT_BOX) {
            return false
        }

        val depthState = depthStateStack.lastOrNull() ?: DepthState.Default
        if (depthState.enabled && depthState.writeEnabled) {
            return false
        }

        val scale = pixelScale(transform)
        if (scale <= 0f || width * height * scale * scale < MIN_SLICED_UI_BOX_AREA) {
            return false
        }

        // The shape is inside the quad by the inset of a soft box, see ui.frag.
        val isSoft = mode == UI_MODE_SOFT_BOX
        val inset = if (isSoft) box[9] else 0f
        val shapeWidth = width - 2f * inset
        val shapeHeight = height - 2f * inset
        if (shapeWidth <= 0f || abs(shapeWidth - shapeHeight) > shapeWidth * 0.001f) {
            return false
        }

        // A circle when every corner is rounded by at least half its size, which the shader
        // reduces them to.
        val radius = min(shapeWidth, shapeHeight) / 2f
        val minRadius = radius * 0.999f
        if (box[4] < minRadius || box[5] < minRadius || box[6] < minRadius || box[7] < minRadius) {
            return false
        }

        if (!isLinearGradient(c0, c1, c2, c3)) {
            return false
        }

        val margin = 2f / scale
        val softness = if (isSoft) box[8] else 0f
        val borderWidth = box[2]

        // How far from the centre something is drawn: the antialiased edge or the soft one, never
        // past the quad, which the outer polygon stays inside of.
        val outer = min(radius + softness + margin, min(width, height) / 2f)

        // From how far from the centre every pixel is alike: filled with the color, or empty.
        val inner: Float
        val isInsideFilled: Boolean
        if (isSoft && borderWidth < 0f) {
            // A glow, cut out of its shape.
            inner = radius - margin
            isInsideFilled = false
        } else if (isSoft) {
            inner = radius - softness - margin
            isInsideFilled = true
        } else {
            inner = radius - max(borderWidth, 0f) - margin
            isInsideFilled = (c0 ushr 24) != 0 || (c1 ushr 24) != 0 || (c2 ushr 24) != 0 || (c3 ushr 24) != 0
        }

        // Too little inside to be worth the vertices.
        if (inner < outer * MIN_SLICED_UI_CIRCLE_INSIDE) {
            return false
        }

        val outerPixels = outer * scale
        val sides = when {
            outerPixels < 48f -> 8
            outerPixels < 160f -> 16
            else -> 32
        }
        val directions = circleDirections(sides)

        val centerX = x + width / 2f
        val centerY = y + height / 2f

        // The outer polygon is around the circle of radius outer, its sides touching it, and the
        // inner one inside the circle of radius inner, its corners on it. Their corners are half a
        // side away from the axes, so the sides of the outer one along the axes are on the edges
        // of the quad, as far as it can go.
        val outerCorner = outer / cos(PI_F / sides)

        // The band: a quad between each side of the outer polygon and the same side of the inner.
        for (i in 0 until sides) {
            val j = if (i + 1 == sides) 0 else i + 1
            val cosI = directions[i * 2]
            val sinI = directions[i * 2 + 1]
            val cosJ = directions[j * 2]
            val sinJ = directions[j * 2 + 1]

            addUICircleVertex(buffer, transform, x, y, width, height, centerX + cosI * outerCorner, centerY + sinI * outerCorner, c0, c1, c3)
            addUICircleVertex(buffer, transform, x, y, width, height, centerX + cosJ * outerCorner, centerY + sinJ * outerCorner, c0, c1, c3)
            addUICircleVertex(buffer, transform, x, y, width, height, centerX + cosJ * inner, centerY + sinJ * inner, c0, c1, c3)
            addUICircleVertex(buffer, transform, x, y, width, height, centerX + cosI * inner, centerY + sinI * inner, c0, c1, c3)
        }

        if (isInsideFilled) {
            setUIBoxMode(UI_MODE_FILL.toFloat())

            // The inner polygon as a fan of quads from its first corner.
            val firstX = centerX + directions[0] * inner
            val firstY = centerY + directions[1] * inner
            var k = 1
            while (k + 2 < sides) {
                addUICircleVertex(buffer, transform, x, y, width, height, firstX, firstY, c0, c1, c3)
                for (corner in k..k + 2) {
                    addUICircleVertex(
                        buffer, transform, x, y, width, height,
                        centerX + directions[corner * 2] * inner, centerY + directions[corner * 2 + 1] * inner,
                        c0, c1, c3
                    )
                }
                k += 2
            }

            setUIBoxMode(boxFlags)
        }
        return true
    }

    // A vertex of a sliced circle at (localX, localY) in its box's space, with the texture
    // coordinates and the color the whole box has there. The color follows the gradient from the
    // top left corner (c0) to the top right (c1) and the bottom left (c3).
    private fun addUICircleVertex(
        buffer: Buffer, transform: Mat2,
        x: Float, y: Float, width: Float, height: Float,
        localX: Float, localY: Float,
        c0: Int, c1: Int, c3: Int
    ) {
        val p = points
        transform.transform(localX, localY, p, 0)

        val u = (localX - x) / width
        val v = (localY - y) / height

        val color = if (c0 == c1 && c0 == c3) c0 else lerpPackedColor(c0, c1, c3, u, v)
        buffer.addUIVertex(p[0], p[1], u, v, color, uiBoxBits)
    }

    // The size of a local unit on screen, the smaller of the axes'.
    private fun pixelScale(transform: Mat2): Float =
        sqrt(min(transform.a * transform.a + transform.b * transform.b, transform.c * transform.c + transform.d * transform.d))

    // Whether the colors at the corners (top left, top right, bottom right, bottom left) are those
    // of a linear gradient, whose opposite corners add up to the same, within their rounding.
    private fun isLinearGradient(c0: Int, c1: Int, c2: Int, c3: Int): Boolean {
        if (c0 == c1 && c1 == c2 && c2 == c3) {
            return true
        }
        for (shift in 0 until 32 step 8) {
            val sum02 = ((c0 ushr shift) and 0xFF) + ((c2 ushr shift) and 0xFF)
            val sum13 = ((c1 ushr shift) and 0xFF) + ((c3 ushr shift) and 0xFF)
            if (abs(sum02 - sum13) > 2) {
                return false
            }
        }
        return true
    }

    // The packed color at (u, v) of the linear gradient from c0 at (0, 0) to c1 at (1, 0) and c3
    // at (0, 1), clamped as it may be outside the box.
    private fun lerpPackedColor(c0: Int, c1: Int, c3: Int, u: Float, v: Float): Int {
        var result = 0
        for (shift in 0 until 32 step 8) {
            val a = ((c0 ushr shift) and 0xFF).toFloat()
            val b = ((c1 ushr shift) and 0xFF).toFloat()
            val c = ((c3 ushr shift) and 0xFF).toFloat()
            val channel = (a + (b - a) * u + (c - a) * v).roundToInt().coerceIn(0, 255)
            result = result or (channel shl shift)
        }
        return result
    }

    // The cos and sin of the corners of a polygon of the given sides, half a side away from the
    // axes, see addSlicedUICircle.
    private fun circleDirections(sides: Int): FloatArray = when (sides) {
        8 -> CIRCLE_DIRECTIONS_8
        16 -> CIRCLE_DIRECTIONS_16
        else -> CIRCLE_DIRECTIONS_32
    }

    //endregion

    /**
     * Draws a rectangle with the specified position, size, color, border and corner radii.
     *
     * Each side of the border can have its own color. A side whose color is null has none of its
     * own and fades between the sides next to it, so with no color on the left and the right the
     * border fades from the top color to the bottom one (e.g. a bezel). Sides meet on the diagonals
     * from the corners.
     *
     * @param radius The radius of every corner, unless given one by one.
     * @param softness The width of a soft edge in pixels, which blurs the rectangle (e.g. a shadow).
     * A soft rectangle has no border, a negative [borderWidth] cuts the shape out of its edge.
     * @param inset How far the rectangle is inside the drawn area on each side, so a soft edge can
     * extend past it.
     */
    fun drawRect(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4 = Color4.Transparent,
        borderWidth: Float = 0f,
        borderColor: Color4 = Color4.Transparent,
        radius: Float = 0f,
        softness: Float = 0f,
        inset: Float = 0f,
        radiusTopLeft: Float = radius,
        radiusTopRight: Float = radius,
        radiusBottomRight: Float = radius,
        radiusBottomLeft: Float = radius,
        borderTop: Color4? = borderColor,
        borderRight: Color4? = borderColor,
        borderBottom: Color4? = borderColor,
        borderLeft: Color4? = borderColor
    ) {
        drawRectPacked(
            x, y, width, height, transformColorPacked(color), borderWidth,
            radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft,
            borderTop, borderRight, borderBottom, borderLeft,
            softness, inset
        )
    }

    /**
     * Draws a rectangle like [drawRect], filled with an opaque [color], without a border.
     */
    fun drawRect(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color3,
        radius: Float = 0f,
        radiusTopLeft: Float = radius,
        radiusTopRight: Float = radius,
        radiusBottomRight: Float = radius,
        radiusBottomLeft: Float = radius,
    ) {
        drawRectPacked(
            x, y, width, height, transformColorPacked(color), 0f,
            radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft,
            Color4.Transparent, Color4.Transparent, Color4.Transparent, Color4.Transparent,
            0f, 0f
        )
    }

    // drawRect with its fill already transformed and packed.
    private fun drawRectPacked(
        x: Float, y: Float, width: Float, height: Float, fill: Int, borderWidth: Float,
        radiusTopLeft: Float, radiusTopRight: Float, radiusBottomRight: Float, radiusBottomLeft: Float,
        borderTop: Color4?, borderRight: Color4?, borderBottom: Color4?, borderLeft: Color4?,
        softness: Float, inset: Float,
    ) {
        if (softness <= 0f && borderWidth <= 0f && radiusTopLeft <= 0f && radiusTopRight <= 0f &&
            radiusBottomRight <= 0f && radiusBottomLeft <= 0f && foldScrim(x, y, width, height, fill)) {
            return
        }

        startsCommand = softness <= 0f && fill ushr 24 == 0xFF && isWorthACommand(width, height)
        setUIState(null)
        startsCommand = false

        setUIBox(
            width, height, borderWidth, if (softness > 0f) UI_MODE_SOFT_BOX else UI_MODE_BOX,
            radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft,
            borderTop, borderRight, borderBottom, borderLeft,
            softness, inset
        )

        addUIQuad(x, y, width, height, fill, fill, fill, fill)
    }

    /**
     * Draws a rectangle like [drawRect] with a color at each corner, interpolated across it. A
     * linear gradient is linear across the rectangle, so its colors at the corners are exact.
     */
    fun drawGradientRect(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        topLeft: Color4,
        topRight: Color4,
        bottomRight: Color4,
        bottomLeft: Color4,
        borderWidth: Float = 0f,
        borderColor: Color4 = Color4.Transparent,
        radius: Float = 0f,
        radiusTopLeft: Float = radius,
        radiusTopRight: Float = radius,
        radiusBottomRight: Float = radius,
        radiusBottomLeft: Float = radius
    ) {
        // Without a shape to cut, only the colors are needed. The UI shader costs much more per
        // pixel, which adds up for large gradients (a fullscreen one took ~3 ms on an Adreno 610),
        // even if it breaks the batch.
        if (borderWidth <= 0f && radiusTopLeft <= 0f && radiusTopRight <= 0f && radiusBottomRight <= 0f && radiusBottomLeft <= 0f) {
            setState(shader = BuiltIn.Shaders.Color, texture = null, uniformSet = EMPTY_UNIFORMS)
            addCovered(currentTransform, x, y, width, height)

            drawGeometry { transform, _ ->
                val p = points
                transform.transform(x, y, p, 0)
                transform.transform(x + width, y, p, 2)
                transform.transform(x + width, y + height, p, 4)
                transform.transform(x, y + height, p, 6)

                val c0 = transformColorPacked(topLeft)
                val c1 = transformColorPacked(topRight)
                val c2 = transformColorPacked(bottomRight)
                val c3 = transformColorPacked(bottomLeft)

                putVertex(p[0], p[1], 0f, 0f, c0)
                putVertex(p[2], p[3], 1f, 0f, c1)
                putVertex(p[4], p[5], 1f, 1f, c2)

                putVertex(p[0], p[1], 0f, 0f, c0)
                putVertex(p[4], p[5], 1f, 1f, c2)
                putVertex(p[6], p[7], 0f, 1f, c3)
            }
            return
        }

        setUIState(null)

        setUIBox(
            width, height, borderWidth, UI_MODE_BOX,
            radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft,
            borderColor, borderColor, borderColor, borderColor,
            0f, 0f
        )

        addUIQuad(
            x, y, width, height,
            transformColorPacked(topLeft),
            transformColorPacked(topRight),
            transformColorPacked(bottomRight),
            transformColorPacked(bottomLeft)
        )
    }

    /**
     * Draws a triangle with the specified position, size, and color.
     */
    fun drawTriangle(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        middle: Float = 0.5f,
        color: Color4 = Color4.White
    ) = drawTrianglePacked(x, y, width, height, middle, transformColorPacked(color))

    /**
     * Draws a triangle like [drawTriangle] in an opaque [color].
     */
    fun drawTriangle(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        middle: Float = 0.5f,
        color: Color3
    ) = drawTrianglePacked(x, y, width, height, middle, transformColorPacked(color))

    private fun drawTrianglePacked(x: Float, y: Float, width: Float, height: Float, middle: Float, color: Int) {
        setState(
            shader = BuiltIn.Shaders.SolidQuad,
            uniformSet = EMPTY_UNIFORMS
        )

        // The quad shader fades out at UV edges, so every vertex samples its center to keep the
        // shape opaque up to its geometric edges.
        drawGeometry { transform, _ ->
            val p = points

            transform.transform(x, y, p, 0)
            transform.transform(x + width, y, p, 2)
            transform.transform(x + width * middle, y + height, p, 4)

            addVertex(p[0], p[1], 0.5f, 0.5f, color)
            addVertex(p[2], p[3], 0.5f, 0.5f, color)
            addVertex(p[4], p[5], 0.5f, 0.5f, color)
        }
    }

    /**
     * Draws a triangle mesh, [vertices] holds [vertexCount] positions in local space as x, y pairs
     * and every three of them form a triangle.
     *
     * It draws with the solid shader and every vertex samples the center of the UV space (0.5) and
     * uses [color]. A shader pushed with [pushShader] replaces the solid one.
     */
    fun drawTriangles(vertices: FloatArray, vertexCount: Int, color: Color4) {
        require(vertexCount % 3 == 0) { "The vertex count must be a multiple of 3, got $vertexCount." }
        require(vertices.size >= vertexCount * 2) { "Expected ${vertexCount * 2} floats, got ${vertices.size}." }

        setState(
            shader = BuiltIn.Shaders.SolidQuad,
            uniformSet = EMPTY_UNIFORMS
        )

        drawGeometry { transform, _ ->
            val color = transformColorPacked(color)
            val p = points

            for (i in 0 until vertexCount) {
                transform.transform(vertices[i * 2], vertices[i * 2 + 1], p, 0)
                addVertex(p[0], p[1], 0.5f, 0.5f, color)
            }
        }
    }

    /**
     * Draws a line between two points with the specified width and color.
     *
     * It's a box along the line drawn by the UI shader, which antialiases its edges, so lines
     * share the batches of boxes and text instead of breaking them.
     */
    fun drawLine(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        lineWidth: Float,
        color: Color4 = Color4.White
    ) = drawLinePacked(x1, y1, x2, y2, lineWidth, transformColorPacked(color))

    /**
     * Draws a line like [drawLine] in an opaque [color].
     */
    fun drawLine(x1: Float, y1: Float, x2: Float, y2: Float, lineWidth: Float, color: Color3) =
        drawLinePacked(x1, y1, x2, y2, lineWidth, transformColorPacked(color))

    private fun drawLinePacked(x1: Float, y1: Float, x2: Float, y2: Float, lineWidth: Float, fill: Int) {
        val length = hypot(x2 - x1, y2 - y1)
        if (length <= 0f || lineWidth <= 0f) return

        setUIState(null)

        setUIBox(
            length, lineWidth, 0f, UI_MODE_BOX,
            0f, 0f, 0f, 0f,
            Color4.Transparent, Color4.Transparent, Color4.Transparent, Color4.Transparent,
            0f, 0f
        )

        val buffer = activeBuffer ?: throw IllegalStateException("No active vertex buffer to draw geometry.")
        val transform = matrixStack.lastOrNull() ?: Mat2.Identity

        // Grown by a pixel on every side, where the shader fades the edges out, so the edges are
        // antialiased across them and the line keeps its width.
        val scale = pixelScale(transform)
        val margin = if (scale > 0f) 1f / scale else 0f

        // Along the line, and across it by half its width and the margin.
        val dx = (x2 - x1) / length
        val dy = (y2 - y1) / length
        val alongX = dx * margin
        val alongY = dy * margin
        val acrossX = -dy * (lineWidth / 2f + margin)
        val acrossY = dx * (lineWidth / 2f + margin)

        val u0 = -margin / length
        val u1 = 1f + margin / length
        val v0 = -margin / lineWidth
        val v1 = 1f + margin / lineWidth

        val p = points
        transform.transform(x1 - alongX - acrossX, y1 - alongY - acrossY, p, 0)
        transform.transform(x2 + alongX - acrossX, y2 + alongY - acrossY, p, 2)
        transform.transform(x2 + alongX + acrossX, y2 + alongY + acrossY, p, 4)
        transform.transform(x1 - alongX + acrossX, y1 - alongY + acrossY, p, 6)

        val boxBits = uiBoxBits
        buffer.addUIVertex(p[0], p[1], u0, v0, fill, boxBits)
        buffer.addUIVertex(p[2], p[3], u1, v0, fill, boxBits)
        buffer.addUIVertex(p[4], p[5], u1, v1, fill, boxBits)
        buffer.addUIVertex(p[6], p[7], u0, v1, fill, boxBits)
    }

    // The points of the last arc on a unit circle, cos and sin of each segment boundary. Arcs of
    // the same resolution and angles (e.g. several rings) reuse them instead of computing them.
    private var arcPointsSegments = -1
    private var arcPointsStart = 0f
    private var arcPointsEnd = 0f
    private var arcPointsCache = FloatArray(0)

    // Full circles of every resolution, as rings of different sizes alternate.
    private val fullCirclePoints = HashMap<Int, FloatArray>()

    private fun arcPoints(segments: Int, startAngle: Float, endAngle: Float): FloatArray {
        if (startAngle == 0f && endAngle == 360f) {
            return fullCirclePoints.getOrPut(segments) { computeArcPoints(segments, startAngle, endAngle) }
        }

        if (segments == arcPointsSegments && startAngle == arcPointsStart && endAngle == arcPointsEnd) {
            return arcPointsCache
        }

        arcPointsSegments = segments
        arcPointsStart = startAngle
        arcPointsEnd = endAngle
        arcPointsCache = computeArcPoints(segments, startAngle, endAngle)
        return arcPointsCache
    }

    private fun computeArcPoints(segments: Int, startAngle: Float, endAngle: Float): FloatArray {

        val start = (startAngle - 90f).toRadians()
        val delta = ((endAngle - 90f).toRadians() - start) / segments

        val points = FloatArray((segments + 1) * 2)
        for (i in 0..segments) {
            val angle = start + i * delta
            points[i * 2] = cos(angle)
            points[i * 2 + 1] = sin(angle)
        }

        return points
    }

    // Full circles can be drawn by the rounded box shader. Not while writing depth: the box's
    // corners would write it too, while masks rely on the circle's shape.
    private fun canDrawAsRoundedBox(width: Float, height: Float, startAngle: Float, endAngle: Float): Boolean {
        val depthState = depthStateStack.lastOrNull() ?: DepthState.Default
        return abs(endAngle - startAngle) >= 360f && abs(width - height) < 0.5f && !(depthState.enabled && depthState.writeEnabled)
    }

    private fun calculateArcResolution(width: Float, height: Float, angle: Float = 360f): Int {
        if (angle <= 0f || width <= 0f || height <= 0f) return 0

        val averageRadius = (width + height) / 4f
        val angleBetweenSegments = min(5f, 360f / averageRadius)
        val segments = abs(angle) / angleBetweenSegments

        return max(3, segments.toInt())
    }

    fun drawArc(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        startAngle: Float = 0f,
        endAngle: Float = 360f,
        color: Color4 = Color4.White
    ) = drawArcPacked(x, y, width, height, startAngle, endAngle, transformColorPacked(color))

    /**
     * Draws an arc like [drawArc] in an opaque [color].
     */
    fun drawArc(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        startAngle: Float = 0f,
        endAngle: Float = 360f,
        color: Color3
    ) = drawArcPacked(x, y, width, height, startAngle, endAngle, transformColorPacked(color))

    private fun drawArcPacked(x: Float, y: Float, width: Float, height: Float, startAngle: Float, endAngle: Float, color: Int) {
        // A full circle is a single rounded box instead of a fan of segments.
        if (canDrawAsRoundedBox(width, height, startAngle, endAngle)) {
            val radius = width / 2f
            drawRectPacked(
                x, y, width, height, color, 0f, radius, radius, radius, radius,
                Color4.Transparent, Color4.Transparent, Color4.Transparent, Color4.Transparent, 0f, 0f
            )
            return
        }

        val segments = calculateArcResolution(width, height, abs(endAngle - startAngle)).coerceAtLeast(1)

        setState(
            shader = BuiltIn.Shaders.SolidQuad,
            uniformSet = EMPTY_UNIFORMS
        )

        drawGeometry { transform, _ ->
            val cx = x + width / 2f
            val cy = y + height / 2f
            val w = width / 2f
            val h = height / 2f
            val p = points
            transform.transform(cx, cy, p, 0)
            val centerX = p[0]
            val centerY = p[1]

            if (segments <= 0) {
                Logger.w(
                    "Renderer",
                    "drawArc: Invalid number of segments ($segments) for arc. Skipping drawing."
                )
                return@drawGeometry
            }

            val start = (startAngle - 90f).toRadians()
            val end = (endAngle - 90f).toRadians()

            val delta = (end - start) / segments

            var previousX = cx + w * cos(start)
            var previousY = cy + h * sin(start)

            for (j in 0..segments) {

                val angle = start + j * delta
                val x = cx + w * cos(angle)
                val y = cy + h * sin(angle)

                if (j > 0) {
                    transform.transform(previousX, previousY, p, 2)
                    transform.transform(x, y, p, 4)

                    addVertex(p[2], p[3], 0.5f, 0.5f, color)
                    addVertex(p[4], p[5], 0.5f, 0.5f, color)
                    addVertex(centerX, centerY, 0.5f, 0.5f, color)
                }

                previousX = x
                previousY = y
            }
        }
    }

    /**
     * Draws the outline of an arc with the specified thickness, angles are in degrees starting
     * from the top and going clockwise, as in [drawArc].
     */
    fun drawArcStroke(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        thickness: Float,
        startAngle: Float = 0f,
        endAngle: Float = 360f,
        color: Color4 = Color4.White
    ) = drawArcStrokePacked(x, y, width, height, thickness, startAngle, endAngle, transformColorPacked(color))

    /**
     * Draws the outline of an arc like [drawArcStroke] in an opaque [color].
     */
    fun drawArcStroke(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        thickness: Float,
        startAngle: Float = 0f,
        endAngle: Float = 360f,
        color: Color3
    ) = drawArcStrokePacked(x, y, width, height, thickness, startAngle, endAngle, transformColorPacked(color))

    private fun drawArcStrokePacked(
        x: Float, y: Float, width: Float, height: Float, thickness: Float, startAngle: Float, endAngle: Float, color: Int,
    ) {
        if (thickness <= 0f) return

        // Rings stay segments: as a rounded box the whole square inside them is shaded, which made
        // big rings (the menu's ripples) cost the GPU much more than the segments cost.
        val segments = calculateArcResolution(width, height, abs(endAngle - startAngle))
        if (segments <= 0) return

        setState(
            shader = BuiltIn.Shaders.SolidQuad,
            uniformSet = EMPTY_UNIFORMS
        )

        drawGeometry { transform, _ ->
            val cx = x + width / 2f
            val cy = y + height / 2f
            val outerX = width / 2f
            val outerY = height / 2f
            val innerX = (outerX - thickness).coerceAtLeast(0f)
            val innerY = (outerY - thickness).coerceAtLeast(0f)

            val unitCircle = arcPoints(segments, startAngle, endAngle)
            val p = points

            for (segment in 0 until segments) {
                val cos0 = unitCircle[segment * 2]
                val sin0 = unitCircle[segment * 2 + 1]
                val cos1 = unitCircle[segment * 2 + 2]
                val sin1 = unitCircle[segment * 2 + 3]

                // Outer start and end, then inner start and end.
                transform.transform(cx + outerX * cos0, cy + outerY * sin0, p, 0)
                transform.transform(cx + outerX * cos1, cy + outerY * sin1, p, 2)
                transform.transform(cx + innerX * cos0, cy + innerY * sin0, p, 4)
                transform.transform(cx + innerX * cos1, cy + innerY * sin1, p, 6)

                addVertex(p[0], p[1], 0.5f, 0.5f, color)
                addVertex(p[2], p[3], 0.5f, 0.5f, color)
                addVertex(p[6], p[7], 0.5f, 0.5f, color)

                addVertex(p[0], p[1], 0.5f, 0.5f, color)
                addVertex(p[6], p[7], 0.5f, 0.5f, color)
                addVertex(p[4], p[5], 0.5f, 0.5f, color)
            }
        }
    }

    /**
     * Draws the image at [region] (see [TextureReference.region]) with the specified position, size and color.
     *
     * With a radius, the texture is cut by a rounded rectangle, the mask, which is the drawn
     * rectangle unless given (in the same space), e.g. the bounds of the component a cropped or
     * letterboxed texture belongs to. External textures can't be rounded.
     */
    fun drawTexture(
        region: Texture.Region,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color4 = Color4.White,
        radius: Float = 0f,
        uv: Vec4 = Vec4(region.u0, region.v0, region.u1, region.v1),
        radiusTopLeft: Float = radius,
        radiusTopRight: Float = radius,
        radiusBottomRight: Float = radius,
        radiusBottomLeft: Float = radius,
        maskX: Float = x,
        maskY: Float = y,
        maskWidth: Float = width,
        maskHeight: Float = height
    ) = drawTexturePacked(
        region.texture, x, y, width, height, transformColorPacked(color), uv,
        radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft, maskX, maskY, maskWidth, maskHeight
    )

    /**
     * Draws a texture like [drawTexture] tinted by an opaque [color], without rounded corners.
     */
    fun drawTexture(
        region: Texture.Region,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Color3,
        uv: Vec4 = Vec4(region.u0, region.v0, region.u1, region.v1),
    ) = drawTexturePacked(
        region.texture, x, y, width, height, transformColorPacked(color), uv,
        0f, 0f, 0f, 0f, x, y, width, height
    )

    private fun drawTexturePacked(
        texture: Texture, x: Float, y: Float, width: Float, height: Float, color: Int, uv: Vec4,
        radiusTopLeft: Float, radiusTopRight: Float, radiusBottomRight: Float, radiusBottomLeft: Float,
        maskX: Float, maskY: Float, maskWidth: Float, maskHeight: Float,
    ) {
        val externalTransform = texture.transform
        val isRounded = radiusTopLeft > 0f || radiusTopRight > 0f || radiusBottomRight > 0f || radiusBottomLeft > 0f

        // In the vertices, so that images with rounded corners share commands too. A pushed shader takes the default layout.
        if (isRounded && maskWidth > 0f && maskHeight > 0f && shaderStack.isEmpty() && !(texture.isExternal && externalTransform != null)) {
            drawRoundedTexture(
                texture, x, y, width, height, color, uv,
                radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft, maskX, maskY, maskWidth, maskHeight
            )
            return
        }

        // Only pushed shaders and videos have uniforms, so plain textures share
        // an empty set and consecutive ones from the same texture end up in one draw call.
        val uniformSet = if (texture.isExternal && externalTransform != null) {
            // External textures are sampled through their transform, which the draw reads by reference
            // after the bind latched the latest frame. Rounded corners are not supported for them.
            if (externalUniformsTexture !== texture) {
                externalUniformsTexture = texture
                externalUniforms = Shader.UniformSet().apply { set("uTransform", externalTransform) }
            }
            externalUniforms
        } else if (isRounded && maskWidth > 0f && maskHeight > 0f) {
            Shader.UniformSet().apply {
                set("uRadii", Vec4(radiusTopLeft, radiusTopRight, radiusBottomRight, radiusBottomLeft))
                set("uMask", Vec4(maskX, maskY, maskWidth, maskHeight))
                set("uQuad", Vec4(x, y, width, height))
                set("uUVRect", uv)
            }
        } else {
            EMPTY_UNIFORMS
        }

        // A pushed shader replaces the video one too, see pushShader.
        setState(
            shader = when {
                texture.isExternal -> BuiltIn.Shaders.Video
                else -> BuiltIn.Shaders.TextureQuad
            },
            uniformSet = uniformSet,
            texture = texture
        )
        addCovered(currentTransform, x, y, width, height)

        drawGeometry { transform, _ ->
            val p = points

            transform.transform(x, y, p, 0)
            transform.transform(x + width, y, p, 2)
            transform.transform(x + width, y + height, p, 4)
            transform.transform(x, y + height, p, 6)

            // Triangle 1
            addVertex(p[0], p[1], uv.x, uv.y, color)
            addVertex(p[2], p[3], uv.z, uv.y, color)
            addVertex(p[4], p[5], uv.z, uv.w, color)

            // Triangle 2
            addVertex(p[0], p[1], uv.x, uv.y, color)
            addVertex(p[4], p[5], uv.z, uv.w, color)
            addVertex(p[6], p[7], uv.x, uv.w, color)
        }
    }

    // What follows the color in a vertex of VertexLayout.RoundedTexture.
    private val roundedTextureBits = IntArray(8)

    private fun drawRoundedTexture(
        texture: Texture, x: Float, y: Float, width: Float, height: Float, color: Int, uv: Vec4,
        radiusTopLeft: Float, radiusTopRight: Float, radiusBottomRight: Float, radiusBottomLeft: Float,
        maskX: Float, maskY: Float, maskWidth: Float, maskHeight: Float,
    ) {
        setState(
            shader = BuiltIn.Shaders.RoundedTexture,
            uniformSet = EMPTY_UNIFORMS,
            texture = texture,
            vertexLayout = VertexLayout.RoundedTexture,
            isQuads = true
        )
        addCovered(currentTransform, x, y, width, height)

        val halfWidth = maskWidth / 2f
        val halfHeight = maskHeight / 2f
        val maxRadius = min(halfWidth, halfHeight)

        val bits = roundedTextureBits
        bits[2] = halfWidth.toRawBits()
        bits[3] = halfHeight.toRawBits()
        bits[4] = min(radiusTopLeft, maxRadius).toRawBits()
        bits[5] = min(radiusTopRight, maxRadius).toRawBits()
        bits[6] = min(radiusBottomRight, maxRadius).toRawBits()
        bits[7] = min(radiusBottomLeft, maxRadius).toRawBits()

        // Where the quad is from the center of the mask.
        val left = x - maskX - halfWidth
        val top = y - maskY - halfHeight

        val transform = currentTransform
        val buffer = geometryBuffer()
        val p = points

        // Top left, top right, bottom right and bottom left.
        for (corner in 0..3) {
            val isRight = corner == 1 || corner == 2
            val isBottom = corner >= 2
            transform.transform(if (isRight) x + width else x, if (isBottom) y + height else y, p, 0)

            bits[0] = (if (isRight) left + width else left).toRawBits()
            bits[1] = (if (isBottom) top + height else top).toRawBits()
            buffer.putVertex(p[0], p[1], if (isRight) uv.z else uv.x, if (isBottom) uv.w else uv.y, color, bits)
        }
    }

    /**
     * Draws text using the specified font, position, and color. The text is rendered using the
     * font's atlas pages, each run of glyphs on the same page is one draw command.
     *
     * With a [bottomColor] the glyphs are a vertical gradient, from [color] at [y] to [bottomColor] a
     * line height of the font below it.
     */
    fun drawText(
        text: String,
        font: Font,
        x: Float,
        y: Float,
        color: Color4 = Color4.White,
        bottomColor: Color4? = null
    ) = drawTextPacked(text, font, x, y, transformColorPacked(color), color, bottomColor)

    /**
     * Draws text like [drawText] in an opaque [color].
     */
    fun drawText(text: String, font: Font, x: Float, y: Float, color: Color3) =
        drawTextPacked(text, font, x, y, transformColorPacked(color), null, null)

    // A gradient needs the colors themselves, from color to bottomColor.
    private fun drawTextPacked(text: String, font: Font, x: Float, y: Float, packedColor: Int, color: Color4?, bottomColor: Color4?) {
        val transform = matrixStack.lastOrNull() ?: Mat2.Identity
        val lineHeight = font.metrics.lineHeight

        // Glyphs are laid out in local space and every corner is transformed, so rotation and
        // scale apply to text as well.
        val baseline = y - font.metrics.ascent

        var charIndex = 0
        var cursor = x
        var previousCodePoint = -1

        // The page the current draw command samples from; a glyph on another page starts a new one.
        var page: Texture? = null
        var buffer: Buffer? = null

        while (charIndex < text.length) {

            val codePoint = text.codePointAt(charIndex)
            val charCount = charCountOf(codePoint)

            if (previousCodePoint != -1) {
                cursor += font.getKerning(previousCodePoint, codePoint)
            }
            previousCodePoint = codePoint

            val glyph = font[codePoint]

            // Some glyphs may not have a texture region if they not need a visible representation
            // (like a space). In such cases, we skip rendering but still advance the cursor.
            val region = glyph.reference?.region
            if (region != null) {
                // Text shares the UI batches with boxes, a glyph on another atlas page needs another one.
                if (region.texture !== page) {
                    page = region.texture
                    setUIState(page)
                    buffer = activeBuffer
                }

                val left = cursor + glyph.bearingX
                val top = baseline + glyph.bearingY

                val right = left + glyph.width
                val bottom = top + glyph.height

                val u0 = region.u0
                val v0 = region.v0
                val u1 = region.u1
                val v1 = region.v1

                val p = points

                transform.transform(left, top, p, 0)
                transform.transform(right, top, p, 2)
                transform.transform(right, bottom, p, 4)
                transform.transform(left, bottom, p, 6)

                var topPacked = packedColor
                var bottomPacked = packedColor

                if (color != null && bottomColor != null && lineHeight > 0f) {
                    topPacked = transformColorPackedLerp(color, bottomColor, (top - y) / lineHeight)
                    bottomPacked = transformColorPackedLerp(color, bottomColor, (bottom - y) / lineHeight)
                }

                // A quad: top left, top right, bottom right, bottom left.
                buffer!!.apply {
                    addUIVertex(p[0], p[1], u0, v0, topPacked, UI_TEXT_BOX)
                    addUIVertex(p[2], p[3], u1, v0, topPacked, UI_TEXT_BOX)
                    addUIVertex(p[4], p[5], u1, v1, bottomPacked, UI_TEXT_BOX)
                    addUIVertex(p[6], p[7], u0, v1, bottomPacked, UI_TEXT_BOX)
                }
            }

            cursor += glyph.advance
            charIndex += charCount
        }
    }

    //endregion

    //region Rendering Lifecycle

    /**
     * Prepares the renderer for a new frame, e.g. by making the graphics context current.
     *
     * @return `false` if the frame cannot be rendered right now and should be skipped.
     */
    open fun prepareFrame(): Boolean = true

    /**
     * Goes up as each frame begins: what a component hands a draw (its uniforms) is read when the frame ends, so it
     * can reuse it in the next frame, but not for another draw of the same one.
     */
    var frameIndex = 0L
        private set

    open fun begin() {
        frameIndex++
        hasScrimBackdrop = false
        scrimBackdrop.releaseIfUnused(this)
        activeBuffer = null
        activeShader = null
        activeTexture = null
        activeScissor = null
        activeUniformSet = EMPTY_UNIFORMS

        frameClearColor[0] = 0f
        frameClearColor[1] = 0f
        frameClearColor[2] = 0f
        frameClearColor[3] = 1f

        // Should not happen but just in case, clear the command batch to avoid rendering stale commands.
        dropRecorded()
        buffersUsed = 0
        commandsStarted = 0
        largeFills = 0
    }

    // Forgets what was recorded so far, which nothing will show.
    private fun dropRecorded() {
        for (command in commandBatch) {
            releaseBuffers(command)
        }
        commandBatch.clear()
        occluders.clear()

        // A geometry draw without a new setState() would otherwise write into a buffer no command draws.
        activeBuffer = null
    }

    abstract fun drawCommand(command: DrawCommand)

    /**
     * The color the frame is cleared to, premultiplied red, green, blue and alpha: black, unless a scrim was folded
     * into the frame (see [foldScrim]), which colors it as it would have the cleared pixels it covered. Backends
     * clear with it when they execute the frame, in [end], once everything was recorded.
     */
    protected val frameClearColor = floatArrayOf(0f, 0f, 0f, 1f)

    // The clips folded scrims replaced, by the one they replaced, for the commands of a fold sharing one.
    private val foldedClips = ArrayList<ShaderClip?>()
    private val foldingClips = ArrayList<ShaderClip>()

    /**
     * Folds a box of the premultiplied [fill] at ([x], [y], [width], [height]) into what's drawn under it instead of
     * drawing it, when it covers the whole window: a box of one color C at alpha a over everything maps each pixel v
     * to (1 - a) * v + C * a * v.a, which is linear, as alpha and opaque blending are. So it's the same to apply it
     * to every draw recorded so far and to the clear color, which the shaders do through `lib/scrim.glsl` (their
     * clips carry it, see [ShaderClip.scrim]), as to fill the window again, which on a tiler costs as much as any
     * other full-screen layer: dims and scrims cost nothing more than one mix in the draws under them.
     *
     * What's under the frame's first scrim over more than a few draws is drawn from a picture of it while nothing in it changes, see
     * [ScrimBackdrop].
     *
     * An opaque box leaves nothing of what's under it to be seen: what was recorded so far is dropped, and the frame
     * cleared to its color.
     *
     * Returns false, for the box to be drawn, when it isn't one color over the whole window, alpha blended,
     * untransformed but for a scale and a translation, outside any clip, scissor or pushed shader and without
     * writing depth, or when something drawn so far can't take it: a framebuffer capture (it already read the
     * pixels the scrim would change), a shader that doesn't apply scrims, or a blend that isn't alpha or opaque.
     */
    private fun foldScrim(x: Float, y: Float, width: Float, height: Float, fill: Int): Boolean {
        val alpha = (fill ushr 24) / 255f
        if (alpha <= 0f || isAdditive || shaderStack.isNotEmpty() || currentClip != null) {
            return false
        }
        if ((blendModeStack.lastOrNull() ?: BlendMode.Alpha) !== BlendMode.Alpha) {
            return false
        }
        val depthState = depthStateStack.lastOrNull() ?: DepthState.Default
        if (depthState.enabled) {
            return false
        }

        val windowWidth = window.windowWidth.toFloat()
        val windowHeight = window.windowHeight.toFloat()
        val scissor = scissorStack.lastOrNull()
        if (scissor != null && (scissor.x > 0f || scissor.y > 0f || scissor.x + scissor.z < windowWidth || scissor.y + scissor.w < windowHeight)) {
            return false
        }

        // Covering the window, axis aligned.
        val m = matrixStack.lastOrNull() ?: Mat2.Identity
        if (m.b != 0f || m.c != 0f || m.a <= 0f || m.d <= 0f) {
            return false
        }
        val left = m.a * x + m.tx
        val top = m.d * y + m.ty
        val right = m.a * (x + width) + m.tx
        val bottom = m.d * (y + height) + m.ty
        // Every pixel whose center is inside is filled, as the rasterizer does: the size of a scaled resolution rarely
        // is exactly the window's.
        if (left > 0.5f || top > 0.5f || right < windowWidth - 0.5f || bottom < windowHeight - 0.5f) {
            return false
        }

        if (fill ushr 24 == 0xFF) {
            // A capture is still seen wherever its texture is drawn.
            for (command in commandBatch) {
                if (command.captureTexture != null) return false
            }
            dropRecorded()
            frameClearColor[0] = (fill and 0xFF) / 255f
            frameClearColor[1] = ((fill ushr 8) and 0xFF) / 255f
            frameClearColor[2] = ((fill ushr 16) and 0xFF) / 255f
            frameClearColor[3] = 1f
            return true
        }

        for (command in commandBatch) {
            if (command.captureTexture != null) return false
            if (command.clearDepth) continue
            val shader = command.shader ?: return false
            if (!shader.appliesScrim) return false
            if (command.blendMode !== BlendMode.Alpha && command.blendMode !== BlendMode.Opaque) return false
        }

        // The first one alone: what's under a second one, over a menu, has the menu in it.
        // One over a few draws doesn't count, a screen's background often has its own dim.
        var step = ScrimBackdrop.Step.Draw
        if (!hasScrimBackdrop && scrimBackdrop.isWorth(commandBatch)) {
            hasScrimBackdrop = true
            step = scrimBackdrop.next(this, commandBatch, fill, window.windowWidth, window.windowHeight)
        }

        if (step == ScrimBackdrop.Step.Reuse) {
            drawScrimBackdrop(scrimBackdrop.texture!!)
            return true
        }

        val red = (fill and 0xFF) / 255f
        val green = ((fill ushr 8) and 0xFF) / 255f
        val blue = ((fill ushr 16) and 0xFF) / 255f

        // Each clip, and no clip, is replaced once: commands sharing a clip keep sharing one.
        foldedClips.clear()
        foldingClips.clear()
        for (command in commandBatch) {
            if (command.clearDepth) continue
            val clip = command.clip
            var index = -1
            for (i in foldedClips.indices) {
                if (foldedClips[i] === clip) {
                    index = i
                    break
                }
            }
            if (index < 0) {
                index = foldedClips.size
                foldedClips.add(clip)
                foldingClips.add((clip ?: ShaderClip.NONE).withScrim(red, green, blue, alpha))
            }
            command.clip = foldingClips[index]
        }
        foldedClips.clear()
        foldingClips.clear()

        // The cleared pixels it covered, opaque.
        val clear = frameClearColor
        val keep = 1f - alpha
        clear[0] = clear[0] * keep + red * clear[3]
        clear[1] = clear[1] * keep + green * clear[3]
        clear[2] = clear[2] * keep + blue * clear[3]

        if (step == ScrimBackdrop.Step.Capture) {
            captureFramebuffer(scrimBackdrop.texture!!)
        }
        return true
    }

    private val scrimBackdrop = ScrimBackdrop()

    // Whether this frame had the scrim the backdrop is for.
    private var hasScrimBackdrop = false

    // Draws the picture of everything recorded so far in its place, over the whole window.
    private fun drawScrimBackdrop(texture: Texture) {
        dropRecorded()

        setState(
            shader = BuiltIn.Shaders.TextureQuad,
            texture = texture,
            scissor = null,
            blendMode = BlendMode.Opaque,
            depthState = DepthState.Default,
            uniformSet = EMPTY_UNIFORMS,
            clip = null
        )

        // The capture is upside down when the framebuffer starts at the bottom.
        val top = if (framebufferOrigin == FramebufferOrigin.BottomLeft) 1f else 0f
        val bottom = 1f - top
        val width = texture.width
        val height = texture.height

        geometryBuffer().apply {
            addVertex(0f, 0f, 0f, top, Color4.White)
            addVertex(width, 0f, 1f, top, Color4.White)
            addVertex(width, height, 1f, bottom, Color4.White)

            addVertex(0f, 0f, 0f, top, Color4.White)
            addVertex(width, height, 1f, bottom, Color4.White)
            addVertex(0f, height, 0f, bottom, Color4.White)
        }
    }

    //region Occlusion

    /**
     * Whether the pixels of the window an opaque box covers are skipped by what was drawn before it, instead of being
     * shaded to be painted over. The inside of the boxes is written to the depth buffer before anything else is
     * drawn, at the depth of the command each is in ([DrawCommand.depth]), and commands are tested against it, so the
     * GPU rejects the covered fragments before running their shader. The order commands are drawn in and what's seen
     * don't change. Only boxes over large earlier draws are, see [Occluders].
     *
     * It stops at the first command that uses the depth buffer itself (3D, a path) or draws elsewhere than the
     * window, the ones from there on are drawn in full.
     */
    var cullsOccluded = true

    private val occluders = Occluders()

    // Whether the next state starts a command even if it could join the last one, see isWorthACommand.
    private var startsCommand = false
    private var commandsStarted = 0

    /**
     * Whether an opaque box is so large that it's worth a command of its own: what's under it is only skipped when it's
     * in an earlier command, and boxes otherwise share them.
     */
    private fun isWorthACommand(width: Float, height: Float): Boolean {
        if (!cullsOccluded || commandBatch.isEmpty() || commandsStarted >= MAX_COMMANDS_STARTED) return false

        val scale = pixelScale(currentTransform)
        if (width * height * scale * scale < window.windowWidth.toFloat() * window.windowHeight * MIN_COMMAND_OCCLUDER) return false

        commandsStarted++
        return true
    }

    // Takes note of a large draw just added to the last command, which a box over it may hide.
    private fun addCovered(transform: Mat2, x: Float, y: Float, width: Float, height: Float) {
        if (!cullsOccluded || transform.b != 0f || transform.c != 0f) return

        val left = transform.a * x + transform.tx
        val top = transform.d * y + transform.ty
        val right = transform.a * (x + width) + transform.tx
        val bottom = transform.d * (y + height) + transform.ty

        // A flipped sprite has its sides swapped.
        val bounds = clipBounds
        val x0 = max(min(left, right), bounds.x)
        val y0 = max(min(top, bottom), bounds.y)
        val x1 = min(max(left, right), bounds.x + bounds.z)
        val y1 = min(max(top, bottom), bounds.y + bounds.w)

        val minArea = window.windowWidth.toFloat() * window.windowHeight * MIN_COMMAND_OCCLUDER
        if (x1 <= x0 || y1 <= y0 || (x1 - x0) * (y1 - y0) < minArea) return

        occluders.addCovered(commandBatch.lastIndex, x0, y0, x1, y1)
    }

    // Takes note of an opaque rectangle just added to the last command, in the space of the transform.
    private fun addOccluder(transform: Mat2, left: Float, top: Float, right: Float, bottom: Float) {
        // Nothing is under the first command.
        if (!cullsOccluded || commandBatch.size < 2 || shaderStack.isNotEmpty()) return
        if (transform.b != 0f || transform.c != 0f || transform.a <= 0f || transform.d <= 0f) return
        if ((depthStateStack.lastOrNull() ?: DepthState.Default).enabled) return

        val blendMode = recordedBlendMode(blendModeStack.lastOrNull() ?: BlendMode.Alpha)
        if (blendMode !== BlendMode.Alpha && blendMode !== BlendMode.Opaque) return

        var x0 = transform.a * left + transform.tx
        var y0 = transform.d * top + transform.ty
        var x1 = transform.a * right + transform.tx
        var y1 = transform.d * bottom + transform.ty

        // Two pixels in from the scissor, whose edges backends round.
        val scissor = scissorStack.lastOrNull()
        if (scissor != null) {
            x0 = max(x0, scissor.x + 2f)
            y0 = max(y0, scissor.y + 2f)
            x1 = min(x1, scissor.x + scissor.z - 2f)
            y1 = min(y1, scissor.y + scissor.w - 2f)
        }

        // The rows of the clip between its corners, where it covers everything from side to side.
        val clip = currentClip
        if (clip != null) {
            val m = clip.transform
            if (m.y != 0f || m.z != 0f || m.x <= 0f || m.w <= 0f) return

            val rect = clip.rect
            val radii = clip.radii
            val maxRadius = min(rect.z, rect.w) / 2f
            val topCorners = min(max(radii.x, radii.y) * SQUIRCLE_EXTENT, maxRadius)
            val bottomCorners = min(max(radii.z, radii.w) * SQUIRCLE_EXTENT, maxRadius)

            x0 = max(x0, (rect.x - clip.translation.x) / m.x + 2f)
            y0 = max(y0, (rect.y + topCorners - clip.translation.y) / m.w + 2f)
            x1 = min(x1, (rect.x + rect.z - clip.translation.x) / m.x - 2f)
            y1 = min(y1, (rect.y + rect.w - bottomCorners - clip.translation.y) / m.w - 2f)
        }

        x0 = max(x0, 0f)
        y0 = max(y0, 0f)
        x1 = min(x1, window.windowWidth.toFloat())
        y1 = min(y1, window.windowHeight.toFloat())

        val minArea = window.windowWidth.toFloat() * window.windowHeight * MIN_OCCLUDER
        if (x1 <= x0 || y1 <= y0 || (x1 - x0) * (y1 - y0) < minArea) return

        occluders.add(commandBatch.lastIndex, x0, y0, x1, y1)
    }

    /**
     * Draws the depth of the occluders recorded in the frame and sets the commands before the first one that needs the
     * depth buffer, or isn't drawn in the window, to be tested against it. Returns the index of that command, where the
     * depth buffer has to be cleared, or -1 if it wasn't written.
     */
    private fun drawOccluders(): Int {
        if (!cullsOccluded || occluders.count == 0) return -1

        val commandCount = commandBatch.size
        // Each command needs a depth of its own in 16 bits.
        if (commandCount > MAX_OCCLUDED_COMMANDS) return -1

        var tested = commandCount
        var seen = commandCount
        for (i in 0 until commandCount) {
            val command = commandBatch[i]
            if (command.clearDepth || command.depthState.enabled || command.captureTexture != null || command.target != null) {
                tested = min(tested, i)
            }
            // A capture has what's under the boxes drawn after it.
            if (command.captureTexture != null) {
                seen = i
                break
            }
        }
        if (tested == 0) return -1

        occluders.keepBefore(seen)
        occluders.keepHiding(tested)
        if (occluders.count == 0) return -1

        fun depthOf(index: Int) = 1f - (index + 1f) / (commandCount + 2f)

        val buffer = bufferPool.getOrNull(buffersUsed) ?: createVertexBuffer().also(bufferPool::add)
        buffersUsed++
        buffer.clear()
        occluders.writeFrontToBack(buffer)

        // One draw per command with occluders, the front ones first.
        var first = 0
        while (first < occluders.count) {
            val index = occluders.commandAt(first)
            var last = first
            while (last < occluders.count && occluders.commandAt(last) == index) last++

            drawRedrawn(DrawCommand(
                buffer = buffer,
                shader = BuiltIn.Shaders.Color,
                depthState = OCCLUDER_DEPTH,
                firstVertex = first * Occluders.VERTICES,
                vertexCount = (last - first) * Occluders.VERTICES,
                depth = depthOf(index),
                isDepthOnly = true,
            ), -1)
            first = last
        }

        for (i in 0 until tested) {
            val command = commandBatch[i]
            command.depthState = OCCLUDED_DEPTH
            command.depth = depthOf(i)
        }
        return tested
    }

    //endregion

    /**
     * Whether commands with the same state are drawn as one when others were recorded between them that don't draw in the
     * same pixels, see [CommandMerger]. What's seen doesn't change.
     */
    var mergesCommands = true

    private val commandMerger = CommandMerger()
    private val releaseMerged: (DrawCommand) -> Unit = { releaseBuffers(it) }

    /**
     * Whether what's drawn under a rounded clip is drawn without it between its corners, where it cuts nothing, see
     * [ClipSplitter].
     */
    var splitsClips = true

    private val clipSplitter = ClipSplitter()
    private val drawPiece: (DrawCommand) -> Unit = {
        commandsExecuted++
        drawCommand(it)
    }

    private var commandsExecuted = 0

    // The command was executed (or dropped), its buffers can be rewritten.
    private fun releaseBuffers(command: DrawCommand) {
        command.buffer?.isRecorded = false
        command.instanceBuffer?.isRecorded = false
    }

    /**
     * Whether a frame that would draw what the window already shows is dropped instead, without executing nor presenting
     * it: the window goes on showing the last one, and the GPU does nothing. Backends that can't (Vulkan) draw every
     * frame.
     */
    var skipsRepeatedFrames = true

    private val frameRepeat = FrameRepeat()

    /**
     * Whether the last frame was dropped, see [skipsRepeatedFrames].
     */
    var isFrameSkipped = false
        private set

    /**
     * Has the next frame drawn even if it's the same as the last one, for when the window may not show it anymore. From
     * any thread.
     */
    fun invalidateFrame() {
        frameRepeat.invalidate()
        frameDamage.invalidate()
    }

    /**
     * Whether only what changed is drawn, over a buffer of the window that still has one of the last frames. A frame with a
     * capture (a blur) is drawn whole, as is one in which most of the window changed. It needs the backend to tell which
     * frame the buffer has, see [GPUContext.bufferAge].
     */
    var redrawsChangesOnly = true

    private val frameDamage = FrameDamage()

    // What's drawn of this frame, null for all of it. See FrameDamage.
    private var redrawn: DamageRects? = null

    /**
     * Finds what has to be drawn of the frame recorded, over what the window's buffer has. To be called by the backends as
     * [end] starts, before anything is drawn. Returns the rectangles to clear and draw as the left, top, right and bottom of
     * each, from the window's top left corner, or null for the whole window. There may be none.
     */
    protected fun findRedrawn(): IntArray? {
        val age = if (redrawsChangesOnly) context.bufferAge else 0
        val rects = frameDamage.next(commandBatch, frameClearColor, window.windowWidth, window.windowHeight, framebufferOrigin, age)
        redrawn = rects

        val windowArea = window.windowWidth.toFloat() * window.windowHeight
        PerformanceStats.onRedrawn(if (rects == null) 1f else rects.area / windowArea)

        if (rects == null) return null
        return IntArray(rects.count * 4) {
            when (it % 4) {
                0 -> rects.left(it / 4)
                1 -> rects.top(it / 4)
                2 -> rects.right(it / 4)
                else -> rects.bottom(it / 4)
            }
        }
    }

    // Executes a command in what's redrawn of the window, index being its place in the batch or -1 for the renderer's own.
    private fun drawRedrawn(command: DrawCommand, index: Int) {
        val rects = redrawn
        if (rects == null) {
            drawSplit(command)
            return
        }

        val left = if (index < 0) 0 else boundsOf(index, 0)
        val top = if (index < 0) 0 else boundsOf(index, 1)
        val right = if (index < 0) window.windowWidth else boundsOf(index, 2)
        val bottom = if (index < 0) window.windowHeight else boundsOf(index, 3)

        for (i in 0 until rects.count) {
            val x0 = max(left, rects.left(i))
            val y0 = max(top, rects.top(i))
            val x1 = min(right, rects.right(i))
            val y1 = min(bottom, rects.bottom(i))
            if (x1 <= x0 || y1 <= y0) continue

            // All of it is in this rectangle, and none in the others.
            if (x0 == left && y0 == top && x1 == right && y1 == bottom && !command.clearDepth) {
                drawSplit(command)
                return
            }
            drawSplit(command.copy(scissor = Vec4(x0.toFloat(), y0.toFloat(), (x1 - x0).toFloat(), (y1 - y0).toFloat())))
        }
    }

    private fun boundsOf(index: Int, edge: Int) =
        if (mergesCommands) commandMerger.boundsOf(index, edge) else frameDamage.boundsOf(index, edge)

    private fun drawSplit(command: DrawCommand) {
        if (splitsClips) {
            clipSplitter.draw(command, framebufferOrigin, window.windowWidth, window.windowHeight, drawPiece)
        } else {
            drawPiece(command)
        }
    }

    /**
     * Drops the frame recorded if the window already shows it, to be called by the backends that can as [end] starts: with
     * true, there's nothing to execute nor present. Never with [mustDraw].
     */
    protected fun skipFrame(mustDraw: Boolean = false): Boolean {
        if (mustDraw || !skipsRepeatedFrames) {
            // What the window will show isn't kept track of.
            frameRepeat.invalidate()
            isFrameSkipped = false
            return false
        }

        val startNanos = monotonicNanos()
        isFrameSkipped = frameRepeat.isRepeated(commandBatch, frameClearColor, window.windowWidth, window.windowHeight)
        if (!isFrameSkipped) return false

        dropRecorded()
        buffersUsed = 0
        loadNextShaderVariant()
        PerformanceStats.submitTime = (monotonicNanos() - startNanos) / 1_000_000f
        PerformanceStats.skippedFrames++
        PerformanceStats.onRedrawn(0f)
        PerformanceStats.onFrameDrawn()
        return true
    }

    open fun end() {
        val submitStartNanos = monotonicNanos()
        commandsExecuted = 0
        // After the frame was compared with the last one, which is more precise with the commands as they were recorded.
        if (mergesCommands) {
            commandMerger.merge(
                commandBatch, occluders, clipSplitter, frameDamage.takeIf { redrawn != null },
                framebufferOrigin, window.windowWidth, window.windowHeight, releaseMerged
            )
        }
        var untilDepthClear = drawOccluders()
        var index = 0
        while (commandBatch.isNotEmpty()) {
            val command = commandBatch.removeFirst()
            // What comes from here on expects the depth buffer as the frame started.
            if (untilDepthClear-- == 0 && !command.clearDepth) {
                drawRedrawn(DrawCommand(clearDepth = true), -1)
            }
            drawRedrawn(command, index++)
            releaseBuffers(command)
        }
        clipSplitter.clear()
        occluders.clear()
        redrawn = null
        loadNextShaderVariant()
        PerformanceStats.executedCommands = commandsExecuted
        PerformanceStats.submitTime = (monotonicNanos() - submitStartNanos) / 1_000_000f
        buffersUsed = 0
        PerformanceStats.onFrameDrawn()
    }

    //endregion


    companion object {
        const val VERTEX_2D_STRIDE = 20 // 8 bytes for position, 8 bytes for UV, 4 bytes for color
        const val UI_VERTEX_STRIDE = 84 // VertexLayout.UI

        // The floats after the color in a vertex of VertexLayout.UI.
        private const val UI_BOX_FLOATS = 16

        /**
         * How much further than its radius a rounded corner's curve reaches along the sides: the
         * corners are squircles, see `lib/sdf.glsl`, which has the same value.
         */
        const val SQUIRCLE_EXTENT = 1.528f

        // The modes of the UI shader, see ui.frag.
        private const val UI_MODE_BOX = 0
        private const val UI_MODE_TEXT = 1
        private const val UI_MODE_SOFT_BOX = 2
        private const val UI_MODE_FILL = 3

        // Boxes smaller than this many pixels on screen aren't sliced, see addSlicedUIBox, nor
        // those whose inside is less than this fraction of them.
        private const val MIN_SLICED_UI_BOX_AREA = 64f * 64f
        private const val MIN_SLICED_UI_BOX_INSIDE = 0.25f

        // Circles whose inside is less than this fraction of their radius aren't sliced, see
        // addSlicedUICircle.
        private const val MIN_SLICED_UI_CIRCLE_INSIDE = 0.3f

        // The part of the window an opaque box has to cover to be an occluder, and to start a command for what's
        // under it, up to a number of them in a frame. See cullsOccluded.
        private const val MIN_OCCLUDER = 1f / 256f
        private const val MIN_COMMAND_OCCLUDER = 1f / 16f
        private const val MAX_COMMANDS_STARTED = 8
        private const val MAX_OCCLUDED_COMMANDS = 16384

        // The part of the window the inside of a box has to cover to be drawn by the color shader, up to a number of
        // them in a frame. See isLargeFill.
        private const val MIN_LARGE_FILL = 1f / 8f
        private const val MAX_LARGE_FILLS = 8

        private val OCCLUDER_DEPTH = DepthState(enabled = true, writeEnabled = true, function = CompareFunction.Less)
        private val OCCLUDED_DEPTH = DepthState(enabled = true, writeEnabled = false, function = CompareFunction.LessEqual)

        private const val PI_F = kotlin.math.PI.toFloat()

        // The corners of the polygons of sliced circles, see circleDirections.
        private val CIRCLE_DIRECTIONS_8 = polygonDirections(8)
        private val CIRCLE_DIRECTIONS_16 = polygonDirections(16)
        private val CIRCLE_DIRECTIONS_32 = polygonDirections(32)

        private fun polygonDirections(sides: Int) = FloatArray(sides * 2).also {
            for (i in 0 until sides) {
                val angle = PI_F * (2 * i + 1) / sides
                it[i * 2] = cos(angle)
                it[i * 2 + 1] = sin(angle)
            }
        }

        // The box of every glyph, of which only the mode is read.
        private val UI_TEXT_BOX = IntArray(UI_BOX_FLOATS).also { it[3] = UI_MODE_TEXT.toFloat().toRawBits() }

        // Shared by every draw without uniforms of its own. Nothing writes to it, commands and
        // shaders only read their set.
        private val EMPTY_UNIFORMS = Shader.UniformSet()
    }

}
