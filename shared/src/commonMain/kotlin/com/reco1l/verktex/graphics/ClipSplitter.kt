package com.reco1l.verktex.graphics

import com.reco1l.verktex.data.Vec4
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Draws commands under a rounded clip (see [Renderer.pushClip]) without it wherever it covers every pixel whole: between
 * its corners, most of it. A command that is all there is drawn once by the variant of its shader without the clip, and a
 * large one that also reaches the corners is drawn in pieces, each in a scissor of its own: the middle without the clip and
 * what's around it with it. The pieces don't share pixels, so it's the same as drawing it once.
 */
internal class ClipSplitter {

    // The pixels of the scissor, and those of it where the clip covers everything: left, top, right and bottom.
    private val scissorPixels = IntArray(4)
    private val covered = IntArray(4)

    // The same from top to bottom, between the corners of each side.
    private val coveredColumns = IntArray(4)

    // What they were last computed for, consecutive commands mostly share it.
    private var lastClip: ShaderClip? = null
    private var lastScissor: Vec4? = null
    private var isCovering = false

    // The pixels a command may draw.
    private val bounds = IntArray(4)


    /**
     * Forgets the clip of the last command, to be called once the frame was drawn.
     */
    fun clear() {
        lastClip = null
        lastScissor = null
    }

    /**
     * Calls [draw] with [command], or with the pieces it's split into, in a window of the given size.
     */
    fun draw(command: DrawCommand, origin: FramebufferOrigin, windowWidth: Int, windowHeight: Int, draw: (DrawCommand) -> Unit) {
        val clip = command.clip
        val scissor = command.scissor
        val shader = command.shader

        // Without the variant (it isn't loaded yet, or the shader has none) the pieces would cost the same.
        if (clip == null || !clip.isClipping || scissor == null || shader == null || command.target != null ||
            shader.variantFor(clip.withoutClipping) === shader || !findCovered(clip, scissor, origin, windowHeight)) {
            draw(command)
            return
        }

        findBounds(command)
        val bounds = bounds
        val covered = covered

        if (bounds[0] >= covered[0] && bounds[1] >= covered[1] && bounds[2] <= covered[2] && bounds[3] <= covered[3]) {
            command.clip = clip.withoutClipping
            draw(command)
            return
        }

        val left = max(bounds[0], covered[0])
        val top = max(bounds[1], covered[1])
        val right = min(bounds[2], covered[2])
        val bottom = min(bounds[3], covered[3])

        // Each draw of an external texture takes its latest frame, the pieces could be of different ones.
        val isExternal = command.texture?.isExternal == true
        if (isExternal || right <= left || bottom <= top ||
            (right - left).toFloat() * (bottom - top) < windowWidth.toFloat() * windowHeight * MIN_SPLIT) {
            draw(command)
            return
        }

        draw(command.copy(clip = clip.withoutClipping, scissor = pixels(left, top, right, bottom)))
        // Above and below it from side to side, then at its sides.
        if (bounds[1] < top) draw(command.copy(scissor = pixels(bounds[0], bounds[1], bounds[2], top)))
        if (bottom < bounds[3]) draw(command.copy(scissor = pixels(bounds[0], bottom, bounds[2], bounds[3])))
        if (bounds[0] < left) draw(command.copy(scissor = pixels(bounds[0], top, left, bottom)))
        if (right < bounds[2]) draw(command.copy(scissor = pixels(right, top, bounds[2], bottom)))
    }

    /**
     * Whether [clip] covers whole every pixel of [bounds] (left, top, right and bottom), which are inside [scissor].
     */
    fun isCovered(clip: ShaderClip, scissor: Vec4, bounds: IntArray, origin: FramebufferOrigin, windowHeight: Int): Boolean =
        (findCovered(clip, scissor, origin, windowHeight) && isInside(bounds, covered)) || isInside(bounds, coveredColumns)

    // An empty area has nothing inside.
    private fun isInside(bounds: IntArray, area: IntArray) = area[2] > area[0] && area[3] > area[1] &&
        bounds[0] >= area[0] && bounds[1] >= area[1] && bounds[2] <= area[2] && bounds[3] <= area[3]

    private fun pixels(left: Int, top: Int, right: Int, bottom: Int) =
        Vec4(left.toFloat(), top.toFloat(), (right - left).toFloat(), (bottom - top).toFloat())

    // Sets scissorPixels and covered. Returns false when the clip may cover every pixel in part.
    private fun findCovered(clip: ShaderClip, scissor: Vec4, origin: FramebufferOrigin, windowHeight: Int): Boolean {
        if (clip === lastClip && scissor === lastScissor) return isCovering
        lastClip = clip
        lastScissor = scissor
        isCovering = false
        coveredColumns.fill(0)

        // As lib/clip.glsl measures it: axis aligned and of one scale, so that a pixel of the screen is one of the clip's.
        val m = clip.transform
        if (m.y != 0f || m.z != 0f || m.x <= 0f || m.w <= 0f || abs(m.x - m.w) > m.x * 0.001f) return false

        // The pixels backends round the scissor to, from the top left corner.
        val width = scissor.z.toInt().coerceAtLeast(0)
        val height = scissor.w.toInt().coerceAtLeast(0)
        val x = scissor.x.toInt()
        val y = when (origin) {
            FramebufferOrigin.TopLeft -> scissor.y.toInt()
            FramebufferOrigin.BottomLeft -> windowHeight - (windowHeight - scissor.y - scissor.w).toInt() - height
        }
        scissorPixels[0] = x
        scissorPixels[1] = y
        scissorPixels[2] = x + width
        scissorPixels[3] = y + height

        val rect = clip.rect
        val radii = clip.radii
        val maxRadius = min(rect.z, rect.w) / 2f
        val topCorners = min(max(radii.x, radii.y) * Renderer.SQUIRCLE_EXTENT, maxRadius)
        val bottomCorners = min(max(radii.z, radii.w) * Renderer.SQUIRCLE_EXTENT, maxRadius)

        // A pixel all inside a side is covered whole.
        val left = (rect.x - clip.translation.x) / m.x
        val right = (rect.x + rect.z - clip.translation.x) / m.x
        val top = (rect.y + topCorners - clip.translation.y) / m.w
        val bottom = (rect.y + rect.w - bottomCorners - clip.translation.y) / m.w

        covered[0] = max(ceil(left - ROUNDING).toInt(), scissorPixels[0])
        covered[1] = max(ceil(top - ROUNDING).toInt(), scissorPixels[1])
        covered[2] = min(floor(right + ROUNDING).toInt(), scissorPixels[2])
        covered[3] = min(floor(bottom + ROUNDING).toInt(), scissorPixels[3])

        val leftCorners = min(max(radii.x, radii.w) * Renderer.SQUIRCLE_EXTENT, maxRadius)
        val rightCorners = min(max(radii.y, radii.z) * Renderer.SQUIRCLE_EXTENT, maxRadius)
        coveredColumns[0] = max(ceil(left + leftCorners / m.x - ROUNDING).toInt(), scissorPixels[0])
        coveredColumns[1] = max(ceil((rect.y - clip.translation.y) / m.w - ROUNDING).toInt(), scissorPixels[1])
        coveredColumns[2] = min(floor(right - rightCorners / m.x + ROUNDING).toInt(), scissorPixels[2])
        coveredColumns[3] = min(floor((rect.y + rect.w - clip.translation.y) / m.w + ROUNDING).toInt(), scissorPixels[3])

        isCovering = covered[2] > covered[0] && covered[3] > covered[1]
        return isCovering
    }

    // Sets bounds to the pixels of the scissor the command's vertices are around, all of them when their layout doesn't tell.
    private fun findBounds(command: DrawCommand) {
        scissorPixels.copyInto(bounds)

        val layout = command.vertexLayout
        val buffer = command.buffer
        if (buffer == null || command.instanceBuffer != null || !layout.isInPixels) return

        val words = buffer.words
        val stride = layout.stride / 4
        var i = command.firstVertex * stride
        val end = i + command.drawnVertexCount() * stride
        if (i >= end) return

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        while (i < end) {
            val x = Float.fromBits(words[i])
            val y = Float.fromBits(words[i + 1])
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            i += stride
        }

        // Out of the scissor they're left as nothing, on its edge.
        for (axis in 0..1) {
            val low = scissorPixels[axis]
            val high = scissorPixels[axis + 2]
            bounds[axis] = floor(if (axis == 0) minX else minY).toInt().coerceIn(low, high)
            bounds[axis + 2] = ceil(if (axis == 0) maxX else maxY).toInt().coerceIn(low, high)
        }
    }

    private companion object {
        // The part of the window the middle has to cover for a command to be drawn in pieces.
        const val MIN_SPLIT = 1f / 16f

        // How far a side can be from the edge of a pixel to be on it, for the rounding of the clip's transformation.
        const val ROUNDING = 0.002f
    }
}
