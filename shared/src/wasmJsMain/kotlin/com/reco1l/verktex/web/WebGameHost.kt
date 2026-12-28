package com.reco1l.verktex.web

import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.GameHost
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.PlatformApplication
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.fonts.Fonts
import com.reco1l.verktex.graphics.AntiAliasing
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.ui.ITextInput
import com.reco1l.verktex.web.audio.WebAudioDriver
import com.reco1l.verktex.web.gl.GLDevice
import com.reco1l.verktex.web.gl.GLRenderer
import com.reco1l.verktex.web.gl.WebGLContext
import kotlinx.browser.document
import okio.Path
import org.w3c.dom.HTMLCanvasElement

/**
 * The base of web game hosts, the counterpart of the desktop's DesktopGameHost: it fetches the assets,
 * creates the WebGL 2 context of a canvas, initialises the engine and turns the page's events into the
 * engine's input.
 *
 * @param canvasId The id of the canvas to draw to. The canvas fills whatever the page gives it, its
 * drawing buffer follows its size on the page in device pixels.
 * @param assetsUrl Where the internal assets are served, see [WebAssets].
 */
abstract class WebGameHost(
    private val canvasId: String = "verktex",
    private val assetsUrl: String = "assets",
) : GameHost {

    lateinit var context: WebGLContext
        private set

    private val canvas: HTMLCanvasElement
        get() = context.window.canvas

    private var textInput: ITextInput? = null

    // The page's pointer ids are large and arbitrary, the engine's are small like Android's: the lowest
    // free one is given to each new pointer.
    private val pointerIds = HashMap<Int, Int>()


    /**
     * The application this host runs, see [Platform.application].
     */
    open val platformApplication: PlatformApplication
        get() = PlatformApplication()

    /**
     * Fetches the assets and starts the engine. Returns right away, the engine starts once the assets
     * and the built-in fonts are loaded.
     */
    fun run() {
        Logger.implementation = WebLogger()

        val canvas = document.getElementById(canvasId) as? HTMLCanvasElement
            ?: throw IllegalStateException("There's no canvas with the id '$canvasId' on the page.")

        WebAssets.load(assetsUrl, onLoaded = { start(canvas) }, onFailed = { error ->
            Logger.e("WebGameHost", "Couldn't fetch the assets: $error")
            showFatalError("Couldn't load the game's files ($error).")
        })
    }

    private fun start(canvas: HTMLCanvasElement) {
        val density = devicePixelRatio()
        resizeCanvas(canvas, density)

        Platform.attach(
            density = density,
            width = screenWidth(),
            height = screenHeight(),
            application = platformApplication,
            onExit = ::onExit,
        )
        onPlatformAttached()

        // Created after the platform is attached, as the settings tell whether it's multisampled.
        context = WebGLContext.create(canvas, AntiAliasing.choose(options)) ?: run {
            showFatalError("This browser doesn't support WebGL 2.")
            return
        }

        Verktex.initialize(
            host = this,
            renderer = GLRenderer(context, GLDevice()),
            audio = WebAudioDriver(),
        )

        loadBuiltInFonts()

        // Glyphs drawn before the page loaded a font would be drawn with another one, and cached.
        WebFontSource.awaitFonts {
            onEngineInitialized()
            installListeners()

            Verktex.start()
            onEngineStarted()
        }
    }

    /**
     * Called once the platform is attached, before the graphics context is created and the engine
     * initialized, e.g. to change the anti-aliasing.
     */
    open fun onPlatformAttached() {}

    /**
     * Called with the files dropped on the page, copied into the cache directory, e.g. archives to
     * import. Nothing by default.
     */
    open fun onFilesDropped(files: List<Path>) {}

    /**
     * What closing the application does. A page can't close its tab, so nothing by default.
     */
    open fun onExit() {}


    private fun loadBuiltInFonts() {
        fun load(key: String, file: String) =
            Fonts.load(key, "fonts/$file", isInternal = true)
                ?: throw IllegalStateException("Failed to load built-in font: $file")

        BuiltIn.Fonts.Default = load("nunito", "nunito-variable-wght.ttf")
        BuiltIn.Fonts.Fredoka = load("fredoka", "fredoka-variable-wdth-wght.ttf")
        BuiltIn.Fonts.Anta = load("anta", "anta-regular-static.ttf")
        BuiltIn.Fonts.System = Fonts.loadSystem("system") ?: BuiltIn.Fonts.Default
        BuiltIn.Fonts.FontAwesomeIconRegular = load("fa-regular", "fa-regular.otf")
        BuiltIn.Fonts.FontAwesomeIconSolid = load("fa-solid", "fa-solid.otf")
        BuiltIn.Fonts.FontAwesomeIconBrands = load("fa-brands", "fa-brands.otf")
    }

    private fun installListeners() {
        installListenersJs(
            canvas = canvas,
            onResize = { density ->
                resizeCanvas(canvas, density.toFloat())
                context.window.windowWidth = canvas.width
                context.window.windowHeight = canvas.height
                // Setting the canvas' size clears it, even back to the size it had.
                Verktex.graphics.invalidateFrame()
            },
            onPointer = ::onPointer,
            onHover = { x, y -> Input.dispatchHover(x.toFloat(), y.toFloat()) },
            onHoverExit = { Input.dispatchHoverExit() },
            onWheel = { x, y, deltaX, deltaY ->
                Input.dispatchScrollEvent(pointerId = 0, x = x.toFloat(), y = y.toFloat(), deltaX = deltaX.toFloat(), deltaY = deltaY.toFloat())
            },
            onKey = ::onKey,
            onText = { text ->
                val input = textInput
                if (input != null) Verktex.withTreeLock { TextInputEditor.insert(input, text.toString()) }
            },
            onVisibility = { visible -> if (visible) Verktex.resume() else Verktex.pause() },
            onFocus = { focused -> Verktex.onGameWindowFocusChange(focused) },
        )

        context.window.windowWidth = canvas.width
        context.window.windowHeight = canvas.height

        Platform.onFilesDropped { files -> Verktex.withTreeLock { onFilesDropped(files) } }
    }

    // action: 0 down, 1 move, 2 up, 3 cancel. button: 0 left, 2 right, -1 none (touches, pens).
    private fun onPointer(action: Int, id: Int, button: Int, x: Double, y: Double, time: Double): Boolean {
        val pointerId = when (action) {
            0 -> (0..pointerIds.size).first { it !in pointerIds.values }.also { pointerIds[id] = it }
            else -> pointerIds[id] ?: return false
        }
        if (action == 2 || action == 3) pointerIds.remove(id)

        return Input.dispatchPointerEvent(
            action = when (action) {
                0 -> PointerEvent.Action.Down
                1 -> PointerEvent.Action.Move
                2 -> PointerEvent.Action.Up
                else -> PointerEvent.Action.Cancel
            },
            button = when (button) {
                0 -> PointerEvent.Button.Left
                2 -> PointerEvent.Button.Right
                else -> PointerEvent.Button.Unknown
            },
            pointerId = pointerId,
            x = x.toFloat(),
            y = y.toFloat(),
            time = time.toLong(),
        )
    }

    // The keys editing the attached text input go to it, the rest to the engine. Returns whether the
    // browser's default action is prevented.
    private fun onKey(down: Boolean, code: JsString, shift: Boolean, ctrl: Boolean, alt: Boolean, meta: Boolean): Boolean {
        val key = codeToKey(code.toString())
        val input = textInput

        if (down && input != null) {
            when (key) {
                KeyboardEvent.Key.Backspace -> { Verktex.withTreeLock { TextInputEditor.deleteLast(input) }; return true }
                KeyboardEvent.Key.Enter -> { Verktex.withTreeLock { input.onImeAction() }; return true }
                // Typed characters and pastes arrive as text.
                else -> if (key != KeyboardEvent.Key.Escape && key != KeyboardEvent.Key.Tab) return false
            }
        }

        val consumed = Input.dispatchKeyboardEvent(
            action = if (down) KeyboardEvent.Action.Down else KeyboardEvent.Action.Up,
            key = key,
            shiftPressed = shift,
            ctrlPressed = ctrl,
            altPressed = alt,
            metaPressed = meta,
        )
        // The browser keeps its shortcuts (reloading, devtools) unless the engine used the key.
        return consumed || key == KeyboardEvent.Key.Tab || key == KeyboardEvent.Key.Space
    }


    override fun attachTextInput(textInput: ITextInput) {
        this.textInput = textInput
        focusTextField(true)
    }

    override fun detachTextInput() {
        textInput = null
        focusTextField(false)
    }
}


private fun resizeCanvas(canvas: HTMLCanvasElement, density: Float) {
    val width = (canvas.clientWidth * density).toInt().coerceAtLeast(1)
    val height = (canvas.clientHeight * density).toInt().coerceAtLeast(1)
    if (canvas.width != width) canvas.width = width
    if (canvas.height != height) canvas.height = height
}

private fun devicePixelRatio(): Float = devicePixelRatioJs().toFloat()

private fun devicePixelRatioJs(): Double = js("window.devicePixelRatio || 1")

private fun screenWidth(): Int = js("Math.round(screen.width * (window.devicePixelRatio || 1))")

private fun screenHeight(): Int = js("Math.round(screen.height * (window.devicePixelRatio || 1))")

private fun showFatalError(message: String): Unit = js("""{
    const element = document.createElement('div');
    element.textContent = message;
    element.style.cssText = 'position:fixed;inset:0;display:flex;align-items:center;justify-content:center;color:#fff;background:#000;font:16px sans-serif;padding:16px;text-align:center';
    document.body.appendChild(element);
}""")

// A hidden text field takes what's typed while a text input is attached, so a phone shows its keyboard.
private fun focusTextField(focus: Boolean): Unit = js("""{
    const field = globalThis.__verktexTextField;
    if (!field) return;
    if (focus) { field.value = ''; field.focus({ preventScroll: true }); } else { field.blur(); }
}""")

private fun installListenersJs(
    canvas: HTMLCanvasElement,
    onResize: (Double) -> Unit,
    onPointer: (Int, Int, Int, Double, Double, Double) -> Boolean,
    onHover: (Double, Double) -> Unit,
    onHoverExit: () -> Unit,
    onWheel: (Double, Double, Double, Double) -> Unit,
    onKey: (Boolean, JsString, Boolean, Boolean, Boolean, Boolean) -> Boolean,
    onText: (JsString) -> Unit,
    onVisibility: (Boolean) -> Unit,
    onFocus: (Boolean) -> Unit,
): Unit = js("""{
    // The position in drawing buffer pixels, the engine's.
    const position = event => {
        const rect = canvas.getBoundingClientRect();
        return [(event.clientX - rect.left) * canvas.width / rect.width, (event.clientY - rect.top) * canvas.height / rect.height];
    };

    canvas.style.touchAction = 'none';
    canvas.addEventListener('contextmenu', event => event.preventDefault());

    const pressed = new Set();
    canvas.addEventListener('pointerdown', event => {
        canvas.setPointerCapture(event.pointerId);
        pressed.add(event.pointerId);
        const [x, y] = position(event);
        const button = event.pointerType === 'mouse' ? event.button : -1;
        onPointer(0, event.pointerId, button, x, y, event.timeStamp);
    });
    canvas.addEventListener('pointermove', event => {
        if (event.pointerType === 'mouse') {
            const [x, y] = position(event);
            onHover(x, y);
        }
        if (!pressed.has(event.pointerId)) return;
        // The moves the browser coalesced since the last event, oldest first.
        const events = event.getCoalescedEvents ? event.getCoalescedEvents() : [];
        for (const sample of (events.length ? events : [event])) {
            const [x, y] = position(sample);
            onPointer(1, event.pointerId, -1, x, y, sample.timeStamp);
        }
    });
    const release = action => event => {
        if (!pressed.delete(event.pointerId)) return;
        const [x, y] = position(event);
        const button = event.pointerType === 'mouse' ? event.button : -1;
        onPointer(action, event.pointerId, button, x, y, event.timeStamp);
    };
    canvas.addEventListener('pointerup', release(2));
    canvas.addEventListener('pointercancel', release(3));
    canvas.addEventListener('pointerleave', event => { if (event.pointerType === 'mouse') onHoverExit(); });

    // Positive is up and left, as Android's scroll axes, in notches of the wheel.
    canvas.addEventListener('wheel', event => {
        event.preventDefault();
        const scale = event.deltaMode === 1 ? 1 / 3 : event.deltaMode === 2 ? 1 : 1 / 100;
        const [x, y] = position(event);
        onWheel(x, y, -event.deltaX * scale, -event.deltaY * scale);
    }, { passive: false });

    const field = document.createElement('input');
    field.type = 'text';
    field.autocomplete = 'off';
    field.setAttribute('autocapitalize', 'off');
    field.style.cssText = 'position:fixed;left:0;bottom:0;width:1px;height:1px;opacity:0;pointer-events:none;';
    document.body.appendChild(field);
    globalThis.__verktexTextField = field;
    field.addEventListener('input', () => {
        if (field.value) onText(field.value);
        field.value = '';
    });

    const key = down => event => {
        if (event.isComposing) return;
        if (onKey(down, event.code, event.shiftKey, event.ctrlKey, event.altKey, event.metaKey)) event.preventDefault();
    };
    window.addEventListener('keydown', key(true));
    window.addEventListener('keyup', key(false));

    let density = window.devicePixelRatio || 1;
    new ResizeObserver(() => { density = window.devicePixelRatio || 1; onResize(density); }).observe(canvas);

    document.addEventListener('visibilitychange', () => onVisibility(document.visibilityState === 'visible'));
    window.addEventListener('focus', () => onFocus(true));
    window.addEventListener('blur', () => onFocus(false));
}""")
