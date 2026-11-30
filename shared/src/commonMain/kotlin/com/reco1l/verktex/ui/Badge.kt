package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.text.Text

inline fun Container.badge(builder: Badge.() -> Unit): Badge {
    return Badge().apply(builder).also(::plusAssign)
}

/**
 * A badge is a small piece of information that can be used to display a value or a status.
 */
open class Badge : Text() {

    /**
     * The variant of the badge, which determines its visual style.
     */
    var variant = Variant.Soft
        set(value) {
            if (field == value) return
            field = value
            theme.reapply()
        }

    /**
     * The size of the badge.
     */
    var density = Density.Medium
        set(value) {
            if (field == value) return
            field = value
            theme.reapply()
        }


    init {
        alignment = Anchor.Center
        color = themed { if (variant == Variant.Solid) palette.contentOnSolid else palette.accent }

        background = themed {
            when (variant) {
                Variant.Solid -> Background.Color(palette.badgeBackgroundSolid)
                Variant.Soft -> Background.Color(palette.badgeBackgroundSoft)
                Variant.Surface -> Background.Color(palette.badgeBackgroundSurface)
                Variant.Outline -> Background.Color(Color4.Transparent)
            }
        }

        fontSize = themed { badgeStyle[density].fontSize }
        padding = themed { badgeStyle[density].padding }
        iconSpacing = themed { badgeStyle[density].iconSpacing }
        radius = themed { CornerRadius(badgeStyle[density].radius) }
        border = themed { if (variant == Variant.Outline) Border(1.5f.dip, palette.badgeBackgroundSolid) else Border.None }
    }

    /**
     * The variants of the button.
     */
    enum class Variant {
        Solid,
        Soft,
        Surface,
        Outline,
    }

    /**
     * The densities of the badge, their sizes are defined by [Theme.badgeStyle].
     */
    enum class Density {
        Small,
        Medium
    }
}


inline fun Container.labeledBadge(builder: LabeledBadge.() -> Unit): LabeledBadge {
    return LabeledBadge().apply(builder).also(::plusAssign)
}

/**
 * A badge that displays a value next to a label.
 */
open class LabeledBadge : LinearContainer() {

    /**
     * The variant of the badge, which determines its visual style. Only [Badge.Variant.Solid] and
     * [Badge.Variant.Soft] have a distinct look, the others are drawn as soft.
     */
    var variant = Badge.Variant.Soft
        set(value) {
            if (field == value) return
            field = value
            theme.reapply()
        }

    /**
     * The size of the badge.
     */
    var density = Badge.Density.Medium
        set(value) {
            if (field == value) return
            field = value
            theme.reapply()
        }


    /**
     * The component displaying the label of the badge.
     */
    val labelComponent = Text().apply {
        alignment = Anchor.Center
        background = Background.Color(Color4.Black.alpha(0.1f))
        radius = themed { CornerRadius(badgeStyle[density].radius) }
        color = themed { if (variant == Badge.Variant.Solid) palette.contentOnSolid else palette.accent }
        padding = themed { badgeStyle[density].padding }
        fontSize = themed { badgeStyle[density].fontSize }
    }

    /**
     * The component displaying the value of the badge.
     */
    val valueComponent = Text().apply {
        alignment = Anchor.Center
        color = themed { if (variant == Badge.Variant.Solid) palette.contentOnSolid else palette.accent }
        padding = themed { badgeStyle[density].padding }
        fontSize = themed { badgeStyle[density].fontSize }
    }

    //region Delegation

    var label by labelComponent::text
    var value by valueComponent::text

    //endregion


    init {
        orientation = Orientation.Horizontal
        background = Background.Color(themed { if (variant == Badge.Variant.Solid) palette.badgeBackgroundSolid else palette.badgeBackgroundSoft })
        radius = themed { CornerRadius(badgeStyle[density].radius) }

        +labelComponent
        +valueComponent
    }
}



