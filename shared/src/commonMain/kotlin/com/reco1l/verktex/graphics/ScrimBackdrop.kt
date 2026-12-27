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
     * A hash of everything [commands] draw with, or 0 when it can't be told, see [DrawFingerprint].
     */
    private fun fingerprint(commands: List<DrawCommand>, fill: Int, width: Int, height: Int): Long {
        // The depth buffer isn't in the picture, and what's over the scrim could test against it.
        for (command in commands) {
            if (command.clearDepth || command.depthState.enabled) return 0L
        }
        return DrawFingerprint.of(commands, DrawFingerprint.mix(DrawFingerprint.mix(DrawFingerprint.mix(DrawFingerprint.SEED, fill), width), height))
    }


    private companion object {
        private const val MIN_COMMANDS = 4
        private const val STABLE_FRAMES = 10
        private const val UNUSED_FRAMES = 120
    }
}
