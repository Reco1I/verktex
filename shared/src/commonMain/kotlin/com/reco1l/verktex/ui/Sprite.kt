package com.reco1l.verktex.ui

import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.reference
import com.reco1l.verktex.texture.storedTexture
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container


inline fun Container.sprite(builder: Sprite.() -> Unit): Sprite {
    return Sprite().apply(builder).also(::plusAssign)
}

/**
 * Sprite that allows to change texture once created.
 *
 * Its [texture] can be a region given directly or one stored in [com.reco1l.verktex.texture.Textures]
 * under a key ([storedTexture]), which the sprite follows as it's replaced.
 */
open class Sprite(texture: TextureReference? = null) : Canvas() {

    constructor(region: Texture.Region?) : this(region?.reference)

    /**
     * Whether the texture should be flipped horizontally.
     */
    var flippedHorizontal = false

    /**
     * Whether the texture should be flipped vertically.
     */
    var flippedVertical = false

    /**
     * The texture of the sprite.
     */
    var texture: TextureReference? = texture
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    // The region the texture resolved to, the one the sprite is measured and drawn with.
    private var resolvedRegion: Texture.Region? = texture?.resolve()

    /**
     * The texture region the sprite draws. Setting it is a shorthand for setting [texture] to the
     * region itself.
     */
    var textureRegion: Texture.Region?
        get() = texture?.resolve()
        set(value) {
            texture = value?.reference
        }

    /**
     * The scale type of the sprite.
     */
    var scaleType: ScaleType = ScaleType.Fit

    /**
     * A color mixed over the texture by its alpha, see [Renderer.drawTexture]: over an opaque texture, the
     * same as a box of that color over the sprite, at the cost of none.
     */
    var overlay: Color4 = Color4.Transparent

    /**
     * The alignment of the texture.
     *
     * If the scale type is [ScaleType.Stretch] it will not take effect.
     */
    var gravity: Vec2 = Anchor.Center


    /**
     * Resolves the texture again, measuring the sprite again if its region changed.
     */
    private fun refresh() {
        val region = texture?.resolve()

        if (region !== resolvedRegion) {
            resolvedRegion = region
            invalidateMeasure()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        refresh()
        super.onUpdate(clock)
    }

    override fun onMeasure(
        parentConstraints: LayoutConstraints,
        contentConstraints: LayoutConstraints
    ): Vec2 {
        refresh()

        val textureSize = resolvedRegion?.let { region ->
            Vec2(
                x = region.displayWidth,
                y = region.displayHeight
            )
        } ?: Vec2.Zero

        return parentConstraints.constrain(textureSize)
    }

    // The rectangle and texture coordinates the region is drawn with, see ScaleType.place.
    private val placement = FloatArray(8)

    override fun onDraw(renderer: Renderer) {

        // A region replaced after this sprite was updated this frame is released, never draw it.
        refresh()

        val region = resolvedRegion ?: return
        val p = placement

        if (!scaleType.place(region, bounds.width, bounds.height, gravity, flippedHorizontal, flippedVertical, p)) {
            return
        }

        renderer.drawTexture(region.texture, region, p[0], p[1], p[2], p[3], color = color, uv = Vec4(p[4], p[5], p[6], p[7]), overlay = overlay)
    }


    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Sprite") {
            add("Texture", texture)
            val region = resolvedRegion
            if (region != null) {
                add("Region", "${region.x.toInt()}, ${region.y.toInt()}  ${region.width.toInt()}x${region.height.toInt()}")
                add("Density", region.density)
                add("Atlas", "${region.texture.width.toInt()}x${region.texture.height.toInt()}")
                add("Released", region.isReleased)
            }
            add("Scale type", scaleType)
            anchor("Gravity", gravity)
        }
    }

    override fun collectDrawnTextures(out: MutableCollection<Texture>) {
        super.collectDrawnTextures(out)
        resolvedRegion?.let { out += it.texture }
    }
}

