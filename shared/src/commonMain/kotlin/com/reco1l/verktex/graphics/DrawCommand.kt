package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Vec4

/**
 * Represents a draw command that encapsulates the necessary information for rendering a
 * graphical object.
 */
data class DrawCommand(
    /**
     * The graphics buffer containing the vertex data to be rendered.
     */
    val buffer: Buffer? = null,

    /**
     * The shader program to be used for rendering the object.
     */
    val shader: Shader? = null,

    /**
     * The texture to be applied to the object during rendering.
     */
    val texture: Texture? = null,

    /**
     * The scissor rectangle defining the area of the screen where rendering is allowed.
     */
    val scissor: Vec4? = null,

    /**
     * The blend mode to be used for rendering the object, determining how it blends with the background.
     */
    val blendMode: BlendMode = BlendMode.Alpha,

    /**
     * The depth state to be used for rendering the object, controlling how it interacts with
     * the depth buffer. The renderer changes it before executing a command it tests against the frame's occluders,
     * see [Renderer.cullsOccluded].
     */
    var depthState: DepthState = DepthState.Default,

    /**
     * The set of uniform variables to be passed to the shader program during rendering.
     */
    val uniformSet: Shader.UniformSet = NO_UNIFORMS,

    /**
     * Whether this command clears the depth buffer instead of drawing. A clear command carries no
     * buffer or shader and is never merged with other commands. Only the [scissor] is cleared when it has one.
     */
    val clearDepth: Boolean = false,

    /**
     * How the data of [buffer] maps to the attributes of the shader.
     */
    val vertexLayout: VertexLayout = VertexLayout.Default,

    /**
     * The per-instance data of an instanced draw, which is never merged with other commands.
     */
    val instanceBuffer: Buffer? = null,

    /**
     * How the data of [instanceBuffer] maps to the attributes of the shader.
     */
    val instanceLayout: VertexLayout? = null,

    /**
     * The number of instances to draw, only used with an [instanceBuffer].
     */
    val instanceCount: Int = 0,

    /**
     * Whether [buffer] holds quads of four vertices (top left, top right, bottom right, bottom
     * left), drawn as two triangles each through a shared index buffer instead of six vertices.
     */
    val isQuads: Boolean = false,

    /**
     * When set, this command copies what was drawn so far into the texture instead of drawing.
     * Like a depth clear, it carries no buffer or shader and is never merged with other commands.
     */
    val captureTexture: Texture? = null,

    /**
     * The first vertex of [buffer] drawn.
     */
    val firstVertex: Int = 0,

    /**
     * The number of vertices of [buffer] drawn from [firstVertex], or -1 for all of them. A command
     * drawing a range is never merged with other commands.
     */
    val vertexCount: Int = -1,

    /**
     * The clip the shaders apply, see [Renderer.pushClip], null for none. Its uniforms are used for
     * the names [uniformSet] doesn't set.
     */
    var clip: ShaderClip? = null,

    /**
     * The texture drawn into instead of the window, null for the window, see [Renderer.supportsRenderTargets]. It's
     * cleared as consecutive commands start drawing into it, and has the orientation of a captured one.
     */
    val target: Texture? = null,

    /**
     * The depth of every fragment, from 0 (the nearest) to 1, whatever the shader gives, or negative to take the
     * shader's.
     */
    var depth: Float = -1f,

    /**
     * Whether only the depth buffer is written, leaving the colors as they are.
     */
    val isDepthOnly: Boolean = false,
) {

    /**
     * The shader the command is executed with, the cheapest variant of [shader] that draws it: see [Shader.variantFor].
     */
    val executedShader: Shader?
        get() = shader?.variantFor(clip)

    /**
     * The number of vertices this command draws from [firstVertex].
     */
    fun drawnVertexCount(): Int {
        if (vertexCount >= 0) {
            return vertexCount
        }
        val buffer = buffer ?: return 0
        return buffer.position / vertexLayout.stride - firstVertex
    }

    /**
     * Whether a draw with the given state can be appended to this command instead of starting a new one.
     */
    fun canReuse(
        shader: Shader?,
        texture: Texture?,
        scissor: Vec4?,
        blendMode: BlendMode,
        depthState: DepthState,
        uniformSet: Shader.UniformSet,
        vertexLayout: VertexLayout = VertexLayout.Default,
        isQuads: Boolean = false,
        clip: ShaderClip? = null,
        target: Texture? = null,
    ): Boolean {
        return !clearDepth &&
                captureTexture == null &&
                vertexCount < 0 &&
                firstVertex == 0 &&
                this.isQuads == isQuads &&
                instanceBuffer == null &&
                this.vertexLayout === vertexLayout &&
                this.shader == shader &&
                this.uniformSet == uniformSet &&
                this.texture == texture &&
                this.blendMode == blendMode &&
                this.depthState == depthState &&
                this.scissor == scissor &&
                // By identity, each push is a new clip.
                this.clip === clip &&
                this.target === target
    }

    companion object {
        // The uniforms of commands that have none, which never change.
        private val NO_UNIFORMS = Shader.UniformSet()
    }
}
