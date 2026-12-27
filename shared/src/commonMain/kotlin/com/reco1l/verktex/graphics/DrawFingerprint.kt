package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4

/**
 * Hashes of everything draw commands draw with, to tell whether they'd draw what was drawn before.
 */
internal object DrawFingerprint {

    const val SEED = -3750763034362895579L
    private const val PRIME = -7046029254386353131L


    /**
     * [hash] with [commands] mixed in, or 0 when what they draw can't be told from them: a video's frames, something not
     * loaded yet, pixels still to be uploaded to a texture, or a texture drawn with before being drawn into, which has what
     * an earlier frame left.
     */
    fun of(commands: List<DrawCommand>, hash: Long): Long {
        var result = hash

        for (index in commands.indices) {
            val command = commands[index]

            val texture = command.texture
            if (texture != null) {
                if (texture.isExternal || texture.state != GPUResource.State.Loaded || texture.hasPendingUploads) return 0L
            }

            val written = command.captureTexture ?: command.target
            if (written != null) {
                if (written.state != GPUResource.State.Loaded || isReadBeforeWritten(commands, index, written)) return 0L
                result = mix(result, written.hashCode())
            }
            result = ofState(command, result)
            result = mix(result, command.buffer?.contentHash() ?: 0L)
        }
        return if (result == 0L) 1L else result
    }

    /**
     * [hash] with everything [command] draws with mixed in but the vertices of its buffer, never 0.
     */
    fun ofState(command: DrawCommand, hash: Long): Long {
        var result = hash
        val texture = command.texture
        if (texture != null) result = mix(mix(result, texture.hashCode()), texture.contentVersion)

        result = mix(result, (if (command.clearDepth) 1 else 0) or (if (command.captureTexture != null) 2 else 0) or (if (command.isQuads) 4 else 0))

        result = mix(result, command.shader.hashCode())
        result = mix(result, command.blendMode.hashCode())
        result = mix(result, command.depthState.hashCode())
        result = mix(result, command.scissor)
        result = mix(result, command.vertexLayout.hashCode())
        result = mix(result, command.instanceLayout.hashCode())
        result = mix(mix(mix(result, command.instanceCount), command.firstVertex), command.vertexCount)

        for ((name, value) in command.uniformSet.entries) {
            result = mixUniform(mix(result, name.hashCode()), value)
        }

        val clip = command.clip
        if (clip == null) {
            result = mix(result, 0)
        } else {
            result = mix(mix(mix(result, clip.transform), clip.translation), clip.rect)
            result = mix(mix(result, clip.radii), clip.scrim)
        }
        result = mix(result, command.instanceBuffer?.contentHash() ?: 0L)
        return if (result == 0L) 1L else result
    }

    // Whether a command before the one at index draws with the texture it's the first to draw into.
    private fun isReadBeforeWritten(commands: List<DrawCommand>, index: Int, texture: Texture): Boolean {
        for (i in 0..index) {
            val command = commands[i]
            if (command.texture === texture) return true
            if (command.captureTexture === texture || command.target === texture) return false
        }
        return false
    }

    /**
     * A hash of the first [count] of [words].
     */
    fun of(words: IntArray, count: Int): Long {
        var result = mix(SEED, count)
        var i = 0
        while (i + 1 < count) {
            result = mix(result, (words[i].toLong() and 0xFFFFFFFFL) or (words[i + 1].toLong() shl 32))
            i += 2
        }
        return if (i < count) mix(result, words[i]) else result
    }

    fun mix(hash: Long, value: Int): Long = mix(hash, value.toLong())

    // Each step is reversible, so a hash only loses what doesn't fit in its 64 bits.
    private fun mix(hash: Long, value: Long): Long {
        val result = (hash xor value) * PRIME
        return result xor (result ushr 32)
    }

    fun mix(hash: Long, value: Float): Long = mix(hash, value.toRawBits())

    // Component by component: the hash code of two vectors is the same when two signs are flipped, as in a rotation.
    private fun mix(hash: Long, value: Vec4?): Long =
        if (value == null) mix(hash, 0) else mix(mix(mix(mix(hash, value.x), value.y), value.z), value.w)

    private fun mixUniform(hash: Long, value: Any): Long = when (value) {
        is Vec4 -> mix(hash, value)
        is Vec2 -> mix(mix(hash, value.x), value.y)
        is Color4 -> mix(mix(mix(mix(hash, value.red), value.green), value.blue), value.alpha)
        // Arrays are kept by reference, their values are what's drawn with.
        is FloatArray -> value.fold(hash) { result, float -> mix(result, float) }
        is IntArray -> value.fold(hash) { result, int -> mix(result, int) }
        else -> mix(hash, value.hashCode())
    }
}
