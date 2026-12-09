package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.math.toFixed

/**
 * Something a [UITest] lets the user do to what it shows, listed in the steps sidebar of the browser
 * next to the stage: an action, a toggle, a slider, a choice between options or a color. Steps are added by
 * the test while it's built, see [UITestStage.step].
 *
 * The sidebar runs the actions in sequence, in the order they were added: each waits for the
 * transforms the one before started to end, and for [UITestWaitStep]s and [UITestUntilStep]s.
 */
sealed class UITestStep(val name: String) {

    // Lets the browser show a value the test changed itself.
    internal var onChanged: (() -> Unit)? = null
}

/**
 * A title grouping the steps that follow it in the sidebar.
 */
class UITestStepLabel internal constructor(name: String) : UITestStep(name)

/**
 * A step running an action when it's clicked.
 */
class UITestActionStep internal constructor(name: String, private val action: () -> Unit) : UITestStep(name) {

    /**
     * Runs the action, as clicking the step does.
     */
    fun run() = action()
}

/**
 * A step making the steps run in sequence wait [seconds] before the next one. Clicked alone, it does nothing.
 */
class UITestWaitStep internal constructor(name: String, val seconds: Float) : UITestStep(name)

/**
 * A step making the steps run in sequence wait until [condition] is true before the next one. Clicked alone,
 * it logs whether it is.
 */
class UITestUntilStep internal constructor(name: String, internal val condition: () -> Boolean) : UITestStep(name)

/**
 * A step switching something on and off.
 */
class UITestToggleStep internal constructor(
    name: String,
    initialValue: Boolean,
    private val onChange: (Boolean) -> Unit,
) : UITestStep(name) {

    /**
     * Whether it's on. Setting it calls the step's callback and updates the sidebar.
     */
    var value = initialValue
        set(value) {
            if (field == value) return
            field = value
            onChange(value)
            onChanged?.invoke()
        }

    internal fun applyInitial() = onChange(value)
}

/**
 * A step choosing a number between [min] and [max], by [step] if it isn't 0.
 */
class UITestSliderStep internal constructor(
    name: String,
    val min: Float,
    val max: Float,
    val step: Float,
    initialValue: Float,
    private val format: (Float) -> String,
    private val onChange: (Float) -> Unit,
) : UITestStep(name) {

    /**
     * The value chosen. Setting it calls the step's callback and updates the sidebar.
     */
    var value = initialValue.coerceIn(min, max)
        set(value) {
            val coerced = value.coerceIn(min, max)
            if (field == coerced) return
            field = coerced
            onChange(coerced)
            onChanged?.invoke()
        }

    internal val formattedValue
        get() = format(value)

    internal fun applyInitial() = onChange(value)


    companion object {

        /**
         * Formats a value with two decimals at most.
         */
        val DefaultFormat: (Float) -> String = { value ->
            value.toFixed(2).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
        }

        /**
         * Formats a fraction as a percentage.
         */
        val PercentFormat: (Float) -> String = { "${(it * 100f).toFixed(0)}%" }
    }
}

/**
 * A step choosing one of [options] from a select.
 */
class UITestOptionStep<T> internal constructor(
    name: String,
    val options: List<T>,
    initialValue: T,
    private val label: (T) -> String,
    private val onChange: (T) -> Unit,
) : UITestStep(name) {

    init {
        require(options.isNotEmpty()) { "An option step needs options" }
    }

    /**
     * The option chosen. Setting it calls the step's callback and updates the sidebar.
     */
    var value = initialValue
        set(value) {
            if (field == value) return
            field = value
            onChange(value)
            onChanged?.invoke()
        }

    internal val formattedValue
        get() = label(value)

    internal val selectedIndex
        get() = options.indexOf(value)

    internal fun labelAt(index: Int) = label(options[index])

    internal fun select(index: Int) {
        value = options[index]
    }

    /**
     * Chooses the option after the current one, or the first after the last.
     */
    fun next() {
        value = options[(options.indexOf(value) + 1) % options.size]
    }

    internal fun applyInitial() = onChange(value)
}

/**
 * A step choosing a color with a color picker, opaque unless [showAlpha].
 */
class UITestColorStep internal constructor(
    name: String,
    val showAlpha: Boolean,
    initialValue: Color4,
    private val onChange: (Color4) -> Unit,
) : UITestStep(name) {

    /**
     * The color chosen. Setting it calls the step's callback and updates the sidebar.
     */
    var value = if (showAlpha) initialValue else initialValue.copy(alpha = 1f)
        set(value) {
            if (field == value) return
            field = value
            onChange(value)
            onChanged?.invoke()
        }

    internal fun applyInitial() = onChange(value)
}

/**
 * A part of a [UITest] the browser shows alone, chosen in the steps sidebar: a test made of several
 * demos keeps them apart, each with its own steps. See [UITestStage.subsection].
 */
class UITestSubsection internal constructor(val name: String, internal val build: UITestStage.() -> Unit)
