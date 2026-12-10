package com.reco1l.verktex.desktop

import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.Logger
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog

/**
 * Opens the system's file dialog through tinyfiledialogs (zenity or kdialog on Linux, the system's
 * own on Windows and macOS), and copies the picked files to the cache.
 */
internal object DesktopFilePicker {

    private const val TAG = "DesktopFilePicker"

    /**
     * Lets the user pick files of [filter] on a thread of its own, the dialog blocking it, and calls
     * [onPicked] there with copies of them in [cacheDirectory], each in a folder of its own.
     */
    fun pick(filter: FileFilter, fileSystem: FileSystem, cacheDirectory: Path, onPicked: (List<Path>) -> Unit) {
        Thread({
            val picked = try {
                open(filter)
            } catch (e: Throwable) {
                Logger.e(TAG, "Couldn't open the file dialog", e)
                null
            }

            if (picked.isNullOrEmpty()) {
                return@Thread
            }

            val folder = cacheDirectory / "picked" / "${System.nanoTime()}"
            val files = picked.withIndex().mapNotNull { (i, source) ->
                try {
                    if (!filter.accepts(source.name)) {
                        Logger.w(TAG, "Skipping the picked file ${source.name}, not one of ${filter.extensions}")
                        return@mapNotNull null
                    }
                    val target = folder / "$i" / FileFilter.safeName(source.name, "picked-$i")
                    fileSystem.createDirectories(target.parent!!)
                    fileSystem.copy(source, target)
                    target
                } catch (e: Exception) {
                    Logger.e(TAG, "Couldn't copy the picked file $source", e)
                    null
                }
            }

            if (files.isNotEmpty()) {
                onPicked(files)
            }
        }, "pickFiles").apply { isDaemon = true }.start()
    }

    // The paths picked, null if cancelled.
    private fun open(filter: FileFilter): List<Path>? = MemoryStack.stackPush().use { stack ->
        val patterns = if (filter.extensions.isEmpty()) null else stack.mallocPointer(filter.extensions.size).apply {
            filter.extensions.forEach { put(stack.UTF8("*.$it")) }
            flip()
        }
        val description = filter.extensions.takeIf { it.isNotEmpty() }?.joinToString(", ") { ".$it" }

        tinyfd_openFileDialog("Open", null, patterns, description, true)
            ?.split('|')
            ?.filter { it.isNotEmpty() }
            ?.map { it.toPath() }
    }
}
