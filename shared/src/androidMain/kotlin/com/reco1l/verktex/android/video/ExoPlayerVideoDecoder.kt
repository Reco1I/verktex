package com.reco1l.verktex.android.video

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.android.AndroidExternalTexture
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.video.VideoDecoder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * A [VideoDecoder] over ExoPlayer, which decodes in hardware straight into an external texture.
 *
 * [onUnsupported] is called once, on the main thread, with the position in milliseconds, when ExoPlayer
 * can't play the video: it failed, or none of the device's decoders can decode its video track.
 * [FallbackVideoDecoder] plays it with FFmpeg then.
 */
@OptIn(UnstableApi::class)
class ExoPlayerVideoDecoder(
    context: Context,
    path: String,
    private val onUnsupported: ((positionMilliseconds: Long) -> Unit)? = null
) : VideoDecoder {

    @Volatile
    override var width = 0
        private set

    @Volatile
    override var height = 0
        private set

    // Its region always covers it whole and the decoder sizes the buffers, so its own size is only nominal.
    private val texture = Verktex.graphics.createExternalTexture(NOMINAL_SIZE, NOMINAL_SIZE)
    private val externalTexture = texture as AndroidExternalTexture

    override val reference: TextureReference
        get() = externalTexture.reference

    private val player: ExoPlayer
    private val onSizeKnown = AtomicReference<(() -> Unit)?>()
    private val isReleased = AtomicBoolean(false)
    private var isUnsupported = false


    init {
        // ExoPlayer enforces that its calls run on its looper, the main thread here.
        player = createPlayer(context.applicationContext)

        mainHandler.post {
            player.volume = 0f
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width == 0 || videoSize.height == 0) {
                        return
                    }

                    width = videoSize.width
                    height = videoSize.height
                    onSizeKnown.getAndSet(null)?.invoke()
                }

                override fun onTracksChanged(tracks: Tracks) {
                    // ExoPlayer goes on without a track no renderer supports, so it doesn't fail on one.
                    if (tracks.containsType(C.TRACK_TYPE_VIDEO) && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO)) {
                        reportUnsupported("No decoder of the device supports the video track of $path")
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Logger.e("ExoPlayerVideoDecoder", "Failed to play $path", error)
                    reportUnsupported(null)
                }
            })
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            player.prepare()
        }

        // The surface is (re)created on the draw thread, on the first load and after a context loss.
        externalTexture.onSurfaceRecreated = {
            val surface = externalTexture.surface

            mainHandler.post {
                if (!isReleased.get()) {
                    player.setVideoSurface(surface)
                }
            }
        }

        // Loaded right away: a decoder may report no size until it has a surface to decode into.
        Verktex.scheduleOnDraw { texture.load() }
    }


    // On the main thread.
    private fun reportUnsupported(reason: String?) {
        if (isUnsupported || isReleased.get()) {
            return
        }
        isUnsupported = true

        if (reason != null) {
            Logger.w("ExoPlayerVideoDecoder", reason)
        }
        onUnsupported?.invoke(player.currentPosition)
    }

    override fun setOnSizeKnown(callback: () -> Unit) {
        onSizeKnown.set(callback)

        // The size may have arrived before the callback was set.
        if (width > 0) {
            onSizeKnown.getAndSet(null)?.invoke()
        }
    }

    override fun play() {
        mainHandler.post { player.play() }
    }

    override fun pause() {
        mainHandler.post { player.pause() }
    }

    override fun seekTo(milliseconds: Long) {
        mainHandler.post { player.seekTo(milliseconds) }
    }

    override fun setSpeed(speed: Float) {
        mainHandler.post { player.playbackParameters = PlaybackParameters(speed) }
    }

    override fun release() {
        if (!isReleased.compareAndSet(false, true)) {
            return
        }

        externalTexture.onSurfaceRecreated = null
        onSizeKnown.set(null)

        mainHandler.post {
            // In this order: the codec thread must stop writing to the surface before the player is
            // released, and the surface must outlive the player.
            player.setVideoSurface(null)
            player.release()

            Verktex.scheduleOnDraw {
                texture.dispose()
                Verktex.graphics.unregisterResource(texture)
            }
        }
    }


    private companion object {

        const val NOMINAL_SIZE = 16f

        val mainHandler = Handler(Looper.getMainLooper())

        fun createPlayer(context: Context): ExoPlayer {
            return ExoPlayer.Builder(context)
                .setLooper(Looper.getMainLooper())
                .build()
        }
    }
}
