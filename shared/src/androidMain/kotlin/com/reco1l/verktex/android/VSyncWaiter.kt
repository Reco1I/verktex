package com.reco1l.verktex.android

import android.os.Handler
import android.os.HandlerThread
import android.view.Choreographer
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.time.monotonicNanos

/**
 * Paces the draw thread to the display's refresh with [Choreographer] frame callbacks, for
 * [VSyncMode.LowLatency]: once frames carry a presentation time, presenting no longer waits for the display, so this
 * does instead. Ported from osu!droid's `ChoreographerVSyncWaiter` (osu-droid#666, #675).
 *
 * The callback is requested a refresh ahead, so the wait overlaps with drawing the frame rather than following it.
 * Requests are numbered, and a callback reports the newest request it answers rather than just that it fired:
 * - a callback arriving after its wait timed out can't end the next wait early, as it reports the older request;
 * - a callback that never arrives doesn't stall the later waits, the next one that does answers its request too.
 *
 * @param source Where the refreshes come from, [ChoreographerVSyncSource] outside of tests.
 * @param timeoutNanos The longest a single wait lasts, so a callback that never arrives can't hang the draw thread.
 */
class VSyncWaiter(
    private val source: VSyncSource = ChoreographerVSyncSource(),
    private val timeoutNanos: Long = WAIT_TIMEOUT_NANOS,
) {

    // java.lang.Object on purpose, the draw thread waits and is notified on it.
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()

    // The newest request, counting up from 1, and the newest one a refresh answered. Guarded by the lock.
    private var latestRequest = 0L
    private var answeredRequest = 0L

    private val callback = VSyncSource.Callback { request ->
        synchronized(lock) {
            if (request > answeredRequest) {
                answeredRequest = request
                lock.notifyAll()
            }
        }
    }


    /**
     * Waits for the refresh requested by the previous call (the first call doesn't wait), at most the timeout, then
     * requests the next one. From the draw thread.
     */
    fun waitForVSync() {
        val request: Long

        synchronized(lock) {
            val deadline = monotonicNanos() + timeoutNanos
            var remaining = timeoutNanos

            try {
                while (answeredRequest < latestRequest && remaining > 0) {
                    lock.wait(remaining / 1_000_000, (remaining % 1_000_000).toInt())
                    remaining = deadline - monotonicNanos()
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }

            request = ++latestRequest
        }

        source.requestVSync(callback, request)
    }

    /**
     * Releases the source, no refresh is reported afterwards.
     */
    fun quit() {
        source.quit()
    }


    /**
     * Reports the display's refreshes, on a thread of its own.
     */
    interface VSyncSource {

        fun interface Callback {
            /**
             * @param request The newest request this refresh answers: the one the callback was requested for, or a
             * later one, never an earlier one.
             */
            fun onVSync(request: Long)
        }

        /**
         * Asks for [callback] to be called on the next refresh, for [request], which is greater than every earlier
         * request.
         */
        fun requestVSync(callback: Callback, request: Long)

        /**
         * Releases the source, no request is answered afterwards.
         */
        fun quit()
    }

    /**
     * A [VSyncSource] over [Choreographer] frame callbacks, on a looper thread of its own.
     */
    class ChoreographerVSyncSource : VSyncSource {

        private val thread = HandlerThread("verktex_vsync").apply { start() }
        private val handler = Handler(thread.looper)

        // The waiter always gives the same callback, so one field covers every pending request without allocating.
        @Volatile
        private var callback: VSyncSource.Callback? = null

        // The newest request, written by the draw thread.
        @Volatile
        private var latestRequest = 0L

        // The newest request a frame callback was posted for, only used on the looper thread. Posting and a
        // refresh's dispatch both run there, and a refresh runs every frame callback posted before it, so a frame
        // callback firing answers every request up to this one, even if the frame callback of one of them was lost.
        private var postedRequest = 0L

        private val frameCallback = Choreographer.FrameCallback {
            callback?.onVSync(postedRequest)
        }

        private val postFrameCallback = Runnable {
            // Read here rather than given with each post, which allocates nothing, and a post still queued behind a
            // newer request covers that one too. It must be set on the looper thread, otherwise a late frame
            // callback could report a request whose own frame callback wasn't posted yet.
            postedRequest = latestRequest

            // On the looper thread, so this is its Choreographer, and the callback fires there.
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }


        override fun requestVSync(callback: VSyncSource.Callback, request: Long) {
            this.callback = callback
            latestRequest = request
            handler.post(postFrameCallback)
        }

        override fun quit() {
            thread.quitSafely()
        }
    }


    companion object {

        /**
         * The longest a single wait lasts.
         */
        const val WAIT_TIMEOUT_NANOS = 100_000_000L
    }
}
