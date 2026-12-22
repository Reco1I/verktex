package com.reco1l.verktex.ui

import com.reco1l.verktex.time.monotonicNanos
import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.ResolutionPolicy
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container

/**
 * A screen of the application, the root of the components shown while it's the current one. Its
 * content keeps the safe area through its padding, [extendIntoSafeArea] by default: a scene can add
 * padding of its own (`Padding(…).extendIntoSafeArea()`) or let its content cover the safe area
 * (`Padding.Zero`). The safe area is the padding's alone, the window's or that of the [SafeAreaRoot]
 * the scene is in, whether it's a root of the engine, an overlay or embedded. Something drawn behind the content over the whole scene, padding aside, is its
 * [background], e.g. a [com.reco1l.verktex.data.Background.Component].
 *
 * As a root of the engine, it's laid out in the resolution the engine's [policy][Verktex.resolutionPolicy]
 * gives, or over the window when it doesn't [follow it][followsResolutionPolicy].
 */
open class Scene : Container() {

    init {
        width = fill()
        height = fill()
        padding = extendIntoSafeArea()
    }


    /**
     * Whether this scene is a child of another component instead of a root of the engine, e.g. a
     * scene shown inside the stage of the UI test browser. Its parent lays it out then.
     */
    val isEmbedded
        get() = parent != null

    /**
     * Whether, as a root of the engine, the scene is laid out in the resolution of the engine's
     * [policy][Verktex.resolutionPolicy]. Otherwise it's laid out over the window, in its pixels, as the engine's
     * background is.
     */
    var followsResolutionPolicy = true
        set(value) {
            if (field != value) {
                field = value
                invalidateMeasure()
            }
        }

    /**
     * Whether the scene below this one in the stack is still shown: drawn under this one and updated, without getting
     * any input, for a scene that covers a part of it or dims it, such as a menu over a screen. It left
     * ([onLeave]) as this one was pushed all the same, and enters again as it's popped.
     *
     * A scene covering the whole window leaves it off, so nothing is drawn under it. It isn't followed by a
     * [scene host][com.reco1l.verktex.SceneHost], which decides what it shows.
     */
    open val showsSceneBelow: Boolean
        get() = false

    /**
     * The space the scene was last laid out in as a root of the engine, and how it's placed in the window.
     */
    internal var rootSpace: RootSpace? = null
        private set


    // Laid out before anything of the scene is drawn: a component background (e.g. a tree drawn behind the content,
    // Background.Component) is drawn before onDraw, and would otherwise show the previous frame's layout, with
    // what moved since at its old place for a frame.
    override fun onPrepareDraw() {
        if (isEmbedded) {
            return
        }

        val layoutStartNanos = monotonicNanos()
        onPerformLayout()
        PerformanceStats.addLayoutTime(monotonicNanos() - layoutStartNanos)
    }

    /**
     * Called when the scene should process layout invalidations.
     */
    open fun onPerformLayout() {
        val window = Verktex.graphics.window
        layoutInWindow(window.windowWidth.toFloat(), window.windowHeight.toFloat())
    }

    /**
     * Lays the scene out as a root of the engine in a window of [windowWidth] by [windowHeight] pixels, in the
     * resolution of the engine's [policy][Verktex.resolutionPolicy], see [followsResolutionPolicy].
     */
    internal fun layoutInWindow(windowWidth: Float, windowHeight: Float) {

        val space = RootSpace.of(windowWidth, windowHeight, if (followsResolutionPolicy) Verktex.resolutionPolicy else ResolutionPolicy.Window)

        if (space != rootSpace) {
            // Measured again: the space changed, or the safe area it keeps with it.
            rootSpace = space
            invalidateMeasure()
            invalidateTransformations()
        }

        val constraints = LayoutConstraints(
            minWidth = 0f,
            maxWidth = space.width,
            minHeight = 0f,
            maxHeight = space.height
        )

        measure(constraints)

        val bounds = Vec4(
            x = 0f,
            y = 0f,
            z = space.width,
            w = space.height
        )

        layout(bounds)
    }

    override fun applyRootTransformation(matrix: Mat2) {
        rootSpace?.applyTo(matrix)
    }


    /**
     * Called when this scene becomes the current one, either pushed or shown again after the scene
     * above it was popped.
     */
    open fun onEnter() {}

    /**
     * Called when this scene stops being the current one, either popped or covered by a new scene.
     */
    open fun onLeave() {}

    /**
     * Called when the game's window gains or loses the focus (e.g. the notification shade is pulled
     * on Android, or another window is selected on desktop), on every scene in the stack, not only
     * the current one. It's called with the tree locked.
     */
    open fun onGameWindowFocusChange(hasFocus: Boolean) {}


    /**
     * A special scene that represents an empty or default state. This scene is used as a placeholder
     * when there are no other scenes in the stack.
     *
     * It does not perform any drawing or updating operations and cannot get children added to it.
     * It serves as a base case for the scene stack, ensuring that there is always at least one scene
     * present.
     */
    companion object EmptyScene : Scene() {
        override fun onDraw(renderer: Renderer) {}
        override fun onUpdate(clock: FrameClock) {}
    }
}

