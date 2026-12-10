package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Vec4

/**
 * A clip the shaders apply to what is drawn under it, see [Renderer.pushClip]: a rectangle with
 * rounded corners in the local space of a component, which the fragments are brought back to with
 * the inverse of the component's transformation. Unlike a scissor it follows rounded corners,
 * rotations and skews, and its edges are antialiased.
 *
 * A clip may fade its content out towards its edges ([fadeEdges], see [Renderer.pushClip]). The fade
 * outlives the clip it was pushed with: the clips pushed inside it keep it ([fadeTransform],
 * [fadeTranslation], [fadeRect]), so a component clipped inside a faded one still fades with it.
 *
 * The built-in shaders apply it with `lib/clip.glsl`, from the uniforms [uniform] returns. A clip is
 * immutable, a draw command keeps it until the frame is executed, and two commands with the same
 * clip instance can be merged.
 */
class ShaderClip(

    /**
     * The matrix from the scene to the clip's local space, as its a, b, c and d.
     */
    val transform: Vec4,

    /**
     * The translation of the matrix from the scene to the clip's local space, the height of the
     * framebuffer when its origin is at the bottom left (0 otherwise), and 1.
     */
    val translation: Vec4,

    /**
     * The clipped rectangle in local space, as x, y, width and height.
     */
    val rect: Vec4,

    /**
     * The radius of the top left, top right, bottom right and bottom left corners, in local space.
     */
    val radii: Vec4,

    /**
     * The matrix from the scene to the local space of the fade, as [transform].
     */
    val fadeTransform: Vec4 = transform,

    /**
     * The translation of the matrix from the scene to the local space of the fade, as [translation],
     * its last component 1 when there's a fade and 0 otherwise.
     */
    val fadeTranslation: Vec4 = Vec4(translation.x, translation.y, translation.z, 0f),

    /**
     * The faded rectangle in the local space of the fade, as x, y, width and height.
     */
    val fadeRect: Vec4 = rect,

    /**
     * How far from the left, top, right and bottom edges of [fadeRect] the content fades out, in the
     * local space of the fade. 0 doesn't fade that edge.
     */
    val fadeEdges: Vec4 = Vec4(0f, 0f, 0f, 0f),
) {

    /**
     * Whether this clip fades its content, its own fade or one it was pushed inside of.
     */
    val isFaded: Boolean
        get() = fadeTranslation.w > 0.5f

    /**
     * The value of a clip uniform of `lib/clip.glsl`, null for other names.
     */
    fun uniform(name: String): Any? = when (name) {
        TRANSFORM -> transform
        TRANSLATION -> translation
        RECT -> rect
        RADII -> radii
        FADE_TRANSFORM -> fadeTransform
        FADE_TRANSLATION -> fadeTranslation
        FADE_RECT -> fadeRect
        FADE_EDGES -> fadeEdges
        else -> null
    }


    companion object {
        const val TRANSFORM = "uClipTransform"
        const val TRANSLATION = "uClipTranslation"
        const val RECT = "uClipRect"
        const val RADII = "uClipRadii"
        const val FADE_TRANSFORM = "uClipFadeTransform"
        const val FADE_TRANSLATION = "uClipFadeTranslation"
        const val FADE_RECT = "uClipFadeRect"
        const val FADE_EDGES = "uClipFadeEdges"

        /**
         * The uniform names of a clip.
         */
        val UNIFORMS = listOf(TRANSFORM, TRANSLATION, RECT, RADII, FADE_TRANSFORM, FADE_TRANSLATION, FADE_RECT, FADE_EDGES)

        /**
         * The uniforms without a clip: its translation's last component is 0, which the shaders read
         * as no clip, and likewise its fade's.
         */
        val NONE = ShaderClip(
            transform = Vec4(1f, 0f, 0f, 1f),
            translation = Vec4(0f, 0f, 0f, 0f),
            rect = Vec4(0f, 0f, 0f, 0f),
            radii = Vec4(0f, 0f, 0f, 0f),
        )
    }
}
