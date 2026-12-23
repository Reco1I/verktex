package com.reco1l.verktex.texture

import com.reco1l.verktex.data.Lookup
import com.reco1l.verktex.graphics.Texture
import kotlin.concurrent.Volatile

/**
 * What components draw a texture from. It refers to an image rather than to where it's stored: its [region] changes when
 * an atlas packs its regions again or another image is loaded in its place, and there's none while it's unloaded. A
 * [Texture.Region] isn't kept for that reason, whoever outlives a frame keeps the reference.
 *
 * The ones of the textures loaded into a [TextureStore] are the store's, one for each key. [lookupTexture] makes one
 * that follows others.
 */
abstract class TextureReference {

    /**
     * Where the image is now, or null if there's none. It may be changed by another thread, so whoever uses more than
     * one of its values (e.g. to draw it) reads it once.
     */
    abstract val region: Texture.Region?
}

/**
 * A reference to an image that never moves, e.g. one covering a whole texture that isn't an atlas.
 */
class FixedTextureReference(override val region: Texture.Region) : TextureReference()

/**
 * A reference to an image stored in a texture, changed as the texture is packed or its store loads another image in its
 * place.
 */
internal class StoredTextureReference : TextureReference() {

    @Volatile
    override var region: Texture.Region? = null
}


/**
 * A reference to whichever texture [lookup] returns, for textures an application chooses its own way, e.g. a skin's by
 * name: the reference stays the same as another one is chosen. It's empty while [lookup] returns null.
 *
 * @param revision Changes whenever [lookup] may return another texture, see [Lookup]. What happens to the one it
 * returned doesn't count, that one is followed anyway.
 */
fun lookupTexture(revision: () -> Int = { Textures.revision }, lookup: () -> TextureReference?): TextureReference =
    LookupTextureReference(Lookup(revision, lookup))

private class LookupTextureReference(private val lookup: Lookup<TextureReference?>) : TextureReference() {
    override val region: Texture.Region?
        get() = lookup.value?.region
}
