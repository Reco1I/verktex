package com.reco1l.verktex.testing

import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.toHexString
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.control.Checkbox
import com.reco1l.verktex.ui.control.ColorPicker
import com.reco1l.verktex.ui.control.colorPicker
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.control.IntegerTextInput
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.ui.control.SeekBar
import com.reco1l.verktex.ui.control.SeekBarMark
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.control.seekBar
import com.reco1l.verktex.ui.control.textInput
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormColorPicker
import com.reco1l.verktex.ui.form.FormContainer
import com.reco1l.verktex.ui.form.FormFilePicker
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.FormSelect
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Adds the tests of the controls (a subsection per control), the forms, the dialogs and the toasts.
 */
internal fun UITestSuite.addControlTests() {

    test("Controls") {
        subsection("Checkbox") { checkboxes() }
        subsection("Slider") { sliders() }
        subsection("Sliders in a list") { slidersInList() }
        subsection("Text input") { textInputs() }
        subsection("Select") { selects() }
        subsection("Color picker") { colorPickers() }
        subsection("Dropdown") { dropdowns() }
        subsection("Tab selector") { tabSelectors() }
    }

    test("Forms") {
        forms()
    }

    test("Dialogs") {
        dialogs()
    }

    test("Toasts") {
        toasts()
    }
}


// How long a menu takes to open before its options are clicked.
private const val MENU_DELAY = 0.3f

private fun UITestStage.checkboxes() {
    val checkboxes = mutableListOf<Checkbox>()

    column {
        section("Unchecked and checked") {
            checkboxes += Checkbox().apply { onValueChange = { log("Checkbox 1: $it") } }.also { +it }
            checkboxes += Checkbox(true).apply { onValueChange = { log("Checkbox 2: $it") } }.also { +it }
        }
    }

    // Each clicked as a person would: only the ones that need it.
    step("Check all") { checkboxes.filter { !it.value }.forEach { input.click(it) } }
    step("Uncheck all") { checkboxes.filter { it.value }.forEach { input.click(it) } }
    step("Invert") { checkboxes.forEach { input.click(it) } }
}

private fun UITestStage.sliders() {
    lateinit var free: SeekBar
    lateinit var stepped: SeekBar

    column {
        section("Free, from 0 to 1") {
            free = seekBar {
                width = 300f.dip
                value = 0.5f
                onValueChange = { log("Slider: $it") }
            }
        }

        section("Stepped by 1, from -10 to 10") {
            stepped = seekBar {
                width = 300f.dip
                min = -10f
                max = 10f
                step = 1f
                onValueChange = { log("Stepped slider: $it") }
            }
        }

        section("A secondary progress and marks, as a player's") {
            seekBar {
                width = 300f.dip
                max = 100f
                value = 30f
                secondaryValue = 65f
                marks = listOf(
                    SeekBarMark(10f),
                    SeekBarMark(45f, 55f),
                    SeekBarMark(80f, color = Colors.Red500, alpha = 1f)
                )
                onValueChange = { log("Seek bar: $it") }
            }
        }
    }

    // Dragged past their ends, where the control keeps the value in its range.
    step("Drag to the minimum") { listOf(free, stepped).forEach { input.drag(it, Anchor.Center, Vec2(-0.5f, 0.5f)) } }
    step("Click the middle") { listOf(free, stepped).forEach { input.click(it) } }
    step("Drag to the maximum") { listOf(free, stepped).forEach { input.drag(it, Anchor.Center, Vec2(1.5f, 0.5f)) } }
    // Snapped to the step by the control as it's dragged.
    step("Drag to a third") { listOf(free, stepped).forEach { input.drag(it, Anchor.CenterRight, Vec2(1f / 3f, 0.5f)) } }
    sliderStep("Width", 100f, 600f, 300f, step = 10f, format = { "${it.toInt()} dip" }) {
        free.width = it.dip
        stepped.width = it.dip
    }
}

private fun UITestStage.slidersInList() {
    val sliders = mutableListOf<SeekBar>()

    val list = scrollableContainer {
        scrollAxes = Axis.Y
        width = 320f.dip
        height = fill()

        linearContainer {
            orientation = Orientation.Vertical
            width = fill()
            padding = Padding(8f.dip)
            spacing = 24f.dip

            repeat(30) { index ->
                sliders += seekBar {
                    value = 0.5f
                    onValueChange = { log("Slider ${index + 1}: $it") }
                }
            }
        }
    }

    fun check(what: String, isRight: Boolean) = log(if (isRight) "OK: $what" else "Input failed: not $what")

    // Seconds between the 12 moves short enough not to hold the slider.
    step("Scroll from a slider") { input.drag(sliders[4], Vec2(0.2f, 0.5f), Vec2(0.25f, -4f), seconds = 0.4f) }
    step("Check it only scrolled") { check("scrolled, the sliders untouched", list.scrollY > 0f && sliders.all { it.value == 0.5f }) }
    waitStep("Wait for the list to stop", 3f)

    var scroll = 0f
    step("Drag a slider") {
        scroll = list.scrollY
        input.drag(sliders[7], Anchor.Center, Vec2(0.8f, 0.5f))
    }
    step("Check it was dragged") { check("dragged, the list still", list.scrollY == scroll && sliders[7].value > 0.75f) }

    step("Tap a slider") { input.click(sliders[8], Vec2(0.25f, 0.5f)) }
    step("Check it was set") { check("set by a tap", list.scrollY == scroll && sliders[8].value in 0.2f..0.3f) }

    // The first of its moves comes after a third of a second.
    step("Hold a slider, then move down") { input.drag(sliders[7], Vec2(0.4f, 0.5f), Vec2(0.3f, 4f), seconds = 4f) }
    step("Check it was held") { check("held, the list still", list.scrollY == scroll && sliders[7].value in 0.25f..0.35f) }
}

private fun UITestStage.textInputs() {
    val inputs = mutableListOf<TextInput>()
    lateinit var integer: IntegerTextInput

    column {
        section("Plain") {
            inputs += textInput {
                width = 300f.dip
                onValueChange = { log("Input: $it") }
            }
        }

        section("With a placeholder and icons") {
            orientation = Orientation.Vertical
            inputs += textInput {
                width = 300f.dip
                placeholder = "Search..."
                trailingIcon = faSolidIcon(FAIcon.MagnifyingGlass)
                onValueChange = { log("Search: $it") }
            }
            inputs += textInput {
                width = 300f.dip
                placeholder = "Username"
                leadingIcon = faSolidIcon(FAIcon.User)
                trailingIcon = faSolidIcon(FAIcon.Xmark)
            }
        }

        section("Integer, from 30 to 300") {
            integer = IntegerTextInput(120, 30, 300).apply {
                width = 160f.dip
                onValueChange = { log("Integer: $it") }
            }.also { +it }
        }
    }

    fun replace(input: TextInput, text: String) {
        this.input.click(input)
        this.input.erase()
        this.input.type(text)
    }

    step("Fill") { inputs.forEach { replace(it, "Some text") } }
    step("Clear") {
        inputs.forEach {
            input.click(it)
            input.erase()
        }
    }
    step("Long text") { replace(inputs.first(), "A text much longer than the input is wide, to see how it scrolls") }
    // A digit at a time, each checked against the range as it's typed.
    step("Type 250 in the integer input") { replace(integer, "250") }
    step("Type letters in the integer input") {
        input.click(integer)
        input.type("abc")
    }
    step("Confirm") { input.confirm() }
}

private fun UITestStage.selects() {
    lateinit var single: Select<String>
    lateinit var multiple: Select<String>

    column {
        section("Single") {
            single = Select<String>().apply {
                width = 220f.dip
                options = listOf(
                    Select.Option("easy", "Easy"),
                    Select.Option("normal", "Normal"),
                    Select.Option("hard", "Hard", leadingIcon = faSolidIcon(FAIcon.Star)),
                )
                onValueChange = { log("Select: $it") }
            }.also { +it }
        }

        section("Multiple") {
            multiple = Select<String>().apply {
                width = 220f.dip
                selectionMode = Select.SelectionMode.Multiple
                placeholder = "Multiple"
                options = listOf("A", "B", "C", "D").map { Select.Option(it, it) }
                onValueChange = { log("Multi select: $it") }
            }.also { +it }
        }
    }

    // Opens the menu, then clicks the options that need it.
    fun choose(select: Select<String>, values: (List<String>) -> List<String>) {
        input.click(select)
        input.wait(MENU_DELAY)
        for (value in values(select.value)) {
            input.click { select.optionButton(value) }
        }
        // A multiple select's menu stays open, it's closed by pressing out of it.
        if (select.selectionMode == Select.SelectionMode.Multiple) {
            input.click(select)
        }
    }

    step("Choose Hard") { choose(single) { listOf("hard") } }
    step("Choose Easy") { choose(single) { listOf("easy") } }
    step("Choose A, C and D") { choose(multiple) { selected -> listOf("A", "C", "D").filter { it !in selected } } }
    step("Choose B, deselect A") { choose(multiple) { selected -> listOf("B", "A").filter { (it == "B") != (it in selected) } } }
    step("Deselect all") { choose(multiple) { it } }
}

private fun UITestStage.dropdowns() {
    lateinit var trigger: TextButton
    lateinit var outside: com.reco1l.verktex.ui.text.Text
    lateinit var menu: Dropdown
    lateinit var size: Dropdown
    lateinit var color: Dropdown
    lateinit var shade: Dropdown
    lateinit var opacity: Dropdown
    lateinit var large: TextButton
    lateinit var dark: TextButton
    lateinit var slider: SeekBar

    column {
        section("Nested menus") {
            trigger = textButton {
                text = "Open menu"
                onActionUp = { menu.show() }
            }
            outside = text { this.color = themed { palette.accent }; text = "Out of the menus" }
        }
    }

    menu = Dropdown(trigger).apply {
        addButton {
            text = "Plain action"
            onActionUp = { log("Plain action"); hideAll() }
        }
        addSeparator()
        size = addSubmenu({ text = "Size" }) {
            for (name in listOf("Small", "Medium", "Large")) {
                val button = addButton {
                    text = name
                    onActionUp = { log("Size: $name"); hideAll() }
                }
                if (name == "Large") large = button
            }
        }
        color = addSubmenu({ text = "Color" }) {
            addButton { text = "Red"; onActionUp = { log("Color: Red"); hideAll() } }
            shade = addSubmenu({ text = "Shade" }) {
                dark = addButton { text = "Dark"; onActionUp = { log("Shade: Dark"); hideAll() } }
                addButton { text = "Light"; onActionUp = { log("Shade: Light"); hideAll() } }
            }
        }
        opacity = addSubmenu({ text = "Opacity" }) {
            slider = addItem(SeekBar(0.5f).apply {
                width = 200f.dip
                onValueChange = { log("Opacity: $it") }
            })
        }
    }

    fun open() {
        input.click(trigger)
        input.wait(MENU_DELAY)
    }

    // Checked once the gestures queued before it played.
    fun expect(message: String, condition: () -> Boolean) = input.waitUntil {
        if (!condition()) log("Input failed: $message")
        true
    }

    step("Choose a size") {
        open()
        input.click { size.trigger }
        input.wait(MENU_DELAY)
        input.click { large }
        expect("the menus stayed open") { !menu.isExpanded && !size.isExpanded }
    }
    step("Choose a nested shade") {
        open()
        input.click { color.trigger }
        input.wait(MENU_DELAY)
        input.click { shade.trigger }
        input.wait(MENU_DELAY)
        input.click { dark }
        expect("the menus stayed open") { !menu.isExpanded && !color.isExpanded && !shade.isExpanded }
    }
    step("Switch submenus") {
        open()
        input.click { color.trigger }
        input.wait(MENU_DELAY)
        // Closes Color, opens Size.
        input.click { size.trigger }
        input.wait(MENU_DELAY)
        expect("the submenus didn't switch") { menu.isExpanded && !color.isExpanded && size.isExpanded }
        expect("the open submenu's row isn't the selected one") {
            (size.trigger as TextButton).isSelected && !(color.trigger as TextButton).isSelected
        }
    }
    step("Close every menu from outside") {
        input.click(outside)
        input.wait(MENU_DELAY)
        expect("the menus stayed open") { !menu.isExpanded && !size.isExpanded }
    }
    step("Drag a slider in a submenu") {
        open()
        input.click { opacity.trigger }
        input.wait(MENU_DELAY)
        input.drag(slider, Anchor.CenterLeft, Anchor.CenterRight)
        expect("the slider didn't move") { slider.value > 0.9f }
        input.click(outside)
    }
}

private fun UITestStage.tabSelectors() {
    val names = listOf("General", "Audio", "Graphics")
    val tabs = mutableListOf<TextButton>()

    column {
        section("Tabs") {
            +TabSelector().apply {
                for (name in names) {
                    tabs += addButton(name) { log("Tab: $name") }
                }
                selectedTab = 0
            }
        }
    }

    for ((index, name) in names.withIndex()) {
        step("Select $name") { input.click(tabs[index]) }
    }
}

private fun UITestStage.colorPickers() {
    lateinit var withAlpha: ColorPicker
    lateinit var opaque: ColorPicker

    column {
        section("With and without alpha") {
            withAlpha = colorPicker {
                value = Color4(0xCC66CCFF)
                onValueChange = { log("Color: ${it.toHexString()}") }
            }
            opaque = colorPicker {
                showAlpha = false
                value = Color4(0xFFFF8800)
                onValueChange = { log("Opaque color: ${it.toHexString(withAlpha = false)}") }
            }
        }
    }

    val pickers = listOf(withAlpha, opaque)

    step("Drag in the square") { pickers.forEach { input.drag(it.saturationValueArea, Vec2(0.2f, 0.2f), Vec2(0.8f, 0.4f)) } }
    step("Drag the hue") { pickers.forEach { input.drag(it.hueBar, Vec2(0.1f, 0.5f), Vec2(0.6f, 0.5f)) } }
    step("Drag the alpha") { input.drag(withAlpha.alphaBar, Vec2(1f, 0.5f), Vec2(0.4f, 0.5f)) }
    step("Type a hex color") {
        pickers.forEach {
            input.click(it.hexInput)
            input.erase()
            input.type("#FF8800")
            input.confirm()
        }
    }
    step("Type the red channel") {
        pickers.forEach {
            input.click(it.channelInputs[0])
            input.erase()
            input.type("0")
            input.confirm()
        }
    }
    // Rejected by the field: a channel goes up to 255.
    step("Type an invalid channel") {
        input.click(withAlpha.channelInputs[1])
        input.erase()
        input.type("300")
        input.confirm()
    }
}

private fun UITestStage.forms() {
    lateinit var form: FormContainer
    lateinit var submit: TextButton
    lateinit var result: com.reco1l.verktex.ui.text.Text

    val json = Json { prettyPrint = true }

    column {
        form = FormContainer().apply {
            width = 400f.dip
            orientation = Orientation.Vertical

            +FormCheckbox(true).apply { label = "Checkbox"; key = "checkbox" }
            +FormSeekBar(0.5f).apply { label = "Slider"; key = "slider" }
            +FormColorPicker(Color4(0xFF66CCFF)).apply { label = "Color"; key = "color"; showAlpha = false }
            +FormInput("Text").apply { label = "Input"; key = "input" }
            +FormSelect(listOf("normal")).apply {
                label = "Select"
                key = "select"
                options = listOf("easy", "normal", "hard").map { Select.Option(it, it.replaceFirstChar(Char::uppercaseChar)) }
            }

            +FormFilePicker().apply {
                label = "File"
                key = "file"
                onFilePicked = { log("Picked $it") }
            }

            submit = textButton {
                text = "Submit"
                variant = Button.Variant.Solid
                onActionUp = { form.submit() }
            }

            onSubmit = { data ->
                result.text = json.encodeToString(JsonElement.serializer(), data.toJsonElement())
                log("Submitted ${data.size} values")
            }
        }.also { +it }

        section("Submitted") {
            orientation = Orientation.Vertical
            result = text {
                color = themed { palette.accent }
                width = 400f.dip
                padding = Padding(12f.dip)
                radius = CornerRadius(8f.dip)
                background = Background.Color(Color4(0f, 0f, 0f, 0.3f))
                fontSettings = Verktex.theme.typography.smallBody
                text = "Nothing yet: submit the form with the step."
            }
        }
    }

    step("Fill") {
        input.click(findComponent<Checkbox>(form)!!)
        input.drag(findComponent<SeekBar>(form)!!, Anchor.Center, Vec2(0.8f, 0.5f))

        input.click(findComponent<TextInput>(form)!!)
        input.erase()
        input.type("Typed")

        val color = findComponent<FormColorPicker>(form)!!
        input.click(color)
        input.wait(MENU_DELAY)
        input.drag(color.control.saturationValueArea, Vec2(0.5f, 0.5f), Vec2(0.9f, 0.1f))
        // A press outside of the menu closes it.
        input.click(color.swatch)
        input.wait(MENU_DELAY)

        val select = findComponent<Select<*>>(form)!!
        input.click(select)
        input.wait(MENU_DELAY)
        input.click { (select as Select<String>).optionButton("hard") }
    }
    step("Submit") { input.click(submit) }
}

/**
 * The values a form collects, as JSON.
 */
private fun Any?.toJsonElement(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is String -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (key, value) -> key.toString() to value.toJsonElement() })
    is Iterable<*> -> JsonArray(map { it.toJsonElement() })
    is Array<*> -> JsonArray(map { it.toJsonElement() })
    else -> JsonPrimitive(toString())
}

private fun UITestStage.dialogs() {
    // Each step replaces the dialog shown, so they can run in sequence.
    var shown: Modal? = null
    fun show(dialog: Modal) {
        shown?.hide()
        shown = dialog
        dialog.show()
    }

    // Presses a button of the dialog shown, found by its text.
    fun press(text: String) = input.click {
        shown?.let { dialog -> findComponent<TextButton>(dialog) { it.text.toString() == text } }
    }

    column {
        section("Dialogs") {
            text { color = themed { palette.accent }; text = "Open a dialog with the steps." }
        }
    }

    stepLabel("Message")
    step("Show a message") {
        show(MessageDialog().apply {
            title = "Message"
            text = "A message dialog with a single button."
            addButton { text = "OK"; onActionUp = { hide() } }
        })
    }
    step("Press OK") { press("OK") }

    stepLabel("Confirm")
    step("Ask to confirm") {
        show(ConfirmDialog().apply {
            title = "Confirm"
            text = "Do you want to continue?"
            onConfirm = { log("Confirmed") }
            onCancel = { log("Cancelled") }
        })
    }
    step("Press Yes") { press("Yes") }

    stepLabel("Prompt")
    step("Prompt a number") {
        show(PromptDialog(IntegerTextInput(120)).apply {
            title = "BPM"
            text = "A prompt dialog asking for a number."
            addButton { text = "OK"; onActionUp = { log("Entered: $value"); hide() } }
            addButton { text = "Cancel"; onActionUp = { hide() } }
        })
    }
    step("Type 180 and press OK") {
        input.click { shown?.let { findComponent<TextInput>(it) } }
        input.erase()
        input.type("180")
        press("OK")
    }

    stepLabel("Long message")
    step("Show a long message") {
        show(MessageDialog().apply {
            title = "A long message"
            text = List(12) { "A paragraph of a message long enough to need more room than a dialog usually has." }.joinToString("\n\n")
            addButton { text = "OK"; onActionUp = { hide() } }
        })
    }
    step("Press OK") { press("OK") }
}

private fun UITestStage.toasts() {
    // Shown right away, so a screenshot of the test has a toast.
    Toasts.show("A short message.", Toasts.Long, title = "A title")

    column {
        section("Toasts") {
            text { color = themed { palette.accent }; text = "Show toasts with the steps: one shows at a time, the others wait their turn." }
        }
    }

    step("Short") { Toasts.show("A short message.") }
    step("Long") { Toasts.show("A longer message that stays on screen a bit more, and wraps when it doesn't fit in one line.", Toasts.Long) }
    step("With a title") { Toasts.show("A message with a title above it.", Toasts.Short, title = "A title") }
    step("Three in a row") { (1..3).forEach { Toasts.show("Message $it of 3.") } }
    // A message already shown or waiting isn't queued again.
    step("The same twice") { repeat(2) { Toasts.show("The same message.") } }
}
