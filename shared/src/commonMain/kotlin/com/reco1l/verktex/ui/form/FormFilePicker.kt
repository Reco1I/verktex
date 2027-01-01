package com.reco1l.verktex.ui.form

import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.control.FilePicker

/**
 * A form control with a [FilePicker] below its label. It has no reset button by default, as a file can't be picked back.
 */
open class FormFilePicker(initialValue: String = "") : FormControl<String, FilePicker>(initialValue) {

    final override val control = FilePicker(initialValue).apply {
        width = fill()
    }


    //region Shortcuts

    var filter by control::filter
    var placeholder by control::placeholder
    var onFilePicked by control::onFilePicked

    //endregion


    init {
        orientation = Orientation.Vertical
        showResetButton = false

        +createHeader()
        +control
    }
}
