package com.reco1l.verktex.vulkan

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import okio.Path
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Keeps the driver's pipeline cache across runs, in the cache directory: creating a pipeline compiles
 * its shaders for the GPU, which the cache lets the driver skip for pipelines it made before. The
 * driver checks the data it's given and ignores what another device or driver version saved.
 *
 * It's loaded as the renderer starts, and saved from the draw thread a while after pipelines were
 * created ([onPipelineCreated], [update]), so the pipelines a session needs are kept even when the
 * process is killed without stopping, and when the context is destroyed. Failing to read or write it
 * only costs the compilation.
 */
internal class VKPipelineCache(private val context: VKContext) {

    private val file: Path? = try {
        Platform.storage.cacheDirectory / "vulkan" / "pipelines.bin"
    } catch (e: Exception) {
        null
    }

    private var lastCreated: TimeSource.Monotonic.ValueTimeMark? = null


    /**
     * Loads what an earlier run saved into the context's cache.
     */
    fun load() {
        val file = file ?: return
        try {
            if (!Platform.fileSystem.exists(file)) return
            VKNative.loadPipelineCache(context.handle, Platform.fileSystem.read(file) { readByteArray() })
        } catch (e: Exception) {
            Logger.w(TAG, "Couldn't load the pipeline cache: $e")
        }
    }

    /**
     * Called on the draw thread when a pipeline was created, so the cache is saved soon.
     */
    fun onPipelineCreated() {
        lastCreated = TimeSource.Monotonic.markNow()
    }

    /**
     * Called on the draw thread every frame: saves the cache once no pipeline was created for a while,
     * so a burst of them (a new scene) is saved once.
     */
    fun update() {
        val created = lastCreated ?: return
        if (created.elapsedNow() < SAVE_DELAY) return

        lastCreated = null
        val data = VKNative.pipelineCacheData(context.handle)
        thread(name = "VKPipelineCache", isDaemon = true) { write(data) }
    }

    /**
     * Saves the cache now, before the context is destroyed, if pipelines were created since it was
     * last saved.
     */
    fun saveNow() {
        if (lastCreated == null) return
        lastCreated = null
        write(VKNative.pipelineCacheData(context.handle))
    }

    @Synchronized
    private fun write(data: ByteArray) {
        val file = file ?: return
        if (data.isEmpty()) return
        try {
            val temporary = file.parent!! / "${file.name}.tmp"
            Platform.fileSystem.createDirectories(file.parent!!)
            Platform.fileSystem.write(temporary) { write(data) }
            Platform.fileSystem.atomicMove(temporary, file)
        } catch (e: Exception) {
            Logger.w(TAG, "Couldn't save the pipeline cache: $e")
        }
    }

    private companion object {
        const val TAG = "VKPipelineCache"
        val SAVE_DELAY = 2.seconds
    }
}
