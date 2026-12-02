package com.reco1l.verktex.bindables

/**
 * The bindings a component made through [bind], released at once ([release]) as it's detached from its
 * parent, so that a component following a longer-lived bindable doesn't stay referenced by it.
 */
class ComponentBindings {

    private val releases = mutableListOf<() -> Unit>()

    /**
     * Calls [listener] with each change of [bindable], and right away with its value when
     * [runOnceImmediately] is true, until the component is detached.
     */
    fun <T> bind(bindable: Bindable<T>, runOnceImmediately: Boolean = true, listener: (ValueChangedEvent<T>) -> Unit) {
        releases += bindable.bindValueChanged(runOnceImmediately, listener)
    }

    /**
     * Calls [listener] with each change of [list], and right away with its items when [runOnceImmediately]
     * is true, until the component is detached.
     */
    fun <T> bind(list: BindableList<T>, runOnceImmediately: Boolean = true, listener: (ListChangedEvent<T>) -> Unit) {
        releases += list.bindCollectionChanged(runOnceImmediately, listener)
    }

    /**
     * Removes every listener made through [bind].
     */
    fun release() {
        releases.forEach { it() }
        releases.clear()
    }
}
