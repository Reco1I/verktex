package com.reco1l.verktex.graphics

import com.reco1l.verktex.texture.StoredTextureReference
import com.reco1l.verktex.texture.TextureReference
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.synchronized
import kotlinx.atomicfu.locks.SynchronizedObject
import com.reco1l.verktex.data.Vec4

/**
 * The [Texture] class represents a texture resource that can be used for rendering in the application.
 * It provides functionality for managing texture regions, packing algorithms, and uploading texture
 * data to the GPU
 */
abstract class Texture : GPUResource() {

    /**
     * The width of the texture in pixels.
     */
    abstract val width: Float

    /**
     * The height of the texture in pixels.
     */
    abstract val height: Float


    /**
     * The algorithm used for texture atlas packing.
     */
    open val packingAlgorithm: TexturePackingAlgorithm = TexturePackingAlgorithm.MaxRects

    /**
     * Whether the texture is an external image (such as video frames) that must be sampled with
     * [com.reco1l.verktex.BuiltIn.Shaders.Video] instead of the regular texture shader.
     */
    open val isExternal: Boolean get() = false

    /**
     * The pixels kept free around each region, filled with the region's edge pixels when it's written.
     * Linear filtering reads the texels next to a region's edges, without this gutter they would be
     * the neighbouring region's (or uninitialized) pixels and show as a border around the sprite.
     *
     * Only read when regions are allocated, so it must be set before the first [addSource]. Textures
     * holding a single region of their own size, where clamping to the edge does the same, use 0.
     */
    var regionPadding = 1

    /**
     * The column-major 4x4 matrix applied to texture coordinates when sampling an external texture,
     * null for regular textures.
     */
    open val transform: FloatArray? get() = null


    private val freeRegions = mutableListOf<Vec4>()

    private val references = mutableListOf<StoredTextureReference>()
    private val pendingUploads = mutableListOf<StoredTextureReference>()

    /**
     * Whether a source still has to be written, see [invalidateRegion], so what's drawn with the texture may change.
     */
    internal val hasPendingUploads: Boolean
        get() = synchronized(lock) { pendingUploads.isNotEmpty() }

    /**
     * Goes up each time pixels are written to the texture.
     */
    @Volatile
    internal var contentVersion = 0
        private set

    private var freeRegionsInitialized = false

    // The area (gutters included) removed regions gave back since the regions were last packed, which only a
    // repack can use whole, see addSourceRepacking.
    private var removedArea = 0f

    // Textures are loaded and unloaded from any thread while the draw worker binds the texture.
    private val lock = SynchronizedObject()


    //region Source allocation

    private fun ensureFreeRegions() {
        if (!freeRegionsInitialized) {
            freeRegionsInitialized = true
            freeRegions.add(Vec4(0f, 0f, width, height))
        }
    }

    /**
     * Checks if the given [source] can fit within the texture using the current packing algorithm.
     *
     * @see TexturePackingAlgorithm
     */
    open fun fitsSource(source: Source): Boolean = synchronized(lock) {
        ensureFreeRegions()
        packingAlgorithm.fits(source.width + 2 * regionPadding, source.height + 2 * regionPadding, freeRegions)
    }

    /**
     * Attempts to add a new [source] to the texture. If the source fits within the texture, space is
     * reserved for it right away and its data is uploaded the next time the texture is bound.
     *
     * @param density How dense the image is, see [Region.density].
     * @see TexturePackingAlgorithm
     * @return The newly created [TextureReference] if the source fits, or null if it does not fit.
     */
    fun addSource(source: Source, density: Float = 1f): TextureReference? = synchronized(lock) {
        references.find { it.region?.source == source } ?: StoredTextureReference().takeIf { place(it, source, density) }
    }

    /**
     * Adds [source] as [addSource] does, placing the given [reference] where it's stored. Returns whether it fits, the
     * region isn't changed otherwise. An external texture has no room for sources, its images come from outside.
     */
    internal fun place(reference: StoredTextureReference, source: Source, density: Float): Boolean = synchronized(lock) {
        if (isExternal) return false
        ensureFreeRegions()

        val padding = regionPadding.toFloat()
        val node = packingAlgorithm.allocate(source.width + 2 * padding, source.height + 2 * padding, freeRegions) ?: return false

        reference.region = Region(this, source, node.x + padding, node.y + padding, source.width, source.height, density)
        references += reference
        pendingUploads += reference
        true
    }

    /**
     * Adds [source] by packing it again along with every region of the texture, for when it doesn't fit the space
     * left between them (the space removed regions left). The regions that move are placed again, see
     * [TextureReference.region].
     *
     * @return The new region, or null if they don't all fit, in which case nothing changed.
     */
    fun addSourceRepacking(source: Source, density: Float = 1f): TextureReference? =
        StoredTextureReference().takeIf { placeRepacking(it, source, density) }

    /**
     * Adds [source] as [addSourceRepacking] does, placing the given [reference] where it's stored.
     */
    internal fun placeRepacking(reference: StoredTextureReference, source: Source, density: Float): Boolean = synchronized(lock) {
        if (place(reference, source, density)) return true

        // Only the space of removed regions is worth a repack, which moves regions and uploads them again: an
        // atlas regions were only added to is full.
        val gutter = 2f * regionPadding
        if (removedArea < (source.width + gutter) * (source.height + gutter)) {
            return false
        }

        val regions = references.map { it.region!! }
        val sizes = regions.map { it.width to it.height } + (source.width to source.height)
        val packed = packingAlgorithm.pack(sizes, width, height, regionPadding) ?: return false

        for (i in references.indices) {
            val old = regions[i]
            val position = packed.positions[i]

            if (position.x == old.x && position.y == old.y) {
                continue
            }

            val moved = references[i]
            moved.region = Region(this, old.source, position.x, position.y, old.width, old.height, old.density)
            if (moved !in pendingUploads) {
                pendingUploads += moved
            }
        }

        val position = packed.positions.last()
        reference.region = Region(this, source, position.x, position.y, source.width, source.height, density)
        references += reference
        pendingUploads += reference

        removedArea = 0f
        freeRegionsInitialized = true
        freeRegions.clear()
        freeRegions += packed.freeRegions
        true
    }

    //endregion


    /**
     * Removes the specified [reference] from the texture, leaving it empty, see [TextureReference.region]. Its space is
     * returned to the free space: the other regions don't move, [addSourceRepacking] packs them again when a
     * source needs the space.
     */
    fun removeRegion(reference: TextureReference) = synchronized(lock) {
        if (reference is StoredTextureReference && free(reference)) {
            reference.region = null
        }
    }

    /**
     * Returns the space of [reference] without emptying it, for a region about to be placed again: until then it's still
     * drawn where it was. Returns whether it was a region of the texture.
     */
    internal fun free(reference: StoredTextureReference): Boolean = synchronized(lock) {
        if (!references.remove(reference)) {
            return false
        }

        val region = reference.region!!
        pendingUploads.remove(reference)
        ensureFreeRegions()
        // The removed rectangle was a used one, and MaxRects keeps free rectangles disjoint from used ones, so giving it back cannot create overlaps.
        val padding = regionPadding.toFloat()
        freeRegions += Vec4(region.x - padding, region.y - padding, region.x + region.width + padding, region.y + region.height + padding)
        removedArea += (region.width + 2 * padding) * (region.height + 2 * padding)
        true
    }

    /**
     * A copy of the regions of the texture and where they are, for the debug tools.
     */
    internal fun regionSnapshot(): Map<TextureReference, Region> = synchronized(lock) { references.associateWith { it.region!! } }

    /**
     * Removes every region of the texture, leaving them empty, for when it's disposed along with them.
     */
    fun removeAllRegions() = synchronized(lock) {
        for (reference in references) {
            reference.region = null
        }
        references.clear()
        pendingUploads.clear()
        freeRegions.clear()
        freeRegionsInitialized = false
        removedArea = 0f
    }


    /**
     * Writes the pixels of [reference]'s source again the next time the texture is bound, for a source
     * whose pixels changed, e.g. a video frame. Can be called from any thread.
     */
    fun invalidateRegion(reference: TextureReference) = synchronized(lock) {
        if (reference is StoredTextureReference && reference in references && reference !in pendingUploads) {
            pendingUploads += reference
        }
    }


    final override fun onLoad() {
        synchronized(lock) {
            onCreateTexture()

            // The texture storage was (re)created, so every region must be uploaded again.
            pendingUploads.clear()
            pendingUploads += references
        }

        onTextureCreated()
    }

    final override fun onBind() = synchronized(lock) {
        onBindTexture()
        writePendingUploads()
    }

    /**
     * Writes the sources added or moved since the last flush, loading the texture first if needed.
     * [bind] does it as well, a backend that can't upload while drawing calls this before.
     */
    fun flushUploads() {
        if (state == State.Unloaded) {
            load()
        }
        synchronized(lock) { writePendingUploads() }
    }

    private fun writePendingUploads() {
        if (pendingUploads.isEmpty()) return
        contentVersion++

        // Regions whose source isn't ready yet are kept, they're uploaded on a later bind.
        var waiting: MutableList<StoredTextureReference>? = null

        for (reference in pendingUploads) {
            val region = reference.region!!

            if (!region.source.isReady) {
                (waiting ?: mutableListOf<StoredTextureReference>().also { waiting = it }) += reference
                continue
            }

            val regionX = region.x.toInt()
            val regionY = region.y.toInt()
            val regionWidth = region.width.toInt()
            val regionHeight = region.height.toInt()
            val padding = regionPadding

            region.source.writePixels({ x, y, width, height, pixels ->
                // Pixels on an edge of the region also fill its gutter on that side, so a source written
                // in parts gets a whole gutter as well: the texture's free space isn't initialized.
                val left = if (x == regionX) padding else 0
                val top = if (y == regionY) padding else 0
                val right = if (x + width == regionX + regionWidth) padding else 0
                val bottom = if (y + height == regionY + regionHeight) padding else 0

                if (width > 0 && height > 0 && (left or top or right or bottom) > 0) {
                    val extruded = extrudePixels(pixels, width, height, left, top, right, bottom)
                    onWritePixels(x - left, y - top, left + width + right, top + height + bottom, extruded)
                } else {
                    onWritePixels(x, y, width, height, pixels)
                }
            }, regionX, regionY)
        }
        pendingUploads.clear()
        waiting?.let { pendingUploads += it }
    }

    /**
     * Called while the pending sources are written, see [flushUploads], with the pixels of a
     * rectangle of the texture as described by [PixelTarget]. It may change which texture is bound.
     */
    protected abstract fun onWritePixels(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer)

    /**
     * Called when the texture should be created on the GPU with storage for [width] x [height] pixels.
     * The texture must be left bound after this call.
     */
    protected abstract fun onCreateTexture()

    /**
     * Called after [onCreateTexture] once the texture's lock is released, on the same thread.
     */
    protected open fun onTextureCreated() = Unit

    /**
     * Called when the texture should be bound so that sources can be uploaded to it or it can be drawn.
     */
    protected abstract fun onBindTexture()


    /**
     * The rectangle of a [texture] an image is in. It never changes: an image that moves gets another one, so what outlives a frame keeps
     * its [TextureReference] instead.
     */
    class Region(

        /**
         * The texture the image is in.
         */
        val texture: Texture,

        /**
         * The source of the image.
         */
        val source: Source,

        /**
         * The x-coordinate of the image within the texture.
         */
        val x: Float,

        /**
         * The y-coordinate of the image within the texture.
         */
        val y: Float,

        /**
         * The width of the image within the texture.
         */
        val width: Float,

        /**
         * The height of the image within the texture.
         */
        val height: Float,

        /**
         * How many pixels of the texture make one pixel of the size the image is shown at, e.g. 2 for an
         * image made at twice the resolution (an `@2x` one). [width] and [height] stay in texture pixels.
         */
        val density: Float = 1f
    ) {

        /**
         * The width the image is shown at, [width] divided by [density].
         */
        val displayWidth: Float
            get() = width / density

        /**
         * The height the image is shown at, [height] divided by [density].
         */
        val displayHeight: Float
            get() = height / density

        /**
         * The u-coordinate of the left edge of the image in texture space (normalized).
         */
        val u0: Float
            get() = x / texture.width

        /**
         * The v-coordinate of the top edge of the image in texture space (normalized).
         */
        val v0: Float
            get() = y / texture.height

        /**
         * The u-coordinate of the right edge of the image in texture space (normalized).
         */
        val u1: Float
            get() = (x + width) / texture.width

        /**
         * The v-coordinate of the bottom edge of the image in texture space (normalized).
         */
        val v1: Float
            get() = (y + height) / texture.height
    }

    /**
     * Represents a source of texture data. It provides its pixels and the texture uploads them, so
     * sources don't depend on the graphics backend.
     */
    interface Source {

        /**
         * The width of the source in pixels.
         */
        val width: Float

        /**
         * The height of the source in pixels.
         */
        val height: Float

        /**
         * Whether the pixels can be written. A source decoded in the background (e.g. an image on the
         * web, where the browser decodes them asynchronously) knows its size first: its region is
         * uploaded once it's ready.
         */
        val isReady: Boolean
            get() = true

        /**
         * Writes the source's pixels into [target] with their top-left corner at ([x], [y]) in the
         * texture. A source made of several parts may write them separately.
         */
        fun writePixels(target: PixelTarget, x: Int, y: Int)
    }

    /**
     * Receives the pixels of a [Source] for the texture.
     */
    fun interface PixelTarget {

        /**
         * Writes the [width] x [height] rectangle at ([x], [y]) of the texture. [pixels] holds RGBA8
         * with premultiplied alpha, rows tightly packed from the top, between its position and limit.
         * The buffer is only read during the call.
         */
        fun write(x: Int, y: Int, width: Int, height: Int, pixels: PixelBuffer)
    }
}
