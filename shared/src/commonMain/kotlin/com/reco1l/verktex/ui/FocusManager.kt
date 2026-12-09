package com.reco1l.verktex.ui

import com.reco1l.verktex.input.KeyboardEvent

/**
 * Keeps which [IFocusable] holds the focus, see [com.reco1l.verktex.Verktex.focusedComponent]. Components
 * reach it through the engine; it's its own class so it can be tested without one.
 *
 * [isRoot] tells whether a component without a parent is one of the roots of the tree receiving input:
 * a focused component under any other (detached, or in a scene covered by another) loses the focus.
 */
internal class FocusManager(private val isRoot: (Component) -> Boolean) {

    /**
     * The focused component, null while none is.
     */
    var focused: IFocusable? = null
        private set

    // Increased on each change, so a change made from a callback of another wins over it.
    private var changeCount = 0

    // The focusable component pressed since the last press outside of the focused one, which takes the
    // focus when released (or lets it go when the press ends otherwise), see onPointerDown.
    private var pressedFocusable: IFocusable? = null


    /**
     * Gives the focus to [component], taking it from the focused one. Returns false if it can't be focused.
     */
    fun requestFocus(component: IFocusable, reason: FocusReason): Boolean {
        if (!component.canFocus) return false
        if (component === focused) return true

        pressedFocusable = null
        val previous = focused
        val change = ++changeCount

        // Changed before the callbacks, so the previous component sees it lost the focus.
        focused = component
        previous?.onFocusLost()

        // The previous component moved the focus elsewhere while losing it.
        if (change != changeCount) return focused === component

        component.onFocusGained(reason)
        return true
    }

    /**
     * Takes the focus away from the focused component.
     */
    fun clearFocus() {
        pressedFocusable = null
        val previous = focused ?: return
        changeCount++

        focused = null
        previous.onFocusLost()
    }

    /**
     * Takes the focus away when the focused component can't keep it anymore: it's no longer in the tree
     * receiving input, it or one of its parents is hidden, or it can't be focused. Called on each update,
     * and as scenes change.
     */
    fun validate() {
        val focused = focused ?: return
        if (!focused.canFocus || (focused is Component && !isShownInTree(focused))) {
            clearFocus()
        }
    }

    private fun isShownInTree(component: Component): Boolean {
        var current = component
        while (true) {
            if (!current.isVisible) return false
            current = current.parent ?: return isRoot(current)
        }
    }

    /**
     * Called before a press at [x], [y] (scene space) goes to the components: a press outside of the
     * focused component takes its focus away, unless it's on another focusable component, which is to
     * take it when the press is released ([onFocusablePressed]).
     */
    fun beforePointerDown(x: Float, y: Float) {
        val focused = focused
        pressedFocusable = null
        pendingClear = focused is Component && !focused.containsScenePoint(x, y)
    }

    /**
     * Called once the press of [beforePointerDown] went to the components.
     */
    fun afterPointerDown() {
        if (pendingClear && pressedFocusable == null) {
            clearFocus()
        }
        pendingClear = false
    }

    // Whether the press being dispatched is outside of the focused component.
    private var pendingClear = false

    /**
     * Called by a focusable component taking a press it focuses on when released, so the press doesn't
     * take the focus from the focused component meanwhile (e.g. hiding the keyboard to show it again).
     */
    fun onFocusablePressed(component: IFocusable) {
        if (pendingClear) pressedFocusable = component
    }

    /**
     * Called by the component of [onFocusablePressed] when its press ended without it taking the focus
     * (e.g. released outside of it, or cancelled by a scroll): the focus it kept is taken away then.
     */
    fun onFocusablePressEnded(component: IFocusable) {
        if (pressedFocusable === component) {
            pressedFocusable = null
            clearFocus()
        }
    }

    /**
     * Gives [event] to the focused component first. Returns whether it consumed it.
     */
    fun dispatchKey(event: KeyboardEvent): Boolean = focused?.onFocusedKeyEvent(event) == true
}
