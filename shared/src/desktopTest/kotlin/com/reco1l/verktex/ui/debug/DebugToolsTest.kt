package com.reco1l.verktex.ui.debug

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.graphics.PixelBuffer
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.Container
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the debug tools show: values formatted for the inspector, the properties components describe and how many
 * components draw from each texture.
 */
class DebugToolsTest {

    private class Atlas : Texture() {
        override val width = 64f
        override val height = 64f

        override fun onCreateTexture() = Unit
        override fun onBindTexture() = Unit
        override fun onUnload() = Unit
        override fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer) = Unit
    }

    private class SolidSource(size: Int) : Texture.Source {
        override val width = size.toFloat()
        override val height = size.toFloat()

        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }

    @Test
    fun formatsValuesCompactly() {
        assertEquals("null", DebugProperties.format(null))
        assertEquals("1.50", DebugProperties.format(1.5f))
        assertEquals("1.00, 2.25", DebugProperties.format(Vec2(1f, 2.25f)))
        assertEquals("#FF8000", DebugProperties.format(Color3(1f, 0.5f, 0f)))
        assertEquals("#000000 50%", DebugProperties.format(Color4(0f, 0f, 0f, 0.5f)))
        assertEquals("12.00px", DebugProperties.format(12f.px))
        assertEquals("4.00dip", DebugProperties.format(4f.dip))
        assertEquals("fill()", DebugProperties.format(fill()))
        assertEquals("fill(0.50)", DebugProperties.format(fill(0.5f)))
        assertEquals("wrap()", DebugProperties.format(wrap()))
        assertEquals("2.00px", DebugProperties.format(Padding(2f.px)))
        assertEquals("1.00px, 2.00px, 1.00px, 2.00px", DebugProperties.format(Padding(1f.px, 2f.px)))
        assertEquals("Disabled", DebugProperties.format(com.reco1l.verktex.data.ClipMode.Disabled))
        // Labels are shown as they are, the text of a component quoted.
        assertEquals("Sprite", DebugProperties.format("Sprite"))
        assertEquals("\"a⏎b\"", DebugProperties.format(StringBuilder("a\nb")))
    }

    @Test
    fun sectionsGatherTheirProperties() {
        val properties = DebugProperties()
        properties.add("Type", "Box")
        properties.section("Layout") { add("Width", 10f) }
        properties.section("Position") { anchor("Anchor", Anchor.Center) }
        // A subclass adds to the section of its superclass.
        properties.section("Layout") { add("Height", 20f) }
        properties.text("Text", "hi")

        assertEquals(listOf("General", "Layout", "Position"), properties.sections.map { it.name })
        assertEquals(listOf("Width", "Height"), properties.sections[1].entries.map { it.name })
        assertEquals("Center", properties.find("Anchor")?.value)
        assertEquals("\"hi\"", properties.find("Text")?.value)
        assertNull(properties.find("Missing"))
    }

    @Test
    fun componentsDescribeThemselves() {
        val container = Container().apply {
            +Container()
            +Container()
        }

        val properties = DebugProperties().also { container.describe(it) }

        assertEquals("Container", properties.find("Type")?.value)
        assertEquals("2", properties.find("Children")?.value)
        assertNotNull(properties.find("Bounds"))
        assertEquals("TopLeft", properties.find("Anchor")?.value)
    }

    @Test
    fun countsTheComponentsDrawingEachTexture() {
        val first = Atlas()
        val second = Atlas()
        val firstRegion = first.addSource(SolidSource(8))!!
        val secondRegion = second.addSource(SolidSource(8))!!

        val root = Container().apply {
            +Sprite(firstRegion)
            +Sprite(firstRegion)
            +Container().apply {
                background = Background.Texture(secondRegion)
                +Sprite(secondRegion)
            }
            // Drawing a texture twice still counts the component once.
            +object : Component() {
                override fun onDraw(renderer: Renderer) = Unit

                override fun collectDrawnTextures(out: MutableCollection<Texture>) {
                    out += first
                    out += first
                }
            }
        }

        val counts = countTextureUsers(listOf(root)) { component ->
            if (component is Container) component.toList() else emptyList()
        }

        assertEquals(3, counts[first])
        assertEquals(2, counts[second])
    }
}
