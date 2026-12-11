package com.reco1l.verktex.web

import com.reco1l.verktex.Platform
import com.reco1l.verktex.worker.LoopWorker
import kotlinx.browser.window
import kotlin.time.Duration

/**
 * A [LoopWorker] on the web, where there's a single thread: every worker loops once per animation frame
 * of the browser, in turn, see [AnimationFrameLoop]. [check] passes while its loop or its tasks run.
 */
class WebLoopWorker(
    override val name: String,
    private val loop: () -> Unit,
    /**
     * Workers with a lower order loop first in each frame, so the update runs before the draw.
     */
    internal val order: Int,
) : LoopWorker {

    // Each worker loops once a frame of the browser, which throttles the frames of a hidden page itself.
    override var minimumInterval: Duration = Duration.ZERO

    private var running = false
    private var paused = false
    private var isLooping = false

    private val tasks = ArrayDeque<LoopWorker.TaskState>()


    internal fun runFrame() {
        if (!running || paused) return

        isLooping = true
        try {
            // Tasks scheduled by these tasks run on the next frame, as they would on a thread.
            repeat(tasks.size) {
                val task = tasks.removeFirst()
                task.task()
                task.isCompleted = true
            }
            onLoop()
        } catch (e: Throwable) {
            Platform.onUncaughtException(e)
        } finally {
            isLooping = false
        }
    }

    override fun start() {
        running = true
        AnimationFrameLoop.add(this)
    }

    override fun pause() {
        paused = true
    }

    override fun resume() {
        paused = false
    }

    override fun stop() {
        running = false
        AnimationFrameLoop.remove(this)
    }

    override fun check() {
        if (!isLooping) {
            throw IllegalStateException("This method must be called from the $name loop.")
        }
    }

    override fun isRunning() = running

    override fun isLooping() = isLooping

    override fun schedule(task: () -> Unit): LoopWorker.TaskState {
        val state = LoopWorker.TaskState(task)
        tasks.addLast(state)
        return state
    }

    override fun onLoop() = loop()
}


/**
 * Runs the [WebLoopWorker]s on each animation frame of the browser, which follows the display's
 * refresh and stops while the page is hidden.
 */
internal object AnimationFrameLoop {

    private val workers = mutableListOf<WebLoopWorker>()
    private var isScheduled = false

    /**
     * Called at the start of each frame, before the workers, with the frame's time in milliseconds.
     */
    var onFrame: ((Double) -> Unit)? = null


    fun add(worker: WebLoopWorker) {
        workers += worker
        workers.sortBy { it.order }
        schedule()
    }

    fun remove(worker: WebLoopWorker) {
        workers -= worker
    }

    private fun schedule() {
        if (isScheduled || workers.isEmpty()) return
        isScheduled = true
        window.requestAnimationFrame(::frame)
    }

    private fun frame(time: Double) {
        isScheduled = false
        onFrame?.invoke(time)

        for (worker in workers.toList()) {
            worker.runFrame()
        }
        schedule()
    }
}
