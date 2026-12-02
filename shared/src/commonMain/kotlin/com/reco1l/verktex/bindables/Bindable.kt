package com.reco1l.verktex.bindables

/**
 * A change of a [Bindable]'s value, from [oldValue] to [newValue].
 */
class ValueChangedEvent<T>(val oldValue: T, val newValue: T)

/**
 * A value others can follow: listeners are told of each change
 * ([bindValueChanged]), and bindables bound together ([bindTo]) share their value, a change to one
 * setting the others.
 *
 * Listeners are called on the thread that sets the value. A disabled bindable ([disabled]) can't be
 * set, so that what only reads it can't change it.
 *
 * @param default The value it starts with, and is reset to by [setDefault].
 */
open class Bindable<T>(default: T) {

    /**
     * The value [setDefault] gives back.
     */
    var default: T = default

    /**
     * Whether the value can't be set: setting it throws.
     */
    var disabled = false
        set(value) {
            if (field == value) {
                return
            }
            field = value
            bindings.forEach { it.disabled = value }
        }

    /**
     * The value, which tells the listeners and the bindables bound to this one as it changes.
     */
    var value: T
        get() = current
        set(value) {
            check(!disabled) { "Can't set the value of a disabled bindable." }
            setValue(value, source = null)
        }

    private var current: T = default

    private val listeners = mutableListOf<(ValueChangedEvent<T>) -> Unit>()

    // The bindables this one shares its value with.
    private val bindings = mutableListOf<Bindable<T>>()

    /**
     * Calls [listener] with each change of the value, and right away with the current value when
     * [runOnceImmediately] is true.
     *
     * @return What removes the listener.
     */
    fun bindValueChanged(runOnceImmediately: Boolean = false, listener: (ValueChangedEvent<T>) -> Unit): () -> Unit {
        listeners += listener

        if (runOnceImmediately) {
            listener(ValueChangedEvent(value, value))
        }

        return { listeners -= listener }
    }

    /**
     * Shares the value with [other], two-way: this one takes its value and disabled state, then a change
     * to either sets the other.
     */
    open fun bindTo(other: Bindable<T>) {
        if (other === this || other in bindings) {
            return
        }

        setValue(other.value, source = other)
        disabled = other.disabled

        bindings += other
        other.bindings += this
    }

    /**
     * A new bindable bound to this one, for something that follows it and is later released
     * ([unbindAll]) without touching the others bound to it.
     */
    open fun getBoundCopy(): Bindable<T> = Bindable(default).also { it.bindTo(this) }

    /**
     * Gives the value back its [default].
     */
    fun setDefault() {
        value = default
    }

    /**
     * Removes every listener.
     */
    fun unbindEvents() {
        listeners.clear()
    }

    /**
     * Stops sharing the value with the bindables bound to this one.
     */
    fun unbindBindings() {
        for (binding in bindings) {
            binding.bindings -= this
        }
        bindings.clear()
    }

    /**
     * Removes every listener and every binding.
     */
    fun unbindAll() {
        unbindEvents()
        unbindBindings()
    }

    /**
     * The value given to [setValue], adjusted, e.g. clamped by a [BindableNumber].
     */
    protected open fun coerce(value: T): T = value

    private fun setValue(newValue: T, source: Bindable<T>?) {
        val coerced = coerce(newValue)
        val oldValue = current

        if (oldValue == coerced) {
            return
        }

        current = coerced

        val event = ValueChangedEvent(oldValue, coerced)
        // Copied, so that a listener may remove itself or bind others.
        for (listener in listeners.toList()) {
            listener(event)
        }

        for (binding in bindings.toList()) {
            if (binding !== source) {
                binding.setValue(coerced, source = this)
            }
        }
    }

    override fun toString() = "Bindable($value)"
}
