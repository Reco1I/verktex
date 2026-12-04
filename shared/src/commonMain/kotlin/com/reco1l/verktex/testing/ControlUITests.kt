package com.reco1l.verktex.testing

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.control.Checkbox
import com.reco1l.verktex.ui.control.IntegerTextInput
import com.reco1l.verktex.ui.control.SeekBar
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.control.seekBar
import com.reco1l.verktex.ui.control.textInput
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormContainer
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
        subsection("Text input") { textInputs() }
        subsection("Select") { selects() }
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


private fun UITestStage.checkboxes() {
    val checkboxes = mutableListOf<Checkbox>()

    column {
        section("Unchecked and checked") {
            checkboxes += Checkbox().apply { onValueChange = { log("Checkbox 1: $it") } }.also { +it }
            checkboxes += Checkbox(true).apply { onValueChange = { log("Checkbox 2: $it") } }.also { +it }
        }
    }

    step("Check all") { checkboxes.forEach { it.value = true } }
    step("Uncheck all") { checkboxes.forEach { it.value = false } }
    step("Invert") { checkboxes.forEach { it.value = !it.value } }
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
    }

    step("Set to the minimum") { free.value = free.min; stepped.value = stepped.min }
    step("Set to the middle") { free.value = 0.5f; stepped.value = 0f }
    step("Set to the maximum") { free.value = free.max; stepped.value = stepped.max }
    // Snapped to the step, or kept in the range, by the control.
    step("Set out of range") { free.value = 2f; stepped.value = 3.4f }
    sliderStep("Width", 100f, 600f, 300f, step = 10f, format = { "${it.toInt()} dip" }) {
        free.width = it.dip
        stepped.width = it.dip
    }
}

private fun UITestStage.textInputs() {
    val inputs = mutableListOf<TextInput>()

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
            inputs += IntegerTextInput(120, 30, 300).apply {
                width = 160f.dip
                onValueChange = { log("Integer: $it") }
            }.also { +it }
        }
    }

    step("Fill") { inputs.forEach { it.value = if (it is IntegerTextInput) "200" else "Some text" } }
    step("Clear") { inputs.forEach { it.value = "" } }
    step("Long text") { inputs.forEach { it.value = "A text much longer than the input is wide, to see how it scrolls" } }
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

    step("Select the first") { single.value = listOf("easy"); multiple.value = listOf("A") }
    step("Select several") { multiple.value = listOf("A", "C", "D") }
    step("Clear") { single.value = emptyList(); multiple.value = emptyList() }
}

private fun UITestStage.tabSelectors() {
    val names = listOf("General", "Audio", "Graphics")
    lateinit var selector: TabSelector

    column {
        section("Tabs") {
            selector = TabSelector().apply {
                for (name in names) {
                    addButton(name) { log("Tab: $name") }
                }
                selectedTab = 0
            }.also { +it }
        }
    }

    for ((index, name) in names.withIndex()) {
        step("Select $name") { selector.selectedTab = index }
    }
    step("Select none") { selector.selectedTab = null }
}

private fun UITestStage.forms() {
    lateinit var form: FormContainer
    lateinit var result: com.reco1l.verktex.ui.text.Text

    val json = Json { prettyPrint = true }

    column {
        form = FormContainer().apply {
            width = 400f.dip
            orientation = Orientation.Vertical

            +FormCheckbox(true).apply { label = "Checkbox"; key = "checkbox" }
            +FormSeekBar(0.5f).apply { label = "Slider"; key = "slider" }
            +FormInput("Text").apply { label = "Input"; key = "input" }
            +FormSelect(listOf("normal")).apply {
                label = "Select"
                key = "select"
                options = listOf("easy", "normal", "hard").map { Select.Option(it, it.replaceFirstChar(Char::uppercaseChar)) }
            }

            onSubmit = { data ->
                result.text = json.encodeToString(JsonElement.serializer(), data.toJsonElement())
                log("Submitted ${data.size} values")
            }
        }.also { +it }

        section("Submitted") {
            orientation = Orientation.Vertical
            result = text {
                width = 400f.dip
                padding = Padding(12f.dip)
                radius = CornerRadius(8f.dip)
                background = Background.Color(Color4(0f, 0f, 0f, 0.3f))
                fontSettings = Verktex.theme.typography.smallBody
                text = "Nothing yet: submit the form with the step."
            }
        }
    }

    step("Submit") { form.submit() }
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

    column {
        section("Dialogs") {
            text { text = "Open a dialog with the steps." }
        }
    }

    step("Message") {
        show(MessageDialog().apply {
            title = "Message"
            text = "A message dialog with a single button."
            addButton { text = "OK"; onActionUp = { hide() } }
        })
    }

    waitStep("Look at it", 1f)
    step("Confirm") {
        show(ConfirmDialog().apply {
            title = "Confirm"
            text = "Do you want to continue?"
            onConfirm = { log("Confirmed") }
            onCancel = { log("Cancelled") }
        })
    }

    waitStep("Look at it", 1f)
    step("Prompt") {
        show(PromptDialog(IntegerTextInput(120, 30, 300)).apply {
            title = "BPM"
            text = "A prompt dialog asking for a number."
            addButton { text = "OK"; onActionUp = { log("Entered: $value"); hide() } }
            addButton { text = "Cancel"; onActionUp = { hide() } }
        })
    }

    waitStep("Look at it", 1f)
    step("Long message") {
        show(MessageDialog().apply {
            title = "A long message"
            text = List(12) { "A paragraph of a message long enough to need more room than a dialog usually has." }.joinToString("\n\n")
            addButton { text = "OK"; onActionUp = { hide() } }
        })
    }
    waitStep("Look at it", 1f)
    step("Close") { shown?.hide(); shown = null }
}

private fun UITestStage.toasts() {
    // Shown right away, so a screenshot of the test has a toast.
    Toasts.show("A short message.", Toasts.Long, title = "A title")

    column {
        section("Toasts") {
            text { text = "Show toasts with the steps: one shows at a time, the others wait their turn." }
        }
    }

    step("Short") { Toasts.show("A short message.") }
    step("Long") { Toasts.show("A longer message that stays on screen a bit more, and wraps when it doesn't fit in one line.", Toasts.Long) }
    step("With a title") { Toasts.show("A message with a title above it.", Toasts.Short, title = "A title") }
    step("Three in a row") { (1..3).forEach { Toasts.show("Message $it of 3.") } }
    // A message already shown or waiting isn't queued again.
    step("The same twice") { repeat(2) { Toasts.show("The same message.") } }
}
