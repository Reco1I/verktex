package com.reco1l.verktex.web

import com.reco1l.verktex.input.KeyboardEvent.Key

/**
 * The engine's key for a `KeyboardEvent.code`, the physical key whatever the layout, [Key.Unknown]
 * for the ones it has none for.
 */
internal fun codeToKey(code: String): Key {
    if (code.length == 4 && code.startsWith("Key")) {
        val letter = code[3]
        if (letter in 'A'..'Z') return Key.entries[Key.A.ordinal + (letter - 'A')]
    }
    if (code.length == 6 && code.startsWith("Digit") && code[5] in '0'..'9') {
        return Key.entries[Key.Digit0.ordinal + (code[5] - '0')]
    }
    if (code.length == 7 && code.startsWith("Numpad") && code[6] in '0'..'9') {
        return Key.entries[Key.Digit0.ordinal + (code[6] - '0')]
    }
    if (code.startsWith("F") && code.length in 2..3) {
        val number = code.substring(1).toIntOrNull()
        if (number != null && number in 1..12) return Key.entries[Key.F1.ordinal + (number - 1)]
    }

    return when (code) {
        "ShiftLeft", "ShiftRight" -> Key.Shift
        "ControlLeft", "ControlRight" -> Key.Ctrl
        "AltLeft", "AltRight" -> Key.Alt
        "MetaLeft", "MetaRight", "OSLeft", "OSRight" -> Key.Meta

        "ArrowUp" -> Key.Up
        "ArrowDown" -> Key.Down
        "ArrowLeft" -> Key.Left
        "ArrowRight" -> Key.Right
        "Home" -> Key.Home
        "End" -> Key.End
        "PageUp" -> Key.PageUp
        "PageDown" -> Key.PageDown
        "Insert" -> Key.Insert
        "Delete" -> Key.Delete

        "Backspace" -> Key.Backspace
        "Enter", "NumpadEnter" -> Key.Enter
        "Escape" -> Key.Escape
        "BrowserBack" -> Key.Back
        "ContextMenu" -> Key.Menu
        "Tab" -> Key.Tab
        "Space" -> Key.Space

        "Minus", "NumpadSubtract" -> Key.Minus
        "Equal", "NumpadEqual" -> Key.Equal
        "BracketLeft" -> Key.LeftBracket
        "BracketRight" -> Key.RightBracket
        "Backslash" -> Key.Backslash
        "Semicolon" -> Key.Semicolon
        "Quote" -> Key.Apostrophe
        "Comma" -> Key.Comma
        "Period", "NumpadDecimal" -> Key.Period
        "Slash", "NumpadDivide" -> Key.Slash
        "Backquote" -> Key.Grave

        else -> Key.Unknown
    }
}
