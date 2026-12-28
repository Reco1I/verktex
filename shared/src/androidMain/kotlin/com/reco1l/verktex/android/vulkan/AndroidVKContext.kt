package com.reco1l.verktex.android.vulkan

import com.reco1l.verktex.android.AndroidWindow
import com.reco1l.verktex.android.VSyncWaiter
import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.vulkan.VKContext

/**
 * The Vulkan context of an Android window. A new surface (the activity went to the background and
 * back) only recreates the swapchain.
 *
 * @throws IllegalStateException if Vulkan can't be used, so the caller can fall back to OpenGL ES.
 */
class AndroidVKContext(
    override val window: AndroidWindow,
    enableValidation: Boolean,
    antiAliasing: AntiAliasing = AntiAliasing.Off,
) : VKContext(checkCreated(VKAndroidNative.createContext(enableValidation, antiAliasing.samples))) {

    private var surfaceGeneration = -1

    @Volatile
    override var vsyncMode = VSyncMode.On

    /**
     * Low latency vsync presents with MAILBOX, so a newer frame replaces the queued one, and paces drawing with a
     * [VSyncWaiter]. Known once a swapchain was made for the window: until then it isn't offered.
     */
    override val supportsLowLatencyVSync: Boolean
        get() = VKAndroidNative.supportsMailbox(handle)

    // The mode of the frame being drawn, read once in updateSurface so a frame is presented as it was started.
    private var frameMode = VSyncMode.On

    // The vsync the swapchain was made with, the native side defaults to it.
    private var appliedVsync = true

    // Paces drawing under low latency vsync, made the first time it's used.
    private var vsyncWaiter: VSyncWaiter? = null


    override fun updateSurface(): Boolean {
        if (!window.hasSurface) {
            if (surfaceGeneration != -1) {
                VKAndroidNative.setSurface(handle, null)
                surfaceGeneration = -1
            }
            return false
        }

        if (surfaceGeneration != window.surfaceGeneration) {
            if (!onSurfaceSet(VKAndroidNative.setSurface(handle, window.holder.surface))) {
                return false
            }
            surfaceGeneration = window.surfaceGeneration
        }

        var mode = vsyncMode
        if (mode == VSyncMode.LowLatency && !supportsLowLatencyVSync) {
            mode = VSyncMode.On
        }
        frameMode = mode

        val vsync = mode == VSyncMode.On
        if (vsync != appliedVsync) {
            VKAndroidNative.setVsync(handle, vsync)
            appliedVsync = vsync
        }
        return true
    }

    override fun present() {
        super.present()

        if (frameMode == VSyncMode.LowLatency) {
            val waiter = vsyncWaiter ?: VSyncWaiter().also { vsyncWaiter = it }
            waiter.waitForVSync()
        }
    }

    override fun destroy() {
        vsyncWaiter?.quit()
        vsyncWaiter = null
        super.destroy()
    }
}
