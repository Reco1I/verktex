package com.reco1l.verktex.ui.control

import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.textButton
import okio.IOException
import okio.Path

/**
 * A button that opens the platform's own file picker ([Platform.pickFiles]) and shows the name of the file picked, which
 * is its value: empty for none. What the file is used for is up to [onFilePicked].
 */
open class FilePicker(initialValue: String = "") : Control<String>(initialValue) {

    /**
     * The files that can be picked.
     */
    var filter = FileFilter.Any

    /**
     * Called on the update thread with the file picked, a copy of it in the cache, which the receiver may delete.
     */
    var onFilePicked: ((Path) -> Unit)? = null

    /**
     * The text shown while there's no file.
     */
    var placeholder: CharSequence = "Choose a file"
        set(value) {
            if (field != value) {
                field = value
                updateButton()
            }
        }

    /**
     * The button that opens the picker.
     */
    val button = textButton {
        width = fill()
        alignment = Anchor.CenterLeft
        maxLines = 1
        isEnabled = Platform.canPickFiles
        onActionUp = { pick() }
    }


    init {
        button += Icon(FAIcon.FolderOpen).apply {
            anchor = Anchor.CenterRight
            origin = Anchor.CenterRight
            // Already tinted by the button.
            color = Colors.White
        }
        updateButton()
    }


    /**
     * Opens the platform's file picker.
     */
    fun pick() = Platform.pickFiles(filter) { files ->
        // The pickers let the user choose several files, of which this takes one.
        files.drop(1).forEach(::deleteSafely)

        val file = files.firstOrNull() ?: return@pickFiles
        Verktex.scheduleOnUpdate { setFile(file) }
    }

    /**
     * Takes [file] as if the user had picked it, e.g. for a test.
     */
    fun setFile(file: Path) {
        value = file.name
        onFilePicked?.invoke(file)
    }

    override fun onValueChanged() {
        super.onValueChanged()
        updateButton()
    }

    private fun updateButton() {
        button.text = value.ifEmpty { placeholder }
    }

    private fun deleteSafely(file: Path) {
        try {
            Platform.fileSystem.delete(file, mustExist = false)
        } catch (_: IOException) {
            // It's in the cache, which the system clears.
        }
    }
}
