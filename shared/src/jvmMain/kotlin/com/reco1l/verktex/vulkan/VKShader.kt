package com.reco1l.verktex.vulkan

import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.shaders.GLSL450VulkanTranslator
import com.reco1l.verktex.shaders.GLSL450VulkanTranslator.Stage

/**
 * A shader made from its GLSL ES sources: each stage is translated with [GLSL450VulkanTranslator], which
 * gives its uniform layout, and the translation compiled to SPIR-V by the native library, with glslang,
 * when the shader is made, or read from the [VKShaderCache] when it was compiled before. The layouts and the SPIR-V come from the same translation, so they always
 * match.
 *
 * Uniforms are packed per draw by the renderer, see [VKUniformPacker].
 */
class VKShader internal constructor(
    override val source: Source,
    private val context: VKContext,
) : Shader() {

    val vertexStage = GLSL450VulkanTranslator.translate(source.vertex, Stage.Vertex)
    val fragmentStage = GLSL450VulkanTranslator.translate(source.fragment, Stage.Fragment)

    init {
        GLSL450VulkanTranslator.checkInterface(vertexStage, fragmentStage)

        val range = context.uniformRange
        require(vertexStage.uniformBlockSize <= range && fragmentStage.uniformBlockSize <= range) {
            "A uniform block is larger than the $range bytes a draw can use."
        }
    }

    private val spirvVertex = compile(vertexStage, isVertex = true)
    private val spirvFragment = compile(fragmentStage, isVertex = false)

    /**
     * Whether the fragment stage samples a texture, which needs a texture descriptor bound.
     */
    val usesSamplers: Boolean
        get() = fragmentStage.samplers.isNotEmpty()

    var vertexModule = 0L
        private set

    var fragmentModule = 0L
        private set


    // Uniforms are packed into the frame's ring for each draw instead.
    override fun applyUniforms(uniformSet: UniformSet) = Unit

    override fun onBind() = Unit

    override fun onLoad() {
        vertexModule = VKNative.createShaderModule(context.handle, spirvVertex)
        fragmentModule = VKNative.createShaderModule(context.handle, spirvFragment)

        check(vertexModule != 0L && fragmentModule != 0L) { "Couldn't create the shader modules." }
    }

    private fun compile(stage: GLSL450VulkanTranslator.Result, isVertex: Boolean): ByteArray {
        return try {
            VKShaderCache.spirv(stage.source, isFragment = !isVertex)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("The ${if (isVertex) "vertex" else "fragment"} shader doesn't compile:\n${e.message}${source.describeFiles(isVertex)}", e)
        }
    }

    override fun onUnload() {
        if (vertexModule != 0L) VKNative.destroyShaderModule(context.handle, vertexModule)
        if (fragmentModule != 0L) VKNative.destroyShaderModule(context.handle, fragmentModule)
        vertexModule = 0L
        fragmentModule = 0L
    }
}
