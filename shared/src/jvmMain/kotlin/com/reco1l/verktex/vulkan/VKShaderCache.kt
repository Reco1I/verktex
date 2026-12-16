package com.reco1l.verktex.vulkan

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import okio.Path
import java.security.MessageDigest

/**
 * The SPIR-V [VKShader] compiles, kept in the cache directory so a stage compiles once and not on
 * every start. A stage's file is named after the SHA-256 of its translated source (the compiler's
 * input), in a folder of the compiler's version: a changed shader or another glslang compile again,
 * and the folders of other versions are deleted.
 *
 * Failing to read or write the cache only costs the compilation: it's never an error.
 */
internal object VKShaderCache {

    private const val TAG = "VKShaderCache"

    private val directory: Path? by lazy {
        try {
            val root = Platform.storage.cacheDirectory / "vulkan"
            val current = root / "spirv-${VKNative.compilerVersion()}"
            val fileSystem = Platform.fileSystem

            fileSystem.listOrNull(root)
                ?.filter { it.name.startsWith("spirv-") && it != current }
                ?.forEach { fileSystem.deleteRecursively(it) }

            fileSystem.createDirectories(current)
            current
        } catch (e: Exception) {
            Logger.w(TAG, "The SPIR-V cache can't be used, shaders compile on every start: $e")
            null
        }
    }

    /**
     * The SPIR-V of [source], from the cache or compiled with [VKNative.compileShader].
     *
     * @throws IllegalArgumentException with the compiler's log when it doesn't compile.
     */
    fun spirv(source: String, isFragment: Boolean): ByteArray {
        val file = directory?.let { it / "${hash(source, isFragment)}.spv" }

        if (file != null) {
            try {
                if (Platform.fileSystem.exists(file)) return Platform.fileSystem.read(file) { readByteArray() }
            } catch (e: Exception) {
                Logger.w(TAG, "Couldn't read $file: $e")
            }
        }

        val spirv = VKNative.compileShader(source, isFragment)

        if (file != null) {
            try {
                // Written aside and moved in, so a stage compiled on two threads, or a write cut short,
                // never leaves a partial file.
                val temporary = file.parent!! / "${file.name}.${Thread.currentThread().id}.tmp"
                Platform.fileSystem.write(temporary) { write(spirv) }
                Platform.fileSystem.atomicMove(temporary, file)
            } catch (e: Exception) {
                Logger.w(TAG, "Couldn't write $file: $e")
            }
        }
        return spirv
    }

    private fun hash(source: String, isFragment: Boolean): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(if (isFragment) 'f'.code.toByte() else 'v'.code.toByte())
        digest.update(source.encodeToByteArray())
        return digest.digest().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}
