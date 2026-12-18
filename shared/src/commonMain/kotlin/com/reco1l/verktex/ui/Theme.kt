package com.reco1l.verktex.ui

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.fonts.Font

/**
 * A theme is a set of colors and styles that can be applied to an entity.
 */
open class Theme(

    /**
     * The color palette of the theme.
     */
    val palette: ColorPalette = ColorPalette(DEFAULT_ACCENT_COLOR),

    /**
     * The radius units of the theme.
     */
    val radius: FixedSizeBreakpoints = FixedSizeBreakpoints(
        xs = 6.8f.dip,
        sm = 7.2f.dip,
        md = 7.6f.dip,
        lg = 8f.dip,
        xl = 8.4f.dip,
    ),

    /**
     * The gap units of the theme.
     */
    val gap: FixedSizeBreakpoints = FixedSizeBreakpoints(
        xs = 4f.dip,
        sm = 12f.dip,
        md = 16f.dip,
        lg = 24f.dip,
        xl = 32f.dip,
    ),

    val typography: Typography = Typography(
        h1 = FontSettings(
            size = 24f.dip,
            family = "fredoka",
            weight = Font.Weight.Bold,
        ),
        h2 = FontSettings(
            size = 20f.dip,
            family = "fredoka",
            weight = Font.Weight.SemiBold
        ),
        h3 = FontSettings(
            size = 18f.dip,
            family = "fredoka",
            weight = Font.Weight.SemiBold
        ),
        body = FontSettings(
            size = 16f.dip,
            family = "nunito",
            weight = Font.Weight.Normal
        ),
        smallBody = FontSettings(
            size = 14f.dip,
            family = "nunito",
            weight = Font.Weight.Normal
        ),
        caption = FontSettings(
            size = 14f.dip,
            family = "nunito",
            weight = Font.Weight.Normal
        ),
        smallCaption = FontSettings(
            size = 12f.dip,
            family = "nunito",
            weight = Font.Weight.Normal
        ),
    ),

    val controlStyle: ControlStyle = ControlStyle(
        minimumHeight = 38f.dip,
        iconSpacing = gap.xs,
    ),

    /**
     * The sizes of buttons.
     */
    val buttonStyle: ButtonStyle = ButtonStyle(
        small = ButtonStyle.Size(
            height = 28f.dip,
            horizontalPadding = 12f.dip,
            fontSize = typography.smallBody.size,
            iconSize = typography.smallBody.size,
            iconSpacing = gap.xs,
            radius = radius.sm,
        ),
        medium = ButtonStyle.Size(
            height = 40f.dip,
            horizontalPadding = gap.md,
            fontSize = typography.body.size,
            iconSize = typography.body.size,
            iconSpacing = gap.md,
            radius = radius.md,
        ),
        large = ButtonStyle.Size(
            height = 52f.dip,
            horizontalPadding = gap.lg,
            fontSize = typography.h3.size,
            iconSize = 20f.dip,
            iconSpacing = gap.lg,
            radius = radius.lg,
        ),
        elevation = Elevation(
            border = Border(
                1f.px,
                top = Color4.White.alpha(0.06f),
                bottom = Color4.Black.alpha(0.2f),
            ),
            shadow = Shadow(
                color = Color4.Black.alpha(0.3f),
                offsetY = 1f.dip,
                blur = 2f.dip,
            ),
        ),
    ),

    /**
     * How controls highlight while hovered or pressed, see [StateHighlight].
     */
    val highlightStyle: HighlightStyle = HighlightStyle(
        hoveredAlpha = 0.1f,
        pressedAlpha = 0.18f,
        duration = 0.12f,
    ),

    /**
     * The style of cards, including the ones of modals and dialogs.
     */
    val cardStyle: CardStyle = CardStyle(
        elevation = Elevation(
            border = Border(
                1f.px,
                top = Color4.White.alpha(0.06f),
                bottom = Color4.Black.alpha(0.2f),
            ),
            shadow = Shadow(
                color = Color4.Black.alpha(0.35f),
                offsetY = 2f.dip,
                blur = 8f.dip,
            ),
        ),
    ),

    /**
     * The sizes of badges. Badges are read-only, so unlike controls they don't need a comfortable
     * touch target and are sized after their text.
     */
    val badgeStyle: BadgeStyle = BadgeStyle(
        small = BadgeStyle.Size(
            fontSize = typography.smallCaption.size,
            padding = Padding(6f.dip, 2f.dip),
            iconSpacing = 4f.dip,
            radius = radius.xs,
        ),
        medium = BadgeStyle.Size(
            fontSize = typography.caption.size,
            padding = Padding(8f.dip, 3f.dip),
            iconSpacing = 6f.dip,
            radius = radius.sm,
        ),
    ),

) {

    /**
     * A class that holds control style information.
     */
    open class ControlStyle(
        val minimumHeight: Dimension.Fixed,

        /**
         * The spacing between the content of a control and its icons, e.g. the ones of a text input.
         */
        val iconSpacing: Dimension.Fixed,
    )

    /**
     * How controls highlight while hovered or pressed, see [StateHighlight].
     */
    open class HighlightStyle(

        /**
         * The opacity of the highlight while hovered.
         */
        val hoveredAlpha: Float,

        /**
         * The opacity of the highlight while pressed.
         */
        val pressedAlpha: Float,

        /**
         * About how long the highlight takes to change, in seconds.
         */
        val duration: Float,
    )

    /**
     * A class that holds card style information.
     */
    open class CardStyle(

        /**
         * How cards look raised. Null for flat cards.
         */
        val elevation: Elevation = Elevation.None,
    ) {

        /**
         * Returns this style without [elevation], for flat themes.
         */
        fun withoutElevation() = CardStyle()
    }

    /**
     * How a component looks raised from what is below it, like Windows 11 controls.
     */
    data class Elevation(

        /**
         * The border, usually lighter on top and darker at the bottom. Null for none.
         */
        val border: Border = Border.None,

        /**
         * The shadow below the component. Null for none.
         */
        val shadow: Shadow = Shadow.None,
    ) {
        companion object {
            val None = Elevation()
        }
    }

    /**
     * A class that holds button style information, with a [Size] for each [Button.Density].
     */
    open class ButtonStyle(
        val small: Size,
        val medium: Size,
        val large: Size,

        /**
         * How filled buttons look raised. Null for flat buttons.
         */
        val elevation: Elevation = Elevation.None,
    ) {

        /**
         * Returns this style without [elevation], for flat themes.
         */
        fun withoutElevation() = ButtonStyle(small, medium, large)

        /**
         * Returns the size used for the given density.
         */
        operator fun get(density: Button.Density) = when (density) {
            Button.Density.Small -> small
            Button.Density.Medium -> medium
            Button.Density.Large -> large
        }

        /**
         * The size definitions of a button density.
         */
        open class Size(
            val height: Dimension.Fixed,
            val horizontalPadding: Dimension.Fixed,
            val fontSize: Dimension.Fixed,
            val iconSize: Dimension.Fixed,
            val iconSpacing: Dimension.Fixed,
            val radius: Dimension.Fixed,
        )
    }

    /**
     * A class that holds badge style information, with a [Size] for each [Badge.Density].
     */
    open class BadgeStyle(
        val small: Size,
        val medium: Size,
    ) {

        /**
         * Returns the size used for the given density.
         */
        operator fun get(density: Badge.Density) = when (density) {
            Badge.Density.Small -> small
            Badge.Density.Medium -> medium
        }

        /**
         * The size definitions of a badge density.
         */
        open class Size(
            val fontSize: Dimension.Fixed,
            val padding: Padding,
            val iconSpacing: Dimension.Fixed,
            val radius: Dimension.Fixed
        )
    }

    /**
     * A class that holds typography information.
     */
    open class Typography(
        val h1: FontSettings,
        val h2: FontSettings,
        val h3: FontSettings,
        val body: FontSettings,
        val smallBody: FontSettings,
        val caption: FontSettings,
        val smallCaption: FontSettings
    )

    /**
     * A class that holds color palette information.
     *
     * Every color is the accent [scaled][Color3.scale], its red, green and blue multiplied by a
     * factor, which keeps its hue and saturation. Components use these tokens instead of deriving
     * colors themselves, at most changing their alpha, so a theme decides them all.
     */
    open class ColorPalette(
        val accent: Color3
    ) {

        //region Backgrounds, from the darkest

        /**
         * Background of what is sunk into a surface, darker than it, such as a
         * [com.reco1l.verktex.ui.control.TabSelector]'s track, and the backdrop of scenes.
         */
        val inset = accent.scale(0.09f)

        /**
         * Background of panels, cards and menus.
         */
        val surface = accent.scale(0.17f)

        /**
         * Background of what is raised over a [surface], such as a card's chips or a list's rows.
         */
        val surfaceRaised = accent.scale(0.24f)

        /**
         * Background of panels standing out of the scene, such as dialogs and floating bars.
         */
        val surfaceHigh = accent.scale(0.3f)

        /**
         * The brightest background, for bars over darker content and placeholders of images.
         */
        val surfaceBright = accent.scale(0.48f)

        //endregion

        //region Borders

        val divider = accent.scale(0.2f)

        /**
         * Borders and dividers over [surfaceRaised] and [surfaceHigh], where [divider] would be darker
         * than the background.
         */
        val border = accent.scale(0.37f)

        //endregion

        //region Controls

        val buttonBackgroundSolid = accent
        val buttonBackgroundSoft = accent.scale(0.29f)
        val buttonBackgroundSurface = accent.scale(0.2f)

        val badgeBackgroundSolid = accent
        val badgeBackgroundSoft = accent.scale(0.29f)
        val badgeBackgroundSurface = accent.scale(0.18f)

        val controlInactiveBackground = accent.scale(0.25f)
        val controlActiveBackground = accent.scale(0.5f)

        //endregion

        //region Content: text and icons, from the brightest

        val contentPrimary = accent.scale(0.93f)
        val contentSecondary = accent.scale(0.87f)
        val contentTertiary = accent.scale(0.8f)

        /**
         * Content that is less important, such as labels and placeholders.
         */
        val contentMuted = accent.scale(0.72f)

        /**
         * The dimmest content, such as timestamps and hints.
         */
        val contentSubtle = accent.scale(0.65f)

        /**
         * Color of text and icons drawn over solid backgrounds, which use the light accent color.
         */
        val contentOnSolid = accent.scale(0.17f)

        //endregion
    }

    /**
     * A class that holds size breakpoints.
     */
    open class FixedSizeBreakpoints(
        val xs: Dimension.Fixed,
        val sm: Dimension.Fixed,
        val md: Dimension.Fixed,
        val lg: Dimension.Fixed,
        val xl: Dimension.Fixed,
    )

    /**
     * A class that holds font settings.
     */
    open class FontSettings(
        val size: Dimension.Fixed,
        val family: String,
        val weight: Font.Weight = Font.Weight.Normal,
        val style: Font.Style = Font.Style.Normal
    ) : ThemeDependent<FontSettings> {

        override val isThemed: Boolean
            get() = false

        override fun resolve(theme: Theme): FontSettings = this
    }


    companion object {

        /**
         * The default accent color used in the theme.
         */
        val DEFAULT_ACCENT_COLOR = Color3(0xC2CAFF)

        /**
         * The theme of the engine's own tools (the UI test browser, the debug tools), drawn flat so they can be
         * told apart from the components of the application, which use its theme: square corners, the system
         * font, and buttons and cards without their bezel and shadow, in the colors of [palette].
         */
        fun flat(palette: ColorPalette): Theme {
            val square = Theme(palette = palette, radius = FixedSizeBreakpoints(0f.dip, 0f.dip, 0f.dip, 0f.dip, 0f.dip))
            return Theme(
                palette = square.palette,
                radius = square.radius,
                typography = square.typography.withFamily(BuiltIn.Fonts.System.name),
                buttonStyle = square.buttonStyle.withoutElevation(),
                cardStyle = square.cardStyle.withoutElevation(),
            )
        }

        private fun Typography.withFamily(family: String): Typography {
            fun FontSettings.withFamily() = FontSettings(size, family, weight, style)
            return Typography(
                h1 = h1.withFamily(),
                h2 = h2.withFamily(),
                h3 = h3.withFamily(),
                body = body.withFamily(),
                smallBody = smallBody.withFamily(),
                caption = caption.withFamily(),
                smallCaption = smallCaption.withFamily(),
            )
        }
    }
}
