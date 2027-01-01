package com.reco1l.verktex

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic
import kotlin.time.Duration.Companion.seconds
import com.reco1l.verktex.bindables.Bindable
import com.reco1l.verktex.time.monotonicNanos
import com.reco1l.verktex.ui.Component
import kotlinx.atomicfu.locks.withLock
import com.reco1l.verktex.audio.AudioDriver
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.math.interpolateFloat
import kotlin.math.max
import com.reco1l.verktex.audio.Sounds
import com.reco1l.verktex.fonts.Fonts
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.graphics.FrameSync
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.SystemBasedFrameClock
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.*
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.debug.DebugTools
import com.reco1l.verktex.worker.LoopWorker
import com.reco1l.verktex.worker.RunOnDrawWorker
import com.reco1l.verktex.worker.RunOnUpdateWorker

/**
 * # Verktex Engine
 *
 * This is the main orchestrator, responsible for managing the game main loops and the components to
 * be drawn on screen, as well as dispatching events to the appropriate components.
 *
 * The engine is designed with modularity in mind, allowing for easy customization and extension of
 * its core functionalities:
 *
 * ### Modules of the engine
 *
 * * [graphics]: Responsible for all rendering operations.
 * * [audio]: Responsible for all audio operations.
 *
 * These clases must be initialized before starting the engine using the [start] method. Most
 * supported platforms already provide default implementations for these modules, but they can be
 * replaced with custom implementations if needed.
 *
 * ### Scene Management
 *
 * The engine manages a stack of scenes, where each scene represents a distinct state or screen in the
 * application. Scenes can be pushed onto or popped from the stack, allowing for easy navigation between
 * different parts of the application.
 *
 * ### Multiplatform Support
 *
 * The engine is designed to work across multiple platforms, ensuring a consistent experience regardless of the
 * underlying hardware or operating system.
 * It also provides access to platform-specific functionality, rendering operations, texture management,
 * input handling, and font management. These functionalities can be customized by providing custom
 * implementations for the respective modules.
 *
 * ### Workers and Threading
 *
 * The engine utilizes separate workers for drawing and updating, allowing for efficient rendering and
 * game logic processing. The [drawWorker] handles rendering operations, while the [updateWorker]
 * manages game logic updates. Both workers can be started, paused, resumed, and stopped as needed
 * by the game host.
 *
 *
 * ### Workflow
 *
 * The engine is initialized by the game host, which sets up the necessary modules and handles the
 * application lifecycle events. The engine's main loops for drawing and updating are started using the
 * [start] method.
 *
 * [GameHost] -> ([Renderer], [AudioDriver]) -> [Verktex] -> [Scene] -> [Component]
 *
 * ### Requirements
 * This engine is built up with latest Kotlin language features, the minimum required compiler
 * version is 2.3.
 *
 * @author Reco1l
 */
object Verktex {

    //region Modules

    // Released by dispose: the host and the renderer's window may be an activity, which would
    // otherwise outlive its destruction.
    private var currentHost: GameHost? = null
    private var currentGraphics: Renderer? = null

    /**
     * The game host, responsible for managing the engine's lifecycle and dispatching native events.
     * Only while the engine is initialized, see [isInitialized].
     */
    val host: GameHost
        get() = currentHost ?: throw IllegalStateException("The engine isn't initialized")

    /**
     * The rendered used by the engine. This is responsible for all rendering operations. Only while
     * the engine is initialized, see [isInitialized].
     */
    val graphics: Renderer
        get() = currentGraphics ?: throw IllegalStateException("The engine isn't initialized")

    /**
     * The audio backend used by the engine. This is responsible for all audio operations.
     */
    lateinit var audio: AudioDriver
        private set


    /**
     * The vertical offset of the content caused by the on-screen keyboard, in window pixels. It is
     * zero while the keyboard is hidden and negative while it is shown (content moves up).
     */
    val imeOffset: Float
        get() = graphics.window.insets.offsets.y

    /**
     * The safe area of the window, as left, top, right and bottom, in window pixels: what a padding
     * growing into the safe area ([com.reco1l.verktex.data.Padding.extendIntoSafeArea]) keeps outside
     * of a [com.reco1l.verktex.ui.SafeAreaRoot]. It's shifted up by [imeShift] while the on-screen
     * keyboard would cover the focused input, which can make its top negative. Zero while the engine
     * isn't initialized.
     */
    val windowSafeArea: Vec4
        get() {
            if (!isInitialized) return Vec4.Zero
            val safeArea = graphics.window.insets.safeArea
            return Vec4(safeArea.x, safeArea.y - imeShift, safeArea.z, safeArea.w + imeShift)
        }

    // The window's safe area of the last frame, measuring the roots again when it changes.
    private var lastWindowSafeArea: Vec4? = null

    // The keyboard's shift the roots were last laid out with. Updates run more often than frames are drawn,
    // so it can be behind imeShift.
    private var laidOutImeShift = 0f

    /**
     * Whether [initialize] was called, so the engine has a host, a renderer and an audio driver.
     */
    var isInitialized = false
        private set

    /**
     * The options of the engine, the ones of the host ([GameHost.options]) once [initialize] was
     * called, the defaults before.
     */
    var options = VerktexOptions()
        internal set


    /**
     * Initializes the engine with the specified modules.
     */
    fun initialize(host: GameHost, renderer: Renderer, audio: AudioDriver) {
        if (isInitialized)
            throw IllegalStateException("Engine already initialized!")

        this.options = host.options
        this.resolutionPolicy = host.options.resolutionPolicy
        this.currentGraphics = renderer
        this.audio = audio
        this.currentHost = host

        // Activates the first device, without it no audio can be played.
        audio.enumerateDevices()

        isInitialized = true
    }

    //endregion

    // Made as it's first used: the empty scene is a Scene, whose construction loads this object, so a Scene made
    // before this object is loaded would find its empty scene uninitialized (null) here.
    private val sceneStack by lazy { ArrayDeque<Scene>().apply { addLast(Scene.EmptyScene) } }

    // A scene of its own, so the background is laid out over the whole window, see [background].
    private val backgroundContainer = Scene().apply { followsResolutionPolicy = false }
    // A scene of its own, so overlays are measured and laid out over the whole screen.
    private val overlayContainer = object : Scene() {

        // The overlays behind the topmost one showing a capture are part of the capture.
        override fun firstDrawnChildIndex() = topmostCapture()?.owner?.let { children.indexOf(it) } ?: 0
    }

    // Above the overlays, so the performance overlay stays visible over modals and dialogs.
    private val diagnosticsContainer = Scene()


    /**
     * The clock used across the engine. A frame advances it by at most [MAX_ELAPSED_FRAME_TIME], so that the UI
     * animating on it slows down through a stall instead of skipping ahead. Whatever has to keep to the audio or the
     * wall clock (gameplay, its kept transforms) has a clock of its own.
     */
    @JvmStatic
    val clock: FrameClock
        field = SystemBasedFrameClock().apply { maxElapsedFrameTime = MAX_ELAPSED_FRAME_TIME }

    /**
     * The most a frame advances the engine's [clock] by, in seconds: down to 20 frames per second it keeps to real
     * time, only longer frames (stalls) are cut short.
     */
    const val MAX_ELAPSED_FRAME_TIME = 1f / 20f

    /**
     * The currently active scene. This is the topmost scene in the scene stack, or the current scene
     * of the [sceneHost] when one is set.
     */
    @JvmStatic
    val scene
        get() = sceneHost?.currentScene ?: sceneStack.last()

    /**
     * The topmost scene of the engine's own stack, the one receiving input. It differs from [scene] while a
     * [sceneHost] is set.
     */
    private val rootScene
        get() = sceneStack.last()

    // The scenes of the engine's stack that are drawn and updated from the lowest one: the topmost one, and those below
    // it as long as the one over them shows them. Copied, scenes can change the stack as they update.
    private val shownScenes = ArrayList<Scene>()

    private fun collectShownScenes(): List<Scene> {
        shownScenes.clear()

        var index = sceneStack.lastIndex
        while (index > 0 && sceneStack[index].showsSceneBelow) {
            index--
        }
        for (i in index..sceneStack.lastIndex) {
            shownScenes += sceneStack[i]
        }
        return shownScenes
    }

    /**
     * Whether [scene] is drawn and updated: it's the current one, or the ones over it show it, see
     * [Scene.showsSceneBelow].
     */
    @JvmStatic
    fun isShown(scene: Scene): Boolean = treeLock.withLock {
        scene === this.scene || sceneHost == null && collectShownScenes().any { it === scene }
    }

    /**
     * When set, [pushScene] and [popScene] go to this host instead of the engine's stack, and
     * [scene] is its current scene. Used to show scenes inside a part of another scene, like the
     * stage of the UI test browser. The host must return null from [SceneHost.popScene] when it has
     * no scenes, which never pops the engine's stack.
     */
    @JvmStatic
    var sceneHost: SceneHost? = null


    /**
     * Increased whenever the themed values of the components could resolve differently: the [theme],
     * the [uiScale] or the density changed. Components apply their theme again on their next update
     * when it differs from the version they applied it with, see [ThemeScope].
     */
    @Volatile
    var themeVersion = 0
        private set

    /**
     * The theme used for UI components. This defines the visual style and appearance of the UI elements.
     */
    var theme = Theme()
        set(value) {
            if (field != value) {
                field = value
                onThemeChange()
            }
        }

    /**
     * The scale of the user interface: what a density independent pixel is worth is multiplied by it, so every size
     * given in them (and the text sized in them) grows or shrinks, and the components are measured again. What's laid
     * out in a fixed space, such as a [ScalingContainer][com.reco1l.verktex.ui.container.ScalingContainer]'s content,
     * isn't affected.
     */
    var uiScale = 1f
        set(value) {
            if (field != value) {
                field = value
                onThemeChange()
            }
        }

    /**
     * The resolution everything is laid out in (the scenes of the stack, the overlays and the diagnostics, i.e. the
     * debug tools and the performance overlay) and how it covers the window: the window's own by default, or e.g. the
     * fixed one of an application designed for it, see [ResolutionPolicy]. Input needs nothing: pointer events stay in
     * window pixels, and components take them into their own space through their transformations, which include the
     * scale. The safe area is taken into that space ([com.reco1l.verktex.ui.safeArea]).
     *
     * The engine's [background] covers the window whatever the policy, as does a scene that doesn't
     * [follow it][Scene.followsResolutionPolicy]. It's set from [VerktexOptions.resolutionPolicy] as the engine is
     * initialized.
     */
    // Each root compares the space it's laid out in at its next layout, measuring itself again when it changed.
    @JvmStatic
    @Volatile
    var resolutionPolicy: ResolutionPolicy = ResolutionPolicy.Window
        set(value) {
            val changesDip = field.pixelsPerDip != value.pixelsPerDip
            field = value
            if (changesDip) onThemeChange()
        }

    /**
     * What a density independent pixel is worth in pixels: the [resolutionPolicy]'s, or the display's density at the
     * scale the window renders at, multiplied by the [uiScale].
     */
    val pixelsPerDip: Float
        get() = (resolutionPolicy.pixelsPerDip ?: (Platform.currentDisplay.density * Platform.resolutionScale)) * uiScale


    private lateinit var drawWorker: LoopWorker
    private lateinit var updateWorker: LoopWorker

    private var started = false
    @Volatile
    private var paused = false
    @Volatile
    private var frozen = false

    //region Lifecycle

    @RunOnDrawWorker
    private fun draw() {
        if (!graphics.prepareFrame()) {
            return
        }

        PerformanceStats.onFrameStart()
        graphics.begin()
        treeLock.withLock {
            val recordStartNanos = monotonicNanos()
            invalidateOnWindowSafeAreaChange()
            // An overlay showing a capture of what is behind it stands for the scene and the
            // overlays below it, those aren't drawn.
            val capture = topmostCapture()
            if (capture != null) {
                capture.capture.drawCapture(graphics)
            } else {
                backgroundContainer.draw(graphics)
                val scenes = collectShownScenes()
                for (i in scenes.indices) {
                    scenes[i].draw(graphics)
                }
            }

            overlayContainer.draw(graphics)

            // Counted before the diagnostics, so that the performance overlay doesn't count itself.
            PerformanceStats.drawCommands = graphics.commandCount
            diagnosticsContainer.draw(graphics)
            PerformanceStats.recordTime = (monotonicNanos() - recordStartNanos) / 1_000_000f
        }
        graphics.end()

        // Under vsync it's presenting that waits for the display. Without it the next frame waits as long as a refresh.
        if (graphics.isFrameSkipped && graphics.context.vsyncMode != VSyncMode.Off) {
            drawWorker.delayNextLoop(1.seconds / graphics.window.refreshRate.toDouble().coerceAtLeast(1.0))
        }
    }

    /**
     * Paces the workers and the graphics context as [frameSync] says, when the mode or the display's refresh rate
     * (which the limits are multiples of) changed since they were last applied.
     */
    private fun applyFrameSync() {
        val name = options.frameSync?.name ?: frameSyncSetting
        val refreshRate = graphics.window.refreshRate
        if (name == appliedFrameSyncName && refreshRate == appliedRefreshRate) {
            return
        }
        appliedFrameSyncName = name
        appliedRefreshRate = refreshRate

        val mode = FrameSync.fromName(name).takeIf { it in supportedFrameSyncs } ?: FrameSync.VSync
        val limits = mode.limits(refreshRate)
        frameSync = mode

        graphics.context.vsyncMode = limits.vsync
        drawWorker.minimumInterval = 1.seconds / limits.drawRate.toDouble()
        foregroundUpdateInterval = 1.seconds / limits.updateRate.toDouble()
        applyUpdateInterval()

        Logger.i("Verktex", "Frames paced with $mode at ${refreshRate}Hz: ${limits.drawRate} frames and ${limits.updateRate} updates a second at most, vsync ${limits.vsync}")
    }

    // In the background the update keeps its lower rate, whatever the frame limiter's.
    private fun applyUpdateInterval() {
        updateWorker.minimumInterval = if (paused) BACKGROUND_UPDATE_INTERVAL else foregroundUpdateInterval
    }

    /**
     * Measures the roots laid out over the window again when its safe area (or the keyboard's shift of it)
     * changed: it's a change of the padding of what grows into it, see [windowSafeArea].
     */
    private fun invalidateOnWindowSafeAreaChange() {
        val safeArea = windowSafeArea
        if (safeArea == lastWindowSafeArea) {
            return
        }
        lastWindowSafeArea = safeArea
        laidOutImeShift = imeShift

        backgroundContainer.invalidateMeasure()
        sceneStack.forEach { it.invalidateMeasure() }
        overlayContainer.invalidateMeasure()
        diagnosticsContainer.invalidateMeasure()
    }

    @RunOnUpdateWorker
    private fun update() {
        updateWorker.check()

        clock.processFrame()
        applyFrameSync()
        treeLock.withLock {
            // Measured inside the lock, so waiting for the draw worker does not count.
            val updateStartNanos = monotonicNanos()

            if (showPerformanceOverlay != (performanceOverlay.parent != null)) {
                if (showPerformanceOverlay) diagnosticsContainer += performanceOverlay else diagnosticsContainer -= performanceOverlay
            }

            // Over the performance overlay, the card covers the side of the window it's in.
            if (isDebugToolsEnabled && diagnosticsContainer.lastOrNull() !== debugTools) {
                if (debugTools.parent == null) diagnosticsContainer += debugTools else with(diagnosticsContainer) { debugTools.moveToFront() }
            }

            updateImeShift()

            // A focused component removed or hidden since loses the focus (e.g. the keyboard closes with its dialog).
            focusManager.validate()

            // The input queued by the platform since the last update, before the components update with it.
            Input.dispatchPendingEvents()

            // Before updating, so the components see their hover (and their state transitions run) this frame.
            updateHover()

            backgroundContainer.update(clock)
            updateScenes()
            overlayContainer.update(clock)
            diagnosticsContainer.update(clock)

            PerformanceStats.updateTime = (monotonicNanos() - updateStartNanos) / 1_000_000f
        }

        PerformanceStats.onUpdateEnd()

        Settings.update()
    }

    /**
     * How far the content of the scenes is moved up so the focused text input isn't covered by the
     * on-screen keyboard, in window pixels. It shifts the safe area, so backgrounds stay in place.
     */
    var imeShift = 0f
        private set

    // The one that would be updated next may no longer be in the stack, popped by one before it.
    private fun updateScenes() {
        val scenes = collectShownScenes().toTypedArray()
        for (scene in scenes) {
            if (scene in sceneStack) {
                scene.update(clock)
            }
        }
    }

    /**
     * Moves the content of the scene and the overlays up while the focused text input would be
     * covered by the on-screen keyboard, and back down once it's hidden or the input loses focus.
     */
    private fun updateImeShift() {
        val focused = focusedComponent
        val keyboardHeight = -imeOffset
        var targetShift = 0f

        // The keyboard is only shown for the focused component, e.g. a text input.
        if (focused is Component && keyboardHeight > 0f) {
            // The bottom of the input where it would be without the shift.
            val inputBottom = focused.toSceneSpace(0f, focused.bounds.height).y + laidOutImeShift
            val visibleBottom = graphics.window.windowHeight - keyboardHeight

            targetShift = max(0f, inputBottom + IME_MARGIN.toPixels() - visibleBottom)
        }

        imeShift = clock.interpolateFloat(0.15f, imeShift, targetShift)
    }

    private val showPerformanceOverlay by VerktexSettings.ShowPerformanceOverlay

    /**
     * Whether the performance overlay is shown, for what measures only for it (the GPU's time).
     */
    internal val isPerformanceOverlayShown: Boolean
        get() = showPerformanceOverlay
    private val performanceOverlay by lazy { PerformanceOverlay() }

    /**
     * Whether the debug tools are enabled, see [VerktexOptions.debugTools].
     */
    @JvmStatic
    val isDebugToolsEnabled: Boolean
        get() = options.debugTools ?: Platform.application.isDebug

    private val debugTools by lazy { DebugTools() }

    /**
     * The roots of the component tree the debug tools show, by name, in the order input goes to them: the
     * diagnostics, the overlays, the scenes from the topmost down (the topmost one is shown, and those it shows below it) and the
     * background.
     */
    internal fun debugRoots(): List<Pair<String, Component>> = buildList {
        add("Diagnostics" to diagnosticsContainer)
        add("Overlays" to overlayContainer)
        for ((index, scene) in sceneStack.asReversed().withIndex()) {
            if (scene === Scene.EmptyScene) continue
            add((if (index == 0) "Scene" else "Scene (behind)") to scene)
        }
        add("Background" to backgroundContainer)
    }

    /**
     * Guards the component tree, which is traversed by the draw and update workers and modified by
     * the platform's callbacks. Input events are queued by the platform instead and dispatched by the
     * update worker ([Input.dispatchPendingEvents]), so its thread doesn't wait for a whole update or
     * frame. It is fair, otherwise the draw worker re-acquires it in a loop and starves the update worker.
     */
    private val treeLock = fairReentrantLock()

    /**
     * Runs [block] while holding the component tree lock, for code modifying components from outside
     * the engine workers (e.g. platform callbacks).
     *
     * The lock is reentrant. [block] must not wait for a task scheduled with [scheduleOnUpdate] or
     * [scheduleOnDraw] to finish, those tasks take the same lock.
     */
    @JvmStatic
    fun <T> withTreeLock(block: () -> T): T = treeLock.withLock(block)

    private val frameSyncSetting by VerktexSettings.FrameSync

    // In the background nothing is drawn, and the update goes on at a rate that keeps the application's work (its
    // downloads, imports, connections) going without spending a core on it.
    private val BACKGROUND_UPDATE_INTERVAL = 1.seconds / 30

    /**
     * Whether the application is active: in the foreground and drawn. It goes false as the engine is [pause]d, the
     * application sent to the background, and back as it's [resume]d, changing on the update thread, as
     * osu!framework's `IsActive`: what shouldn't go on unseen, such as gameplay, pauses itself following it.
     */
    @JvmStatic
    val isActive = Bindable(true)

    /**
     * How the frames are paced: [VerktexOptions.frameSync] when the host forces one, otherwise the setting
     * ([VerktexSettings.FrameSync]), or [FrameSync.VSync] when the platform doesn't offer that mode.
     */
    var frameSync = FrameSync.VSync
        private set

    /**
     * The [FrameSync] modes this platform offers, which depends on the graphics context: low latency vsync only on
     * Android, and nothing but vsync on the web, whose animation frames follow the display.
     */
    val supportedFrameSyncs: List<FrameSync>
        get() = when {
            Platform.target == PlatformTarget.Web -> listOf(FrameSync.VSync)
            graphics.context.supportsLowLatencyVSync -> FrameSync.entries
            else -> FrameSync.entries - FrameSync.LowLatencyVSync
        }

    // The update's interval in the foreground, the frame limiter's.
    @Volatile
    private var foregroundUpdateInterval = 1.seconds / FrameSync.MAX_RATE.toDouble()

    // What the frame limits were last applied from, they're applied again when either changes.
    private var appliedFrameSyncName: String? = null
    private var appliedRefreshRate = 0f

    // Space left between the focused text input and the on-screen keyboard.
    private val IME_MARGIN = 16f.dip


    /**
     * Starts the engine's main loops for drawing and updating. This method should be called after
     * all necessary components (e.g., platform, renderer, textures, input) have been initialized.
     *
     * Aswell this method should be called only once in the application lifecycle.
     */
    fun start() {
        if (started) {
            Logger.w("Verktex", "start() called while engine is already started")
            return
        }

        if (!isInitialized) {
            throw IllegalStateException("Cannot start() engine, initialize() must be called first!")
        }

        started = true

        drawWorker = Platform.createLoopWorker("draw_worker") { draw() }
        updateWorker = Platform.createLoopWorker("update_worker") { update() }
        applyFrameSync()

        drawWorker.start()
        updateWorker.start()

        clock.start()
    }

    /**
     * Resumes the engine's main loops for drawing and updating after being paused.
     */
    fun resume() {
        if (!started) {
            Logger.w("Verktex", "resume() called before start()")
            return
        }

        if (frozen) {
            return
        }

        if (!paused) {
            Logger.w("Verktex", "resume() called while engine is not paused")
            return
        }

        Logger.i("Verktex", "Resuming the draw worker and the full update rate...")

        paused = false

        // The window may have lost what it showed.
        graphics.invalidateFrame()
        drawWorker.resume()
        applyUpdateInterval()
        scheduleOnUpdate { isActive.value = true }
    }

    /**
     * Pauses the engine as the application goes to the background: nothing is drawn, and the update goes on at a lower
     * rate, with [isActive] false.
     */
    fun pause() {
        if (!started) {
            Logger.w("Verktex", "pause() called before start()")
            return
        }

        if (paused) {
            Logger.w("Verktex", "pause() called while engine is already paused")
            return
        }

        Logger.i("Verktex", "Pausing the draw worker and lowering the update rate...")

        // The process can be killed while paused.
        Settings.flush()

        paused = true

        drawWorker.pause()
        applyUpdateInterval()
        scheduleOnUpdate { isActive.value = false }
    }

    /**
     * Stops drawing and updating until the engine is disposed, [resume] does nothing afterwards. The last frame stays
     * on the screen. For an application that crashed and shows it before it ends. Can be called from any thread.
     */
    @JvmStatic
    fun freeze() {
        if (!started || frozen) {
            return
        }

        frozen = true

        drawWorker.pause()
        updateWorker.pause()
    }

    /**
     * Disposes of the engine's resources and stops the main loops for drawing and updating.
     */
    fun dispose() {
        if (!started) {
            Logger.w("Verktex", "dispose() called before start()")
            return
        }

        Logger.i("Verktex", "Disposing engine resources and stopping workers...")

        Settings.flush()

        clock.pause()

        // Waits for both workers, nothing may use the graphics context after this.
        drawWorker.stop()
        updateWorker.stop()
        Input.clearPendingEvents()

        // The context takes every GPU resource with it, cached textures and fonts must be forgotten.
        graphics.context.destroy()
        Textures.clear()
        Fonts.clear()

        Sounds.unloadAll()
        audio.dispose()

        treeLock.withLock {
            focusManager.clearFocus()
            backgroundContainer.background = Background.None
            overlayContainer.clearChildren()
            diagnosticsContainer.clearChildren()
            while (sceneStack.size > 1) {
                sceneStack.removeLast()
            }
        }

        started = false
        paused = false
        frozen = false
        isInitialized = false

        currentHost = null
        currentGraphics = null
    }

    //endregion

    //region UI management

    /**
     * Adds a new scene to the top of the scene stack. The newly added scene will become the active
     * scene and will be drawn and updated in subsequent frames.
     */
    @JvmStatic
    fun pushScene(scene: Scene): Unit = treeLock.withLock {
        sceneHost?.let {
            it.pushScene(scene)
            return
        }

        val previousScene = sceneStack.last()
        sceneStack.addLast(scene)

        previousScene.onLeave()
        scene.onEnter()
        focusManager.validate()
    }

    /**
     * Removes the topmost scene from the scene stack and returns it. If there are no scenes in the
     * stack, it returns null.
     */
    @JvmStatic
    fun popScene(): Scene? = treeLock.withLock {
        sceneHost?.let { return it.popScene() }

        if (sceneStack.size <= 1) {
            Logger.w(
                "Verktex",
                "Attempted to pop the last scene from the stack. This operation is not allowed."
            )
            return null
        }

        val scene = sceneStack.removeLast()

        scene.onLeave()
        sceneStack.last().onEnter()
        focusManager.validate()
        return scene
    }

    /**
     * Replaces the topmost scene with [scene]: going back from it goes to the scene below, which isn't entered in
     * between, as it would be popping the topmost scene and pushing [scene].
     */
    @JvmStatic
    fun replaceScene(scene: Scene): Unit = treeLock.withLock {
        sceneHost?.let {
            it.replaceScene(scene)
            return
        }

        val previousScene = sceneStack.removeLast()
        sceneStack.addLast(scene)

        previousScene.onLeave()
        scene.onEnter()
        focusManager.validate()
    }

    /**
     * Replaces every scene in the stack with [scene], so that none of them can be gone back to, like a
     * splash screen once the game has started.
     */
    @JvmStatic
    fun resetScenes(scene: Scene): Unit = treeLock.withLock {
        sceneHost?.let {
            it.resetScenes(scene)
            return
        }

        val previousScene = sceneStack.last()

        // The scenes below the topmost one already left when they were covered.
        while (sceneStack.size > 1) {
            sceneStack.removeLast()
        }
        sceneStack.addLast(scene)

        previousScene.onLeave()
        scene.onEnter()
        focusManager.validate()
    }

    /**
     * What is drawn behind the scenes, over the whole window: a background every scene shares,
     * which goes on as scenes are pushed and popped instead of each scene drawing its own. A
     * scene's own [Scene.background] and content are drawn over it, so an
     * opaque one covers it. A [Background.Component] is updated with the engine's [clock] before
     * the scene, and doesn't receive input. None by default.
     *
     * Scenes shown through a [sceneHost] are drawn inside the scene of the host, over this.
     */
    @JvmStatic
    var background: Background
        get() = backgroundContainer.background
        set(value) = treeLock.withLock { backgroundContainer.background = value }

    // The static blur of the topmost overlay covering the window with its capture shown, see Background.Blur.
    private fun topmostCapture(): Background.Blur? {
        for (index in overlayContainer.childCount - 1 downTo 0) {
            val overlay = overlayContainer[index]
            val blur = overlay.background as? Background.Blur ?: continue

            if (overlay.isVisible && blur.static
                && blur.capture.isShowingCapture && blur.capture.coversWindow) {
                return blur
            }
        }
        return null
    }

    /**
     * Whether the component is an overlay itself, not inside of one, added with [addOverlay].
     */
    internal fun isOverlayRoot(component: Component) = component.parent === overlayContainer

    /**
     * Whether the component is an overlay or inside of one.
     */
    internal fun isInOverlay(component: Component): Boolean {
        var current: Component? = component
        while (current != null) {
            if (current.parent === overlayContainer) return true
            current = current.parent
        }
        return false
    }

    /**
     * The container of the overlays, see [addOverlay].
     */
    internal val overlays: Container
        get() = overlayContainer

    /**
     * Adds an overlay UI component to the engine. Overlays are drawn on top of the current scene
     * and can be used for UI elements like dialogs, notifications, or other temporary UI components.
     */
    @JvmStatic
    fun addOverlay(overlay: Component) {
        (overlayHost ?: overlayContainer) += overlay
    }

    /**
     * Removes an overlay UI component from the engine. This will stop the overlay from being drawn
     * and receiving input events.
     */
    @JvmStatic
    fun removeOverlay(overlay: Component) {
        overlayContainer -= overlay
        overlayHost?.let { it -= overlay }
    }

    /**
     * When set, overlays added with [addOverlay] go into this container instead of covering the
     * whole window. Used to sandbox overlays (e.g. modals) inside a part of a scene, like the stage
     * of the UI test browser.
     */
    @JvmStatic
    var overlayHost: Container? = null

    //endregion

    //region Hover

    private val hoverTracker = HoverTracker()
    private val hoverRoots = ArrayList<Component>(3)

    // Where the hovering pointer is in window pixels, NaN while there's none.
    private var hoverX = Float.NaN
    private var hoverY = Float.NaN

    internal fun setHoverPosition(x: Float, y: Float) = treeLock.withLock {
        hoverX = x
        hoverY = y
    }

    internal fun clearHoverPosition() = treeLock.withLock {
        hoverX = Float.NaN
        hoverY = Float.NaN
    }

    // A second hovering pointer, emulated by the UI tests next to the mouse, which keeps hovering what it does.
    private val emulatedHoverTracker = HoverTracker()
    private var emulatedHoverX = Float.NaN
    private var emulatedHoverY = Float.NaN

    init {
        hoverTracker.other = emulatedHoverTracker
        emulatedHoverTracker.other = hoverTracker
    }

    internal fun setEmulatedHoverPosition(x: Float, y: Float) = treeLock.withLock {
        emulatedHoverX = x
        emulatedHoverY = y
    }

    internal fun clearEmulatedHoverPosition() = treeLock.withLock {
        emulatedHoverX = Float.NaN
        emulatedHoverY = Float.NaN
    }

    private fun updateHover() {
        // In the order input events go to them.
        hoverRoots.clear()
        hoverRoots.add(diagnosticsContainer)
        hoverRoots.add(overlayContainer)
        hoverRoots.add(rootScene)

        resolveHover(hoverTracker, hoverX, hoverY)
        resolveHover(emulatedHoverTracker, emulatedHoverX, emulatedHoverY)
    }

    private fun resolveHover(tracker: HoverTracker, x: Float, y: Float) {
        if (x.isNaN()) tracker.clear() else tracker.resolve(x, y, hoverRoots)
    }

    //endregion

    //region UI focus

    private val focusManager = FocusManager { root ->
        root === rootScene || root === overlayContainer || root === diagnosticsContainer
    }

    /**
     * The component holding the focus, receiving the keyboard, null while none is, see [IFocusable].
     */
    @JvmStatic
    val focusedComponent: IFocusable?
        get() = focusManager.focused

    /**
     * Gives the focus to [component], taking it from the focused one. Returns false if it can't be
     * focused, see [IFocusable.canFocus].
     */
    @JvmStatic
    @JvmOverloads
    fun requestFocus(component: IFocusable, reason: FocusReason = FocusReason.Programmatic): Boolean =
        treeLock.withLock { focusManager.requestFocus(component, reason) }

    /**
     * Takes the focus away from the focused component, if any.
     */
    @JvmStatic
    fun clearFocus() = treeLock.withLock { focusManager.clearFocus() }

    /**
     * Called by a focusable component taking a press it focuses on when released, so the focused component
     * keeps the focus until then instead of losing it as the press starts outside of it.
     */
    internal fun onFocusablePressed(component: IFocusable) = focusManager.onFocusablePressed(component)

    /**
     * Called by the component of [onFocusablePressed] when its press ended without taking the focus.
     */
    internal fun onFocusablePressEnded(component: IFocusable) = focusManager.onFocusablePressEnded(component)

    //endregion

    //region Events

    /**
     * Schedules a task to be executed on the draw thread. The provided action will be executed during
     * the next draw cycle.
     *
     * @return A [LoopWorker.TaskState] representing the scheduled task, which can be used to manage its execution.
     */
    @JvmStatic
    fun scheduleOnDraw(action: () -> Unit): LoopWorker.TaskState {
        if (!started) {
            throw IllegalStateException("Engine has not been started. Call start() before scheduling tasks.")
        }
        return drawWorker.schedule { treeLock.withLock { action() } }
    }

    /**
     * Schedules a task to be executed on the update thread. The provided action will be executed during
     * the next update cycle.
     *
     * @return A [LoopWorker.TaskState] representing the scheduled task, which can be used to manage its execution.
     */
    @JvmStatic
    fun scheduleOnUpdate(action: () -> Unit): LoopWorker.TaskState {
        if (!started) {
            throw IllegalStateException("Engine has not been started. Call start() before scheduling tasks.")
        }
        return updateWorker.schedule { treeLock.withLock { action() } }
    }


    /**
     * Resolves the themed values of every component again on its next update, e.g. after the theme or
     * the size of a density independent pixel changed.
     */
    @VerktexPlatformApi
    fun onThemeChange() {
        themeVersion++
    }

    internal fun onInputEvent(event: InputEvent): Boolean {
        // Containers dispatch events to their children themselves (with hit testing), so only the
        // roots receive them here.
        treeLock.withLock {
            if (isDebugToolsEnabled && event is KeyboardEvent && event.key == KeyboardEvent.Key.F12) {
                if (event.action == KeyboardEvent.Action.Down) debugTools.toggle()
                return true
            }

            if (event is KeyboardEvent && focusManager.dispatchKey(event)) {
                return true
            }

            // Pressing outside the focused component removes its focus (e.g. closes the keyboard), unless
            // the press is on another component taking it.
            val isPress = event is PointerEvent && event.action == PointerEvent.Action.Down
            if (isPress) focusManager.beforePointerDown((event as PointerEvent).x, event.y)

            val consumed = diagnosticsContainer.onInputEvent(event) || overlayContainer.onInputEvent(event) || rootScene.onInputEvent(event)

            if (isPress) focusManager.afterPointerDown()
            return consumed
        }
    }

    /**
     * Tells every scene in the stack that the game's window gained or lost the focus, see
     * [Scene.onGameWindowFocusChange]. The platform calls it from its own thread.
     */
    fun onGameWindowFocusChange(hasFocus: Boolean) = treeLock.withLock {
        // A copy, a scene can push or pop others in response.
        for (scene in sceneStack.toList()) {
            scene.onGameWindowFocusChange(hasFocus)
        }
    }

    //endregion

}


/**
 * Hosts the scenes pushed to the engine while it's set as [Verktex.sceneHost].
 */
interface SceneHost {

    /**
     * The topmost scene of the host, or null if it has none.
     */
    val currentScene: Scene?

    /**
     * Shows [scene] on top of the current one.
     */
    fun pushScene(scene: Scene)

    /**
     * Removes the topmost scene and returns it, or null if the host has no scenes.
     */
    fun popScene(): Scene?

    /**
     * Replaces the topmost scene of the host with [scene], without entering the one below in between. By default, pops
     * it and pushes [scene].
     */
    fun replaceScene(scene: Scene) {
        popScene()
        pushScene(scene)
    }

    /**
     * Replaces every scene of the host with [scene]. By default, pops them all and pushes it.
     */
    fun resetScenes(scene: Scene) {
        while (popScene() != null) {
            continue
        }
        pushScene(scene)
    }
}
