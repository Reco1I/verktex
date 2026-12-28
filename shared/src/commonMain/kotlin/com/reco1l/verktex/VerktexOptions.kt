package com.reco1l.verktex

import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.graphics.FrameSync

/**
 * Options of the engine, given by the game host ([GameHost.options]) and read once when the engine
 * is initialized, see [Verktex.options].
 */
data class VerktexOptions(

    /**
     * Whether a right click works as a long press: it fires the
     * [com.reco1l.verktex.ui.container.ClickableContainer.onActionLongPress] of the component when
     * released inside it, without waiting, and is ignored by components without one. Touches never
     * press the right button, so this only affects mice.
     */
    val rightClickAsLongPress: Boolean = true,

    /**
     * The distance a notch of a mouse wheel scrolls a
     * [com.reco1l.verktex.ui.container.ScrollableContainer].
     */
    val wheelScrollStep: Dimension.Fixed = 64f.dip,

    /**
     * How frames are paced, whatever [com.reco1l.verktex.settings.VerktexSettings.FrameSync] says, e.g. as fast
     * as the engine allows in the UI test browsers. Null follows the setting.
     */
    val frameSync: FrameSync? = null,

    /**
     * How the edges of what's drawn are smoothed, whatever [com.reco1l.verktex.settings.VerktexSettings.AntiAliasing]
     * says. Null follows the setting, which is off by default. Read as the graphics context is created.
     */
    val antiAliasing: AntiAliasing? = null,

    /**
     * Whether the debug tools can be opened over the application ([com.reco1l.verktex.ui.debug.DebugTools]): F12
     * or the handle at the left edge of the window toggles them. Null enables them in debug builds alone
     * ([Platform.application]'s `isDebug`).
     */
    val debugTools: Boolean? = null,

    /**
     * The resolution everything is laid out in, and how it covers the window: the engine's
     * [Verktex.resolutionPolicy] as it starts.
     */
    val resolutionPolicy: ResolutionPolicy = ResolutionPolicy.Window,
)
