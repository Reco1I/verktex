package com.reco1l.verktex.graphics

import kotlin.concurrent.Volatile

/**
 * Tells the frames that would draw what the window already shows, see [Renderer.skipsRepeatedFrames].
 *
 * Telling them takes going through everything recorded, so while frames keep changing (gameplay, an animation) only a
 * few are compared: it takes some frames more to notice that they stopped changing, never to notice that they did.
 */
internal class FrameRepeat {

    // Of the frame the window shows, 0 when it wasn't taken.
    private var shown = 0L

    private var changes = 0
    private var framesToIgnore = 0

    @Volatile
    private var isInvalidated = false


    /**
     * Has the next frame drawn whatever it is, for when the window may have lost the last one. From any thread.
     */
    fun invalidate() {
        isInvalidated = true
    }

    /**
     * Whether a frame of [commands] over [clearColor] is the one the window shows. When it isn't it has to be drawn.
     */
    fun isRepeated(commands: List<DrawCommand>, clearColor: FloatArray, width: Int, height: Int): Boolean {
        if (isInvalidated) {
            isInvalidated = false
            shown = 0L
            framesToIgnore = 0
        }

        if (framesToIgnore > 0) {
            framesToIgnore--
            return false
        }

        var hash = DrawFingerprint.mix(DrawFingerprint.mix(DrawFingerprint.SEED, width), height)
        for (component in clearColor) hash = DrawFingerprint.mix(hash, component)
        hash = DrawFingerprint.of(commands, hash)

        if (hash != 0L && hash == shown) {
            changes = 0
            return true
        }

        // The first one taken after ignoring some isn't a change, there was nothing to compare it with.
        if (shown != 0L || hash == 0L) changes++
        shown = hash

        if (changes >= CHANGES_IN_A_ROW) {
            changes = CHANGES_IN_A_ROW - 1
            shown = 0L
            framesToIgnore = IGNORED_FRAMES
        }
        return false
    }

    private companion object {
        const val CHANGES_IN_A_ROW = 4
        const val IGNORED_FRAMES = 8
    }
}
