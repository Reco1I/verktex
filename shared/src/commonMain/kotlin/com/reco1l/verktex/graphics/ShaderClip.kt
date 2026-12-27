package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Vec4

/**
 * A clip the shaders apply to what is drawn under it, see [Renderer.pushClip]: a rectangle with
 * rounded corners in the local space of a component, which the fragments are brought back to with
 * the inverse of the component's transformation. Unlike a scissor it follows rounded corners,
 * rotations and skews, and its edges are antialiased.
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
     * The scrim folded into the draws under this clip, see `lib/scrim.glsl`: a box's premultiplied color and its
     * alpha, all zero for none. It's not part of the clip, it rides along with it to reach the shaders.
     */
    val scrim: Vec4 = Vec4.Zero,
) {

    /**
     * Whether it clips, or only carries a scrim, see [NONE].
     */
    val isClipping: Boolean
        get() = translation.w != 0f

    /**
     * What's left of it where it covers every pixel whole: its scrim alone, or null without one.
     */
    val withoutClipping: ShaderClip?
        get() {
            if (scrimOnly == null && scrim != Vec4.Zero) {
                scrimOnly = ShaderClip(NONE.transform, NONE.translation, NONE.rect, NONE.radii, scrim)
            }
            return scrimOnly
        }

    private var scrimOnly: ShaderClip? = null

    /**
     * This clip with [color] (premultiplied) at [alpha] drawn over what's under it after its own scrim.
     */
    fun withScrim(red: Float, green: Float, blue: Float, alpha: Float): ShaderClip {
        val keep = 1f - alpha
        return ShaderClip(
            transform, translation, rect, radii,
            Vec4(scrim.x * keep + red, scrim.y * keep + green, scrim.z * keep + blue, 1f - (1f - scrim.w) * keep)
        )
    }

    /**
     * The value of a clip uniform of `lib/clip.glsl`, null for other names.
     */
    fun uniform(name: String): Any? = when (name) {
        TRANSFORM -> transform
        TRANSLATION -> translation
        RECT -> rect
        RADII -> radii
        SCRIM -> scrim
        else -> null
    }


    companion object {
        const val TRANSFORM = "uClipTransform"
        const val TRANSLATION = "uClipTranslation"
        const val RECT = "uClipRect"
        const val RADII = "uClipRadii"
        const val SCRIM = "uScrim"

        /**
         * The uniform names of a clip.
         */
        val UNIFORMS = listOf(TRANSFORM, TRANSLATION, RECT, RADII)

        /**
         * The uniforms without a clip: its translation's last component is 0, which the shaders read
         * as no clip.
         */
        val NONE = ShaderClip(
            transform = Vec4(1f, 0f, 0f, 1f),
            translation = Vec4(0f, 0f, 0f, 0f),
            rect = Vec4(0f, 0f, 0f, 0f),
            radii = Vec4(0f, 0f, 0f, 0f),
        )
    }
}
