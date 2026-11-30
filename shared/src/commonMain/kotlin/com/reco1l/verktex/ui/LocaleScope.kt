package com.reco1l.verktex.ui

import com.reco1l.verktex.localization.Localization

/**
 * The values of a [Component] ([Component.locale]) that depend on the strings of [Localization], such
 * as a [com.reco1l.verktex.localization.LocalizedString], applied again when they change (e.g. the
 * locale), on the component's next update, see [BindingScope].
 */
class LocaleScope internal constructor() : BindingScope<() -> Unit>(
    // Never applied yet: the first update applies them, in case the strings changed since they were bound.
    -1
) {

    override val currentVersion: Int
        get() = Localization.version


    /**
     * Calls [apply] now, and again when the strings of [Localization] change. Binding with the same
     * [key] again replaces the previous binding.
     */
    fun bind(key: Any, apply: () -> Unit) {
        setBinding(key, apply)
        apply()
    }

    override fun applyAll(bindings: List<() -> Unit>, versionChanged: Boolean) {
        bindings.forEach { it() }
    }
}
