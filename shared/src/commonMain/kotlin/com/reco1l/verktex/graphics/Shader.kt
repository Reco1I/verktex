package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4

/**
 * Represents a shader program that can be used for rendering graphics.
 */
abstract class Shader : GPUResource() {

    /**
     * The source code of the shader program, including the vertex and fragment shader code.
     */
    abstract val source: Source

    /**
     * Whether the fragment shader passes its output through `applyScrim` (`lib/scrim.glsl`), as the built-in
     * ones do: only then can the renderer fold a scrim drawn over this shader's draws into them.
     */
    internal val appliesScrim: Boolean by lazy {
        // Its definition and a call: a shader importing lib/clip.glsl alone has the definition.
        val source = source.fragment
        val first = source.indexOf("applyScrim(")
        first >= 0 && source.indexOf("applyScrim(", first + 1) >= 0
    }


    /**
     * This shader without the clip, and without the clip nor the scrim, null when it has none. See [variantFor].
     */
    internal var withoutClip: Shader? = null
    internal var plain: Shader? = null

    /**
     * The shader to draw with under [clip] instead of this one: a variant without the code of what the draw doesn't
     * use. Most draws have no clip, and the code they don't run still costs them: a GPU gives each pixel the registers
     * of the whole shader, so fewer are drawn at once.
     *
     * It's this one, which draws the same, until the variant is loaded, see [loadNextVariant].
     */
    fun variantFor(clip: ShaderClip?): Shader {
        val variant = when {
            clip == null -> plain
            !clip.isClipping -> withoutClip
            else -> null
        }
        return if (variant != null && variant.state == State.Loaded) variant else this
    }

    /**
     * Loads one of the variants that aren't, if this shader was already used. Returns false when there was none to load.
     */
    internal fun loadNextVariant(): Boolean {
        if (state != State.Loaded) return false
        val variant = plain?.takeIf { it.state != State.Loaded } ?: withoutClip?.takeIf { it.state != State.Loaded } ?: return false
        variant.load()
        return true
    }


    /**
     * Applies the given [uniformSet] to the shader program, setting the values of the uniform variables.
     */
    abstract fun applyUniforms(uniformSet: UniformSet)


    /**
     * Represents the source code of a shader program, including the vertex and fragment shader code.
     *
     * The sources are GLSL ES 3.00, which each backend translates for its API: Vulkan translates them
     * with `GLSL450VulkanTranslator`, which gives their uniform layout too, and compiles the result to
     * SPIR-V with glslang.
     *
     * Sources loaded with [com.reco1l.verktex.Provider.createShaderSource] have their `#import`s
     * expanded (see `ShaderImports` and `docs/shaders.md`), sources built from strings are used as they
     * are.
     */
    class Source(
        /**
         * The source code of the vertex shader.
         */
        val vertex: String,

        /**
         * The source code of the fragment shader.
         */
        val fragment: String,

        /**
         * The files [vertex] was expanded from, indexed by the source string number of its `#line`
         * directives: the shader, then the files it imports. Empty for sources built from strings.
         */
        val vertexFiles: List<String> = emptyList(),

        /**
         * The files [fragment] was expanded from, see [vertexFiles].
         */
        val fragmentFiles: List<String> = emptyList(),
    ) {

        /**
         * This source with the given names defined in its fragment shader, for the preprocessor.
         */
        internal fun defining(vararg names: String): Source {
            val versionEnd = fragment.indexOf('\n', fragment.indexOf("#version")) + 1
            val defines = names.joinToString("") { "#define $it\n" }
            // Errors keep pointing to the lines of the file.
            val line = fragment.take(versionEnd).count { it == '\n' } + 1

            return Source(
                vertex,
                fragment.take(versionEnd) + defines + "#line $line 0\n" + fragment.drop(versionEnd),
                vertexFiles,
                fragmentFiles,
            )
        }

        /**
         * Describes the files of a stage for a compile error, whose lines are prefixed with the source
         * string number, e.g. "0:12" or "1:12" depending on the driver. Empty without imports.
         */
        fun describeFiles(isVertex: Boolean): String {
            val files = if (isVertex) vertexFiles else fragmentFiles
            if (files.size <= 1) return ""
            return "\nSource strings: " + files.withIndex().joinToString { (index, file) -> "$index = $file" }
        }
    }

    /**
     * Represents a set of uniform variables that can be applied to a shader program.
     */
    data class UniformSet(
        /**
         * A map of uniform variable names to their corresponding values. The values can be of any data
         * type that is supported by the using shader program.
         */
        val entries: MutableMap<String, Any> = mutableMapOf()
    ) {

        operator fun set(name: String, value: Int): UniformSet {
            entries[name] = value
            return this
        }

        operator fun set(name: String, value: Float): UniformSet {
            entries[name] = value
            return this
        }

        operator fun set(name: String, value: Vec4): UniformSet {
            entries[name] = value
            return this
        }

        operator fun set(name: String, value: Vec2): UniformSet {
            entries[name] = value
            return this
        }

        operator fun set(name: String, value: Color4): UniformSet {
            entries[name] = value
            return this
        }

        /**
         * Sets a vector (2 to 4 floats) or a column-major 4x4 matrix (16 floats). The array is kept
         * by reference, so its values are read when the draw runs.
         */
        operator fun set(name: String, value: FloatArray): UniformSet {
            entries[name] = value
            return this
        }

    }
}

