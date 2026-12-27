package com.reco1l.verktex

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.shaders.GLSL450VulkanTranslator
import com.reco1l.verktex.shaders.GLSL450VulkanTranslator.Stage
import com.reco1l.verktex.shaders.expandShaderImports
import com.reco1l.verktex.vulkan.VKNative
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Every built-in shader translates for Vulkan and compiles to SPIR-V, and the stages of each program
 * link: Vulkan matches varyings by location, which the translator assigns in declaration order. The
 * compilation is what the build checked when it compiled them, it's skipped where the native library
 * wasn't built.
 */
class BuiltInShadersVulkanTest {

    private fun translate(path: String, stage: Stage, vararg defines: String): GLSL450VulkanTranslator.Result {
        val source = expandShaderImports(File("assets/shaders"), File("assets", path)).source
        return GLSL450VulkanTranslator.translate(if (defines.isEmpty()) source else Shader.Source("", source).defining(*defines).fragment, stage)
    }

    // The defines of the variants of a fragment shader, see Shader.variantFor.
    private val variants = listOf(emptyArray(), arrayOf("NO_CLIP"), arrayOf("NO_CLIP", "NO_SCRIM"))

    @Test
    fun everyProgramTranslatesAndLinks() {
        assertTrue(BuiltIn.Shaders.Programs.isNotEmpty())

        for (program in BuiltIn.Shaders.Programs) {
            val vertex = translate(program.vertexPath, Stage.Vertex)
            val fragment = translate(program.fragmentPath, Stage.Fragment)

            GLSL450VulkanTranslator.checkInterface(vertex, fragment)
        }
    }

    @Test
    fun everyShaderCompilesToSpirv() {
        val loaded = runCatching { VKNative.ensureLoaded() }.onFailure { println("Skipped, the Vulkan library can't be loaded: $it") }
        assumeTrue(loaded.isSuccess)

        val errors = BuiltIn.Shaders.Programs.flatMap { listOf(it.vertexPath to Stage.Vertex, it.fragmentPath to Stage.Fragment) }
            .distinct()
            .flatMap { (path, stage) -> (if (stage == Stage.Fragment) variants else variants.take(1)).map { Triple(path, stage, it) } }
            .mapNotNull { (path, stage, defines) ->
                try {
                    val spirv = VKNative.compileShader(translate(path, stage, *defines).source, isFragment = stage == Stage.Fragment)
                    assertTrue("$path compiled to nothing", spirv.size > 20)
                    null
                } catch (e: IllegalArgumentException) {
                    "$path: ${e.message}"
                }
            }

        if (errors.isNotEmpty()) fail(errors.joinToString("\n\n"))
    }

    @Test
    fun onlyTheVideoShaderSamplesAnExternalTexture() {
        val external = BuiltIn.Shaders.Programs
            .filter { program -> translate(program.fragmentPath, Stage.Fragment).samplers.any { it.isExternal } }
            .map { it.fragmentPath }

        assertEquals(listOf("shaders/video.frag"), external)
    }
}
