package com.reco1l.verktex

import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.Texture

/**
 * An abstract class that provides a way to create resources from a given path. The implementation
 * of this class is platform-specific.
 */
interface Provider {

    /**
     * Checks if a file exists at the given path.
     *
     * @param path The path to the file.
     * @param isExternal Whether the path is external or internal, in some platforms this may affect
     * how the path is resolved. As an example, in Android, internal paths are resolved relative to
     * the assets folder, while external paths are resolved relative to the file system.
     */
    fun exists(path: String, isExternal: Boolean): Boolean

    /**
     * Lists the names of the files in a folder.
     *
     * @param path The path to the folder.
     * @param isExternal Whether the path is external or internal, as specified in the [exists] method.
     * @return The names of the files, without the folder, or null when the folder doesn't exist or
     * the platform can't list it.
     */
    fun list(path: String, isExternal: Boolean): List<String>? = null

    /**
     * Reads the whole content of a file.
     *
     * @param path The path to the file.
     * @param isExternal Whether the path is external or internal, as specified in the [exists] method.
     * @return The content of the file, or null when it doesn't exist or can't be read.
     */
    fun read(path: String, isExternal: Boolean): ByteArray? = null

    /**
     * Creates a FontFamilySource from the given path.
     *
     * @param path The path to the font family source.
     * @param isExternal Whether the path is external or internal, in some platforms this may affect
     * how the path is resolved. As specified in the [exists] method.
     */
    fun createFontFamilySource(path: String, isExternal: Boolean): FontFamily.Source?

    /**
     * Creates a FontFamilySource from a font installed on the system, rather than from a file.
     *
     * @param family The name of the system font family, or null for the platform's default UI font.
     * Platforms may fall back to the default font for a name they don't know.
     * @return The source, or null when the platform has no system fonts or the font couldn't be found.
     */
    fun createSystemFontFamilySource(family: String?): FontFamily.Source? = null

    /**
     * Creates a TextureSource from the given path.
     *
     * @param path The path to the texture source.
     * @param isExternal Whether the path is external or internal, in some platforms this may affect
     * how the path is resolved. As specified in the [exists] method.
     * @param maxWidth The width the image is scaled down to fit, keeping its aspect ratio, or 0 for any width. An image is
     * never scaled up. Platforms decode a scaled image faster and keep only its scaled pixels (e.g. thumbnails).
     * @param maxHeight The height the image is scaled down to fit, as [maxWidth], or 0 for any height.
     */
    fun createTextureSource(path: String, isExternal: Boolean, maxWidth: Int = 0, maxHeight: Int = 0): Texture.Source?

    /**
     * Encodes a source this provider decoded ([createTextureSource]) as a JPEG file at [path], an external path, for a
     * cache of images (e.g. thumbnails) loaded again with [createTextureSource]. JPEG has no alpha: the source should be
     * opaque.
     *
     * @param quality The JPEG quality, from 1 to 100.
     * @return Whether the file was written. False on platforms that don't encode images (the web, whose files are kept
     * in memory alone) and for sources another provider made.
     */
    fun writeImage(source: Texture.Source, path: String, quality: Int): Boolean = false

    /**
     * Creates a ShaderSource from the given fragment and vertex shader paths.
     *
     * @param vertexShaderPath The path to the vertex shader source.
     * @param fragmentShaderPath The path to the fragment shader source.
     * @param isExternal Whether the paths are external or internal, in some platforms this may affect
     * how the paths are resolved. As specified in the [exists] method.
     */
    fun createShaderSource(vertexShaderPath: String, fragmentShaderPath: String, isExternal: Boolean): Shader.Source?
}
