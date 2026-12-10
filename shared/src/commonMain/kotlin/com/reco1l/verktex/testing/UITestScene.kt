package com.reco1l.verktex.testing

import com.reco1l.verktex.input.ScrollEvent
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.Logger
import com.reco1l.verktex.PlatformTarget
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.SafeAreaRoot
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.container.clickableContainer
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.time.derive
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.control.Checkbox
import com.reco1l.verktex.ui.control.ColorPicker
import com.reco1l.verktex.ui.control.ColorSwatch
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.control.seekBar
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformTime
import com.reco1l.verktex.ui.transformsEndTime

/**
 * A scene listing [UITestSuite]s on the left, as a tree of their tests and the tests' subsections, and showing the
 * selected [UITest] on the right, with the test's steps in a sidebar next to it.
 *
 * @param initialTest The id (`suite/test`, or `suite/test/subsection`) or the name of the test to open first.
 * @param onTestSelected Called with the id of a test when it's opened.
 * @param initialSafeArea The safe area simulated first, where the window has none (on desktop).
 * @param onSafeAreaSelected Called with the simulated safe area when another one is chosen.
 * @param runsSteps Whether the steps of the first test are run in sequence as soon as it's shown, as Run all
 * does, e.g. to check them from the command line, whose output has the log.
 * @param initialRate The rate of the stage's clock at first, which steps and gestures play at, e.g. faster to check
 * them sooner.
 * @param onStepsRun Called once the steps run with [runsSteps] ended.
 */
class UITestScene(
    private val suites: List<UITestSuite>,
    initialTest: String? = null,
    private val onTestSelected: (id: String) -> Unit = {},
    initialSafeArea: SimulatedSafeArea = SimulatedSafeArea.None,
    private val onSafeAreaSelected: (SimulatedSafeArea) -> Unit = {},
    private var runsSteps: Boolean = false,
    initialRate: Float = 1f,
    private val onStepsRun: () -> Unit = {},
) : Scene(), SafeAreaRoot {

    // A suite of the tests list: its header and the column of its tests, collapsed with it.
    private class SuiteRow(val header: TextButton, val chevron: Icon, val children: LinearContainer) {
        var isExpanded = true
    }

    // A test of the tests list: its button and the column of its subsections, which are only known once it's built.
    private class TestRow(val button: TextButton, val chevron: Icon, val subsectionList: LinearContainer) {
        var isExpanded = false
        var subsections = emptyList<String>()
        val subsectionButtons = mutableMapOf<String, TextButton>()
    }

    private val suiteRows = mutableMapOf<UITestSuite, SuiteRow>()

    private val testRows = mutableMapOf<UITest, TestRow>()

    // Assigned from the builders in init.
    private lateinit var titleText: Text
    private lateinit var logText: Text
    private lateinit var stageHost: Container
    private lateinit var stepsSidebar: Container
    private lateinit var stepsList: LinearContainer
    private lateinit var optionsButton: IconButton

    // Holds the stage and its overlays, scaled down when the tests are shown at the window size.
    private val viewport = object : Container() {
        override fun drawContent(renderer: Renderer) {
            if (!outlinesComponents) {
                return super.drawContent(renderer)
            }

            // Only what the test shows is outlined, not the browser.
            isOutliningBoundaries = true
            try {
                super.drawContent(renderer)
            } finally {
                isOutliningBoundaries = false
            }
        }


        // Scaled to fit, it's bigger than the area it's shown in.
        override fun adjustParentConstraints(constraints: LayoutConstraints): LayoutConstraints {
            if (!isFittingWindow || virtualWidth <= 0f || virtualHeight <= 0f) {
                return constraints
            }
            return LayoutConstraints(minWidth = virtualWidth, maxWidth = virtualWidth, minHeight = virtualHeight, maxHeight = virtualHeight)
        }
    }.apply {
        background = Background.Component(GridBackground())
        anchor = Anchor.Center
        origin = Anchor.Center
        scaleOrigin = Anchor.Center
        // What goes past the window in the game, e.g. the beatmap carrousel, isn't shown either.
        clipping = ClipMode.Bounds
    }

    /**
     * Whether the stage is laid out as wide as the window and scaled down to fit, so scenes look as
     * they do in the game. Its height fills the area, scaled the same. Otherwise it's laid out at
     * the size it has, as components are.
     */
    private var isFittingWindow = true

    /**
     * Whether the scenes of the stage keep the safe area of the window, as they do in the game.
     */
    private var hasSafeArea = true

    /**
     * Whether the browser can give the window a [SimulatedSafeArea]: on desktop and the web, which have
     * none. Android's window has the device's, which it would replace with its own on the next change.
     */
    private val canSimulateSafeArea = Platform.target == PlatformTarget.Desktop || Platform.target == PlatformTarget.Web

    /**
     * The safe area given to the window while the browser is shown. Everything reads it from the
     * window, as on a phone, but the browser itself, which isn't on the phone.
     */
    private var simulatedSafeArea = if (canSimulateSafeArea) initialSafeArea else SimulatedSafeArea.None

    /**
     * Whether the components of the test are outlined with their bounds.
     */
    private var outlinesComponents = false

    // The size the viewport is laid out at while fitting the window, before it's scaled.
    private var virtualWidth = 0f
    private var virtualHeight = 0f

    private val logLines = ArrayDeque<String>()

    private val stageClock = Verktex.clock.derive().apply { rate = initialRate }

    // Whether the running sequence is the one started for runsSteps.
    private var isInitialRun = false

    // The browser is drawn flat, with square corners, filled buttons and the system font, so it can
    // be told apart from the components under test, which use the global theme.
    private val flatTheme = Theme(
        palette = Verktex.theme.palette,
        radius = Theme.FixedSizeBreakpoints(0f.dip, 0f.dip, 0f.dip, 0f.dip, 0f.dip),
    ).let { theme ->
        // Without the bezel and shadow of buttons and cards.
        Theme(
            palette = theme.palette,
            radius = theme.radius,
            typography = theme.typography.withFamily(BuiltIn.Fonts.System.name),
            buttonStyle = theme.buttonStyle.withoutElevation(),
            cardStyle = theme.cardStyle.withoutElevation(),
        )
    }

    private var currentSuite: UITestSuite? = null

    private var currentTest: UITest? = null

    // The subsection shown of the current test, kept while it's reloaded.
    private var currentSubsection: String? = null

    private var currentStage: UITestStage? = null

    private var pendingTest: TestLocation? = null

    private var currentOverlayLayer: OverlayLayer? = null

    private lateinit var emulationAlert: LinearContainer

    // Where the emulated input points, drawn over the stage as a mouse cursor would be: a white ring.
    private val virtualPointer = Container().apply {
        width = 24f.dip
        height = 24f.dip
        origin = Anchor.Center
        scaleOrigin = Anchor.Center
        alpha = 0f
        isVisible = false

        +Box().apply {
            width = fill()
            height = fill()
            radius = CornerRadius(12f.dip)
            color = Color3(1f, 1f, 1f)
        }
        +Box().apply {
            width = 16f.dip
            height = 16f.dip
            anchor = Anchor.Center
            origin = Anchor.Center
            radius = CornerRadius(8f.dip)
            color = Color3(0f, 0f, 0f)
            alpha = 0.5f
        }
    }

    private val virtualPointerFade = virtualPointer.transitionSlot()
    private val virtualPointerPress = virtualPointer.transitionSlot()
    private val emulationAlertFade by lazy { emulationAlert.transitionSlot() }

    private var wasEmulating = false
    private var wasPressing = false

    // The user's pointers pressed on the stage while it emulated input, ignored until they're released.
    private val ignoredPointers = mutableSetOf<Int>()
    private var backgroundIndex = 0


    init {
        background = Background.Color(BROWSER_BACKGROUND)

        linearContainer {
            orientation = LinearContainer.Orientation.Horizontal
            width = fill()
            height = fill()

            scrollableContainer {
                theme.override = flatTheme
                scrollAxes = Axis.Y
                width = 220f.dip
                height = fill()
                background = Background.Color(Verktex.theme.palette.surface)

                linearContainer {
                    orientation = LinearContainer.Orientation.Vertical
                    width = fill()
                    padding = Padding(8f.dip)
                    spacing = 2f.dip

                    // A tree: each suite collapses its tests, and each test the subsections it's known to have.
                    for (suite in suites) {
                        val header = textButton {
                            text = suite.name
                            width = fill()
                            height = wrap()
                            alignment = Anchor.CenterLeft
                            variant = Button.Variant.Ghost
                            density = Button.Density.Small
                            padding = TREE_ROW_PADDING
                            onActionUp = { suiteRows[suite]?.let { setExpanded(it, !it.isExpanded) } }
                        }
                        val suiteChevron = header.chevron()
                        val children = linearContainer {
                            orientation = LinearContainer.Orientation.Vertical
                            width = fill()
                            spacing = 2f.dip
                        }
                        suiteRows[suite] = SuiteRow(header, suiteChevron, children)

                        for (test in suite.tests) {
                            val button = children.textButton {
                                text = test.name
                                width = fill()
                                alignment = Anchor.CenterLeft
                                variant = Button.Variant.Surface
                                density = Button.Density.Small
                                height = wrap()
                                padding = TREE_ROW_PADDING
                                onActionUp = { onTestPressed(suite, test) }
                            }
                            // Only once it's known to have subsections.
                            val testChevron = button.chevron().apply { isVisible = false }
                            val subsections = children.linearContainer {
                                orientation = LinearContainer.Orientation.Vertical
                                width = fill()
                                // Indented under their test.
                                padding = Padding(16f.dip, 0f.dip, 0f.dip, 0f.dip)
                                spacing = 2f.dip
                                isVisible = false
                            }
                            testRows[test] = TestRow(button, testChevron, subsections)
                        }
                    }
                }
            }

            linearContainer {
                orientation = LinearContainer.Orientation.Vertical
                width = fill()
                height = fill()

                linearContainer {
                    theme.override = flatTheme
                    orientation = LinearContainer.Orientation.Horizontal
                    width = fill()
                    padding = Padding(12f.dip, 6f.dip)
                    spacing = 4f.dip

                    titleText = text {
                        color = themed { palette.accent }
                        width = fill()
                        height = fill()
                        alignment = Anchor.CenterLeft
                        text = "Select a test"
                        fontSettings = flatTheme.typography.h3
                        // A single line, so a long name doesn't make the toolbar taller.
                        maxLines = 1
                    }

                    iconButton {
                        icon = FAIcon.Pause
                        variant = Button.Variant.Surface
                        onActionUp = {
                            if (stageClock.isRunning) stageClock.pause() else stageClock.start()
                            icon = if (stageClock.isRunning) FAIcon.Pause else FAIcon.Play
                        }
                    }

                    +BrowserSelect<Float>(this@UITestScene, Button.Density.Medium).apply {
                        width = 80f.dip
                        options = RATES.map { Select.Option(it, formatRate(it)) }
                        value = listOf(stageClock.rate)
                        onValueChange = { value ->
                            // Choosing the selected rate again deselects it, which keeps it.
                            val rate = value.firstOrNull()
                            if (rate == null) this.value = listOf(stageClock.rate) else stageClock.rate = rate
                        }
                    }

                    iconButton {
                        icon = FAIcon.ArrowRotateRight
                        variant = Button.Variant.Surface
                        onActionUp = { reload() }
                    }

                    // The rest of the options, in a menu.
                    optionsButton = iconButton {
                        icon = FAIcon.EllipsisVertical
                        variant = Button.Variant.Surface
                        onActionUp = { toggleOptionsMenu() }
                    }
                }

                linearContainer {
                    orientation = LinearContainer.Orientation.Horizontal
                    width = fill()
                    height = fill()

                    // The subsections and steps of the test, shown when it has any.
                    stepsSidebar = scrollableContainer {
                        theme.override = flatTheme
                        scrollAxes = Axis.Y
                        width = 240f.dip
                        height = fill()
                        isVisible = false
                        // Scrolled under the title bar above it otherwise.
                        clipping = ClipMode.Bounds
                        background = Background.Color(Verktex.theme.palette.inset)

                        stepsList = linearContainer {
                            orientation = LinearContainer.Orientation.Vertical
                            width = fill()
                            padding = Padding(8f.dip)
                            spacing = 2f.dip
                        }
                    }

                container {
                    width = fill()
                    height = fill()

                    // The tests run on a clock of their own, so they can be paused or sped up.
                    stageHost = object : Container() {
                        override fun onInputEvent(event: InputEvent): Boolean {
                            // Only the stage's input, the browser around it stays usable.
                            // Keys go on to the browser, presses on the stage stop there.
                            if (isIgnoredWhileEmulating(event)) return event is PointerEvent || event is ScrollEvent
                            return try {
                                super.onInputEvent(event)
                            } catch (e: Exception) {
                                Logger.e(TAG, "Test ${currentTest?.name} failed handling input", e)
                                currentStage?.let { showError(it, e) }
                                true
                            }
                        }

                        override fun onUpdate(clock: FrameClock) {
                            stageClock.processFrame()
                            updateViewport(bounds.width, bounds.height)
                            try {
                                super.onUpdate(stageClock)
                            } catch (e: Exception) {
                                Logger.e(TAG, "Test ${currentTest?.name} failed while updating", e)
                                currentStage?.let { showError(it, e) }
                            }
                            // On the stage's clock, so a sequence pauses and speeds up with it.
                            val elapsed = stageClock.elapsedFrameTime
                            advanceSequence(elapsed)

                            // Between updates, as a platform dispatches real input.
                            currentStage?.let { stage ->
                                Verktex.scheduleOnUpdate { if (stage === currentStage) stage.input.update(elapsed) }
                            }
                        }
                    }.also { +it }

                    stageHost.apply {
                        width = fill()
                        height = fill()
                        clipping = ClipMode.Bounds
                        +viewport
                        // Over the stage and its overlays, clipped with them.
                        +virtualPointer

                        // Shown while the steps emulate input, which the user's own doesn't interfere with meanwhile.
                        // The emulated presses go through it, to what it covers.
                        emulationAlert = object : LinearContainer() {
                            override fun onInputEvent(event: InputEvent) =
                                currentStage?.input?.isDispatching != true && super.onInputEvent(event)
                        }.apply {
                            theme.override = flatTheme
                            orientation = LinearContainer.Orientation.Horizontal
                            anchor = Anchor.TopCenter
                            origin = Anchor.TopCenter
                            y = 8f.dip
                            padding = Padding(12f.dip, 4f.dip, 4f.dip, 4f.dip)
                            spacing = 8f.dip
                            background = Background.Color(Verktex.theme.palette.surface)
                            alpha = 0f
                            isVisible = false

                            icon {
                                color = themed { palette.accent }
                                iconCode = FAIcon.ArrowPointer
                                anchor = Anchor.CenterLeft
                                origin = Anchor.CenterLeft
                            }
                            text {
                                color = themed { palette.accent }
                                anchor = Anchor.CenterLeft
                                origin = Anchor.CenterLeft
                                text = "Emulating input, yours is ignored"
                                fontSettings = flatTheme.typography.smallBody
                            }
                            textButton {
                                text = "Stop"
                                leadingIcon = faSolidIcon(FAIcon.Stop)
                                density = Button.Density.Small
                                variant = Button.Variant.Surface
                                onActionUp = {
                                    stopSequence()
                                    currentStage?.input?.cancel()
                                    log("Stopped emulating input")
                                }
                            }
                        }
                        +emulationAlert
                    }

                    // Over the stage, text doesn't take input so the test below stays usable.
                    logText = text {
                        theme.override = flatTheme
                        width = fill()
                        anchor = Anchor.BottomLeft
                        origin = Anchor.BottomLeft
                        padding = Padding(12f.dip, 6f.dip)
                        fontSettings = flatTheme.typography.caption
                        color = Color3(1f, 1f, 1f)
                        alpha = 0.7f
                        text = " "
                    }
                }
                }
            }
        }

        // Opened once the browser is shown, the scenes pushed by the test go into its stage then.
        pendingTest = initialTest?.let(::findTest)
            ?: suites.firstOrNull()?.let { s -> s.tests.firstOrNull()?.let { TestLocation(s, it, null) } }
    }


    // The browser keeps the window's safe area but the one it simulates for the stage, as it isn't on the phone.
    override val safeArea: Vec4
        get() = if (simulatedSafeArea == SimulatedSafeArea.None) Verktex.windowSafeArea else Vec4.Zero


    override fun onEnter() {
        super.onEnter()
        // Before the test is built, so it's laid out with it from the first frame.
        applySimulatedSafeArea()

        val pending = pendingTest
        if (pending != null) {
            pendingTest = null
            select(pending.suite, pending.test, pending.subsection)
        } else {
            Verktex.sceneHost = currentStage
        }
    }

    override fun onLeave() {
        super.onLeave()

        // Scenes pushed while the browser isn't shown (e.g. by another activity of the engine) are
        // the engine's own.
        if (Verktex.sceneHost === currentStage) {
            Verktex.sceneHost = null
        }

        // Nor do they keep the simulated safe area, it's given back once the browser is shown.
        if (canSimulateSafeArea) {
            val window = Verktex.graphics.window
            window.insets = window.insets.copy(safeArea = Vec4.Zero)
        }
    }


    private class TestLocation(val suite: UITestSuite, val test: UITest, val subsection: String?)

    private fun findTest(query: String): TestLocation? {
        for (suite in suites) {
            for (test in suite.tests) {
                val id = idOf(suite, test)
                if (id.equals(query, true) || test.name.equals(query, true)) {
                    return TestLocation(suite, test, null)
                }
                // A subsection, which is only known once the test is built.
                for (prefix in listOf(id, test.name)) {
                    if (query.length > prefix.length + 1 && query.startsWith("$prefix/", true)) {
                        return TestLocation(suite, test, query.substring(prefix.length + 1))
                    }
                }
            }
        }
        return null
    }

    private fun select(suite: UITestSuite, test: UITest, subsection: String? = null) {
        currentTest?.let { testRows[it]?.button?.isSelected = false }
        currentSuite = suite
        currentTest = test
        currentSubsection = subsection
        testRows[test]?.let {
            it.button.isSelected = true
            // Its subsections are shown once it's built.
            it.isExpanded = true
        }
        suiteRows[suite]?.let { setExpanded(it, true) }
        reload()
    }

    // A chevron at the right edge of a row of the tests list, in the space its padding leaves there.
    private fun TextButton.chevron() = icon {
        iconCode = FAIcon.ChevronDown
        iconSize = themed { buttonStyle[Button.Density.Small].fontSize }
        // Tinted by the button's color, as its text is.
        color = Colors.White
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        x = 20f.dip
    }

    // A test of the list pressed: it opens, or, already open, its subsections are shown or hidden.
    private fun onTestPressed(suite: UITestSuite, test: UITest) {
        val row = testRows[test]
        if (test === currentTest && row != null && row.subsections.isNotEmpty()) {
            setExpanded(row, !row.isExpanded)
        } else {
            select(suite, test)
        }
    }

    private fun setExpanded(row: SuiteRow, isExpanded: Boolean) {
        row.isExpanded = isExpanded
        row.children.isVisible = isExpanded
        row.chevron.iconCode = if (isExpanded) FAIcon.ChevronDown else FAIcon.ChevronRight
    }

    private fun setExpanded(row: TestRow, isExpanded: Boolean) {
        row.isExpanded = isExpanded
        row.subsectionList.isVisible = isExpanded && row.subsections.isNotEmpty()
        row.chevron.isVisible = row.subsections.isNotEmpty()
        row.chevron.iconCode = if (isExpanded) FAIcon.ChevronDown else FAIcon.ChevronRight
    }

    // The subsections of the current test, known once it's built, listed under it on the next update, as it may have
    // been rebuilt from the press of one of them.
    private var pendingSubsections: List<String>? = null

    private fun showSubsections(test: UITest, subsections: List<String>) {
        val row = testRows[test] ?: return

        // The test is the current one, built from the suite chosen.
        val suite = currentSuite ?: return

        if (row.subsections != subsections) {
            row.subsections = subsections
            row.subsectionButtons.clear()
            row.subsectionList.clearChildren()

            for (name in subsections) {
                row.subsectionButtons[name] = row.subsectionList.textButton {
                    text = name
                    width = fill()
                    height = wrap()
                    alignment = Anchor.CenterLeft
                    variant = Button.Variant.Surface
                    density = Button.Density.Small
                    padding = Padding(8f.dip, 6f.dip)
                    onActionUp = { selectSubsection(suite, test, name) }
                }
            }
        }
        setExpanded(row, row.isExpanded)

        // Only the subsection shown is selected, of every test.
        for ((other, otherRow) in testRows) {
            for ((name, button) in otherRow.subsectionButtons) {
                button.isSelected = other === test && name == currentSubsection
            }
        }
    }

    // Chosen from a button of the sidebar, which is built again: the test is reloaded on the next update, out of
    // the dispatch of the click.
    private var pendingSubsection: String? = null

    // A subsection of the tests list pressed: of the current test, it's shown, otherwise its test opens on it.
    private fun selectSubsection(suite: UITestSuite, test: UITest, name: String) {
        if (test !== currentTest) {
            select(suite, test, name)
            return
        }
        if (name == currentSubsection) return
        pendingSubsection = name
    }

    // The steps of the steps sidebar, applied on the next update as it may be replaced from one of its steps.
    private var pendingSteps: List<UITestStep>? = null


    override fun onUpdate(clock: FrameClock) {
        updateEmulation()
        pendingSubsection?.let {
            pendingSubsection = null
            currentSubsection = it
            reload()
        }
        pendingSubsections?.let {
            pendingSubsections = null
            currentTest?.let { test -> showSubsections(test, it) }
        }
        pendingSteps?.let {
            pendingSteps = null
            buildSteps(it)

            // Once the first test's steps are in the sidebar.
            if (runsSteps) {
                runsSteps = false
                isInitialRun = true
                startSequence(it.filter { step -> step.isSequenced }, settlesFirst = true)
            }
        }
        super.onUpdate(clock)
    }

    // Shows the test (and the subsection) shown in the title and tells the host, once it's known.
    private fun updateTitle() {
        val suite = currentSuite ?: return
        val test = currentTest ?: return
        val subsection = currentSubsection

        titleText.text = if (subsection != null) "${suite.name} / ${test.name} / $subsection" else "${suite.name} / ${test.name}"
        onTestSelected(if (subsection != null) "${idOf(suite, test)}/$subsection" else idOf(suite, test))
    }

    /**
     * Builds the current test again on a new stage.
     */
    fun reload() {
        val test = currentTest ?: return

        stopSequence()
        disposeStage()
        viewport.clearChildren()
        logLines.clear()
        logText.text = " "

        val stage = UITestStage(::log)
        viewport += stage
        currentStage = stage
        // What runs after a gesture that failed would act on the wrong state.
        stage.input.onFailure = { stopSequence() }

        // Overlays opened by the test (e.g. modals) are kept inside the stage, above its content,
        // instead of covering the whole browser. A scene, as in the game, keeping the stage's safe area.
        val overlayLayer = OverlayLayer()
        viewport += overlayLayer
        currentOverlayLayer = overlayLayer
        Verktex.overlayHost = overlayLayer
        // Likewise for scenes, they are shown inside the stage.
        Verktex.sceneHost = stage

        var subsectionNames = emptyList<String>()
        try {
            test.build(stage)

            val subsections = stage.subsections
            subsectionNames = subsections.map { it.name }

            if (subsections.isNotEmpty()) {
                val subsection = subsections.firstOrNull { it.name.equals(currentSubsection, true) } ?: subsections.first()
                currentSubsection = subsection.name
                updateTitle()
                subsection.build(stage)
            } else {
                currentSubsection = null
                updateTitle()
            }
        } catch (e: Throwable) {
            Logger.e(TAG, "Failed to build test ${test.name}", e)
            updateTitle()
            showError(stage, e)
        }

        pendingSubsections = subsectionNames
        showSteps(stage.steps.toList())
    }

    /**
     * Lists the steps of the test in the steps sidebar, which is hidden when it has none.
     */
    private fun showSteps(steps: List<UITestStep>) {
        pendingSteps = steps
    }

    private fun buildSteps(steps: List<UITestStep>) {
        stopSequence()
        stepButtons.clear()
        progressBars.clear()
        runButton = null
        stepsList.clearChildren()
        stepsSidebar.isVisible = steps.isNotEmpty()

        fun title(name: String) = stepsList.text {
            text = name
            width = fill()
            fontSettings = flatTheme.typography.caption
            color = themed { palette.accent }
            alpha = 0.9f
            padding = Padding(8f.dip, 12f.dip, 8f.dip, 4f.dip)
        }

        val sequenceSteps = steps.filter { it.isSequenced }

        if (sequenceSteps.isNotEmpty()) {
            runButton = stepsList.textButton {
                width = fill()
                alignment = Anchor.CenterLeft
                variant = Button.Variant.Soft
                density = Button.Density.Small
                height = wrap()
                padding = Padding(8f.dip, 6f.dip)
                onActionUp = { if (sequence != null) stopSequence() else startSequence(sequenceSteps) }
            }
            updateRunButton()
        }

        if (steps.isNotEmpty() && steps.first() !is UITestStepLabel) {
            title("Steps")
        }

        for (step in steps) {
            when (step) {
                is UITestStepLabel -> title(step.name)

                is UITestActionStep -> sequencedStep(step, FAIcon.Play) {
                    onActionUp = { runStep(step) { step.run() } }
                    // Runs the steps in sequence from this one.
                    onActionLongPress = { startSequence(sequenceSteps.subList(sequenceSteps.indexOf(step), sequenceSteps.size)) }
                }

                is UITestWaitStep -> sequencedStep(step, FAIcon.Hourglass) {
                    onActionUp = { log("Waits ${step.seconds} s when run in sequence") }
                }

                is UITestUntilStep -> sequencedStep(step, FAIcon.Clock) {
                    onActionUp = { runStep(step) { log("${step.name}: ${if (step.condition()) "true" else "not yet"}") } }
                }

                is UITestToggleStep -> stepsList.linearContainer {
                    orientation = LinearContainer.Orientation.Horizontal
                    width = fill()
                    padding = Padding(8f.dip, 4f.dip)
                    spacing = 8f.dip

                    val checkbox = Checkbox(step.value).apply {
                        density = Button.Density.Small
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        onValueChange = { value -> runStep(step) { step.value = value } }
                    }
                    +checkbox
                    text {
                        color = themed { palette.accent }
                        text = step.name
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        fontSettings = flatTheme.typography.smallBody
                    }
                    step.onChanged = { checkbox.value = step.value }
                }

                is UITestSliderStep -> stepsList.linearContainer {
                    orientation = LinearContainer.Orientation.Vertical
                    width = fill()
                    padding = Padding(8f.dip, 4f.dip)
                    spacing = 2f.dip

                    val label = text {
                        color = themed { palette.accent }
                        width = fill()
                        fontSettings = flatTheme.typography.smallBody
                        text = "${step.name}: ${step.formattedValue}"
                    }
                    val seekBar = seekBar {
                        width = fill()
                        // Compact, as many may be listed.
                        height = 20f.dip
                        min = step.min
                        max = step.max
                        this.step = step.step
                        value = step.value
                        onValueChange = { value -> runStep(step) { step.value = value } }
                    }
                    step.onChanged = {
                        seekBar.value = step.value
                        label.text = "${step.name}: ${step.formattedValue}"
                    }
                }

                is UITestOptionStep<*> -> stepsList.linearContainer {
                    orientation = LinearContainer.Orientation.Vertical
                    width = fill()
                    padding = Padding(8f.dip, 4f.dip)
                    spacing = 4f.dip

                    text {
                        color = themed { palette.accent }
                        width = fill()
                        fontSettings = flatTheme.typography.smallBody
                        text = step.name
                    }
                    val select = BrowserSelect<Int>(this@UITestScene, Button.Density.Small).apply {
                        width = fill()
                        button.padding = Padding(8f.dip, 6f.dip)
                        options = step.options.indices.map { Select.Option(it, step.labelAt(it)) }
                        value = listOf(step.selectedIndex)
                        onValueChange = { value ->
                            // Choosing the selected option again deselects it, which keeps the step's.
                            val index = value.firstOrNull()
                            if (index == null) {
                                this.value = listOf(step.selectedIndex)
                            } else {
                                runStep(step) { step.select(index) }
                            }
                        }
                    }
                    +select
                    step.onChanged = { select.value = listOf(step.selectedIndex) }
                }

                is UITestColorStep -> stepsList.linearContainer {
                    orientation = LinearContainer.Orientation.Horizontal
                    width = fill()
                    padding = Padding(8f.dip, 4f.dip)
                    spacing = 8f.dip

                    // As a toggle's checkbox: a small swatch, opening the picker below it.
                    val swatch = ColorSwatch(step.value).apply {
                        density = Button.Density.Small
                        isHighlightable = true
                    }
                    val picker = ColorPicker(step.value).apply {
                        // Inset from the menu's edges, so the thumbs at the ends aren't cut by it.
                        padding = themed { Padding(gap.sm) }
                        showAlpha = step.showAlpha
                        onValueChange = { value ->
                            swatch.swatchColor = value
                            runStep(step) { step.value = value }
                        }
                    }
                    val dropdown = Dropdown(swatch).apply { addItem(picker) }

                    clickableContainer {
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        +swatch
                        onActionUp = {
                            if (dropdown.isExpanded) dropdown.hide() else inBrowser { dropdown.show() }
                        }
                    }
                    text {
                        color = themed { palette.accent }
                        text = step.name
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        fontSettings = flatTheme.typography.smallBody
                    }
                    step.onChanged = {
                        picker.value = step.value
                        swatch.swatchColor = step.value
                    }
                }
            }
        }
    }

    //region Sequence

    // With settlesFirst, the first step waits for what the test shows to stop animating, as a step waits for the
    // one before: the test was just opened.
    private class Sequence(val steps: List<UITestStep>, val settlesFirst: Boolean = false) {
        var index = 0
        var current: UITestStep? = null
        var elapsed = 0f
        var expectedDuration = STEP_MIN_DURATION
    }

    private var sequence: Sequence? = null

    private val stepButtons = mutableMapOf<UITestStep, TextButton>()

    private var runButton: TextButton? = null

    private val progressBars = mutableMapOf<UITestStep, Box>()

    private val UITestStep.isSequenced
        get() = this is UITestActionStep || this is UITestWaitStep || this is UITestUntilStep

    private fun startSequence(steps: List<UITestStep>, settlesFirst: Boolean = false) {
        stopSequence()
        sequence = Sequence(steps, settlesFirst)
        updateRunButton()
    }

    private fun stopSequence() {
        val sequence = sequence ?: return
        this.sequence = null
        currentStage?.input?.cancel()
        sequence.current?.let {
            stepButtons[it]?.isSelected = false
            progressBars[it]?.width = Dimension.Zero
        }
        updateRunButton()
    }

    private fun updateRunButton() {
        val button = runButton ?: return
        val isRunning = sequence != null
        button.text = if (isRunning) "Stop" else "Run all"
        button.leadingIcon = faSolidIcon(if (isRunning) FAIcon.Stop else FAIcon.Forward)
    }

    /**
     * Runs the next step of the sequence once the current one is done: an action once what it started stopped
     * animating, a wait once its time passed and an until once its condition is true.
     */
    private fun advanceSequence(elapsed: Float) {
        val sequence = sequence ?: return
        val stage = currentStage ?: return stopSequence()

        sequence.elapsed += elapsed

        when (val current = sequence.current) {
            is UITestActionStep -> {
                showProgress(current, sequence.elapsed / sequence.expectedDuration)
                if (sequence.elapsed < STEP_MIN_DURATION) return
                // The gestures it queued play whatever they take, they fail on their own.
                if (stage.input.isBusy) return
                if (sequence.elapsed < STEP_MAX_DURATION && (isAnimating(stage) || currentOverlayLayer?.let(::isAnimating) == true)) return
            }
            is UITestWaitStep -> {
                showProgress(current, if (current.seconds > 0f) sequence.elapsed / current.seconds else 1f)
                if (sequence.elapsed < current.seconds) return
            }
            is UITestUntilStep -> {
                val isMet = try {
                    current.condition()
                } catch (e: Exception) {
                    Logger.e(TAG, "Step ${current.name} of ${currentTest?.name} failed", e)
                    showError(stage, e)
                    return
                }
                // Unknown, its condition may be met any time: how much of its time it has left.
                showProgress(current, sequence.elapsed / UNTIL_TIMEOUT)
                if (!isMet) {
                    if (sequence.elapsed >= UNTIL_TIMEOUT) {
                        log("Gave up waiting: ${current.name}")
                        stopSequence()
                    }
                    return
                }
            }
            null -> {
                if (sequence.settlesFirst && sequence.elapsed < STEP_MAX_DURATION &&
                    (isAnimating(stage) || currentOverlayLayer?.let(::isAnimating) == true)) return
            }
            else -> {}
        }

        sequence.current?.let {
            stepButtons[it]?.isSelected = false
            progressBars[it]?.width = Dimension.Zero
        }

        if (sequence.index >= sequence.steps.size) {
            log("Ran ${sequence.steps.size} steps")
            stopSequence()
            if (isInitialRun) {
                isInitialRun = false
                onStepsRun()
            }
            return
        }

        val next = sequence.steps[sequence.index++]
        sequence.current = next
        sequence.elapsed = 0f
        stepButtons[next]?.isSelected = true

        if (next is UITestActionStep) {
            runStep(next) { next.run() }

            // As long as the transforms it started, within the time a step may take.
            val remaining = maxOf(remainingTransformTime(stage), currentOverlayLayer?.let(::remainingTransformTime) ?: 0f)
            this.sequence?.expectedDuration = maxOf(remaining.coerceIn(STEP_MIN_DURATION, STEP_MAX_DURATION), stage.input.remainingTime)
        }
    }

    // Shows the virtual pointer and the alert while the steps emulate input.
    private fun updateEmulation() {
        val input = currentStage?.input
        val isEmulating = input?.isBusy == true

        if (isEmulating != wasEmulating) {
            wasEmulating = isEmulating
            if (isEmulating) {
                virtualPointer.isVisible = true
                emulationAlert.isVisible = true
            }
            val target = if (isEmulating) 1f else 0f
            virtualPointerFade.run {
                fadeTo(target, 0.2f, Easing.OutQuint).after { if (!wasEmulating) virtualPointer.isVisible = false }
            }
            emulationAlertFade.run {
                fadeTo(target, 0.2f, Easing.OutQuint).after { if (!wasEmulating) emulationAlert.isVisible = false }
            }
        }

        val isPressing = input?.isPressing == true
        if (isPressing != wasPressing) {
            wasPressing = isPressing
            virtualPointerPress.run { scaleTo(if (isPressing) 0.7f else 1f, 0.1f, Easing.OutQuint) }
        }

        // In the space of the stage's host, which is only moved within the scene.
        input?.pointerPosition?.let {
            val origin = stageHost.toSceneSpace(0f, 0f)
            virtualPointer.x = (it.x - origin.x).px
            virtualPointer.y = (it.y - origin.y).px
        }
    }

    /**
     * Whether the user's [event] is kept from the stage while the steps emulate input on it. Only presses on the
     * stage reach it (the browser around stays usable), and those started while emulating are ignored until they're
     * released. The alert's button, which stops the emulation, isn't.
     */
    private fun isIgnoredWhileEmulating(event: InputEvent): Boolean {
        val input = currentStage?.input ?: return false
        if (input.isDispatching) return false

        // There's a single hover, the mouse's or the emulated pointer's, whichever moved last: the mouse's hovers the
        // browser around the stage but nothing on it.
        if (event is HoverEvent) {
            val pointer = input.pointerPosition
            return input.isBusy && (pointer == null || pointer.x != event.x || pointer.y != event.y)
        }

        if (event is PointerEvent) {
            return when (event.action) {
                PointerEvent.Action.Down -> {
                    val isIgnored = input.isBusy && !emulationAlert.containsScenePoint(event.x, event.y)
                    if (isIgnored) ignoredPointers += event.pointerId
                    isIgnored
                }
                PointerEvent.Action.Move -> event.pointerId in ignoredPointers
                else -> ignoredPointers.remove(event.pointerId)
            }
        }

        return input.isBusy
    }

    private fun showProgress(step: UITestStep, progress: Float) {
        progressBars[step]?.width = progress.coerceIn(0f, 1f).pct
    }

    // How long until the transforms of the component and its descendants end, each on its own clock.
    private fun remainingTransformTime(component: Component): Float {
        var remaining = if (component.isAnimating) component.transformsEndTime() - component.transformTime else 0f
        if (component is Container) {
            for (i in 0 until component.childCount) {
                remaining = maxOf(remaining, remainingTransformTime(component[i]))
            }
        }
        return remaining
    }

    private fun isAnimating(component: Component): Boolean {
        if (component.isAnimating) return true
        if (component is Container) {
            for (i in 0 until component.childCount) {
                if (isAnimating(component[i])) return true
            }
        }
        return false
    }

    //endregion

    /**
     * Adds the button of a step that runs in sequence, with a bar filling its background as the step runs.
     */
    private fun sequencedStep(step: UITestStep, icon: Int, block: TextButton.() -> Unit) = stepsList.container {
        width = fill()

        stepButtons[step] = textButton {
            text = step.name
            width = fill()
            alignment = Anchor.CenterLeft
            variant = Button.Variant.Surface
            density = Button.Density.Small
            // As high as its name, which wraps.
            height = wrap()
            padding = Padding(8f.dip, 6f.dip)
            leadingIcon = faSolidIcon(icon)
            block()
        }

        // Over the button, translucent: boxes let presses through.
        progressBars[step] = box {
            width = Dimension.Zero
            height = fill()
            color = themed { palette.accent }
            alpha = 0.3f
        }
    }

    /**
     * Runs what a step does, showing the error on the stage if it fails as a test failing to build does.
     */
    private inline fun runStep(step: UITestStep, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Logger.e(TAG, "Step ${step.name} of ${currentTest?.name} failed", e)
            currentStage?.let { showError(it, e) }
        }
    }

    /**
     * Closes the current test, so global state it changed is restored before the next one is built.
     */
    private fun disposeStage() {
        currentStage?.dispose()
        currentStage = null

        // Detached before the next test, so singleton overlays (e.g. menus shown with addOverlay)
        // don't keep the parent of the old stage.
        currentOverlayLayer?.clearChildren()
        currentOverlayLayer = null

        Verktex.sceneHost = null
        Verktex.overlayHost = null
    }

    private fun showError(stage: UITestStage, e: Throwable) {
        // The steps act on what the test built, which is gone. Its subsections can still be chosen in the tests list.
        stopSequence()
        stage.dispose()
        showSteps(emptyList())
        currentOverlayLayer?.clearChildren()

        stage.scrollableContainer {
            width = fill()
            height = fill()

            text {
                width = fill()
                padding = Padding(16f.dip)
                color = Colors.Red400
                text = e.stackTraceToString().take(4000)
            }
        }
    }

    /**
     * Gives the window the [simulatedSafeArea], in pixels at the current density.
     */
    private fun applySimulatedSafeArea() {
        if (!canSimulateSafeArea) return

        val area = simulatedSafeArea.toPixels()
        val window = Verktex.graphics.window
        if (window.insets.safeArea != area) {
            window.insets = window.insets.copy(safeArea = area)
        }
    }

    private fun updateViewport(hostWidth: Float, hostHeight: Float) {
        applySimulatedSafeArea()

        val safeArea = if (hasSafeArea) Verktex.graphics.window.insets.safeArea else Vec4.Zero
        currentStage?.safeArea = safeArea
        currentOverlayLayer?.safeArea = safeArea

        if (!isFittingWindow) {
            viewport.width = fill()
            viewport.height = fill()
            viewport.scale = 1f
            return
        }

        val windowWidth = Verktex.graphics.window.windowWidth.toFloat()

        // Before the first layout, a scale of 0 would turn transformations into NaN.
        if (windowWidth <= 0f || hostWidth <= 0f || hostHeight <= 0f) {
            return
        }

        // As wide as the window, and as high as the area once scaled, so it fills it.
        val scale = minOf(hostWidth / windowWidth, 1f)
        virtualWidth = hostWidth / scale
        virtualHeight = hostHeight / scale

        viewport.setSize(virtualWidth, virtualHeight)
        viewport.scale = scale
    }

    /**
     * Runs [block] with the browser as the overlay host, so the menus it opens are shown over the browser, unscaled and
     * not outlined, rather than in the stage: with no host they'd go to [Verktex.scene], the stage's while it shows one.
     */
    private inline fun <T> inBrowser(block: () -> T): T {
        val overlayHost = Verktex.overlayHost
        Verktex.overlayHost = this
        try {
            return block()
        } finally {
            Verktex.overlayHost = overlayHost
        }
    }

    //region Options menu

    private val optionsMenu by lazy { createOptionsMenu() }

    private fun toggleOptionsMenu() {
        val menu = optionsMenu
        if (menu.isExpanded) menu.hide() else inBrowser { menu.show() }
    }

    // A check after the options that are on.
    private fun checkIcon(isOn: Boolean) = if (isOn) faSolidIcon(FAIcon.Check) else null

    private fun createOptionsMenu() = Dropdown(optionsButton).apply {
        addButton {
            text = "Fit to window"
            leadingIcon = faSolidIcon(FAIcon.Mobile)
            trailingIcon = checkIcon(isFittingWindow)
            onActionUp = {
                isFittingWindow = !isFittingWindow
                // Measured again with the constraints of the new mode.
                viewport.invalidateMeasure()
                trailingIcon = checkIcon(isFittingWindow)
                log(if (isFittingWindow) "Laid out at the window size" else "Laid out at the stage size")
            }
        }

        addButton {
            text = "Keep safe area"
            leadingIcon = faSolidIcon(FAIcon.BorderAll)
            trailingIcon = checkIcon(hasSafeArea)
            onActionUp = {
                hasSafeArea = !hasSafeArea
                trailingIcon = checkIcon(hasSafeArea)
                log(if (hasSafeArea) "Scenes keep the safe area" else "Scenes ignore the safe area")
            }
        }

        if (canSimulateSafeArea) {
            addSubmenu({ text = "Simulated safe area"; leadingIcon = faSolidIcon(FAIcon.Mobile) }) {
                val buttons = mutableMapOf<SimulatedSafeArea, TextButton>()
                for (area in SimulatedSafeArea.entries) {
                    buttons[area] = addButton {
                        text = area.label
                        trailingIcon = checkIcon(area == simulatedSafeArea)
                        onActionUp = {
                            if (area != simulatedSafeArea) {
                                simulatedSafeArea = area
                                onSafeAreaSelected(area)
                                log("Simulated safe area: ${area.label}")
                            }
                            buttons.forEach { (a, button) -> button.trailingIcon = checkIcon(a == area) }
                        }
                    }
                }
            }
        }

        addButton {
            text = "Show bounds"
            leadingIcon = faSolidIcon(FAIcon.ObjectGroup)
            trailingIcon = checkIcon(outlinesComponents)
            onActionUp = {
                outlinesComponents = !outlinesComponents
                trailingIcon = checkIcon(outlinesComponents)
                log(if (outlinesComponents) "Showing the bounds of components" else "Hiding the bounds of components")
            }
        }

        addSubmenu({ text = "Background"; leadingIcon = faSolidIcon(FAIcon.Image) }) {
            val buttons = mutableListOf<TextButton>()
            for ((index, option) in BACKGROUNDS.withIndex()) {
                buttons += addButton {
                    text = option.first
                    trailingIcon = checkIcon(index == backgroundIndex)
                    onActionUp = {
                        backgroundIndex = index
                        viewport.background = backgroundOf(index)
                        buttons.forEachIndexed { i, button -> button.trailingIcon = checkIcon(i == index) }
                    }
                }
            }
        }

        addSubmenu({ text = "Accent"; leadingIcon = faSolidIcon(FAIcon.Palette) }) {
            val picker = addItem(ColorPicker(Verktex.theme.palette.accent.alpha(1f)).apply {
                // Inset from the menu's edges, so the thumbs at the ends aren't cut by it.
                padding = themed { Padding(gap.sm) }
                showAlpha = false
                onValueChange = { value -> applyAccent(value.rgb) }
            })
            addButton {
                text = "Reset"
                leadingIcon = faSolidIcon(FAIcon.ArrowRotateLeft)
                onActionUp = {
                    picker.value = Verktex.theme.palette.accent.alpha(1f)
                    // After the picker, which applies what it's set to.
                    viewport.theme.override = null
                    log("Accent reset to the global theme")
                }
            }
        }
    }

    // The background of the stage, the grid or a plain color.
    private fun backgroundOf(index: Int): Background {
        val color = BACKGROUNDS[index].second ?: return Background.Component(GridBackground())
        return Background.Color(color)
    }

    //endregion

    private fun applyAccent(accent: Color3) {
        val base = Verktex.theme
        viewport.theme.override = Theme(
            palette = Theme.ColorPalette(accent),
            radius = base.radius,
            gap = base.gap,
            typography = base.typography,
            controlStyle = base.controlStyle,
            buttonStyle = base.buttonStyle,
            cardStyle = base.cardStyle,
            badgeStyle = base.badgeStyle,
        )
        log("Accent #${(accent.toHex() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()}")
    }

    private fun log(message: String) {
        Logger.i(TAG, message)

        logLines.addLast(message)
        while (logLines.size > MAX_LOG_LINES) {
            logLines.removeFirst()
        }
        logText.text = logLines.joinToString("\n")
    }


    companion object {
        private const val TAG = "UITest"
        private const val MAX_LOG_LINES = 3

        // How long a step of a sequence lasts at least, and at most while what it started keeps animating.
        private const val STEP_MIN_DURATION = 0.25f
        private const val STEP_MAX_DURATION = 5f

        // How long an until step waits for its condition before the sequence stops.
        private const val UNTIL_TIMEOUT = 10f

        // A row of the tests list, with room on its right for its chevron.
        private val TREE_ROW_PADDING = Padding(8f.dip, 6f.dip, 28f.dip, 6f.dip)

        // The browser's own background.
        private val BROWSER_BACKGROUND = Color4(0.08f, 0.08f, 0.1f)

        // The backgrounds the stage can have, by name: the grid (no color) first, the default.
        private val BACKGROUNDS = listOf<Pair<String, Color4?>>(
            "Grid" to null,
            "Dark" to Color4(0.08f, 0.08f, 0.1f),
            "Black" to Color4.Black,
            "Gray" to Color4(0.5f, 0.5f, 0.5f),
            "White" to Color4.White,
        )

        private val RATES = listOf(0.25f, 0.5f, 1f, 2f, 4f)

        private fun formatRate(rate: Float) = "${rate.toString().removeSuffix(".0")}x"

        fun idOf(suite: UITestSuite, test: UITest) = "${suite.name}/${test.name}"
        private fun Theme.Typography.withFamily(family: String): Theme.Typography {
            fun Theme.FontSettings.withFamily() = Theme.FontSettings(size, family, weight, style)
            return Theme.Typography(
                h1 = h1.withFamily(),
                h2 = h2.withFamily(),
                h3 = h3.withFamily(),
                body = body.withFamily(),
                smallBody = smallBody.withFamily(),
                caption = caption.withFamily(),
                smallCaption = smallCaption.withFamily(),
            )
        }
    }
}


/**
 * The default background of the stage: dark gray with a grid, lines every [CELL] and brighter ones every [MAJOR_CELLS]
 * cells, so what a test shows can be told apart from it and measured by eye.
 */
private class GridBackground : Canvas() {

    init {
        width = fill()
        height = fill()
    }

    override fun onDraw(renderer: Renderer) {
        val width = bounds.width
        val height = bounds.height
        val cell = CELL.toPixels().coerceAtLeast(2f)
        val line = 1f.dip.toPixels().coerceAtLeast(1f)

        renderer.drawRect(0f, 0f, width, height, FILL)

        var i = 0
        var x = 0f
        while (x < width) {
            renderer.drawRect(x, 0f, line, height, if (i % MAJOR_CELLS == 0) MAJOR_LINE else MINOR_LINE)
            x += cell
            i++
        }
        i = 0
        var y = 0f
        while (y < height) {
            renderer.drawRect(0f, y, width, line, if (i % MAJOR_CELLS == 0) MAJOR_LINE else MINOR_LINE)
            y += cell
            i++
        }
    }

    companion object {
        private val CELL = 16f.dip
        private const val MAJOR_CELLS = 4

        private val FILL = Color3(0.13f, 0.13f, 0.14f)
        private val MINOR_LINE = Color3(0.17f, 0.17f, 0.18f)
        private val MAJOR_LINE = Color3(0.22f, 0.22f, 0.23f)
    }
}


/**
 * A select of the browser, whose menu is shown over the browser rather than in the stage's overlays,
 * where the components of the test open theirs.
 */
private class BrowserSelect<T : Any>(private val browser: Container, density: Button.Density) : Select<T>() {

    init {
        // As big as the buttons next to it: the toolbar's are medium, the sidebar's small.
        this.density = density
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        val overlayHost = Verktex.overlayHost
        // Not none: the menu would go to the scene the stage shows, if any.
        Verktex.overlayHost = browser
        try {
            return super.onInputEvent(event)
        } finally {
            Verktex.overlayHost = overlayHost
        }
    }
}


/**
 * The layer of the overlays opened by a test, over the stage, keeping the same safe area.
 */
private class OverlayLayer : Scene(), SafeAreaRoot {

    override var safeArea = Vec4.Zero
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }
}
