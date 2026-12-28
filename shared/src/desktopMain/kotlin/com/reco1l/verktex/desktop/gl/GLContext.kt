package com.reco1l.verktex.desktop.gl

import com.reco1l.verktex.Logger
import com.reco1l.verktex.desktop.DesktopGPUContext
import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.graphics.VSyncMode
import com.reco1l.verktex.desktop.DesktopWindow
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWNativeGLX
import org.lwjgl.glfw.GLFWNativeX11
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GLX13
import org.lwjgl.opengl.GLXEXTBufferAge
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryUtil.NULL
import org.lwjgl.system.Platform
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The OpenGL 3.3 core context of a GLFW window.
 *
 * The window is created on the main thread, which GLFW requires, and the context is made current on
 * the draw thread by its first [acquireFrame]. LWJGL keeps the functions of a context per thread, so
 * no GL call can be made before that, nor from any other thread.
 */
class GLContext private constructor(override val window: DesktopWindow) : DesktopGPUContext {

    @Volatile
    private var isCurrent = false

    /**
     * Called on the draw thread the first time the context is current, before anything is drawn.
     */
    var onCurrent: (() -> Unit)? = null

    @Volatile
    override var onBeforePresent: (() -> Unit)? = null

    override var version = "OpenGL"
        private set

    @Volatile
    override var vsyncMode = VSyncMode.On

    @Volatile
    override var sampleCount = 1
        private set

    // The swap interval set on the context, -1 until it's current.
    private var swapInterval = -1


    override fun acquireFrame(): Boolean {
        if (!isCurrent) {
            glfwMakeContextCurrent(window.handle)
            GL.createCapabilities()

            // The core profile draws nothing without a vertex array bound. One is enough, the
            // attribute pointers are set for every draw anyway, as with OpenGL ES.
            glBindVertexArray(glGenVertexArrays())

            val glVersion: String? = glGetString(GL_VERSION)
            version = if (glVersion != null) "OpenGL $glVersion" else "OpenGL"
            sampleCount = glGetInteger(GL_SAMPLES).coerceAtLeast(1)
            Logger.i("GLContext", "Samples per pixel: $sampleCount")
            findBufferAge()
            isCurrent = true
            onCurrent?.invoke()
        }

        val interval = if (vsyncMode == VSyncMode.Off) 0 else 1
        if (interval != swapInterval) {
            glfwSwapInterval(interval)
            swapInterval = interval
        }

        // Minimised, there's nothing to draw to.
        return window.windowWidth > 0 && window.windowHeight > 0
    }

    // The X11 display and window the age of the buffer is read from, 0 where it can't be (other systems, Wayland).
    private var glxDisplay = 0L
    private var glxWindow = 0L

    private fun findBufferAge() {
        if (Platform.get() != Platform.LINUX || glfwGetPlatform() != GLFW_PLATFORM_X11) return
        val display = GLFWNativeX11.glfwGetX11Display()
        // The extension is of the display's GLX, not of the context.
        if (display == NULL || !GL.createCapabilitiesGLX(display).GLX_EXT_buffer_age) return
        glxDisplay = display
        glxWindow = GLFWNativeGLX.glfwGetGLXWindow(window.handle)
    }

    override val bufferAge: Int
        get() {
            if (glxDisplay == 0L || glxWindow == 0L || sampleCount > 1) return 0
            val age = IntArray(1)
            GLX13.glXQueryDrawable(glxDisplay, glxWindow, GLXEXTBufferAge.GLX_BACK_BUFFER_AGE_EXT, age)
            return age[0].coerceAtLeast(0)
        }

    override fun present() {
        onBeforePresent?.invoke()
        glfwSwapBuffers(window.handle)
    }

    override fun readPixels(): ByteBuffer {
        val width = window.windowWidth
        val height = window.windowHeight

        val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        glPixelStorei(GL_PACK_ALIGNMENT, 1)
        if (sampleCount > 1) {
            readResolved(width, height, pixels)
        } else {
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
        }

        // GL reads from the bottom row, images start at the top.
        val flipped = ByteBuffer.allocateDirect(pixels.capacity())
        val row = ByteArray(width * 4)
        for (y in height - 1 downTo 0) {
            pixels.position(y * width * 4)
            pixels.get(row)
            flipped.put(row)
        }
        flipped.flip()
        return flipped
    }

    // Reading a multisampled window should average its samples, but some drivers (Mesa's software one) give one of them:
    // it's resolved to a buffer of its own first.
    private fun readResolved(width: Int, height: Int, pixels: ByteBuffer) {
        val framebuffer = glGenFramebuffers()
        val renderbuffer = glGenRenderbuffers()

        glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer)
        glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, width, height)
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer)
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, renderbuffer)

        // The scissor applies to it. The executor sets its state again on the next frame.
        glDisable(GL_SCISSOR_TEST)
        glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST)

        glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer)
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels)

        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glDeleteFramebuffers(framebuffer)
        glDeleteRenderbuffers(renderbuffer)
    }

    override fun destroy() {
        // Called once the draw worker stopped: the context is released and the window goes with it.
        // The GL objects die with the context.
        glfwDestroyWindow(window.handle)
    }


    companion object {

        /**
         * Creates a window with an OpenGL 3.3 core context, on the main thread. GLFW must be initialised.
         * It has the samples of [antiAliasing], or the closest the driver has.
         */
        fun create(title: String, width: Int, height: Int, antiAliasing: AntiAliasing = AntiAliasing.Off): GLContext {
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE)
            // Required on macOS for a core profile.
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE)
            glfwWindowHint(GLFW_DEPTH_BITS, 16)
            glfwWindowHint(GLFW_STENCIL_BITS, 8)
            glfwWindowHint(GLFW_SAMPLES, if (antiAliasing.samples > 1) antiAliasing.samples else 0)
            glfwWindowHint(GLFW_SCALE_TO_MONITOR, GLFW_TRUE)
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
            // Showing the window doesn't take the focus, the window manager decides.
            glfwWindowHint(GLFW_FOCUS_ON_SHOW, GLFW_FALSE)

            val handle = glfwCreateWindow(width, height, title, NULL, NULL)
            if (handle == NULL) {
                throw IllegalStateException("Couldn't create a window with an OpenGL 3.3 core context.")
            }

            // Not current on the main thread, the draw thread makes it current.
            glfwMakeContextCurrent(NULL)

            return GLContext(DesktopWindow(handle))
        }
    }
}
