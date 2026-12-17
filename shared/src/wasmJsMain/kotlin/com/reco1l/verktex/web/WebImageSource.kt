package com.reco1l.verktex.web

import com.reco1l.verktex.Logger
import com.reco1l.verktex.graphics.JsPixelBuffer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.scaledImageSize
import org.khronos.webgl.Uint8Array

/**
 * A texture source over an encoded image, which the browser decodes in the background: it has its size
 * right away, from the image's header, and its pixels once decoded ([isReady]). Until then its region is
 * left as it is, transparent.
 */
class WebImageSource private constructor(
    pixelWidth: Int,
    pixelHeight: Int,
    encoded: Uint8Array,
    private val name: String,
) : Texture.Source {

    override val width = pixelWidth.toFloat()
    override val height = pixelHeight.toFloat()

    // Premultiplied RGBA8, rows from the top. Null until decoded, and if it couldn't be.
    private var pixels: Uint8Array? = null

    private var failed = false

    override val isReady: Boolean
        get() = pixels != null || failed


    init {
        decodeImage(encoded, pixelWidth, pixelHeight,
            onDecoded = { pixels = it },
            onFailed = { message ->
                failed = true
                Logger.w("WebImageSource", "Couldn't decode the image $name: $message")
            },
        )
    }


    override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) {
        val pixels = pixels ?: return
        target.write(x, y, width.toInt(), height.toInt(), JsPixelBuffer(pixels))
    }


    companion object {

        /**
         * A source over the encoded image [bytes], or null when its format isn't known. It's scaled down to fit
         * [maxWidth] x [maxHeight] (0 for no limit) as it's decoded.
         */
        fun create(bytes: ByteArray, name: String, maxWidth: Int = 0, maxHeight: Int = 0): WebImageSource? {
            val (imageWidth, imageHeight) = readImageSize(bytes) ?: return null
            val (width, height) = scaledImageSize(imageWidth, imageHeight, maxWidth, maxHeight)
            return WebImageSource(width, height, bytes.toUint8Array(), name)
        }
    }
}

private fun decodeImage(encoded: Uint8Array, width: Int, height: Int, onDecoded: (Uint8Array) -> Unit, onFailed: (String) -> Unit) {
    decodeImageJs(encoded, width, height, onDecoded) { error -> onFailed(error.toString()) }
}

// Decoded by the browser, drawn to a canvas of the size read from the header (the decoded image is
// scaled to it if they differ), and read back. A canvas gives straight alpha, premultiplied here as
// textures are.
private fun decodeImageJs(encoded: Uint8Array, width: Int, height: Int, onDecoded: (Uint8Array) -> Unit, onFailed: (JsString) -> Unit): Unit = js("""{
    createImageBitmap(new Blob([encoded]), { premultiplyAlpha: 'none', colorSpaceConversion: 'none' }).then(bitmap => {
        const canvas = new OffscreenCanvas(width, height);
        const context = canvas.getContext('2d', { willReadFrequently: true });
        context.drawImage(bitmap, 0, 0, width, height);
        bitmap.close();
        const data = context.getImageData(0, 0, width, height).data;
        for (let i = 0; i < data.length; i += 4) {
            const a = data[i + 3];
            if (a === 255) continue;
            data[i] = ((data[i] * a + 127) / 255) | 0;
            data[i + 1] = ((data[i + 1] * a + 127) / 255) | 0;
            data[i + 2] = ((data[i + 2] * a + 127) / 255) | 0;
        }
        onDecoded(new Uint8Array(data.buffer));
    }).catch(error => onFailed(String(error)));
}""")
