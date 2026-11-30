package com.reco1l.verktex.ui

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.container.Container

/**
 * The theme of a [Component] ([Component.theme]): the one it overrides for itself and its children, the
 * one it resolves its [themed] values with, and what is applied again when it changes.
 *
 * A change of [Verktex.theme] or of what themed sizes depend on (the font scale, the density) is
 * applied on the component's next update, as locale bindings are ([LocaleScope]), so components out of
 * the tree catch up once they're updated again. A change of [override], or attaching the component
 * under another theme, is applied right away to the component and its children.
 */
class ThemeScope internal constructor(
    private val owner: Component,
) : BindingScope<ThemeBinding>(
    // Verktex.themeVersion isn't otherwise read while constructing, since components are also
    // constructed while Verktex is: an Int field reads 0 until it's initialized.
    Verktex.themeVersion
) {

    /**
     * The theme of the component and its children, or null to use the one of its parent.
     *
     * Changing it resolves the [themed] values of the component and its children again, as a change
     * of [Verktex.theme] does. Values assigned without [themed] stay as they are.
     */
    var override: Theme? = null
        set(value) {
            if (field != value) {
                field = value
                reapply()
            }
        }

    /**
     * The theme the [themed] values of the component resolve with: its own [override], the one of the
     * closest parent with one, or [Verktex.theme].
     */
    val resolved: Theme
        get() = override ?: owner.parent?.theme?.resolved ?: Verktex.theme

    // The theme the bindings were last applied with, null for the global theme, which values assigned
    // while constructing resolve with since the component has no parent yet. It's not read here since
    // components are also constructed while Verktex is.
    private var bound: Theme? = null

    /**
     * Whether the bindings were applied with another theme than the one the component resolves with now,
     * e.g. after it was attached under another theme.
     */
    internal val isStale: Boolean
        get() = (bound ?: Verktex.theme) !== resolved


    /**
     * Calls [apply] with the value [resolve] returns for the theme of the component, now and whenever the
     * theme changes, for values without a [themed] form. Binding with the same [key] again replaces the
     * previous binding.
     */
    fun <T> bind(key: Any, resolve: Theme.() -> T, apply: (T) -> Unit) {
        val binding = ThemeBinding { theme -> apply(theme.resolve()) }
        setBinding(key, binding)
        binding.apply(resolved)
    }

    /**
     * Resolves the [themed] values of the component and its children again right away, for when they
     * depend on a state that changed (e.g. the variant of a button) or their theme did (its [override],
     * or the one it's attached under). Components whose theme changed are told with
     * [Component.onThemeChanged]. A change of [Verktex.theme] is applied on the next update instead.
     */
    fun reapply() {
        val apply: (Component) -> Unit = { component ->
            component.theme.applyBindings()
            component.background.reapplyTheme()
        }
        if (owner is Container) owner.propagate(apply) else apply(owner)
    }

    override val currentVersion: Int
        get() = Verktex.themeVersion

    // Tells the component when the theme it applied changed: another version of the global one, or
    // another theme, e.g. after its override changed. Reapplying the same one doesn't.
    override fun applyAll(bindings: List<ThemeBinding>, versionChanged: Boolean) {
        val theme = resolved
        val themeChanged = versionChanged || (bound ?: Verktex.theme) !== theme
        bound = theme
        bindings.forEach { it.apply(theme) }

        if (themeChanged) {
            owner.onThemeChanged()
        }
    }
}
