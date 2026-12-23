package com.reco1l.verktex.texture

import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.graphics.Texture
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.math.min

/**
 * A group of textures stored by key, with atlases of its own: the textures of a store never share an atlas with
 * another store's, so a store is unloaded all at once ([unloadAll]) by releasing its atlases, e.g. the textures
 * of a skin when another one is chosen.
 *
 * Each key has one [TextureReference] for as long as the store lasts, whoever holds it follows the key: it draws
 * whichever texture was loaded under it last, and nothing once it's unloaded, until another one is loaded.
 *
 * Stores are obtained from [Textures], whose [Textures.default] store is used wherever none is given.
 */
class TextureStore internal constructor(

    /**
     * The name the store is obtained with, see [Textures.store].
     */
    val name: String

) {

    private val atlases = mutableListOf<Texture>()
    private val standaloneTextures = mutableListOf<Texture>()

    // The reference of each key ever asked for, empty while it has no texture.
    private val references = mutableMapOf<String, StoredTextureReference>()

    // Textures are loaded from any thread (e.g. while a play loads) while the update thread looks them up.
    private val lock = SynchronizedObject()


    /**
     * Forgets every texture without releasing it, for when the graphics context they belong to was destroyed
     * along with them.
     */
    internal fun forget() = synchronized(lock) {
        atlases.clear()
        standaloneTextures.clear()
        references.values.forEach { it.region = null }
        Textures.onChanged()
    }

    //region Load and Unload

    /**
     * Loads a texture from the specified file path and stores it in a free texture atlas of the store.
     *
     * @param key A unique key to associate with the loaded texture.
     * @param path The file path of the texture to load.
     * @param isInternal A boolean indicating whether the file path is internal to the application.
     * @param density How many pixels of the image make one pixel of the size it's shown at, see
     * [Texture.Region.density], e.g. 2 for an `@2x` image.
     * @return The key's [TextureReference], or null if the texture couldn't be loaded.
     */
    fun load(
        key: String,
        path: String,
        isInternal: Boolean = false,
        destinationAtlas: Texture? = null,
        density: Float = 1f
    ): TextureReference? {

        val textureSource = Platform.provider.createTextureSource(path, !isInternal)
            ?: run {
                Logger.w(TAG, "Failed to create texture source for path: $path")
                return null
            }

        return load(key, textureSource, destinationAtlas = destinationAtlas, density = density)
    }

    /**
     * Loads a texture from an already created source and stores it under the specified key, in place of the
     * previous one, if any: the key's reference is the same, see [reference].
     *
     * @param key A unique key to associate with the loaded texture.
     * @param source The texture source to upload.
     * @param standalone Whether the source gets its own texture instead of being packed into an atlas. Sources
     * larger than the atlas size are always standalone.
     * @param destinationAtlas The atlas to store the source in, if any.
     * @param density How many pixels of the source make one pixel of the size it's shown at, see
     * [Texture.Region.density].
     * @return The key's [TextureReference], or null if the source exceeds the maximum texture size or doesn't fit
     * [destinationAtlas].
     */
    fun load(
        key: String,
        source: Texture.Source,
        standalone: Boolean = false,
        destinationAtlas: Texture? = null,
        density: Float = 1f
    ): TextureReference? = synchronized(lock) {

        val reference = references.getOrPut(key) { StoredTextureReference() }

        // Its space is free for the new texture, but the reference shows the old one until it's placed.
        val oldTexture = reference.region?.texture
        oldTexture?.free(reference)

        // A source fits an atlas with the gutter around it, so one exactly as large as an atlas (e.g. a
        // 2048 pixels wide background) doesn't.
        val isStored = if (destinationAtlas == null && (standalone || !fitsEmptyAtlas(source))) {
            storeStandalone(reference, source, density)
        } else {
            storeOnTextureAtlas(reference, source, destinationAtlas, density)
        }

        if (!isStored) {
            reference.region = null
        }
        oldTexture?.let(::disposeStandalone)
        Textures.onChanged()

        if (!isStored) {
            Logger.w(TAG, "Texture '$key' (${source.width}x${source.height}) doesn't fit " + if (destinationAtlas != null) "the atlas given." else "the maximum texture size.")
            return null
        }
        reference
    }

    /**
     * Unloads the texture stored under [key], leaving its [reference] empty.
     */
    fun unload(key: String): Unit = synchronized(lock) {
        val reference = references[key]
        val texture = reference?.region?.texture ?: run {
            Logger.w(TAG, "Texture region with key '$key' not found in '$name'. Cannot unload.")
            return
        }

        texture.removeRegion(reference)
        disposeStandalone(texture)
        Textures.onChanged()
    }

    /**
     * Unloads the texture of a reference of the store, leaving it empty.
     */
    fun unload(reference: TextureReference): Unit = synchronized(lock) {
        val key = references.entries.find { it.value === reference }?.key ?: run {
            Logger.w(TAG, "Texture region not found in '$name'. Cannot unload.")
            return
        }
        unload(key)
    }

    /**
     * Unloads the textures that match the specified predicate, leaving their references empty.
     * The atlases are kept for the textures loaded next.
     */
    fun unloadAll(predicate: (key: String, reference: TextureReference) -> Boolean) = synchronized(lock) {
        val keysToUnload = references.filter { it.value.region != null && predicate(it.key, it.value) }.keys.toList()

        for (key in keysToUnload) {
            unload(key)
        }
    }

    /**
     * Unloads every texture of the store at once, releasing its atlases and standalone textures. Its references are
     * left empty.
     */
    fun unloadAll() = synchronized(lock) {
        val textures = atlases + standaloneTextures

        for (texture in textures) {
            texture.removeAllRegions()
        }

        // Regions stored in an atlas given to load (destinationAtlas), which the store doesn't own.
        for (reference in references.values) {
            reference.region?.texture?.removeRegion(reference)
        }

        atlases.clear()
        standaloneTextures.clear()
        Textures.onChanged()

        if (textures.isNotEmpty()) {
            // The GPU delete must happen on the draw worker (GL thread). The textures stay registered until then,
            // so a context loss in between still marks them and the old names are not deleted in the new context.
            Verktex.scheduleOnDraw {
                for (texture in textures) {
                    texture.dispose()
                    Verktex.graphics.unregisterResource(texture)
                }
            }
        }
    }

    /**
     * Disposes [texture], which its region was taken out of, if it's a standalone one.
     */
    private fun disposeStandalone(texture: Texture) {
        if (standaloneTextures.remove(texture)) {
            Verktex.scheduleOnDraw {
                texture.dispose()
                Verktex.graphics.unregisterResource(texture)
            }
        }
    }

    //endregion

    //region Operators

    /**
     * What the store holds now, for the debug tools.
     */
    internal fun snapshot(): Snapshot = synchronized(lock) {
        Snapshot(atlases.toList(), standaloneTextures.toList(), references.entries.filter { it.value.region != null }.associate { it.value to it.key })
    }

    /**
     * What a store held when [snapshot] was called: its atlases, its standalone textures, and the key of each
     * of their regions.
     */
    internal class Snapshot(val atlases: List<Texture>, val standaloneTextures: List<Texture>, val keys: Map<TextureReference, String>)

    operator fun contains(key: String): Boolean = get(key) != null

    /**
     * The reference of the texture stored under [key], or null while there's none, see [reference] for one to hold before.
     */
    operator fun get(key: String): TextureReference? = synchronized(lock) {
        references[key]?.takeIf { it.region != null }
    }

    /**
     * The reference of [key], whether a texture is stored under it or not: it's empty until one is.
     */
    fun reference(key: String): TextureReference = synchronized(lock) {
        references.getOrPut(key) { StoredTextureReference() }
    }

    //endregion


    /**
     * Returns the keys of every texture currently in the store.
     */
    fun getTextureKeys(): Set<String> = synchronized(lock) {
        references.filterValues { it.region != null }.keys.toSet()
    }


    private fun atlasSize(): Float = min(2048f, Verktex.graphics.device.capabilities.maxTextureSize)

    private fun fitsEmptyAtlas(source: Texture.Source): Boolean {
        val largest = atlasSize() - 2 * ATLAS_REGION_PADDING
        return source.width <= largest && source.height <= largest
    }

    /**
     * Stores a [Texture.Source] larger than an atlas on a texture of exactly its own size, placing [reference] there.
     * Returns false when the source exceeds the device's maximum texture size.
     */
    private fun storeStandalone(reference: StoredTextureReference, source: Texture.Source, density: Float): Boolean {
        val maxSize = Verktex.graphics.device.capabilities.maxTextureSize

        if (source.width > maxSize || source.height > maxSize) {
            return false
        }

        val texture = Verktex.graphics.createTexture(width = source.width, height = source.height)
        // The region fills the texture, there's no room for a gutter and clamping to the edge does its job.
        texture.regionPadding = 0

        if (!texture.place(reference, source, density)) {
            texture.dispose()
            Verktex.graphics.unregisterResource(texture)
            return false
        }

        standaloneTextures += texture
        return true
    }

    private fun createNewAtlas(): Texture {
        val preferedSize = atlasSize()

        val newAtlas = Verktex.graphics.createTexture(
            width = preferedSize,
            height = preferedSize
        )
        newAtlas.regionPadding = ATLAS_REGION_PADDING

        atlases += newAtlas
        return newAtlas
    }

    /**
     * Stores a [Texture.Source] in an atlas of the store, placing [reference] there: in the free space of one, otherwise
     * in one where it fits once its regions are packed again (the space removed ones left), otherwise in a new one.
     * Returns false when it doesn't fit [destinationAtlas], if one is given.
     */
    private fun storeOnTextureAtlas(reference: StoredTextureReference, source: Texture.Source, destinationAtlas: Texture?, density: Float): Boolean {
        if (destinationAtlas != null) {
            return destinationAtlas.place(reference, source, density)
        }

        return atlases.any { it.place(reference, source, density) }
            || atlases.any { it.placeRepacking(reference, source, density) }
            || createNewAtlas().place(reference, source, density)
    }


    private companion object {
        const val TAG = "TextureStore"

        // The gutter around each region of an atlas, see docs/texture-blending.md.
        const val ATLAS_REGION_PADDING = 1
    }
}
