package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.text.Text

fun Container.iconButton(builder: IconButton.() -> Unit) = IconButton().apply(builder).also { +it }

/**
 * A button that displays an icon, at least as wide as it's high.
 */
open class IconButton : Button() {

    /**
     * The text component of the button.
     */
    protected val iconComponent = Icon().apply {
        width = fill()
        anchor = Anchor.Center
        origin = Anchor.Center

        // Tinted by the button's color.
        color = Colors.White
        iconSize = themed { buttonStyle[density].iconSize }
    }


    //region Delegation
    var icon by iconComponent::iconCode
    var texture by iconComponent::texture
    var family by iconComponent::iconFamily
    //endregion


    // The icon is white, tinted by it, so setting it changes the icon's color.
    override val highlightColor
        get() = color


    init {
        color = themed { if (variant == Variant.Solid) palette.contentOnSolid else palette.accent }
        // At least as wide as it's high, so it's square however narrow its icon is.
        theme.bind(MinWidthBinding, { buttonStyle[density].height }) { minWidth = it }
        +iconComponent
    }

    private object MinWidthBinding

}