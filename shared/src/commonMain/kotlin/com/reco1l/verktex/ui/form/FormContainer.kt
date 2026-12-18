package com.reco1l.verktex.ui.form

import com.reco1l.verktex.data.toHexString
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.control.ColorPicker
import com.reco1l.verktex.ui.control.Control
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.themed

/**
 * A container that collects the values of every control with a [Control.key] inside of it.
 */
open class FormContainer : LinearContainer() {

    /**
     * Called when [submit] is called and the data has been encoded.
     */
    var onSubmit: ((data: Map<String, Any?>) -> Unit)? = null


    init {
        // Form controls have no padding of their own, the form keeps them apart.
        spacing = themed { gap.md }
    }


    /**
     * Encodes the value of a control, a [List] for a [Select] and a hexadecimal string for a
     * [ColorPicker]. Controls encoded as `null` are left out of the data.
     */
    open fun onEncodeControlData(control: Control<*>): Any? {
        if (control is Select<*>) {
            return control.value.toList()
        }
        if (control is ColorPicker) {
            return control.value.toHexString(withAlpha = control.showAlpha)
        }
        return control.value
    }

    /**
     * Collects the values of every keyed control, by key, and passes them to [onSubmit].
     */
    fun submit(): Map<String, Any?> {
        val data = LinkedHashMap<String, Any?>()

        fun Component.collect() {
            // A form control's own, which may not be below it (e.g. a color picker in its dropdown).
            val control = this as? Control<*> ?: (this as? FormControl<*, *>)?.control?.takeIf { it.key != null }
            val key = control?.key

            if (control != null && key != null) {
                val value = onEncodeControlData(control)
                if (value != null) data[key] = value else data.remove(key)
            } else if (this is Container) {
                forEach { it.collect() }
            }
        }

        forEach { it.collect() }
        onSubmit?.invoke(data)
        return data
    }

}
