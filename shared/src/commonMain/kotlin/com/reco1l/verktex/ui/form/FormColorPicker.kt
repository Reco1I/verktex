package com.reco1l.verktex.ui.form

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.ui.control.ColorPicker
import com.reco1l.verktex.ui.control.ColorSwatch
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.themed
import kotlin.math.abs

/**
 * A form control with a swatch of its color on the right, as a [FormCheckbox] has its checkbox. Tapping
 * anywhere on the row opens a [ColorPicker] below it, in a [Dropdown].
 */
@Suppress("LeakingThis")
open class FormColorPicker(initialValue: Color4 = Color4.White) : FormControl<Color4, ColorPicker>(initialValue) {

    override val control = ColorPicker(initialValue).apply {
        // Inset from the menu's edges, so the thumbs at the ends aren't cut by it.
        padding = themed { Padding(gap.sm) }
    }

    /**
     * The swatch showing the color, which the picker opens from.
     */
    val swatch = ColorSwatch(initialValue).apply {
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        isHighlightable = true
    }

    /**
     * The menu the picker is shown in.
     */
    val dropdown = Dropdown(swatch).apply {
        addItem(control)
    }

    /**
     * Whether the alpha of the color can be picked, see [ColorPicker.showAlpha].
     */
    var showAlpha by control::showAlpha

    override val isDefault
        get() = value.let { v ->
            val d = defaultValue
            abs(v.red - d.red) < EPSILON && abs(v.green - d.green) < EPSILON &&
                abs(v.blue - d.blue) < EPSILON && abs(v.alpha - d.alpha) < EPSILON
        }


    // The finger that pressed the row outside of the reset button.
    private var rowPointerId = -1


    init {
        +createHeader { +swatch }

        // The picker is in the dropdown, not below this row, so it can't find the row to tell it.
        control.onValueChange = { onControlValueChanged() }
    }


    override fun onControlValueChanged() {
        swatch.swatchColor = value
        super.onControlValueChanged()
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event !is PointerEvent) {
            return false
        }

        return when (event.action) {
            PointerEvent.Action.Down -> {
                rowPointerId = event.pointerId
                true
            }

            PointerEvent.Action.Up -> {
                if (event.pointerId != rowPointerId) return false
                rowPointerId = -1
                if (containsScenePoint(event.x, event.y)) {
                    if (dropdown.isExpanded) dropdown.hide() else dropdown.show()
                }
                true
            }

            PointerEvent.Action.Unknown, PointerEvent.Action.Cancel -> {
                rowPointerId = -1
                false
            }

            PointerEvent.Action.Move -> event.pointerId == rowPointerId
        }
    }


    companion object {
        private const val EPSILON = 1e-4f
    }
}
