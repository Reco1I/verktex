package com.reco1l.verktex.ui

import com.reco1l.verktex.data.Lookup
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container


inline fun Container.animatedSprite(builder: AnimatedSprite.() -> Unit): AnimatedSprite {
    return AnimatedSprite().apply(builder).also(::plusAssign)
}

/**
 * Sprite that plays a sequence of texture regions as an animation.
 *
 * Its [frames] are given directly, or looked up by an application its own way ([framesLookup]) when how many there are
 * may change, e.g. a skin's.
 */
open class AnimatedSprite(frames: List<TextureReference> = emptyList()) : Sprite() {

    constructor(frames: Lookup<List<TextureReference>>) : this() {
        framesLookup = frames
    }

    /**
     * Creates an animated sprite playing [frames] at [framesPerSecond]. When it is 0 the amount of
     * frames is used instead, so the whole animation takes one second, whatever amount it has.
     */
    constructor(frames: List<TextureReference>, framesPerSecond: Float) : this(frames) {
        setFrameRate(framesPerSecond)
    }

    constructor(frames: Lookup<List<TextureReference>>, framesPerSecond: Float) : this(frames) {
        setFrameRate(framesPerSecond)
    }


    /**
     * The frames of the animation, the ones [framesLookup] finds now if there's one. Setting it stops following the
     * lookup.
     *
     * Changing this value will restart the animation from the first frame.
     */
    var frames: List<TextureReference> = frames
        get() = framesLookup?.value ?: field
        set(value) {
            if (framesLookup != null || field != value) {
                framesLookup = null
                field = value
                restart()
            }
        }

    /**
     * Where the [frames] are looked up, followed as they change.
     *
     * Changing this value will restart the animation from the first frame.
     */
    var framesLookup: Lookup<List<TextureReference>>? = null
        set(value) {
            if (field !== value) {
                field = value
                restart()
            }
        }

    // Whether the frame time follows the amount of frames, so the animation takes one second.
    private var isOneSecondLong = false

    // The frames the frame time was last fitted to.
    private var fittedFrames: List<TextureReference>? = null

    // Whichever frame is current.
    private inner class CurrentFrame : TextureReference() {
        override val region: Texture.Region?
            // Until the next update, the frames may have shrunk below the current index.
            get() = this@AnimatedSprite.frames.let { it.getOrNull(frameIndex.coerceAtMost(it.lastIndex)) }?.region
    }

    init {
        texture = CurrentFrame()
    }


    /**
     * The duration of each frame in seconds.
     */
    var frameTime = DEFAULT_FRAME_TIME
        set(value) {
            require(value > 0f) { "The frame time must be greater than 0." }
            field = value
        }

    /**
     * Whether the animation should loop.
     */
    var isLoop = true

    /**
     * The elapsed time since the animation started.
     */
    var elapsedSec = 0f

    /**
     * Whether the animation is playing.
     */
    var isPlaying = true
        private set

    /**
     * The current frame index.
     */
    var frameIndex = 0
        private set


    /**
     * The duration of the animation in seconds.
     */
    val duration
        get() = frames.size * frameTime


    private fun setFrameRate(framesPerSecond: Float) {
        if (framesPerSecond > 0f) {
            frameTime = 1f / framesPerSecond
        } else {
            isOneSecondLong = true
            fitToOneSecond()
        }
    }

    private fun fitToOneSecond() {
        val frames = frames
        fittedFrames = frames

        if (frames.isNotEmpty()) {
            frameTime = 1f / frames.size
        }
    }

    private fun restart() {
        elapsedSec = 0f
        frameIndex = 0

        if (isOneSecondLong) {
            fitToOneSecond()
        }
    }


    override fun onUpdate(clock: FrameClock) {
        val frames = frames

        if (isOneSecondLong && frames !== fittedFrames) {
            fitToOneSecond()
        }

        if (frames.isNotEmpty()) {

            if (isPlaying) {
                elapsedSec += clock.elapsedFrameTime

                if (elapsedSec >= duration) {

                    if (isLoop) {
                        elapsedSec %= duration
                    } else {
                        elapsedSec = duration
                        isPlaying = false
                    }
                }
            }

            frameIndex = (elapsedSec / frameTime).toInt().coerceIn(0, frames.size - 1)
        }

        super.onUpdate(clock)
    }


    fun play() {
        isPlaying = true
    }

    fun pause() {
        isPlaying = false
    }

    fun stop() {
        isPlaying = false
        elapsedSec = 0f
        frameIndex = 0
    }


    companion object {

        const val DEFAULT_FRAME_TIME = 1f / 60f

    }

}
