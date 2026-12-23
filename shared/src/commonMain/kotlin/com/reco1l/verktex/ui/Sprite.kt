package com.reco1l.verktex.ui

import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container


inline fun Container.sprite(builder: Sprite.() -> Unit): Sprite {
    return Sprite().apply(builder).also(::plusAssign)
}

/**
 * Sprite that allows to change texture once created.
 *
 * It has the size of its [texture] unless given another, and is measured again as another image takes its place.
 */
open class Sprite(texture: TextureReference? = null) : Canvas() {

    /**
     * Whether the texture should be flipped horizontally.
     */
    var flippedHorizontal = false

    /**
     * Whether the texture should be flipped vertically.
     */
    var flippedVertical = false

    /**
     * What the sprite draws.
     */
    var texture: TextureReference? = texture
        set(value) {
            if (field === value) return
            field = value
            refresh()
        }

    // Where the image was last seen, the one the sprite is measured and drawn with.
    private var region: Texture.Region? = texture?.region

    /**
     * The scale type of the sprite.
     */
    var scaleType: ScaleType = ScaleType.Fit


    /**
     * The alignment of the texture.
     *
     * If the scale type is [ScaleType.Stretch] it will not take effect.
     */
    var gravity: Vec2 = Anchor.Center


    /**
     * Takes the region the image is in now, measuring the sprite again if its size changed.
     */
    private fun refresh() {
        val current = texture?.region
        val previous = region

        if (current === previous) return
        region = current

        if (current?.displayWidth != previous?.displayWidth || current?.displayHeight != previous?.displayHeight) {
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

        val textureSize = region?.let {
            Vec2(
                x = it.displayWidth,
                y = it.displayHeight
            )
        } ?: Vec2.Zero

        return parentConstraints.constrain(textureSize)
    }

    // The rectangle and texture coordinates the image is drawn with, see ScaleType.place.
    private val drawn = FloatArray(8)

    override fun onDraw(renderer: Renderer) {

        // The image may have moved since this sprite was updated this frame.
        refresh()

        val region = region ?: return
        val p = drawn

        if (!scaleType.place(region, bounds.width, bounds.height, gravity, flippedHorizontal, flippedVertical, p)) {
            return
        }

        renderer.drawTexture(region, p[0], p[1], p[2], p[3], color = color, uv = Vec4(p[4], p[5], p[6], p[7]))
    }


    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Sprite") {
            val region = region
            if (region != null) {
                add("Region", "${region.x.toInt()}, ${region.y.toInt()}  ${region.width.toInt()}x${region.height.toInt()}")
                add("Density", region.density)
                add("Atlas", "${region.texture.width.toInt()}x${region.texture.height.toInt()}")
            }
            add("Scale type", scaleType)
            anchor("Gravity", gravity)
        }
    }

    override fun collectDrawnTextures(out: MutableCollection<Texture>) {
        super.collectDrawnTextures(out)
        region?.let { out += it.texture }
    }
}

