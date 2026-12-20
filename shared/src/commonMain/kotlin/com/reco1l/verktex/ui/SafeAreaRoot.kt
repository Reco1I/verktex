package com.reco1l.verktex.ui

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Vec4

/**
 * A component whose edges are the reference of the safe area of what's inside it, instead of the
 * window's: a padding growing into the safe area ([com.reco1l.verktex.data.Padding.extendIntoSafeArea])
 * in it is measured from its edges and keeps its [safeArea]. E.g. the stage of the UI test browser,
 * which shows scenes scaled inside a part of the window as they'd be on a phone.
 *
 * It changes its [safeArea] by measuring itself again ([Component.invalidateMeasure]).
 */
interface SafeAreaRoot {

    /**
     * The safe area of this component, as left, top, right and bottom, in its own space.
     */
    val safeArea: Vec4
}

/**
 * The component the safe area of this one is measured from: itself or its closest ancestor that is a
 * [SafeAreaRoot], otherwise its topmost ancestor, laid out over the window (e.g. a scene or the
 * overlays of the engine), along with the safe area it keeps: the window's, in the space of a scene
 * laid out in the engine's [reference size][Verktex.referenceSize].
 */
internal fun Component.findSafeAreaReference(): Pair<Component, Vec4> {
    var current: Component = this
    while (true) {
        if (current is SafeAreaRoot) {
            return current to current.safeArea
        }
        current = current.parent ?: return current to current.rootSafeArea(Verktex.windowSafeArea)
    }
}

// The window's safe area in the space this root is laid out in, the window's unless it's a scene.
private fun Component.rootSafeArea(windowSafeArea: Vec4) = (this as? Scene)?.rootSpace?.toLocalSafeArea(windowSafeArea) ?: windowSafeArea

/**
 * The safe area this component keeps, as left, top, right and bottom: its closest [SafeAreaRoot]'s,
 * or the window's ([Verktex.windowSafeArea]).
 */
val Component.safeArea: Vec4
    get() = findSafeAreaReference().second
