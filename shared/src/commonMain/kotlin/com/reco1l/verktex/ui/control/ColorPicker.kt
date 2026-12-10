package com.reco1l.verktex.ui.control

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.horizontalPadding
import com.reco1l.verktex.data.hsv
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.toHexString
import com.reco1l.verktex.data.toHsv
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.GradientBox
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.setHierarchyScrollPrevention
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transitionSlot

inline fun Container.colorPicker(builder: ColorPicker.() -> Unit): ColorPicker {
    return ColorPicker().apply(builder).also(::plusAssign)
}

/**
 * A color picker: a square to pick the saturation and the brightness of the color in, a bar for its
 * hue and one for its alpha ([showAlpha]), and fields to type it as hexadecimal or by channel (0 to
 * 255).
 */
@Suppress("LeakingThis")
open class ColorPicker(initialValue: Color4 = Color4.White) : Control<Color4>(initialValue) {

    /**
     * Whether the alpha of the color can be picked. Without it the color is always opaque.
     */
    var showAlpha = true
        set(value) {
            if (field == value) return
            field = value
            alphaBar.isVisible = value
            channelColumns[3].isVisible = value
            hexInput.maxCharacters = if (value) 9 else 7
            this.value = onProcessValue(this.value)
            updateFields()
        }

    /**
     * Called when the user starts dragging in the square or a bar.
     */
    var onStartDragging: () -> Unit = {}

    /**
     * Called when the user stops dragging in the square or a bar.
     */
    var onStopDragging: () -> Unit = {}


    // The color is kept in HSV too: the hue of a grey and the saturation of black can't be told from
    // the color, and they're kept while the user picks.
    private var hue = 0f
    private var saturation = 0f
    private var brightness = 1f

    // Whether the value is being set from the HSV state, which mustn't be recomputed from it.
    private var isApplyingHsv = false

    // Whether the fields are being set from the value, which mustn't be parsed back.
    private var isUpdatingFields = false

    // The number of digits the hex field had, to tell typing from erasing.
    private var lastHexLength = 0


    internal val saturationValueArea = DragArea({ x, y -> setHsv(hue, x, 1f - y) }) {
        object : Canvas() {
            override fun onDraw(renderer: Renderer) {
                val width = bounds.width
                val height = bounds.height
                val radius = this.radius.topLeft.toPixels()
                val hueColor = hsv(hue, 1f, 1f).alpha(1f)

                // From white to the hue, then darkened to black downwards.
                renderer.drawGradientRect(0f, 0f, width, height, Color4.White, hueColor, hueColor, Color4.White, radius = radius)
                renderer.drawGradientRect(0f, 0f, width, height, CLEAR_BLACK, CLEAR_BLACK, Color4.Black, Color4.Black, radius = radius)
            }
        }.apply {
            radius = themed { CornerRadius(radius.md) }
        }
    }.apply {
        width = fill()
        height = 160f.dip
    }

    internal val hueBar = DragArea({ x, _ -> setHsv(x * 360f, saturation, brightness) }) {
        object : Canvas() {
            override fun onDraw(renderer: Renderer) {
                val width = bounds.width
                val height = bounds.height
                val segment = width / 6f
                val radius = height / 2f

                for (i in 0 until 6) {
                    val start = hsv(i * 60f, 1f, 1f).alpha(1f)
                    val end = hsv((i + 1) * 60f, 1f, 1f).alpha(1f)
                    // Overlapping by a pixel, so there's no seam between segments.
                    val x = segment * i
                    val segmentWidth = if (i < 5) segment + 1f else width - x

                    renderer.drawGradientRect(
                        x, 0f, segmentWidth, height, start, end, end, start,
                        radiusTopLeft = if (i == 0) radius else 0f,
                        radiusBottomLeft = if (i == 0) radius else 0f,
                        radiusTopRight = if (i == 5) radius else 0f,
                        radiusBottomRight = if (i == 5) radius else 0f,
                    )
                }
            }
        }
    }.apply {
        width = fill()
        height = BAR_HEIGHT.dip
    }

    private val alphaGradient = GradientBox().apply {
        width = fill()
        height = fill()
        gradientAngle = 0f
    }

    internal val alphaBar = DragArea({ x, _ -> value = value.copy(alpha = x) }) {
        Container().apply {
            radius = CornerRadius((BAR_HEIGHT / 2f).dip)
            clipping = ClipMode.Bounds

            +Checkerboard().apply {
                width = fill()
                height = fill()
                cellSize = (BAR_HEIGHT / 2f).dip
            }
            +alphaGradient
        }
    }.apply {
        width = fill()
        height = BAR_HEIGHT.dip
    }

    private val swatch = ColorSwatch(initialValue)

    internal val hexInput = PickerInput(
        allowed = { char -> char == '#' || char.digitToIntOrNull(16) != null },
        valid = { text ->
            val digits = text.removePrefix("#")
            '#' !in digits && digits.length <= (if (showAlpha) 8 else 6) && digits.all { it.digitToIntOrNull(16) != null }
        },
        onChange = { text, isFinal -> onHexChanged(text, isFinal) }
    ).apply {
        width = fill()
        maxCharacters = 9
        placeholder = "#RRGGBB"
    }

    internal val channelInputs = List(4) { channel ->
        PickerInput(
            allowed = { it.isDigit() },
            valid = { text -> text.isEmpty() || (text.length <= 3 && (text.toIntOrNull() ?: 256) <= 255) },
            onChange = { text, isFinal -> onChannelChanged(channel, text, isFinal) }
        ).apply {
            width = fill()
            maxCharacters = 3
            padding = themed { horizontalPadding(gap.sm) }
        }
    }

    private val channelColumns = channelInputs.mapIndexed { channel, input ->
        LinearContainer().apply {
            width = fill()
            orientation = Orientation.Vertical
            spacing = themed { gap.xs }

            +Text().apply {
                color = themed { palette.accent }
                width = fill()
                alignment = Anchor.Center
                fontSettings = themed { typography.caption }
                text = CHANNEL_NAMES[channel]
            }
            +input
        }
    }


    init {
        width = 280f.dip

        +LinearContainer().apply {
            width = fill()
            orientation = Orientation.Vertical
            spacing = themed { gap.sm }

            +saturationValueArea
            +hueBar
            +alphaBar

            +LinearContainer().apply {
                width = fill()
                spacing = themed { gap.sm }

                +swatch
                +hexInput
            }

            +LinearContainer().apply {
                width = fill()
                spacing = themed { gap.xs }

                channelColumns.forEach { +it }
            }
        }

        updateHsv(initialValue)
        updateVisuals()
        updateFields()
    }


    //region Value

    override fun onProcessValue(value: Color4): Color4 {
        val processed = Color4(
            value.red.coerceIn(0f, 1f),
            value.green.coerceIn(0f, 1f),
            value.blue.coerceIn(0f, 1f),
            if (showAlpha) value.alpha.coerceIn(0f, 1f) else 1f
        )
        return processed
    }

    override fun onValueChanged() {
        if (!isApplyingHsv) {
            updateHsv(value)
        }
        updateVisuals()
        updateFields()
        super.onValueChanged()
    }

    private fun setHsv(hue: Float, saturation: Float, brightness: Float) {
        this.hue = hue.coerceIn(0f, 360f)
        this.saturation = saturation.coerceIn(0f, 1f)
        this.brightness = brightness.coerceIn(0f, 1f)

        isApplyingHsv = true
        value = hsv(this.hue, this.saturation, this.brightness).alpha(value.alpha)
        isApplyingHsv = false

        // The color may be the same (e.g. the hue of a grey), but what's shown changed.
        updateVisuals()
    }

    private fun updateHsv(color: Color4) {
        val (h, s, v) = color.rgb.toHsv()
        // A grey has no hue and black no saturation: the ones picked before are kept.
        if (s > 0f && v > 0f) hue = h
        if (v > 0f) saturation = s
        brightness = v
    }

    private fun updateVisuals() {
        val opaque = value.copy(alpha = 1f)

        saturationValueArea.thumbX = saturation
        saturationValueArea.thumbY = 1f - brightness
        saturationValueArea.thumb.background = Background.Color(opaque)

        hueBar.thumbX = hue / 360f
        hueBar.thumb.background = Background.Color(hsv(hue, 1f, 1f).alpha(1f))

        alphaBar.thumbX = value.alpha
        alphaBar.thumb.background = Background.Color(value)
        alphaGradient.colorStart = opaque.copy(alpha = 0f)
        alphaGradient.colorEnd = opaque

        swatch.swatchColor = value
    }

    //endregion

    //region Fields

    // Sets the fields' text from the value, but for the one being typed in.
    private fun updateFields() {
        isUpdatingFields = true

        if (!hexInput.isFocused) {
            hexInput.value = value.toHexString(withAlpha = showAlpha)
            lastHexLength = hexInput.value.length - 1
        }

        val channels = intArrayOf(value.red8, value.green8, value.blue8, value.alpha8)
        for ((channel, input) in channelInputs.withIndex()) {
            if (!input.isFocused) {
                input.value = channels[channel].toString()
            }
        }

        isUpdatingFields = false
    }

    private fun onHexChanged(text: String, isFinal: Boolean) {
        if (isUpdatingFields) return

        val digits = text.removePrefix("#")
        val previousLength = lastHexLength
        lastHexLength = digits.length

        // While typing, only complete colors apply: three digits may be the start of six, and six the
        // start of eight, or what's left of eight being erased.
        val applies = isFinal && (digits.length == 3 || digits.length == 6) ||
            (digits.length == 6 && digits.length > previousLength) ||
            (showAlpha && digits.length == 8)

        if (applies) {
            val parsed = Color4(digits)
            // Without its alpha, the color keeps the one it has.
            value = if (digits.length == 8) parsed else parsed.copy(alpha = value.alpha)
        }

        if (isFinal) {
            updateFields()
        }
    }

    private fun onChannelChanged(channel: Int, text: String, isFinal: Boolean) {
        if (isUpdatingFields) return

        val channelValue = text.toIntOrNull()?.coerceIn(0, 255)?.div(255f)

        if (channelValue != null) {
            value = when (channel) {
                0 -> value.copy(red = channelValue)
                1 -> value.copy(green = channelValue)
                2 -> value.copy(blue = channelValue)
                else -> value.copy(alpha = channelValue)
            }
        }

        if (isFinal) {
            updateFields()
        }
    }

    //endregion

    //region Pieces

    /**
     * A text field of the picker: [onChange] is called as it's typed in, and once more, final, when it's
     * confirmed or loses the focus.
     */
    internal class PickerInput(
        private val allowed: (Char) -> Boolean,
        private val valid: (String) -> Boolean,
        private val onChange: (text: String, isFinal: Boolean) -> Unit,
    ) : TextInput() {

        init {
            onValueChange = { onChange(it, false) }
            onConfirm = { onChange(value, true) }
        }

        override fun isCharacterAllowed(char: String) = super.isCharacterAllowed(char) && char.all(allowed)

        override fun isTextValid(text: String) = super.isTextValid(text) && valid(text)

        override fun onFocusLost() {
            super.onFocusLost()
            onChange(value, true)
        }
    }

    /**
     * An area dragged in to pick one or two of the color's components, from 0 to 1 across it: its [track],
     * and a [thumb] where the value is.
     */
    internal inner class DragArea(
        private val onDrag: (x: Float, y: Float) -> Unit,
        createTrack: () -> Component,
    ) : Container() {

        /**
         * Where the thumb is, as fractions of the area's size.
         */
        var thumbX = 0f
        var thumbY = 0.5f

        val thumb = Container().apply {
            width = THUMB_SIZE.dip
            height = THUMB_SIZE.dip
            origin = Anchor.Center
            radius = CornerRadius((THUMB_SIZE / 2f).dip)
            border = Border(2f.dip, Color4.White)
        }

        private val thumbScale = thumb.transitionSlot()

        // The finger dragging in the area, others are ignored.
        private var pressPointerId = -1

        private val isPressed
            get() = pressPointerId != -1


        init {
            +createTrack().apply {
                width = fill()
                height = fill()
            }
            +thumb
        }


        override fun onUpdate(clock: FrameClock) {
            thumb.x = (thumbX * bounds.width).px
            thumb.y = (thumbY * bounds.height).px
            super.onUpdate(clock)
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            if (event !is PointerEvent) {
                return super.onInputEvent(event)
            }

            if (event.action != PointerEvent.Action.Down && (!isPressed || event.pointerId != pressPointerId)) {
                return false
            }

            when (event.action) {
                PointerEvent.Action.Down -> {
                    if (isPressed) return true

                    pressPointerId = event.pointerId
                    // Dragging in the area must not scroll its parents (e.g. the dropdown it's in).
                    setHierarchyScrollPrevention(true)
                    onStartDragging()
                    thumbScale.run { scaleTo(1.25f, 0.1f, Easing.OutQuint) }
                    pick(event.x, event.y)
                }

                PointerEvent.Action.Move -> pick(event.x, event.y)

                PointerEvent.Action.Up, PointerEvent.Action.Unknown, PointerEvent.Action.Cancel -> {
                    pressPointerId = -1
                    setHierarchyScrollPrevention(false)
                    onStopDragging()
                    thumbScale.run { scaleTo(1f, 0.3f, Easing.OutBounce) }
                    return event.action == PointerEvent.Action.Up
                }
            }
            return true
        }

        private fun pick(sceneX: Float, sceneY: Float) {
            val local = toLocalSpaceFromScene(sceneX, sceneY)
            val width = bounds.width
            val height = bounds.height

            onDrag(
                if (width > 0f) (local.x / width).coerceIn(0f, 1f) else 0f,
                if (height > 0f) (local.y / height).coerceIn(0f, 1f) else 0f
            )
        }
    }

    //endregion


    companion object {
        private const val BAR_HEIGHT = 14f
        private const val THUMB_SIZE = 20f

        private val CLEAR_BLACK = Color4(0f, 0f, 0f, 0f)
        private val CHANNEL_NAMES = listOf("R", "G", "B", "A")
    }
}
