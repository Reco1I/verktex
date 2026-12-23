package com.reco1l.verktex.android.video

import android.content.Context
import com.reco1l.verktex.Logger
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.video.VideoDecoder
import com.reco1l.verktex.video.ffmpeg.FFmpeg
import com.reco1l.verktex.video.ffmpeg.FFmpegVideoDecoder

/**
 * A [VideoDecoder] that plays a video with ExoPlayer, in hardware, and switches to FFmpeg, in software,
 * when ExoPlayer can't play it (a codec or a container the device lacks). The switch carries over
 * whether the video plays, its speed and its position, and calls the callback of [setOnSizeKnown] again
 * once FFmpeg knows the size, for the region it now shows.
 */
class FallbackVideoDecoder(context: Context, private val path: String) : VideoDecoder {

    private val lock = Any()

    // What's asked of the video, carried over to FFmpeg. Guarded by the lock.
    private var isPlaying = false
    private var speed = 1f
    private var onSizeKnown: (() -> Unit)? = null
    private var isReleased = false
    private var exoPlayer: ExoPlayerVideoDecoder? = null

    @Volatile
    private var current: VideoDecoder = ExoPlayerVideoDecoder(context, path, ::switchToFFmpeg).also { exoPlayer = it }

    override val reference: TextureReference?
        get() = current.reference

    override val width: Int
        get() = current.width

    override val height: Int
        get() = current.height


    override fun setOnSizeKnown(callback: () -> Unit) = synchronized(lock) {
        onSizeKnown = callback
        current.setOnSizeKnown(callback)
    }

    override fun play() = synchronized(lock) {
        isPlaying = true
        current.play()
    }

    override fun pause() = synchronized(lock) {
        isPlaying = false
        current.pause()
    }

    override fun seekTo(milliseconds: Long) = synchronized(lock) {
        current.seekTo(milliseconds)
    }

    override fun setSpeed(speed: Float) = synchronized(lock) {
        this.speed = speed
        current.setSpeed(speed)
    }

    override fun release() = synchronized(lock) {
        if (isReleased) {
            return
        }
        isReleased = true

        current.release()
        exoPlayer?.release()
        exoPlayer = null
    }


    private fun switchToFFmpeg(positionMilliseconds: Long) = synchronized(lock) {
        if (isReleased || current !is ExoPlayerVideoDecoder) {
            return
        }

        if (FFmpeg.libraries == null) {
            Logger.w("FallbackVideoDecoder", "ExoPlayer can't play $path and FFmpeg isn't available")
            return
        }

        Logger.i("FallbackVideoDecoder", "ExoPlayer can't play $path, playing it with FFmpeg")

        val decoder = FFmpegVideoDecoder(path)
        decoder.setSpeed(speed)
        decoder.seekTo(positionMilliseconds)
        if (isPlaying) {
            decoder.play()
        }

        // ExoPlayer's texture may be shown until FFmpeg's is, so it's only released then (or with this decoder).
        val callback = onSizeKnown
        decoder.setOnSizeKnown {
            callback?.invoke()

            synchronized(lock) {
                exoPlayer?.release()
                exoPlayer = null
            }
        }

        current = decoder
    }
}
