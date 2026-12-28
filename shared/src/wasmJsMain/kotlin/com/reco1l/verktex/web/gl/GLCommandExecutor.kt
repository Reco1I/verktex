package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.DefaultUniforms
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.ShaderClip
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.VertexLayout
import org.khronos.webgl.Uint32Array
import org.khronos.webgl.WebGLBuffer

/**
 * Executes a [DrawCommand] against the WebGL 2 context: a port of the desktop's GLCommandExecutor
 * (itself a port of the OpenGL ES backend's) for WebGL 2. Keep them in step.
 *
 * Commands are executed on the draw thread only.
 *
 * @param isMultisampled Whether the canvas is, its samples are then resolved before it's copied.
 */
class GLCommandExecutor(private val isMultisampled: Boolean) {

    private val defaultUniforms = DefaultUniforms()
    // Of the textures drawn into, whose size alternates with the window's.
    private val targetUniforms = DefaultUniforms()

    //region State cache

    // The GL state the last command left, so calls changing nothing are skipped. Only valid while
    // commands are executed, see resetState.
    private var isStateKnown = false
    private var scissorEnabled = false
    private var scissorX = 0
    private var scissorY = 0
    private var scissorWidth = 0
    private var scissorHeight = 0
    private var blendMode: BlendMode? = null
    private var depthEnabled = false
    private var depthFunction = -1
    private var depthWrite = false
    private var boundShader: Shader? = null
    private var isColorMasked = false
    private var fragmentDepth = -1f

    // The texture drawn into, null for the window, and the framebuffer it's attached to.
    private var target: Texture? = null
    private var framebuffer: JsAny? = null

    // What a multisampled canvas is resolved to before a capture, of its size, see resolveWindow.
    private var resolveFramebuffer: JsAny? = null
    private var resolveRenderbuffer: JsAny? = null
    private var resolveWidth = 0
    private var resolveHeight = 0

    private val enabledAttributes = BooleanArray(MAX_ATTRIBUTES)
    private val attributeDivisors = IntArray(MAX_ATTRIBUTES)

    // The index buffer shared by every quad command, see DrawCommand.isQuads: two triangles for
    // each quad of four vertices. It grows to the largest command.
    private var quadIndexBuffer: WebGLBuffer? = null
    private var quadIndexCapacity = 0

    /**
     * Forgets the cached GL state. Called before executing a frame's commands, as other code (e.g.
     * texture uploads) may change it in between.
     */
    fun resetState() {
        isStateKnown = false
    }

    // Puts GL in a known state once per frame, the cache then follows every change.
    private fun ensureStateKnown() {
        if (isStateKnown) return
        isStateKnown = true

        gl.disable(GL.CULL_FACE)
        gl.enable(GL.BLEND)

        gl.disable(GL.SCISSOR_TEST)
        scissorEnabled = false

        gl.disable(GL.DEPTH_TEST)
        gl.depthMask(false)
        depthEnabled = false
        depthWrite = false
        depthFunction = -1

        blendMode = null
        boundShader = null

        setColorMasked(false)
        setFragmentDepth(-1f)

        for (location in 0 until MAX_ATTRIBUTES) {
            if (enabledAttributes[location]) {
                gl.disableVertexAttribArray(location)
                enabledAttributes[location] = false
            }
            if (attributeDivisors[location] != 0) {
                gl.vertexAttribDivisor(location, 0)
                attributeDivisors[location] = 0
            }
        }
    }

    private fun setScissor(enabled: Boolean, x: Int = 0, y: Int = 0, width: Int = 0, height: Int = 0) {
        if (enabled != scissorEnabled) {
            if (enabled) gl.enable(GL.SCISSOR_TEST) else gl.disable(GL.SCISSOR_TEST)
            scissorEnabled = enabled
        }

        if (enabled && (x != scissorX || y != scissorY || width != scissorWidth || height != scissorHeight)) {
            gl.scissor(x, y, width, height)
            scissorX = x
            scissorY = y
            scissorWidth = width
            scissorHeight = height
        }
    }

    private fun setDepth(enabled: Boolean, function: Int, write: Boolean) {
        if (enabled != depthEnabled) {
            if (enabled) gl.enable(GL.DEPTH_TEST) else gl.disable(GL.DEPTH_TEST)
            depthEnabled = enabled
        }
        if (enabled && function != depthFunction) {
            gl.depthFunc(function)
            depthFunction = function
        }
        if (write != depthWrite) {
            gl.depthMask(write)
            depthWrite = write
        }
    }

    // Whether colors are left as they are, see DrawCommand.isDepthOnly.
    private fun setColorMasked(masked: Boolean) {
        if (masked == isColorMasked) return
        isColorMasked = masked
        gl.colorMask(!masked, !masked, !masked, !masked)
    }

    // The depth of every fragment, or the shader's when negative, see DrawCommand.depth.
    private fun setFragmentDepth(depth: Float) {
        if (depth == fragmentDepth) return
        fragmentDepth = depth
        if (depth < 0f) gl.depthRange(0f, 1f) else gl.depthRange(depth, depth)
    }

    // The framebuffer textures are attached to, made again after a context loss.
    private fun ensureFramebuffer(): JsAny? {
        if (framebuffer == null || !gl.isFramebuffer(framebuffer)) {
            framebuffer = gl.createFramebuffer()
        }
        return framebuffer
    }

    // Resolves the multisampled canvas and leaves the result as what's read from. Resolving needs both sides to have the
    // same format and bounds, and the canvas has no alpha while textures do: it can't go straight into one.
    private fun resolveWindow(width: Int, height: Int) {
        if (resolveFramebuffer == null || !gl.isFramebuffer(resolveFramebuffer)) {
            resolveFramebuffer = gl.createFramebuffer()
            resolveRenderbuffer = gl.createRenderbuffer()
            resolveWidth = 0
        }
        gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, resolveFramebuffer)

        if (width != resolveWidth || height != resolveHeight) {
            gl.bindRenderbuffer(GL.RENDERBUFFER, resolveRenderbuffer)
            gl.renderbufferStorage(GL.RENDERBUFFER, GL.RGB8, width, height)
            gl.framebufferRenderbuffer(GL.DRAW_FRAMEBUFFER, GL.COLOR_ATTACHMENT0, GL.RENDERBUFFER, resolveRenderbuffer)
            resolveWidth = width
            resolveHeight = height
        }

        gl.blitFramebuffer(0, 0, width, height, 0, 0, width, height, GL.COLOR_BUFFER_BIT, GL.NEAREST)
        gl.bindFramebuffer(GL.READ_FRAMEBUFFER, resolveFramebuffer)
    }

    // Draws into the texture from here on, or into the window with null, see DrawCommand.target.
    private fun setTarget(texture: Texture?, viewportWidth: Int, viewportHeight: Int) {
        if (texture === target) return
        target = texture

        if (texture == null) {
            gl.bindFramebuffer(GL.FRAMEBUFFER, null)
            gl.viewport(0, 0, viewportWidth, viewportHeight)
            return
        }

        // Binding it creates it when it's new.
        gl.activeTexture(GL.TEXTURE0)
        texture.bind()

        gl.bindFramebuffer(GL.FRAMEBUFFER, ensureFramebuffer())
        gl.framebufferTexture2D(GL.FRAMEBUFFER, GL.COLOR_ATTACHMENT0, GL.TEXTURE_2D, (texture as GLTexture).id, 0)
        gl.viewport(0, 0, texture.width.toInt(), texture.height.toInt())

        // All of it is drawn again: cleared, a tiler doesn't read back what it had.
        setScissor(false)
        gl.clear(GL.COLOR_BUFFER_BIT)
    }

    /**
     * Leaves the window as what's drawn into, once the frame's commands were executed.
     */
    fun finishFrame(viewportWidth: Int, viewportHeight: Int) {
        setTarget(null, viewportWidth, viewportHeight)
    }

    //endregion

    fun execute(command: DrawCommand, viewportWidth: Int, viewportHeight: Int) {
        ensureStateKnown()

        val target = command.target
        setTarget(target, viewportWidth, viewportHeight)

        if (command.clearDepth) {
            // glClear honours the scissor test and the depth mask, either may be left over from the previous command.
            setScissor(false)
            if (!depthWrite) {
                gl.depthMask(true)
                depthWrite = true
            }
            gl.clear(GL.DEPTH_BUFFER_BIT)
            return
        }

        val captureTexture = command.captureTexture
        if (captureTexture != null) {
            // Copies the framebuffer drawn so far, bottom-left origin. The canvas has no alpha, so WebGL refuses to
            // copy it into an RGBA texture (glCopyTexSubImage2D): it's blitted, which the scissor applies to.
            gl.activeTexture(GL.TEXTURE0)
            captureTexture.bind()
            setScissor(false)
            if (isMultisampled) resolveWindow(viewportWidth, viewportHeight)
            gl.bindFramebuffer(GL.DRAW_FRAMEBUFFER, ensureFramebuffer())
            gl.framebufferTexture2D(GL.DRAW_FRAMEBUFFER, GL.COLOR_ATTACHMENT0, GL.TEXTURE_2D, (captureTexture as GLTexture).id, 0)

            val width = minOf(captureTexture.width.toInt(), viewportWidth)
            val height = minOf(captureTexture.height.toInt(), viewportHeight)
            gl.blitFramebuffer(0, 0, width, height, 0, 0, width, height, GL.COLOR_BUFFER_BIT, GL.NEAREST)
            gl.bindFramebuffer(GL.FRAMEBUFFER, null)
            return
        }

        val buffer = command.buffer ?: return
        val shader = command.executedShader ?: return
        if (buffer.isEmpty()) return

        // Scissor test, the scissor is in window space (top-left origin) while GL expects bottom-left.
        val scissor = command.scissor
        if (scissor != null) {
            setScissor(
                true,
                scissor.x.toInt(),
                (viewportHeight - scissor.y - scissor.w).toInt(),
                scissor.z.toInt().coerceAtLeast(0),
                scissor.w.toInt().coerceAtLeast(0)
            )
        } else {
            setScissor(false)
        }

        setColorMasked(command.isDepthOnly)
        setFragmentDepth(command.depth)

        val blendMode = command.blendMode
        if (blendMode != this.blendMode) {
            gl.blendFuncSeparate(
                blendMode.sourceRGB.toGL(),
                blendMode.destinationRGB.toGL(),
                blendMode.sourceAlpha.toGL(),
                blendMode.destinationAlpha.toGL()
            )
            this.blendMode = blendMode
        }

        val depthState = command.depthState
        if (depthState.enabled) {
            setDepth(true, depthState.function.toGL(), depthState.writeEnabled)
        } else {
            setDepth(false, depthFunction, false)
        }

        if (shader !== boundShader) {
            shader.bind()
            boundShader = shader
        }

        val defaults = if (target == null) {
            defaultUniforms.forViewport(viewportWidth, viewportHeight)
        } else {
            targetUniforms.forViewport(target.width.toInt(), target.height.toInt())
        }

        val texture = command.texture
        if (texture != null) {
            gl.activeTexture(GL.TEXTURE0)
            // Always bound: binding is also what uploads the texture's pending data.
            texture.bind()
        }

        applyUniforms(shader as GLShader, command.uniformSet, defaults, command.clip)

        val vertexCount = command.drawnVertexCount()

        val instanceBuffer = command.instanceBuffer
        val instanceLayout = command.instanceLayout

        buffer.bind()
        buffer.uploadDataToGPU()
        applyLayout(command.vertexLayout)

        if (instanceBuffer == null || instanceLayout == null) {
            disableAttributesExcept(command.vertexLayout.locationMask)

            if (command.isQuads) {
                val quadCount = vertexCount / 4
                bindQuadIndices(quadCount)
                gl.drawElements(GL.TRIANGLES, quadCount * 6, GL.UNSIGNED_INT, 0)
            } else {
                gl.drawArrays(GL.TRIANGLES, command.firstVertex, vertexCount)
            }
        } else {
            instanceBuffer.bind()
            instanceBuffer.uploadDataToGPU()
            applyLayout(instanceLayout)

            disableAttributesExcept(command.vertexLayout.locationMask or instanceLayout.locationMask)

            gl.drawArraysInstanced(GL.TRIANGLES, 0, vertexCount, command.instanceCount)
        }
    }

    // Every uniform gets either the command's value or its default, uniform values persist per
    // program, so a value left by a previous draw would otherwise apply.
    private fun applyUniforms(shader: GLShader, uniformSet: Shader.UniformSet, defaults: Shader.UniformSet, clip: ShaderClip?) {
        val values = uniformSet.entries

        for ((name, default) in defaults.entries) {
            shader.applyUniform(name, values[name] ?: clip?.uniform(name) ?: default)
        }

        if (values.isNotEmpty()) {
            for ((name, value) in values) {
                if (name !in defaults.entries) {
                    shader.applyUniform(name, value)
                }
            }
        }
    }

    /**
     * Points the attributes of [layout] into the bound array buffer. The pointers are set for every
     * draw, as each command has its own buffer.
     */
    private fun applyLayout(layout: VertexLayout) {
        layout.attributes.forEachIndexed { index, attribute ->
            val location = attribute.location

            if (!enabledAttributes[location]) {
                gl.enableVertexAttribArray(location)
                enabledAttributes[location] = true
            }

            gl.vertexAttribPointer(
                location,
                attribute.size,
                when (attribute.type) {
                    VertexLayout.Type.Float -> GL.FLOAT
                    VertexLayout.Type.NormalizedByte -> GL.UNSIGNED_BYTE
                },
                attribute.type == VertexLayout.Type.NormalizedByte,
                layout.stride,
                layout.offsets[index]
            )

            val divisor = if (attribute.isPerInstance) 1 else 0
            if (attributeDivisors[location] != divisor) {
                gl.vertexAttribDivisor(location, divisor)
                attributeDivisors[location] = divisor
            }
        }
    }

    /**
     * Disables the attributes outside [usedMask]. Attributes left enabled by another layout would
     * read past the end of this draw's buffers.
     */
    private fun disableAttributesExcept(usedMask: Int) {
        for (location in 0 until MAX_ATTRIBUTES) {
            if (enabledAttributes[location] && usedMask and (1 shl location) == 0) {
                gl.disableVertexAttribArray(location)
                enabledAttributes[location] = false
            }
        }
    }

    private fun bindQuadIndices(quadCount: Int) {
        if (quadIndexBuffer == null || !gl.isBuffer(quadIndexBuffer)) {
            quadIndexBuffer = gl.createBuffer()
            quadIndexCapacity = 0
        }

        // The element array binding is part of the vertex array, which is the same for every draw.
        gl.bindBuffer(GL.ELEMENT_ARRAY_BUFFER, quadIndexBuffer)

        if (quadIndexCapacity >= quadCount) {
            return
        }

        val capacity = maxOf(quadCount, quadIndexCapacity * 2, MIN_QUAD_INDEX_CAPACITY)
        val indices = Uint32Array(capacity * 6)
        fillQuadIndices(indices, capacity)

        gl.bufferData(GL.ELEMENT_ARRAY_BUFFER, indices, GL.STATIC_DRAW)
        quadIndexCapacity = capacity
    }

    private companion object {
        const val MAX_ATTRIBUTES = 16
        const val MIN_QUAD_INDEX_CAPACITY = 1024
    }
}

// Two triangles for each quad of four vertices, in JavaScript where typed arrays are fast.
private fun fillQuadIndices(indices: Uint32Array, quadCount: Int): Unit = js("""{
    for (let quad = 0; quad < quadCount; quad++) {
        const first = quad * 4, i = quad * 6;
        indices[i] = first; indices[i + 1] = first + 1; indices[i + 2] = first + 2;
        indices[i + 3] = first; indices[i + 4] = first + 2; indices[i + 5] = first + 3;
    }
}""")

