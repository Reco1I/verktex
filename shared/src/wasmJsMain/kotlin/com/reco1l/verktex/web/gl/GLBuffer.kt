package com.reco1l.verktex.web.gl

import com.reco1l.verktex.graphics.Buffer
import com.reco1l.verktex.web.memoryView
import com.reco1l.verktex.web.withIntsInMemory
import org.khronos.webgl.WebGLBuffer

/**
 * The WebGL implementation of [Buffer], a vertex buffer.
 */
class GLBuffer : Buffer() {

    private var id: WebGLBuffer? = null

    // What was last uploaded to the GL buffer, so a buffer unchanged since isn't uploaded again.
    private var uploadedClearCount = -1
    private var uploadedWordCount = -1


    /**
     * Uploads the written vertex data to the GPU. The buffer is left bound.
     */
    override fun uploadDataToGPU() {
        gl.bindBuffer(GL.ARRAY_BUFFER, id)

        if (uploadedClearCount == clearCount && uploadedWordCount == wordCount) {
            return
        }
        uploadedClearCount = clearCount
        uploadedWordCount = wordCount

        // Copied into linear memory and given to WebGL as a view of it, which bufferData copies.
        withIntsInMemory(words, wordCount) { address ->
            gl.bufferData(GL.ARRAY_BUFFER, memoryView(address, wordCount * 4), GL.DYNAMIC_DRAW)
        }
    }

    override fun onBind() {
        gl.bindBuffer(GL.ARRAY_BUFFER, id)
    }

    override fun onLoad() {
        if (id == null) {
            id = gl.createBuffer()
        }
    }

    override fun onUnload() {
        if (id != null) {
            gl.deleteBuffer(id)
            id = null
        }
        uploadedClearCount = -1
    }

    override fun onContextLost() {
        super.onContextLost()
        id = null
        uploadedClearCount = -1
    }
}
