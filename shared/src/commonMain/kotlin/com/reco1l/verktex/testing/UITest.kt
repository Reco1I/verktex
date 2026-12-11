package com.reco1l.verktex.testing

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.Logger
import com.reco1l.verktex.SceneHost
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.SafeAreaRoot
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.text.text

/**
 * A visual test shown in the UI test browser.
 *
 * @param name The name shown in the list of tests.
 * @param build Fills the [UITestStage] with the components under test. It runs again every time the
 * test is reloaded, on a new stage.
 */
class UITest(val name: String, val build: UITestStage.() -> Unit)

/**
 * A named group of [UITest]s.
 */
open class UITestSuite(val name: String) {

    private val mutableTests = mutableListOf<UITest>()

    /**
     * The tests of this suite, in the order they were added.
     */
    val tests: List<UITest>
        get() = mutableTests

    /**
     * Adds a test to this suite.
     */
    fun test(name: String, build: UITestStage.() -> Unit) {
        mutableTests += UITest(name, build)
    }
}

/**
 * The container a [UITest] builds its components into. It fills the area of the browser next to the
 * list of tests.
 *
 * While the test is shown, the stage is the [Verktex.sceneHost]: scenes pushed with
 * [Verktex.pushScene] are shown inside it, and [Verktex.popScene] never leaves the browser.
 *
 * A scene is tested in isolation: once the stage shows one, the scenes it would open and going
 * back from it are only logged, unless [allowsNavigation] is set.
 */
class UITestStage internal constructor(private val logger: (String) -> Unit) : Container(), SceneHost, SafeAreaRoot {

    private val frameListeners = mutableListOf<(FrameClock) -> Unit>()

    private val disposeListeners = mutableListOf<() -> Unit>()

    private val scenes = ArrayDeque<Scene>()

    /**
     * Whether the scene shown can open other scenes inside the stage and go back from them, instead
     * of being tested on its own.
     */
    var allowsNavigation = false

    /**
     * The safe area what the stage shows keeps, its scenes included, as left, top, right and bottom.
     */
    override var safeArea = Vec4.Zero
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }


    init {
        width = fill()
        height = fill()
    }


    private val mutableSteps = mutableListOf<UITestStep>()

    private val mutableSubsections = mutableListOf<UITestSubsection>()

    /**
     * The steps of the test, in the order they were added, listed in the steps sidebar.
     */
    val steps: List<UITestStep>
        get() = mutableSteps

    /**
     * The subsections of the test, in the order they were added, see [subsection].
     */
    val subsections: List<UITestSubsection>
        get() = mutableSubsections


    /**
     * Emulates the user's input on what the test shows, for its steps to act as a person would: through
     * presses, drags, keys and typing on its components rather than by calling their functions.
     */
    val input = UITestInput { logger(it) }

    /**
     * Shows a message in the log bar of the browser, useful to check callbacks.
     */
    fun log(message: String) = logger(message)

    /**
     * Adds a part of the test the browser shows alone, chosen in the steps sidebar. Its [build] runs
     * on the stage after the test's own, when it's chosen (the first one, until another is), and the
     * steps it adds are listed after the test's. It can be opened directly as `suite/test/subsection`.
     */
    fun subsection(name: String, build: UITestStage.() -> Unit) {
        mutableSubsections += UITestSubsection(name, build)
    }

    /**
     * Adds a title to the steps sidebar, grouping the steps added after it.
     */
    fun stepLabel(name: String) {
        mutableSteps += UITestStepLabel(name)
    }

    /**
     * Adds a step running [action] when it's clicked.
     */
    fun step(name: String, action: () -> Unit) = UITestActionStep(name, action).also { mutableSteps += it }

    /**
     * Adds a step making the steps run in sequence wait [seconds] before the next one.
     */
    fun waitStep(name: String, seconds: Float) = UITestWaitStep(name, seconds).also { mutableSteps += it }

    /**
     * Adds a step making the steps run in sequence wait until [condition] is true before the next one.
     */
    fun untilStep(name: String, condition: () -> Boolean) = UITestUntilStep(name, condition).also { mutableSteps += it }

    /**
     * Adds a step switching something on and off, calling [onChange] with its value now and every time
     * it changes.
     */
    fun toggleStep(name: String, initialValue: Boolean = false, onChange: (Boolean) -> Unit) =
        UITestToggleStep(name, initialValue, onChange).also {
            mutableSteps += it
            it.applyInitial()
        }

    /**
     * Adds a slider choosing a number between [min] and [max] (by [step] when it isn't 0), calling
     * [onChange] with its value now and every time it changes.
     */
    fun sliderStep(
        name: String,
        min: Float,
        max: Float,
        initialValue: Float = min,
        step: Float = 0f,
        format: (Float) -> String = UITestSliderStep.DefaultFormat,
        onChange: (Float) -> Unit,
    ) = UITestSliderStep(name, min, max, step, initialValue, format, onChange).also {
        mutableSteps += it
        it.applyInitial()
    }

    /**
     * Adds a step choosing one of [options], cycling through them when clicked, calling [onChange] with
     * the option chosen now and every time it changes.
     */
    fun <T> optionStep(
        name: String,
        options: List<T>,
        initialValue: T = options.first(),
        label: (T) -> String = { it.toString() },
        onChange: (T) -> Unit,
    ) = UITestOptionStep(name, options, initialValue, label, onChange).also {
        mutableSteps += it
        it.applyInitial()
    }

    /**
     * Adds a step choosing a color with a color picker, with its alpha when [showAlpha], calling
     * [onChange] with the color chosen now and every time it changes.
     */
    fun colorStep(
        name: String,
        initialValue: Color4,
        showAlpha: Boolean = false,
        onChange: (Color4) -> Unit,
    ) = UITestColorStep(name, showAlpha, initialValue, onChange).also {
        mutableSteps += it
        it.applyInitial()
    }

    /**
     * Runs [block] every frame while this test is shown.
     */
    fun onEachFrame(block: (FrameClock) -> Unit) {
        frameListeners += block
    }

    /**
     * Runs [block] when the test is closed or reloaded, after its scenes were popped. Used to restore
     * global state changed by the test. The blocks run in the reverse order they were added.
     */
    fun onDispose(block: () -> Unit) {
        disposeListeners += block
    }

    /**
     * Pushes [scene] into the stage, as [Verktex.pushScene] would do in the test.
     */
    fun <T : Scene> scene(scene: T): T {
        pushScene(scene)
        return scene
    }


    override val currentScene: Scene?
        get() = scenes.lastOrNull()

    override fun pushScene(scene: Scene) {
        val previous = scenes.lastOrNull()

        if (previous != null && !allowsNavigation) {
            log("Blocked opening ${scene::class.simpleName}")
            return
        }

        // Singleton scenes keep the parent of a previous stage otherwise.
        scene.removeSelf()
        scenes.addLast(scene)
        // Above the scenes below it, but under the components of the test, which may control it.
        add(scenes.size - 1, scene)

        if (previous != null) {
            previous.isVisible = false
            previous.onLeave()
        }
        scene.isVisible = true
        scene.onEnter()
    }

    override fun popScene(): Scene? {
        if (scenes.size <= 1 && !allowsNavigation || scenes.isEmpty()) {
            log("Blocked going back")
            return null
        }

        val scene = scenes.removeLast()

        this -= scene
        scene.onLeave()

        scenes.lastOrNull()?.let {
            it.isVisible = true
            it.onEnter()
        }
        return scene
    }

    override fun replaceScene(scene: Scene) {
        val previous = scenes.lastOrNull() ?: return pushScene(scene)

        if (!allowsNavigation) {
            log("Blocked opening ${scene::class.simpleName}")
            return
        }

        scenes.removeLast()
        this -= previous

        // Singleton scenes keep the parent of a previous stage otherwise.
        scene.removeSelf()
        scenes.addLast(scene)
        add(scenes.size - 1, scene)

        previous.onLeave()
        scene.isVisible = true
        scene.onEnter()
    }

    /**
     * Pops the scenes of the test and runs the [onDispose] blocks.
     */
    internal fun dispose() {
        while (scenes.isNotEmpty()) {
            val scene = scenes.removeLast()
            this -= scene
            runCatching { scene.onLeave() }.onFailure { Logger.e(TAG, "Failed to leave scene", it) }
        }

        for (index in disposeListeners.indices.reversed()) {
            runCatching { disposeListeners[index]() }.onFailure { Logger.e(TAG, "Failed to dispose test", it) }
        }
        disposeListeners.clear()
        frameListeners.clear()
        input.cancel()
        mutableSteps.forEach { it.onChanged = null }
        mutableSteps.clear()
        mutableSubsections.clear()
        clearChildren()
    }

    override fun onUpdate(clock: FrameClock) {
        frameListeners.forEach { it(clock) }
        super.onUpdate(clock)
    }


    private companion object {
        const val TAG = "UITest"
    }
}

/**
 * Adds a vertically scrollable column filling the stage, the usual layout to show a set of
 * components.
 */
inline fun UITestStage.column(block: LinearContainer.() -> Unit) = scrollableContainer {
    scrollAxes = Axis.Y
    width = fill()
    height = fill()

    linearContainer {
        orientation = LinearContainer.Orientation.Vertical
        width = fill()
        padding = Padding(16f.dip)
        spacing = 20f.dip
        block()
    }
}

/**
 * Adds a titled row of components, meant to be used inside a [column].
 */
inline fun Container.section(title: String, block: LinearContainer.() -> Unit) = linearContainer {
    orientation = LinearContainer.Orientation.Vertical
    width = fill()
    spacing = 8f.dip

    text {
        text = title
        fontSize = Verktex.theme.typography.caption.size
        color = Color3(1f, 1f, 1f)
        alpha = 0.6f
    }

    linearContainer {
        orientation = LinearContainer.Orientation.Horizontal
        spacing = 8f.dip
        block()
    }
}
