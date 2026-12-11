package com.reco1l.verktex.graphics

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How the engine paces its frames, as osu!framework's `FrameSync`: following the display's refresh, or drawing a
 * multiple of it, or as fast as the engine allows. Chosen with [com.reco1l.verktex.settings.VerktexSettings.FrameSync],
 * by name.
 *
 * Drawing faster than the display refreshes lowers the visual latency (the frame shown is a newer one), at the
 * cost of battery and heat. The display still shows at most one frame per refresh.
 */
enum class FrameSync {

    /**
     * Frames wait for the display's refresh.
     */
    VSync,

    /**
     * Frames follow the display's refresh, but only the newest one is shown, instead of the display working
     * through the queued ones: each frame is drawn right after a refresh, so it's a refresh newer. A frame that
     * takes longer than a refresh is dropped though, so it needs a device that keeps up. Android only, see
     * [GPUContext.supportsLowLatencyVSync].
     */
    LowLatencyVSync,

    /**
     * Twice the display's refresh rate, without vsync.
     */
    Limit2x,

    /**
     * Four times the display's refresh rate, without vsync.
     */
    Limit4x,

    /**
     * Eight times the display's refresh rate, without vsync.
     */
    Limit8x,

    /**
     * As fast as the engine allows, [MAX_RATE] frames a second, without vsync.
     */
    Unlimited;


    /**
     * How the frames are paced with this mode on a display refreshing [refreshRate] times a second, as
     * osu!framework's `GameHost.updateFrameSyncMode`: the update loop runs twice as often as frames are drawn
     * (four times the refresh rate under vsync), and nothing goes over [MAX_RATE].
     */
    fun limits(refreshRate: Float): FrameLimits {
        val refresh = refreshRate.roundToInt().coerceAtLeast(1).toFloat()

        fun rate(multiplier: Int) = min(refresh * multiplier, MAX_RATE)

        return when (this) {
            VSync -> FrameLimits(VSyncMode.On, drawRate = MAX_RATE, updateRate = rate(4))
            LowLatencyVSync -> FrameLimits(VSyncMode.LowLatency, drawRate = MAX_RATE, updateRate = rate(4))
            Limit2x -> FrameLimits(VSyncMode.Off, drawRate = rate(2), updateRate = rate(4))
            Limit4x -> FrameLimits(VSyncMode.Off, drawRate = rate(4), updateRate = rate(8))
            Limit8x -> FrameLimits(VSyncMode.Off, drawRate = rate(8), updateRate = rate(16))
            Unlimited -> FrameLimits(VSyncMode.Off, drawRate = MAX_RATE, updateRate = MAX_RATE)
        }
    }


    companion object {

        /**
         * The most frames drawn and updates run in a second, whatever the mode. Without a cap the workers would
         * spin as fast as they can, wasting a CPU core for frames nobody sees, and an update so short that eased
         * interpolations barely move.
         */
        const val MAX_RATE = 1000f

        /**
         * The mode named [name], or [VSync] if there's none of that name.
         */
        fun fromName(name: String): FrameSync = entries.firstOrNull { it.name == name } ?: VSync
    }
}

/**
 * How the frames are paced, see [FrameSync.limits].
 *
 * @param vsync How presenting a frame waits for the display.
 * @param drawRate The most frames drawn in a second. Under vsync the display paces drawing before this is reached.
 * @param updateRate The most updates run in a second.
 */
data class FrameLimits(
    val vsync: VSyncMode,
    val drawRate: Float,
    val updateRate: Float,
)

/**
 * How presenting a frame waits for the display, see [GPUContext.vsyncMode].
 */
enum class VSyncMode {

    /**
     * Frames are presented as soon as they're drawn.
     */
    Off,

    /**
     * Presenting waits for the display's refresh.
     */
    On,

    /**
     * Each frame is presented at the next refresh, replacing the queued ones, and drawing waits for the refresh
     * after presenting, see [FrameSync.LowLatencyVSync].
     */
    LowLatency,
}
