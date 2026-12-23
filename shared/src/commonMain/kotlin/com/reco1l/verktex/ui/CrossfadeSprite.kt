package com.reco1l.verktex.ui

import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.ui.container.Container

inline fun Container.crossfadeSprite(builder: CrossfadeSprite.() -> Unit): CrossfadeSprite {
    return CrossfadeSprite().apply(builder).also(::plusAssign)
}

/**
 * A sprite that fades between textures instead of swapping them, e.g. for backgrounds.
 *
 * It alternates between two sprites on each [crossfadeTo], the one showing the previous texture
 * keeps it until the fade ends. Loading a texture under a key changes what every sprite drawing that key's region shows,
 * the one fading out as well, so textures loaded under a key should alternate between two keys.
 */
open class CrossfadeSprite : Container() {

    private val sprites = Array(2) { index ->
        Sprite().apply {
            width = fill()
            height = fill()
            alpha = if (index == 0) 1f else 0f
        }
    }

    // The sprite showing the current texture.
    private var frontIndex = 0


    /**
     * How long a fade takes, in seconds.
     */
    var crossfadeDuration = 0.5f

    /**
     * How the textures are scaled to the bounds, see [Sprite.scaleType].
     */
    var scaleType: ScaleType
        get() = sprites[0].scaleType
        set(value) = sprites.forEach { it.scaleType = value }

    /**
     * The texture shown, or being faded to. Setting it fades to it in [crossfadeDuration].
     */
    var texture: TextureReference?
        get() = sprites[frontIndex].texture
        set(value) = crossfadeTo(value)


    init {
        sprites.forEach { +it }
    }


    /**
     * Fades from the texture shown to [texture] in [duration] seconds, zero to swap them.
     */
    fun crossfadeTo(texture: TextureReference?, duration: Float = crossfadeDuration) {
        val backIndex = 1 - frontIndex
        val front = sprites[frontIndex]
        val back = sprites[backIndex]

        // A fade still running is finished at once.
        front.clearTransforms()
        back.clearTransforms()

        back.texture = texture

        // The second sprite is drawn above the first one, so it fades in over it or out from it.
        // Once it's covered, the old one is hidden: an alpha given to this container is multiplied into each
        // sprite, so it would show through the new one, and it would be drawn for nothing.
        if (backIndex == 1) {
            front.alpha = 1f
            back.alpha = 0f
            back.fadeIn(duration).after { front.alpha = 0f }
        } else {
            back.alpha = 1f
            front.alpha = 1f
            front.fadeOut(duration)
        }

        frontIndex = backIndex
    }
}
