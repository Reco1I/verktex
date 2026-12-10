package com.reco1l.verktex

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.DrawCommand
import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.graphics.GPUContext
import com.reco1l.verktex.graphics.Device
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.Window
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.Box
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A component multiplies its RGB and its alpha into its descendants.
 */
class ColorInheritanceTest {

    private object FakeDevice : Device {
        override val capabilities = Device.Capabilities(maxTextureSize = 4096f)
        override fun createBuffer(): Buffer = throw UnsupportedOperationException()
        override fun createShader(source: Shader.Source): Shader = throw UnsupportedOperationException()
        override fun createTexture(width: Float, height: Float): Texture = throw UnsupportedOperationException()
        override fun createExternalTexture(width: Float, height: Float): Texture = throw UnsupportedOperationException()
    }

    private object FakeWindow : Window {
        override var windowWidth = 1280
        override var windowHeight = 720
        override var insets = Window.Insets(Vec4(0f, 0f, 1280f, 720f), Vec2(0f, 0f))
        override fun shouldClose() = false
        override fun pollEvents() = Unit
    }

    private class FakeRenderer : Renderer() {
        override val device: Device = FakeDevice
        override val context: GPUContext get() = throw UnsupportedOperationException()
        override val window: Window = FakeWindow
        override var version = "fake"
        override fun drawCommand(command: DrawCommand) = Unit
    }

    private class ProbeBox : Box() {
        var seen: Color4? = null
        override fun onDraw(renderer: Renderer) {
            seen = renderer.transformColor(Color4.White)
        }
    }

    @Test
    fun tintMultipliesRgb() {
        val renderer = FakeRenderer()
        renderer.pushTint(Color3(0.5f, 0.5f, 1f))

        assertEquals(Color4(0.5f, 0.5f, 1f, 1f), renderer.transformColor(Color4.White))
    }

    @Test
    fun opaqueColorsPackLikeTheirColor4() {
        val renderer = FakeRenderer()
        val color = Color3(0.2f, 0.4f, 0.6f)
        assertEquals(color.alpha(1f).packedRGBA, renderer.transformColorPacked(color))

        renderer.pushAlpha(0.5f)
        renderer.pushTint(Color3(0.5f, 1f, 1f))
        assertEquals(renderer.transformColorPacked(color.alpha(1f)), renderer.transformColorPacked(color))
    }

    @Test
    fun untintedPushKeepsRgb() {
        val renderer = FakeRenderer()
        renderer.pushAlpha(0.5f)

        assertEquals(Color4(1f, 1f, 1f, 0.5f), renderer.transformColor(Color4.White))
    }

    @Test
    fun tintStacksAndPops() {
        val renderer = FakeRenderer()
        renderer.pushTint(Color3(0.5f, 1f, 1f))
        renderer.pushTint(Color3(1f, 0.5f, 1f))

        val both = renderer.transformColor(Color4.White)
        assertEquals(0.5f, both.red, 0f)
        assertEquals(0.5f, both.green, 0f)

        renderer.popTint()
        val outer = renderer.transformColor(Color4.White)
        assertEquals(0.5f, outer.red, 0f)
        assertEquals(1f, outer.green, 0f)

        renderer.popTint()
        assertEquals(1f, renderer.transformColor(Color4.White).red, 0f)
    }

    /** Records the colour transform in effect when the component starts drawing, as its background would see it. */
    private class ProbeContainer : Container() {
        var atBackground: Color4? = null
        override fun drawContent(renderer: Renderer) {
            atBackground = renderer.transformColor(Color4.White)
            super.drawContent(renderer)
        }
    }

    private fun drawn(component: Component) {
        val renderer = FakeRenderer()
        renderer.begin()
        component.draw(renderer)
        renderer.end()
    }

    @Test
    fun tintingLeafDrawsItsOwnColourOnce() {
        val leaf = ProbeBox().apply {
            color = Color3(0.5f, 0.5f, 1f)
            alpha = 1f
        }

        drawn(leaf)

        // The leaf draws with its own colour, the renderer must add nothing.
        assertEquals(Color4.White, leaf.seen)
    }

    @Test
    fun tintingContainerDoesNotTintItself() {
        val container = ProbeContainer().apply {
            color = Color3(0.5f, 0.5f, 1f)
            alpha = 1f
        }

        drawn(container)

        assertEquals(Color4.White, container.atBackground)
    }

    @Test
    fun nestedColorsMultiply() {
        val child = ProbeBox()
        val inner = Container().apply { color = Color3(0.5f, 1f, 1f) }
        val outer = Container().apply { color = Color3(1f, 0.5f, 1f) }
        inner += child
        outer += inner

        drawn(outer)

        assertEquals(Color4(0.5f, 0.5f, 1f, 1f), child.seen)
    }

    @Test
    fun explicitChildColorIsStillTinted() {
        val child = ProbeBox().apply { color = Color3(0.5f, 0.5f, 0.5f) }
        val container = Container().apply { color = Color3(0.5f, 1f, 1f) }
        container += child

        drawn(container)

        // Drawn in its own color times the container's: the probe records only what the renderer adds.
        assertEquals(Color4(0.5f, 1f, 1f, 1f), child.seen)
    }

    @Test
    fun tintDoesNotLeakPastTheContainer() {
        val renderer = FakeRenderer()
        val container = Container().apply {
            color = Color3(0.5f, 0.5f, 1f)
            alpha = 1f
        }
        renderer.begin()
        container.draw(renderer)
        renderer.end()

        assertEquals(Color4.White, renderer.transformColor(Color4.White))
    }

    @Test
    fun componentFlagReachesChildDraw() {
        val renderer = FakeRenderer()
        val child = ProbeBox()
        val container = Container().apply {
            color = Color3(0.5f, 0.5f, 1f)
            alpha = 1f
        }
        container += child

        renderer.begin()
        container.draw(renderer)
        renderer.end()

        assertEquals(Color4(0.5f, 0.5f, 1f, 1f), child.seen)
    }
}
