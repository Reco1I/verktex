package com.reco1l.verktex.android

import com.reco1l.verktex.Platform
import com.reco1l.verktex.PlatformApplication
import android.content.Context
import android.content.pm.ApplicationInfo

import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView.BufferType
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.content.getSystemService
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doOnTextChanged
import com.reco1l.verktex.GameHost
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.fonts.Fonts
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Logger
import com.reco1l.verktex.android.oboe.OboeAudioDriver
import com.reco1l.verktex.input.Input
import com.reco1l.verktex.ui.ITextInput
import okio.Path
import okio.Path.Companion.toOkioPath

/**
 * An abstract class that serves as a base for Android game hosts. It extends [AppCompatActivity]
 * and implements [GameHost].
 *
 * This class is responsible for initializing the Verktex engine, handling input events, and managing
 * the lifecycle of the game.
 */
abstract class AndroidGameHost : AppCompatActivity(), GameHost {

    private lateinit var insetsController: WindowInsetsControllerCompat

    // The view the engine draws into, touches are made relative to it.
    private lateinit var windowView: View
    private val windowViewLocation = IntArray(2)


    // Using a hidden EditText is the only way to properly handle soft keyboard
    // input in Android allowing UTF-16 characters, selection and clipboard operations.
    private val editTextView by lazy { AppCompatEditText(this).apply {
        layoutParams = ViewGroup.LayoutParams(1, 1)
        alpha = 0f

        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI

        isClickable = false
    } }

    private var currentTextWatcher: TextWatcher? = null

    /**
     * Whether the screen is kept on while the game is in the foreground.
     */
    var keepScreenOn = true
        set(value) {
            field = value
            runOnUiThread { applyKeepScreenOn() }
        }

    /**
     * The application this host runs, see [Platform.application]. It's read from the package by
     * default, which can't tell the build type: an application sets it from its `BuildConfig`, e.g.
     * `super.platformApplication.copy(buildType = BuildConfig.BUILD_TYPE)`.
     */
    open val platformApplication: PlatformApplication
        get() = readApplication(this)

    /**
     * The folder the application keeps its files in, see [com.reco1l.verktex.PlatformStorage.dataDirectory]. Its private
     * one by default. Read once, as the engine is initialized: it can't change while the application runs.
     */
    open val dataDirectory: Path
        get() = filesDir.toOkioPath()


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge to edge: the game view covers the whole window, cutouts included, and the scenes
        // keep their content inside the safe area from the window insets themselves.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowView = Verktex.initializeAndroid(this)
        setContentView(windowView)
        loadBuiltInFonts()
        onEngineInitialized()

        insetsController = WindowCompat.getInsetsController(window, windowView)

        // This allows the user to swipe from the edge of the screen to temporarily reveal the system
        // bars with a semi-transparent overlay. The bars will automatically hide after a short delay.
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        hideSystemBars()
        applyKeepScreenOn()

        Verktex.start()
        onEngineStarted()
    }


    private fun applyKeepScreenOn() {
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun hideSystemBars() {
        insetsController.hide(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.navigationBars())
    }


    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        Verktex.onGameWindowFocusChange(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }


    override fun attachTextInput(textInput: ITextInput) = runOnUiThread {
        if (currentTextWatcher != null)
            editTextView.removeTextChangedListener(currentTextWatcher)

        // The view must be part of the hierarchy to receive focus and IME input.
        if (editTextView.parent == null) {
            (window.decorView as ViewGroup).addView(editTextView)
        }

        editTextView.inputType = InputType.TYPE_CLASS_TEXT or
            if (textInput.isPassword) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        editTextView.setText(textInput.value, BufferType.EDITABLE)
        editTextView.setSelection(editTextView.length())

        editTextView.setOnEditorActionListener { _, _, _ ->
            Verktex.withTreeLock { textInput.onImeAction() }
            true
        }

        // Rejected input is filtered before it reaches the text, reverting it afterwards would break
        // the IME's composing state.
        editTextView.filters = arrayOf(InputFilter { source, sourceStart, sourceEnd, dest, destStart, destEnd ->
            val inserted = source.subSequence(sourceStart, sourceEnd).toString()
            val result = dest.substring(0, destStart) + inserted + dest.substring(destEnd)

            if (isTextAccepted(textInput, inserted, result)) {
                null
            } else {
                Verktex.withTreeLock { textInput.notifyInputError() }
                // Keeps the replaced range as it was.
                dest.subSequence(destStart, destEnd)
            }
        })

        currentTextWatcher = editTextView.doOnTextChanged { text, _, _, _ ->
            // The text watcher runs on the UI thread, while the component tree belongs to the engine workers.
            val newText = text?.toString() ?: ""
            Verktex.withTreeLock { textInput.value = newText }
        }

        editTextView.requestFocus()
        getSystemService<InputMethodManager>()?.showSoftInput(editTextView, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun isTextAccepted(textInput: ITextInput, inserted: String, result: String): Boolean {
        if (textInput.maxCharacters > 0 && result.codePointCount(0, result.length) > textInput.maxCharacters) {
            return false
        }

        var index = 0
        while (index < inserted.length) {
            val charCount = Character.charCount(inserted.codePointAt(index))
            if (!textInput.isCharacterAllowed(inserted.substring(index, index + charCount))) {
                return false
            }
            index += charCount
        }

        return textInput.isTextValid(result)
    }

    override fun detachTextInput() = runOnUiThread {
        if (currentTextWatcher != null)
            editTextView.removeTextChangedListener(currentTextWatcher)

        currentTextWatcher = null
        editTextView.setOnEditorActionListener(null)
        editTextView.filters = arrayOf()

        getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(editTextView.windowToken, 0)
        editTextView.clearFocus()
    }

    // The activity gets events in window coordinates, but the game view can be placed past the
    // window's origin (e.g. after a display cutout), so they're moved into the view's space.
    private inline fun inViewSpace(event: MotionEvent, block: () -> Boolean): Boolean {
        windowView.getLocationInWindow(windowViewLocation)
        val offsetX = -windowViewLocation[0].toFloat()
        val offsetY = -windowViewLocation[1].toFloat()
        event.offsetLocation(offsetX, offsetY)
        try {
            return block()
        } finally {
            event.offsetLocation(-offsetX, -offsetY)
        }
    }

    // A mouse wheel's scroll and the hover of a mouse (or a stylus) are generic motion events,
    // they never reach onTouchEvent.
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                inViewSpace(event) { dispatchHover(event); false }
                return super.onGenericMotionEvent(event)
            }
            // Also sent when a button is pressed, the touch events of the mouse keep the hover then.
            MotionEvent.ACTION_HOVER_EXIT -> {
                Input.dispatchHoverExit()
                return super.onGenericMotionEvent(event)
            }
            MotionEvent.ACTION_SCROLL -> Unit
            else -> return super.onGenericMotionEvent(event)
        }

        // Queued, see Input: the activity does nothing with a scroll, it's always consumed.
        inViewSpace(event) {
            // The window can render at a lower resolution than the view, see Platform.resolutionScale.
            val scale = Platform.resolutionScale

            Input.enqueueScrollEvent(
                pointerId = event.getPointerId(event.actionIndex),
                x = event.getX(event.actionIndex) * scale,
                y = event.getY(event.actionIndex) * scale,
                deltaX = event.getAxisValue(MotionEvent.AXIS_HSCROLL),
                deltaY = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            )
            true
        }
        return true
    }

    // Where a mouse hovers, in the view's space (see inViewSpace).
    private fun dispatchHover(event: MotionEvent) {
        // The window can render at a lower resolution than the view, see Platform.resolutionScale.
        val scale = Platform.resolutionScale
        Input.dispatchHover(event.x * scale, event.y * scale)
    }

    // Queued, see Input: the UI thread doesn't wait for the component tree. The activity does nothing
    // with a touch, it's always consumed.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        inViewSpace(event) {
            // A mouse keeps hovering while a button is held, touches never hover.
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                dispatchHover(event)
            }

            val button = when (event.buttonState) {
                MotionEvent.BUTTON_PRIMARY -> PointerEvent.Button.Left
                MotionEvent.BUTTON_SECONDARY -> PointerEvent.Button.Right
                else -> PointerEvent.Button.Unknown
            }

            // The window can render at a lower resolution than the view, see Platform.resolutionScale.
            val scale = Platform.resolutionScale

            fun dispatch(action: PointerEvent.Action, index: Int) = Input.enqueuePointerEvent(
                action = action,
                button = button,
                pointerId = event.getPointerId(index),
                x = event.getX(index) * scale,
                y = event.getY(index) * scale,
                time = event.eventTime
            )

            // Move and cancel events carry every pointer at once, each one is dispatched.
            fun dispatchAll(action: PointerEvent.Action) {
                for (index in 0 until event.pointerCount) {
                    dispatch(action, index)
                }
            }

            // The samples batched into a move since the last one, oldest first.
            fun dispatchHistory() {
                for (i in 0 until event.historySize) {
                    for (index in 0 until event.pointerCount) {
                        Input.enqueuePointerEvent(
                            action = PointerEvent.Action.Move,
                            button = button,
                            pointerId = event.getPointerId(index),
                            x = event.getHistoricalX(index, i) * scale,
                            y = event.getHistoricalY(index, i) * scale,
                            time = event.getHistoricalEventTime(i)
                        )
                    }
                }
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> dispatch(PointerEvent.Action.Down, event.actionIndex)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> dispatch(PointerEvent.Action.Up, event.actionIndex)
                MotionEvent.ACTION_MOVE -> {
                    if (Input.dispatchHistoricalMoves) {
                        dispatchHistory()
                    }
                    dispatchAll(PointerEvent.Action.Move)
                }
                MotionEvent.ACTION_CANCEL -> dispatchAll(PointerEvent.Action.Cancel)
                else -> dispatchAll(PointerEvent.Action.Unknown)
            }
            true
        }
        return true
    }

    private fun loadBuiltInFonts() {
        fun load(key: String, file: String) =
            Fonts.load(key, "fonts/$file", isInternal = true)
                ?: throw IllegalStateException("Failed to load built-in font: $file")

        BuiltIn.Fonts.Default = load("nunito", "nunito-variable-wght.ttf")
        BuiltIn.Fonts.Fredoka = load("fredoka", "fredoka-variable-wdth-wght.ttf")
        BuiltIn.Fonts.Anta = load("anta", "anta-regular-static.ttf")
        BuiltIn.Fonts.System = Fonts.loadSystem("system") ?: run {
            Logger.w("Verktex", "The system font isn't available, using the default font instead.")
            BuiltIn.Fonts.Default
        }
        BuiltIn.Fonts.FontAwesomeIconRegular = load("fa-regular", "fa-regular.otf")
        BuiltIn.Fonts.FontAwesomeIconSolid = load("fa-solid", "fa-solid.otf")
        BuiltIn.Fonts.FontAwesomeIconBrands = load("fa-brands", "fa-brands.otf")
    }

    // Keys the engine knows are queued, see Input, and always consumed: what the activity does with
    // one nothing consumes (unconsumedKeyAction) is done once the engine dispatched it. Scenes consume
    // the presses they handle in their onInputEvent. The others (volume, media...) are the system's.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return enqueueKey(KeyboardEvent.Action.Down, keyCode, event) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return enqueueKey(KeyboardEvent.Action.Up, keyCode, event) || super.onKeyUp(keyCode, event)
    }

    // Queues the key event, returns false when the engine has no key for it.
    private fun enqueueKey(action: KeyboardEvent.Action, keyCode: Int, event: KeyEvent): Boolean {
        val key = event.toInputKey()
        if (key == KeyboardEvent.Key.Unknown) {
            return false
        }

        Input.enqueueKeyboardEvent(
            action = action,
            key = key,
            shiftPressed = event.isShiftPressed,
            ctrlPressed = event.isCtrlPressed,
            altPressed = event.isAltPressed,
            metaPressed = event.isMetaPressed,
            onUnconsumed = unconsumedKeyAction(action, keyCode)
        )
        return true
    }

    /**
     * What the activity does with a key event nothing in the engine consumed, which it was told was
     * consumed as it was queued, null for nothing. Run on the update worker: what the activity does
     * goes to the UI thread.
     *
     * Back finishes the activity (through its back dispatcher, after its callbacks) on the press, as
     * the release doesn't follow a press the activity saw.
     */
    protected open fun unconsumedKeyAction(action: KeyboardEvent.Action, keyCode: Int): (() -> Unit)? = when {
        action == KeyboardEvent.Action.Down && keyCode == KeyEvent.KEYCODE_BACK -> {
            { runOnUiThread { onBackPressedDispatcher.onBackPressed() } }
        }
        else -> null
    }

    /**
     * Whether the activity is in the foreground, between [onResume] and [onPause].
     */
    var isInForeground = false
        private set

    override fun onStart() {
        super.onStart()
        if (Verktex.isInitialized) (Verktex.audio as? OboeAudioDriver)?.onHostStarted()
    }

    override fun onStop() {
        super.onStop()
        if (Verktex.isInitialized) (Verktex.audio as? OboeAudioDriver)?.onHostStopped()
    }

    override fun onResume() {
        super.onResume()
        isInForeground = true
        Verktex.resume()
    }

    override fun onPause() {
        super.onPause()
        isInForeground = false
        Verktex.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        Verktex.dispose()
    }


    private companion object {

        /**
         * The application of [context], as its package says.
         */
        fun readApplication(context: Context) = PlatformApplication(
            id = context.packageName,
            versionName = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
            } catch (_: Exception) {
                ""
            },
            isDebug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        )
    }
}