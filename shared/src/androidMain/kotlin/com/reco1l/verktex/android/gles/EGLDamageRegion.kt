package com.reco1l.verktex.android.gles

import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import com.reco1l.verktex.Logger
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

/**
 * `eglSetDamageRegionKHR` of `EGL_KHR_partial_update`, which Android's EGL classes don't have: tells a tiled GPU which part
 * of the window a frame draws, so it neither reads back nor writes the other tiles.
 */
internal class EGLDamageRegion private constructor(private val function: Function) {

    // Four ints per rectangle.
    private var memory = Memory(4L * 4 * 4)

    /**
     * Sets the region of the next frame, before anything of it is drawn and once the age of its buffer was read, as the
     * left, top, right and bottom of each rectangle from the top left corner.
     */
    fun set(display: EGLDisplay, surface: EGLSurface, rects: IntArray, windowHeight: Int): Boolean {
        if (memory.size() < rects.size * 4L) memory = Memory(rects.size * 4L)

        // As x, y, width and height from the bottom left corner.
        for (i in rects.indices step 4) {
            memory.setInt(i * 4L, rects[i])
            memory.setInt(i * 4L + 4, windowHeight - rects[i + 3])
            memory.setInt(i * 4L + 8, rects[i + 2] - rects[i])
            memory.setInt(i * 4L + 12, rects[i + 3] - rects[i + 1])
        }
        return function.invokeInt(arrayOf(Pointer(display.nativeHandle), Pointer(surface.nativeHandle), memory, rects.size / 4)) != 0
    }


    companion object {

        /**
         * The function of the device's EGL, or null if it can't be reached.
         */
        fun create(): EGLDamageRegion? = try {
            NativeLibrary.getInstance("EGL").getFunction("eglGetProcAddress")
                .invokePointer(arrayOf("eglSetDamageRegionKHR"))
                ?.let { EGLDamageRegion(Function.getFunction(it)) }
        } catch (e: Throwable) {
            // Only what the GPU does with the tiles out of it is lost.
            Logger.w("EGLDamageRegion", "Couldn't get eglSetDamageRegionKHR: $e")
            null
        }
    }
}
