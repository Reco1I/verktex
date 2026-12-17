package com.reco1l.verktex.web

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Provider
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.readShaderSource
import okio.Path.Companion.toPath

/**
 * Loads internal resources from the assets fetched when the page started ([WebAssets]) and external
 * ones from the platform's file system.
 */
class WebProvider : Provider {

    override fun read(path: String, isExternal: Boolean): ByteArray? {
        if (!isExternal) return WebAssets.read(path)

        return try {
            val file = path.toPath()
            if (Platform.fileSystem.metadataOrNull(file)?.isRegularFile == true) {
                Platform.fileSystem.read(file) { readByteArray() }
            } else {
                null
            }
        } catch (e: Exception) {
            Logger.e("WebProvider", "Couldn't read $path", e)
            null
        }
    }

    override fun exists(path: String, isExternal: Boolean): Boolean {
        if (!isExternal) return WebAssets.exists(path)
        return Platform.fileSystem.exists(path.toPath())
    }

    override fun list(path: String, isExternal: Boolean): List<String>? {
        if (!isExternal) return WebAssets.list(path)
        return Platform.fileSystem.listOrNull(path.toPath())?.map { it.name }
    }

    override fun createFontFamilySource(path: String, isExternal: Boolean): FontFamily.Source? {
        val data = read(path, isExternal) ?: return null
        return WebFontSource.create(data).also {
            if (it == null) Logger.e("WebProvider", "Couldn't load the font $path: not a TrueType or OpenType font")
        }
    }

    override fun createSystemFontFamilySource(family: String?): FontFamily.Source = WebFontSource.system(family)

    override fun createTextureSource(path: String, isExternal: Boolean, maxWidth: Int, maxHeight: Int): Texture.Source? {
        val data = read(path, isExternal) ?: return null
        return WebImageSource.create(data, path, maxWidth, maxHeight).also {
            if (it == null) Logger.w("WebProvider", "Couldn't decode the image $path")
        }
    }

    override fun createShaderSource(vertexShaderPath: String, fragmentShaderPath: String, isExternal: Boolean): Shader.Source? {
        return readShaderSource(this, vertexShaderPath, fragmentShaderPath, isExternal)
    }
}
