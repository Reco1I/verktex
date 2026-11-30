package com.reco1l.verktex.ui

/**
 * The bindings of a [Component] to something that changes over time, such as its theme ([ThemeScope])
 * or the strings of the locale ([LocaleScope]), applied again on the component's next update after
 * the [currentVersion] of what they depend on changed. Components out of the tree catch up once
 * they're updated again.
 *
 * Bindings are kept by key: binding with the same key again replaces the previous binding, and
 * [unbind] keeps the last value it applied. Each scope binds in its own way, applying the binding
 * right away.
 */
abstract class BindingScope<B : Any> internal constructor(

    /**
     * The version the bindings were last applied with.
     */
    private var appliedVersion: Int,
) {

    private var bindings: LinkedHashMap<Any, B>? = null

    /**
     * The version of what the bindings depend on, increased whenever they could apply differently.
     */
    internal abstract val currentVersion: Int


    /**
     * Removes the binding with the given [key], keeping its last value.
     */
    fun unbind(key: Any) {
        setBinding(key, null)
    }

    internal fun setBinding(key: Any, binding: B?) {
        if (binding == null) {
            bindings?.remove(key)
            return
        }
        val bindings = bindings ?: LinkedHashMap<Any, B>().also { bindings = it }
        bindings[key] = binding
    }

    /**
     * Applies the bindings again if what they depend on changed since they were applied. Called on
     * every update of the component.
     */
    internal fun applyIfChanged() {
        if (appliedVersion != currentVersion) {
            applyBindings()
        }
    }

    /**
     * Applies every binding with the current state of what they depend on.
     */
    internal fun applyBindings() {
        val version = currentVersion
        val versionChanged = appliedVersion != version
        appliedVersion = version
        // Bindings may add or remove bindings while they're applied.
        applyAll(bindings?.values?.toList() ?: emptyList(), versionChanged)
    }

    /**
     * Applies [bindings] with the current state of what they depend on, which changed since they were
     * last applied if [versionChanged].
     */
    internal abstract fun applyAll(bindings: List<B>, versionChanged: Boolean)
}
