package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.fadingBorder
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.localization.Localization
import com.reco1l.verktex.localization.LocalizedString
import com.reco1l.verktex.localization.StringSource
import com.reco1l.verktex.time.FramedClock
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.ui.shape.Box
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Themed values are resolved with the theme of their component, and again when it changes.
 */
class ThemedValuesTest {

    private val redTheme = Theme(palette = Theme.ColorPalette(Colors.Red500), radius = breakpoints(4f))
    private val blueTheme = Theme(palette = Theme.ColorPalette(Colors.Blue500), radius = breakpoints(8f))

    private lateinit var previousTheme: Theme

    @Before
    fun setUp() {
        previousTheme = Verktex.theme
        Verktex.theme = redTheme
    }

    @After
    fun tearDown() {
        Verktex.theme = previousTheme
    }

    private val frames = FramedClock(ManualClock(), false)

    private fun Component.updateOnce() {
        frames.processFrame()
        update(frames)
    }

    private fun breakpoints(value: Float) = Theme.FixedSizeBreakpoints(value.px, value.px, value.px, value.px, value.px)


    @Test
    fun themedValuesResolveWhenAssigned() {
        val box = Box()
        box.color = themed { palette.accent }
        box.radius = themed { CornerRadius(radius.md) }

        assertEquals(Colors.Red500, box.color)
        assertEquals(CornerRadius(4f.px), box.radius)
    }

    @Test
    fun themedValuesResolveAgainWhenTheGlobalThemeChanges() {
        val box = Box()
        box.color = themed { palette.accent }

        Verktex.theme = blueTheme
        assertEquals(Colors.Red500, box.color)

        box.updateOnce()
        assertEquals(Colors.Blue500, box.color)
    }

    @Test
    fun childrenFollowTheGlobalThemeOnTheirUpdate() {
        val parent = Container()
        val box = Box()
        box.color = themed { palette.accent }
        parent += box

        Verktex.theme = blueTheme
        parent.updateOnce()

        assertEquals(Colors.Blue500, box.color)
    }

    @Test
    fun detachedComponentsFollowTheUIScaleOnceUpdated() {
        val previousScale = Verktex.uiScale
        try {
            val parent = Container()
            val box = Box()
            var applied = 0
            box.theme.bind("key", { this }) { applied++ }
            assertEquals(1, applied)

            // The theme stays the same, only what its sizes depend on changes.
            Verktex.uiScale = previousScale * 2f
            parent += box
            assertEquals(1, applied)

            parent.updateOnce()
            assertEquals(2, applied)

            parent.updateOnce()
            assertEquals(2, applied)
        } finally {
            Verktex.uiScale = previousScale
        }
    }

    @Test
    fun changingTheUIScaleInvalidatesTheTheme() {
        val previousScale = Verktex.uiScale
        try {
            val version = Verktex.themeVersion

            Verktex.uiScale = previousScale
            assertEquals(version, Verktex.themeVersion)

            Verktex.uiScale = previousScale * 2f
            assertNotEquals(version, Verktex.themeVersion)
        } finally {
            Verktex.uiScale = previousScale
        }
    }

    @Test
    fun reapplyingAppliesAPendingThemeChange() {
        val box = Box()
        box.color = themed { palette.accent }
        var changes = 0
        val component = object : Container() {
            override fun onThemeChanged() {
                super.onThemeChanged()
                changes++
            }
        }
        component += box

        // The same theme: only the bindings are applied again.
        component.theme.reapply()
        assertEquals(0, changes)

        Verktex.theme = blueTheme
        component.theme.reapply()
        assertEquals(Colors.Blue500, box.color)
        assertEquals(1, changes)

        // Already applied.
        component.updateOnce()
        assertEquals(1, changes)
    }

    @Test
    fun changingTheOverrideTellsTheChildren() {
        var changes = 0
        val parent = Container()
        val box = object : Container() {
            override fun onThemeChanged() {
                super.onThemeChanged()
                changes++
            }
        }
        parent += box

        parent.theme.override = blueTheme
        assertEquals(1, changes)
    }

    @Test
    fun localeBindingsApplyAgainOnTheNextUpdate() {
        val source = object : StringSource {
            override val locales = setOf("en", "es")
            override fun get(locale: String, key: String) = if (key == "greeting") (if (locale == "es") "Hola" else "Hello") else null
            override fun getArray(locale: String, key: String): List<String>? = null
        }
        val previousLocale = Localization.locale
        Localization.addSource(source)
        try {
            Localization.locale = "en"
            val box = Box()
            val greeting = LocalizedString("greeting")
            var shown = ""
            box.locale.bind("key") { shown = greeting.toString() }
            assertEquals("Hello", shown)

            Localization.locale = "es"
            assertEquals("Hello", shown)

            box.updateOnce()
            assertEquals("Hola", shown)

            box.locale.unbind("key")
            Localization.locale = "en"
            box.updateOnce()
            assertEquals("Hola", shown)
        } finally {
            Localization.removeSource(source)
            Localization.locale = previousLocale
        }
    }

    @Test
    fun themedValuesFollowTheThemeOfTheirParent() {
        val parent = Container().apply { theme.override = blueTheme }
        val box = Box()
        box.radius = themed { CornerRadius(radius.md) }

        parent += box
        assertEquals(CornerRadius(8f.px), box.radius)

        parent.theme.override = redTheme
        assertEquals(CornerRadius(4f.px), box.radius)
    }

    @Test
    fun plainValuesReplaceTheBinding() {
        val box = Box().apply { theme.override = redTheme }
        box.color = themed { palette.accent }
        box.color = Colors.White
        box.theme.override = blueTheme

        assertEquals(Colors.White, box.color)
    }

    @Test
    fun changingTheAlphaKeepsTheColorThemed() {
        val box = Box().apply { theme.override = redTheme }
        box.color = themed { palette.accent }
        box.alpha = 0.5f

        box.theme.override = blueTheme

        assertEquals(Colors.Blue500, box.color)
        assertEquals(0.5f, box.alpha, 0f)
    }

    @Test
    fun nestedThemedValuesAreResolved() {
        val box = Box().apply { theme.override = redTheme }
        box.padding = Padding(themed { radius.md })
        box.border = Border(1f.px, themed { palette.accent })

        box.theme.override = blueTheme

        assertEquals(Padding(8f.px), box.padding)
        assertEquals(Border(1f.px, Colors.Blue500), box.border)
        assertFalse(box.padding.isThemed)
    }

    @Test
    fun boundValuesAreAppliedAgain() {
        val box = Box().apply { theme.override = redTheme }
        var applied: Color3? = null
        box.theme.bind("key", { palette.accent }) { applied = it }
        assertEquals(Colors.Red500, applied)

        box.theme.override = blueTheme
        assertEquals(Colors.Blue500, applied)

        box.theme.unbind("key")
        box.theme.override = redTheme
        assertEquals(Colors.Blue500, applied)
    }

    @Test
    fun themedValuesFallBackToTheGlobalTheme() {
        val radius = themed { radius.md }
        assertTrue(radius.isThemed)
        assertEquals(4f, radius.toPixels())

        Verktex.theme = blueTheme
        assertEquals(8f, radius.toPixels())
    }

    @Test
    fun plainColorsKeepTheirValueSemantics() {
        val color = Color4(0.1f, 0.2f, 0.3f, 0.4f)
        assertEquals(Color4(0.1f, 0.2f, 0.3f, 0.4f), color)
        assertEquals(color.hashCode(), Color4(0.1f, 0.2f, 0.3f, 0.4f).hashCode())
        assertEquals(Color4(0.1f, 0.2f, 0.3f, 1f), color.alpha(1f))
        assertNotEquals(color, themed { color })

        val (r, g, b, a) = color
        assertEquals(listOf(0.1f, 0.2f, 0.3f, 0.4f), listOf(r, g, b, a))
    }

    @Test
    fun cornersCanBeThemedOneByOne() {
        val box = Box().apply { theme.override = redTheme }
        box.radius = CornerRadius(themed { radius.md }, 2f.px, 2f.px, themed { radius.md })

        box.theme.override = blueTheme

        assertEquals(CornerRadius(8f.px, 2f.px, 2f.px, 8f.px), box.radius)
        assertFalse(box.radius.isThemed)
    }

    @Test
    fun themedCornerRadiusFallsBackToTheGlobalTheme() {
        val radius = themed { CornerRadius.top(radius.md) }
        assertTrue(radius.isThemed)
        assertEquals(4f.px, radius.topLeft)
        assertEquals(0f.px, radius.bottomLeft)

        Verktex.theme = blueTheme
        assertEquals(8f.px, radius.topRight)
    }

    @Test
    fun themedBordersResolveWithTheThemeOfTheirComponent() {
        val box = Box().apply { theme.override = redTheme }
        box.border = themed { Border(1f.px, top = palette.accent.alpha(1f), bottom = Color4.Black) }

        assertEquals(Border(1f.px, top = Colors.Red500.alpha(1f), bottom = Color4.Black), box.border)

        box.theme.override = blueTheme
        assertEquals(Border(1f.px, top = Colors.Blue500.alpha(1f), bottom = Color4.Black), box.border)
    }

    @Test
    fun changingTheColorOfAThemedBorderKeepsItsWidthThemed() {
        val box = Box().apply { theme.override = redTheme }
        box.border = themed { Border(radius.md, Color4.Black) }.withColor(Color4.White)

        assertEquals(Border(4f.px, Color4.White), box.border)

        box.theme.override = blueTheme
        assertEquals(Border(8f.px, Color4.White), box.border)
    }

    @Test
    fun aGradientBorderLeavesItsSidesWithoutColor() {
        val gradient = fadingBorder(1f.px, top = Color4.White, bottom = Color4.Black)
        assertEquals(Color4.White, gradient.top)
        assertEquals(Color4.Black, gradient.bottom)
        assertEquals(null, gradient.left)
        assertEquals(null, gradient.right)

        // A border's sides not given a color have none, only a fading border's fade.
        val sides = Border(1f.px, top = Color4.White, bottom = Color4.Black)
        assertEquals(Color4.Transparent, sides.left)
        assertEquals(Color4.Transparent, sides.right)

        val single = Border(1f.px, Color4.White)
        assertEquals(Color4.White, single.left)
        assertEquals(Color4.White, single.right)
        assertEquals(Border(1f.px, top = Color4.White, right = Color4.White, bottom = Color4.White, left = Color4.White), single)
    }

    @Test
    fun backgroundsTakeTheirColorFromTheTheme() {
        val box = Box().apply { theme.override = redTheme }
        box.background = Background.Color(themed { palette.accent })

        assertEquals(Background.Color(Colors.Red500), box.background)

        box.theme.override = blueTheme
        assertEquals(Background.Color(Colors.Blue500), box.background)
    }

    @Test
    fun themedBackgroundsResolveWithTheThemeOfTheirComponent() {
        val box = Box().apply { theme.override = redTheme }
        box.background = themed { Background.Color(palette.accent.alpha(0.5f)) }

        assertEquals(Background.Color(Colors.Red500.alpha(0.5f)), box.background)

        box.theme.override = blueTheme
        assertEquals(Background.Color(Colors.Blue500.alpha(0.5f)), box.background)

        box.background = Background.None
        box.theme.override = redTheme
        assertEquals(Background.None, box.background)
    }
}
