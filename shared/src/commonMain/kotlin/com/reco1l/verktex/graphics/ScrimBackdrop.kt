package com.reco1l.verktex.graphics

/**
 * A picture of what's under a scrim folded over the whole window (see [Renderer]'s `foldScrim`), drawn in its place
 * while it stays the same: under a menu or a dialog there's usually a whole screen nothing moves in, which would
 * otherwise be drawn again every frame, all of it, to be seen dimmed.
 *
 * What's under is recorded every frame as always and compared with the last one by its [fingerprint], so it's drawn
 * again from the first frame anything in it changes.
 */
internal class ScrimBackdrop {

    enum class Step {
        /** What's under has to be drawn. */
        Draw,

        /** What's under has to be drawn, and captured into [texture] once the scrim is folded in it. */
        Capture,

        /** [texture] has it, scrim included. */
        Reuse
    }

    /**
     * The picture, of the size of the window.
     */
    var texture: Texture? = null
        private set

    private var lastFingerprint = 0L
    private var stableFrames = 0
    private var isCaptured = false

    // The last frame a scrim was folded in, the picture is freed a while after.
    private var lastFrameIndex = 0L


    /**
     * Whether [commands] are worth a picture: a few cost as much as drawing it, e.g. a background alone under its
     * own dim.
     */
    fun isWorth(commands: List<DrawCommand>): Boolean = commands.size >= MIN_COMMANDS

    /**
     * What to do this frame with [commands], what was recorded under a scrim of the packed color [fill].
     */
    fun next(renderer: Renderer, commands: List<DrawCommand>, fill: Int, width: Int, height: Int): Step {
        lastFrameIndex = renderer.frameIndex

        val fingerprint = fingerprint(commands, fill, width, height)

        if (fingerprint == 0L || fingerprint != lastFingerprint) {
            lastFingerprint = fingerprint
            stableFrames = 0
            isCaptured = false
            return Step.Draw
        }

        // A context loss empties the texture.
        if (isCaptured && texture?.state == GPUResource.State.Loaded) {
            return Step.Reuse
        }

        // Capturing costs about as much as drawing it once more: not worth it for what changes every few frames.
        if (++stableFrames < STABLE_FRAMES) {
            return Step.Draw
        }

        val current = texture
        if (current == null || current.width != width.toFloat() || current.height != height.toFloat()) {
            release(renderer)
            texture = renderer.createTexture(width.toFloat(), height.toFloat())
        }
        isCaptured = true
        return Step.Capture
    }

    /**
     * Frees the picture once no scrim was folded for a while: it takes a few megabytes.
     */
    fun releaseIfUnused(renderer: Renderer) {
        if (texture != null && renderer.frameIndex - lastFrameIndex > UNUSED_FRAMES) {
            release(renderer)
        }
    }

    private fun release(renderer: Renderer) {
        val current = texture ?: return
        texture = null
        isCaptured = false
        stableFrames = 0
        current.dispose()
        renderer.unregisterResource(current)
    }

    /**
     * A hash of everything [commands] draw with, or 0 when it can't be told from them: a video's frames, or pixels
     * still to be uploaded to a texture.
     */
    private fun fingerprint(commands: List<DrawCommand>, fill: Int, width: Int, height: Int): Long {
        var hash = mix(mix(mix(SEED, fill), width), height)

        for (command in commands) {
            // The depth buffer isn't in the picture, and what's over the scrim could test against it.
            if (command.clearDepth || command.depthState.enabled) return 0L

            val texture = command.texture
            if (texture != null) {
                if (texture.isExternal || texture.hasPendingUploads) return 0L
                hash = mix(mix(hash, texture.hashCode()), texture.contentVersion)
            }

            hash = mix(hash, command.shader.hashCode())
            hash = mix(hash, command.blendMode.hashCode())
            hash = mix(hash, command.scissor.hashCode())
            hash = mix(hash, command.vertexLayout.hashCode())
            hash = mix(hash, command.instanceLayout.hashCode())
            hash = mix(mix(mix(hash, command.instanceCount), command.firstVertex), command.vertexCount)

            for ((name, value) in command.uniformSet.entries) {
                hash = mix(hash, name.hashCode())
                // An array is kept by reference, its values are what's drawn with.
                hash = mix(hash, if (value is FloatArray) value.contentHashCode() else value.hashCode())
            }

            command.clip?.let {
                hash = mix(mix(hash, it.transform.hashCode()), it.translation.hashCode())
                hash = mix(mix(mix(hash, it.rect.hashCode()), it.radii.hashCode()), it.scrim.hashCode())
            }

            hash = mix(hash, command.buffer)
            hash = mix(hash, command.instanceBuffer)
        }
        return if (hash == 0L) 1L else hash
    }

    private fun mix(hash: Long, buffer: Buffer?): Long {
        if (buffer == null) return mix(hash, 0)

        val words = buffer.words
        val count = buffer.wordCount
        var result = mix(hash, count)
        for (i in 0 until count) {
            result = (result xor words[i].toLong()) * PRIME
        }
        return result xor (result ushr 32)
    }

    private fun mix(hash: Long, value: Int): Long {
        val result = (hash xor value.toLong()) * PRIME
        return result xor (result ushr 32)
    }


    private companion object {
        private const val SEED = -3750763034362895579L
        private const val PRIME = -7046029254386353131L

        private const val MIN_COMMANDS = 4
        private const val STABLE_FRAMES = 10
        private const val UNUSED_FRAMES = 120
    }
}
