package com.reco1l.verktex.web

import com.reco1l.verktex.ui.ITextInput

/**
 * Edits the text of an [ITextInput] from what's typed into the page, as the desktop platform's editor
 * does. The caret is always at the end, as it's put there on Android.
 */
internal object TextInputEditor {

    /**
     * Inserts [text] (typed or pasted) at the end, unless the input rejects it.
     */
    fun insert(input: ITextInput, text: String): Boolean {
        if (text.isEmpty()) return false

        val result = input.value + text
        if (!isTextAccepted(input, text, result)) {
            input.notifyInputError()
            return false
        }

        input.value = result
        return true
    }

    /**
     * Deletes the last code point, a surrogate pair at once.
     */
    fun deleteLast(input: ITextInput): Boolean {
        val value = input.value
        if (value.isEmpty()) return false

        val end = value.length
        val start = if (end >= 2 && value[end - 1].isLowSurrogate() && value[end - 2].isHighSurrogate()) end - 2 else end - 1
        val result = value.substring(0, start)

        if (!input.isTextValid(result)) {
            input.notifyInputError()
            return false
        }

        input.value = result
        return true
    }

    private fun isTextAccepted(input: ITextInput, inserted: String, result: String): Boolean {
        if (input.maxCharacters > 0 && codePointCount(result) > input.maxCharacters) {
            return false
        }

        var index = 0
        while (index < inserted.length) {
            val charCount = if (inserted[index].isHighSurrogate() && index + 1 < inserted.length && inserted[index + 1].isLowSurrogate()) 2 else 1
            if (!input.isCharacterAllowed(inserted.substring(index, index + charCount))) {
                return false
            }
            index += charCount
        }

        return input.isTextValid(result)
    }

    private fun codePointCount(text: String): Int {
        var count = 0
        var index = 0
        while (index < text.length) {
            index += if (text[index].isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) 2 else 1
            count++
        }
        return count
    }
}
