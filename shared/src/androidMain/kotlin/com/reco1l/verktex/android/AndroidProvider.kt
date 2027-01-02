package com.reco1l.verktex.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Provider
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.FontFamily
import com.reco1l.verktex.graphics.Shader
import com.reco1l.verktex.graphics.readShaderSource
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.graphics.scaledImageSize

class AndroidProvider(private val context: android.content.Context) : Provider {

    private fun openFile(path: String, isExternal: Boolean): java.io.InputStream? {
        return try {
            if (isExternal) {
                val file = java.io.File(path)
                if (!file.exists()) {
                    return null
                }
                file.inputStream()
            } else {
                context.assets.open(path)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }


    //region Files

    override fun exists(path: String, isExternal: Boolean): Boolean {
        return try {
            if (isExternal) {
                val file = java.io.File(path)
                return file.exists()
            }
            context.assets.open(path).close()
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun list(path: String, isExternal: Boolean): List<String>? {
        return try {
            if (isExternal) {
                java.io.File(path).list()?.toList()
            } else {
                context.assets.list(path)?.toList()
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun read(path: String, isExternal: Boolean): ByteArray? {
        return try {
            if (isExternal) {
                java.io.File(path).readBytes()
            } else {
                context.assets.open(path).use { it.readBytes() }
            }
        } catch (e: Exception) {
            null
        }
    }

    //endregion

    //region Source creation

    override fun createFontFamilySource(path: String, isExternal: Boolean): FontFamily.Source? {
        return try {
            val typeface = if (isExternal) {
                Typeface.createFromFile(path)
            } else {
                Typeface.createFromAsset(context.assets, path)
            }

            val isVariable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                openFile(path, isExternal)?.use { hasWeightAxis(it.buffered()) } == true

            AndroidFontSource(typeface, if (isVariable) { weight -> createTypeface(path, isExternal, weight) } else null)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // The variable font at path with its axis at weight.
    @RequiresApi(Build.VERSION_CODES.O)
    private fun createTypeface(path: String, isExternal: Boolean, weight: Font.Weight): Typeface? {
        val builder = if (isExternal) Typeface.Builder(java.io.File(path)) else Typeface.Builder(context.assets, path)

        return builder
            .setFontVariationSettings("'wght' ${weight.value}")
            // What the typeface says it is, so that Android doesn't fake a bold.
            .setWeight(weight.value)
            .build()
    }

    override fun createSystemFontFamilySource(family: String?): FontFamily.Source? {
        // Typeface.create returns the default font for a family it doesn't know.
        val typeface = if (family == null) Typeface.DEFAULT else Typeface.create(family, Typeface.NORMAL)
        return AndroidFontSource(typeface)
    }

    override fun createTextureSource(path: String, isExternal: Boolean, maxWidth: Int, maxHeight: Int): Texture.Source? {
        return try {
            if (isExternal && !java.io.File(path).exists()) {
                return null
            }
            val bitmap = if (maxWidth > 0 || maxHeight > 0) {
                decodeScaledBitmap(path, isExternal, maxWidth, maxHeight)
            } else {
                decodeBitmap(path, isExternal, null)
            }
            bitmap?.let { AndroidTextureSource(it) }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun decodeBitmap(path: String, isExternal: Boolean, options: BitmapFactory.Options?): Bitmap? {
        if (isExternal) {
            return BitmapFactory.decodeFile(path, options)
        }
        return context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
    }

    // Decoded at the power of two of its size that's still at least as large as the size it fits, which decoders such as
    // libjpeg's scale while decoding, then scaled to that size.
    private fun decodeScaledBitmap(path: String, isExternal: Boolean, maxWidth: Int, maxHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decodeBitmap(path, isExternal, bounds)

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        val (width, height) = scaledImageSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight)

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= width && bounds.outHeight / (sampleSize * 2) >= height) {
            sampleSize *= 2
        }

        val sampled = decodeBitmap(path, isExternal, BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null

        if (sampled.width == width && sampled.height == height) {
            return sampled
        }
        val scaled = Bitmap.createScaledBitmap(sampled, width, height, true)
        if (scaled !== sampled) {
            sampled.recycle()
        }
        return scaled
    }

    override fun writeImage(source: Texture.Source, path: String, quality: Int): Boolean {
        if (source !is AndroidTextureSource) {
            return false
        }
        return try {
            val file = java.io.File(path)
            file.parentFile?.mkdirs()
            file.outputStream().use { source.bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), it) }
        } catch (e: Exception) {
            Logger.e("AndroidProvider", "Couldn't write the image $path", e)
            false
        }
    }

    override fun createShaderSource(
        vertexShaderPath: String,
        fragmentShaderPath: String,
        isExternal: Boolean
    ): Shader.Source? {
        return try {
            readShaderSource(this, vertexShaderPath, fragmentShaderPath, isExternal)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    //endregion

}