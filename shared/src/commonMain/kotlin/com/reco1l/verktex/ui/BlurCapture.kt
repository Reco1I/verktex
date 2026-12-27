package com.reco1l.verktex.ui

import kotlin.concurrent.Volatile
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.DepthState
import com.reco1l.verktex.graphics.FramebufferOrigin
import com.reco1l.verktex.graphics.GPUResource
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The capture of what is behind a component with a [com.reco1l.verktex.data.Background.Blur], blurred,
 * which the background draws. It belongs to the blur, and so to a single component at a time.
 *
 * Everything behind the component was drawn when its background is, so it is captured then, from the
 * framebuffer, and blurred.
 *
 * A blur has no details to lose, so it's made on a smaller copy of the capture, a quarter of its size for most radii,
 * drawing from one small texture into another ([DrawCommand.target][com.reco1l.verktex.graphics.DrawCommand.target]):
 * a pass costs a sixteenth of the window, and the window is copied once. Where textures can't be drawn into
 * ([Renderer.supportsRenderTargets]) it's blurred by drawing it over the window with the blur shader and capturing it
 * again. Over a component that isn't the whole window those passes are clipped to its shape, so what is around it stays
 * as it was.
 */
internal class BlurCapture {

    /**
     * Whether the capture is current, it isn't taken again until [invalidate] is called.
     */
    val isShowingCapture: Boolean
        get() {
            val shown = region?.texture ?: return false

            // A context loss empties the texture, it is captured again then.
            return isCaptured && shown.state == GPUResource.State.Loaded
                && capturedWidth == Verktex.graphics.window.windowWidth
                && capturedHeight == Verktex.graphics.window.windowHeight
        }

    /**
     * Whether the capture was taken for the whole window, as an overlay covering it.
     */
    val coversWindow: Boolean
        get() = coversWindow(capturedSceneRect)


    @Volatile
    private var isCaptured = false

    // The window as it was captured, the size of it when it was.
    private var texture: Texture? = null
    private var capturedWidth = 0
    private var capturedHeight = 0

    // The small textures the blur is made on, drawn one from the other.
    private var blurred: Texture? = null
    private var scratch: Texture? = null

    // What's shown, the whole of the texture the blur ended in.
    private var region: Texture.Region? = null

    // The bounds in the window the capture was taken for, as left, top, right and bottom.
    private val capturedSceneRect = FloatArray(4)
    private val sceneRect = FloatArray(4)


    fun invalidate() {
        isCaptured = false
    }

    /**
     * Captures what was drawn behind [component], placed in the window by [localToScene], unless the
     * capture is current, blurs it by [radius] pixels and draws the part of it behind the component,
     * rounded by [radii].
     *
     * As an overlay covering the whole window it's only drawn as it's captured: it stands for what is
     * behind in the next frames, see [drawCapture].
     */
    fun draw(renderer: Renderer, component: Component, localToScene: Mat2, radius: Float, isStatic: Boolean, radii: CornerRadius) {
        val bounds = component.bounds

        localToScene.transform(0f, 0f, sceneRect, 0)
        localToScene.transform(bounds.width, bounds.height, sceneRect, 2)

        if (!isStatic || !sceneRect.contentEquals(capturedSceneRect)) {
            sceneRect.copyInto(capturedSceneRect)
            isCaptured = false
        }

        val isWindow = Verktex.isOverlayRoot(component) && coversWindow(sceneRect)

        val topLeft = radii.topLeft.toPixels()
        val topRight = radii.topRight.toPixels()
        val bottomRight = radii.bottomRight.toPixels()
        val bottomLeft = radii.bottomLeft.toPixels()

        if (!isShowingCapture) {
            val texture = ensureTexture()
            renderer.captureFramebuffer(texture)
            capturedWidth = texture.width.toInt()
            capturedHeight = texture.height.toInt()

            if (radius > 0f && renderer.supportsRenderTargets) {
                show(blurScaled(renderer, texture, radius, localToScene, bounds.width, bounds.height, isWindow))
                if (isWindow) drawCapture(renderer)
            } else {
                show(texture)
            }

            if (radius > 0f && !renderer.supportsRenderTargets) {
                // What is outside the component stays as it is, the blur is kept within its shape, and
                // reads nothing past its bounds.
                if (!isWindow) renderer.pushClip(0f, 0f, bounds.width, bounds.height, Vec4(topLeft, topRight, bottomRight, bottomLeft))
                blur(renderer, texture, radius, if (isWindow) BlendMode.Opaque else BlendMode.Alpha, blurBounds(renderer, texture, localToScene, bounds.width, bounds.height, isWindow))
                if (!isWindow) renderer.popClip()
            }
            isCaptured = true
        }

        if (isWindow) {
            return
        }

        val region = region ?: return
        val width = capturedWidth.toFloat()
        val height = capturedHeight.toFloat()

        renderer.drawTexture(
            region = region,
            x = 0f,
            y = 0f,
            width = bounds.width,
            height = bounds.height,
            uv = Vec4(
                sceneRect[0] / width,
                renderer.captureV(sceneRect[1] / height),
                sceneRect[2] / width,
                renderer.captureV(sceneRect[3] / height)
            ),
            radiusTopLeft = topLeft,
            radiusTopRight = topRight,
            radiusBottomRight = bottomRight,
            radiusBottomLeft = bottomLeft,
            maskX = 0f,
            maskY = 0f,
            maskWidth = bounds.width,
            maskHeight = bounds.height
        )
    }

    /**
     * Draws the capture over the whole window, in place of what is behind.
     */
    fun drawCapture(renderer: Renderer) {
        val region = region ?: return

        // Opaque, it stands for everything drawn behind including the background.
        renderer.pushBlendMode(BlendMode.Opaque)
        renderer.drawTexture(
            region = region,
            x = 0f,
            y = 0f,
            width = capturedWidth.toFloat(),
            height = capturedHeight.toFloat(),
            uv = Vec4(0f, renderer.captureV(0f), 1f, renderer.captureV(1f))
        )
        renderer.popBlendMode()
    }

    /**
     * Frees the capture, it isn't kept while its component is out of the tree: a capture of the
     * window takes a few megabytes.
     */
    fun release() {
        isCaptured = false

        val textures = listOfNotNull(texture, blurred, scratch)
        if (textures.isEmpty()) return

        texture = null
        blurred = null
        scratch = null
        region = null

        Verktex.scheduleOnDraw {
            textures.forEach(::free)
        }
    }

    private fun free(texture: Texture) {
        texture.dispose()
        Verktex.graphics.unregisterResource(texture)
    }

    private fun show(texture: Texture) {
        if (region?.texture !== texture) {
            region = Texture.Region(texture, CaptureSource(texture.width, texture.height), 0f, 0f, texture.width, texture.height)
        }
    }

    private fun coversWindow(rect: FloatArray): Boolean {
        val window = Verktex.graphics.window
        return rect[0] <= 0f && rect[1] <= 0f && rect[2] >= window.windowWidth && rect[3] >= window.windowHeight
    }

    /**
     * Blurs what [capture] has of the component by [radius] pixels on a smaller copy of it, and returns the texture it's
     * in, which stands for the whole window but only has the component's part.
     */
    private fun blurScaled(
        renderer: Renderer, capture: Texture, radius: Float,
        localToScene: Mat2, width: Float, height: Float, isWindow: Boolean
    ): Texture {
        val scale = when {
            radius >= 8f -> 4
            radius >= 4f -> 2
            else -> 1
        }

        val targetWidth = ceil(capture.width / scale)
        val targetHeight = ceil(capture.height / scale)
        val result = ensureTarget(blurred, targetWidth, targetHeight).also { blurred = it }
        val other = ensureTarget(scratch, targetWidth, targetHeight).also { scratch = it }

        // Drawn a pixel past the component, which linear filtering reads at its edges as it's shown. The taps are kept
        // in it, so those have its colors too.
        val area = blurBounds(renderer, result, localToScene, width, height, isWindow)
        val top = renderer.captureV(area.y) * targetHeight
        val bottom = renderer.captureV(area.w) * targetHeight
        val x0 = (floor(area.x * targetWidth) - 1f).coerceAtLeast(0f)
        val x1 = (ceil(area.z * targetWidth) + 1f).coerceAtMost(targetWidth)
        val y0 = (floor(min(top, bottom)) - 1f).coerceAtLeast(0f)
        val y1 = (ceil(max(top, bottom)) + 1f).coerceAtMost(targetHeight)

        fun pass(shader: Shader, from: Texture, to: Texture, uniforms: Shader.UniformSet) = with(renderer) {
            setState(
                shader = shader,
                texture = from,
                scissor = null,
                blendMode = BlendMode.Opaque,
                depthState = DepthState.Default,
                uniformSet = uniforms,
                clip = null,
                target = to,
            )

            val u0 = x0 / targetWidth
            val u1 = x1 / targetWidth
            val v0 = captureV(y0 / targetHeight)
            val v1 = captureV(y1 / targetHeight)

            geometryBuffer().apply {
                addVertex(x0, y0, u0, v0, Color4.White)
                addVertex(x1, y0, u1, v0, Color4.White)
                addVertex(x1, y1, u1, v1, Color4.White)

                addVertex(x0, y0, u0, v0, Color4.White)
                addVertex(x1, y1, u1, v1, Color4.White)
                addVertex(x0, y1, u0, v1, Color4.White)
            }
        }

        var source = capture
        var deviation = radius

        if (scale > 1) {
            // A texel of the capture away from the center to a quarter of the size, each fetch averaging four.
            val offset = if (scale == 4) 1f else 0f
            pass(
                BuiltIn.Shaders.Downsample, capture, result,
                Shader.UniformSet()
                    .set("uOffset", Vec2(offset / capture.width, offset / capture.height))
                    .set("uBounds", blurBounds(renderer, capture, localToScene, width, height, isWindow))
            )
            source = result

            // Averaging squares of the scale's side and showing them linearly filtered already blurs this much.
            val variance = (scale * scale - 1f) / 12f + scale * scale / 6f
            deviation = sqrt(radius * radius - variance) / scale
        }

        forEachStep(deviation, if (scale > 1) MAX_SCALED_FIRST_STEP else MAX_FIRST_STEP) { step ->
            pass(BuiltIn.Shaders.Blur, source, other, Shader.UniformSet().set("uDirection", Vec2(step / targetWidth, 0f)).set("uBounds", area))
            pass(BuiltIn.Shaders.Blur, other, result, Shader.UniformSet().set("uDirection", Vec2(0f, step / targetHeight)).set("uBounds", area))
            source = result
        }
        return result
    }

    // The texture again if it has that size, a new one in its place otherwise.
    private fun ensureTarget(current: Texture?, width: Float, height: Float): Texture {
        if (current != null) {
            if (current.width == width && current.height == height) return current
            free(current)
        }
        return Verktex.graphics.createTexture(width, height)
    }

    // A pass has a deviation of two steps, the variances of all passes add up to the radius.
    private fun firstStep(radius: Float, passes: Int) = radius / (2f * sqrt((4f.pow(passes) - 1f) / 3f))

    /**
     * Calls [pass] with the spacing of the taps of each pass of a blur by [radius], see [blur]. The taps of the first
     * one are at most [maxFirstStep] apart, as further ones skip over details: more passes are used then.
     */
    private inline fun forEachStep(radius: Float, maxFirstStep: Float, pass: (step: Float) -> Unit) {
        var passes = 1
        while (passes < MAX_BLUR_PASSES && firstStep(radius, passes) > maxFirstStep) passes++

        var step = firstStep(radius, passes)
        repeat(passes) {
            pass(step)
            step *= 2f
        }
    }

    /**
     * The UVs of the capture the blur keeps its taps in: the bounding box of the component in the window, inset by
     * half a texel so linear filtering doesn't read past it, or the whole capture for the window.
     */
    private fun blurBounds(renderer: Renderer, texture: Texture, localToScene: Mat2, width: Float, height: Float, isWindow: Boolean): Vec4 {
        if (isWindow) return Vec4(0f, 0f, 1f, 1f)

        val corners = FloatArray(8)
        localToScene.transform(0f, 0f, corners, 0)
        localToScene.transform(width, 0f, corners, 2)
        localToScene.transform(width, height, corners, 4)
        localToScene.transform(0f, height, corners, 6)

        // The texture stands for the window, whatever its size.
        val windowWidth = capturedWidth.toFloat()
        val windowHeight = capturedHeight.toFloat()
        val halfU = 0.5f / texture.width
        val halfV = 0.5f / texture.height
        val u0 = (minOf(corners[0], corners[2], corners[4], corners[6]) / windowWidth + halfU).coerceIn(0f, 1f)
        val u1 = (maxOf(corners[0], corners[2], corners[4], corners[6]) / windowWidth - halfU).coerceIn(0f, 1f)
        val top = renderer.captureV(minOf(corners[1], corners[3], corners[5], corners[7]) / windowHeight)
        val bottom = renderer.captureV(maxOf(corners[1], corners[3], corners[5], corners[7]) / windowHeight)
        val v0 = (minOf(top, bottom) + halfV).coerceIn(0f, 1f)
        val v1 = (maxOf(top, bottom) - halfV).coerceIn(0f, 1f)

        return Vec4(u0, v0, maxOf(u0, u1), maxOf(v0, v1))
    }

    /**
     * Blurs the captured [texture] by drawing it over the window with the blur shader and capturing
     * it again, one axis at a time. Each pass doubles the spacing of the taps of the last one, so a
     * large radius takes a few passes instead of many taps.
     */
    private fun blur(renderer: Renderer, texture: Texture, radius: Float, blendMode: BlendMode, bounds: Vec4) {
        renderer.pushBlendMode(blendMode)
        forEachStep(radius, MAX_FIRST_STEP) { step ->
            drawBlurPass(renderer, texture, Vec2(step / texture.width, 0f), bounds)
            renderer.captureFramebuffer(texture)
            drawBlurPass(renderer, texture, Vec2(0f, step / texture.height), bounds)
            renderer.captureFramebuffer(texture)
        }
        renderer.popBlendMode()
    }

    private fun drawBlurPass(renderer: Renderer, texture: Texture, direction: Vec2, bounds: Vec4) = with(renderer) {
        setState(
            shader = BuiltIn.Shaders.Blur,
            texture = texture,
            uniformSet = Shader.UniformSet().set("uDirection", direction).set("uBounds", bounds)
        )

        val width = texture.width
        val height = texture.height

        val top = captureV(0f)
        val bottom = captureV(1f)

        // The window, whatever the transformation of the component.
        drawGeometry { _, _ ->
            addVertex(0f, 0f, 0f, top, Color4.White)
            addVertex(width, 0f, 1f, top, Color4.White)
            addVertex(width, height, 1f, bottom, Color4.White)

            addVertex(0f, 0f, 0f, top, Color4.White)
            addVertex(width, height, 1f, bottom, Color4.White)
            addVertex(0f, height, 0f, bottom, Color4.White)
        }
    }

    // The v of the capture for a v going down the window, the capture is upside down when the
    // framebuffer starts at the bottom.
    private fun Renderer.captureV(v: Float) = if (framebufferOrigin == FramebufferOrigin.BottomLeft) 1f - v else v

    private fun ensureTexture(): Texture {
        val width = Verktex.graphics.window.windowWidth.toFloat()
        val height = Verktex.graphics.window.windowHeight.toFloat()

        val current = texture
        if (current != null && current.width == width && current.height == height) {
            return current
        }

        // A new size, e.g. after a rotation or another resolution scale. This runs while drawing,
        // on the draw worker, where the old texture can be deleted.
        if (current != null) {
            free(current)
        }

        val texture = Verktex.graphics.createTexture(width, height)
        this.texture = texture
        return texture
    }


    companion object {
        private const val MAX_BLUR_PASSES = 6

        private const val MAX_FIRST_STEP = 1.5f

        // What a pass skips over shows as bands once enlarged.
        private const val MAX_SCALED_FIRST_STEP = 0.75f
    }


    // The texture is filled by copying the framebuffer, nothing is uploaded.
    private class CaptureSource(override val width: Float, override val height: Float) : Texture.Source {
        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }
}
