package com.reco1l.verktex.graphics

interface GPUContext {

    val version: String

    /**
     * How presenting a frame waits for the display. Set from any thread, it applies from the next frame. A context
     * that can't present with [VSyncMode.LowLatency] (see [supportsLowLatencyVSync]) presents with [VSyncMode.On].
     */
    var vsyncMode: VSyncMode

    /**
     * Whether the context can present with [VSyncMode.LowLatency], which only Android can.
     */
    val supportsLowLatencyVSync: Boolean
        get() = false

    /**
     * Prepares the window for a new frame on the calling thread, (re)creating whatever depends on
     * its surface when it changed.
     *
     * @return `false` if there is nothing to render to right now, in which case the frame is skipped.
     */
    fun acquireFrame(): Boolean

    /**
     * How many frames ago the frame that the window's buffer still has was presented, from 1 for the last one, or 0 when it's
     * unknown, or has nothing to keep. Read once per frame, before drawing anything on the window.
     */
    val bufferAge: Int
        get() = 0

    /**
     * Displays the frame rendered since [acquireFrame] on the window.
     */
    fun present()

    /**
     * Destroys this context and releases any associated resources. After calling this method,
     * the context should not be used again.
     */
    fun destroy()

}
