package com.reco1l.verktex.ui

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.input.KeyboardEvent

/**
 * A component that can hold the focus, the one component of the engine receiving the keyboard: a text
 * input while typed in, or any control operated with keys. At most one is focused at a time
 * ([Verktex.focusedComponent]), moved with [focus] and [blur]; the engine takes it away when the component
 * is pressed outside of, detached, hidden or can't be focused anymore ([canFocus]).
 */
interface IFocusable {

    /**
     * Whether this component can take the focus now, e.g. false while disabled. Once it's false, a focused
     * component loses the focus on the next update.
     */
    val canFocus: Boolean

    /**
     * Whether moving the focus with the keyboard (Tab) stops on this component, see `docs/plans/focus.md`.
     */
    val acceptsKeyboardFocus: Boolean
        get() = canFocus

    /**
     * Called when the component gained the focus, after [Verktex.focusedComponent] became this one.
     */
    fun onFocusGained(reason: FocusReason) {}

    /**
     * Called when the component lost the focus, after [Verktex.focusedComponent] stopped being this one.
     */
    fun onFocusLost() {}

    /**
     * Receives the keys while the component is focused, before any other component. Returns whether it
     * consumed the event, which then goes nowhere else.
     */
    fun onFocusedKeyEvent(event: KeyboardEvent): Boolean = false
}

/**
 * Why a component gained the focus, see [IFocusable.onFocusGained].
 */
enum class FocusReason {

    /**
     * The component was pressed.
     */
    Pointer,

    /**
     * The focus was moved to it with the keyboard, e.g. with Tab: it should show that it's focused.
     */
    Keyboard,

    /**
     * Code focused it, e.g. a dialog focusing its input as it shows.
     */
    Programmatic
}

/**
 * Whether this component holds the focus, see [IFocusable].
 */
val IFocusable.isFocused: Boolean
    get() = Verktex.focusedComponent === this

/**
 * Gives the focus to this component, taking it from the one holding it. Returns false if it can't be
 * focused, see [IFocusable.canFocus].
 */
fun IFocusable.focus(reason: FocusReason = FocusReason.Programmatic): Boolean = Verktex.requestFocus(this, reason)

/**
 * Takes the focus away from this component, if it holds it.
 */
fun IFocusable.blur() {
    if (isFocused) Verktex.clearFocus()
}
