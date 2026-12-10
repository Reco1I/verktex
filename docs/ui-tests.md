# UI tests

UI tests show components on screen in isolation, so you can see and try them without opening the
app that uses them. They're not assertions run by Gradle: they're pages in a browser, the **UI test
browser**, where a person (or a screenshot) checks that a component looks and behaves right. Each
test can also describe what to do with it, as **steps**, which the browser runs one after another as
a person would, through emulated input.

Sources, all in `shared/src/commonMain/kotlin/com/reco1l/verktex/testing/`:

- `UITest.kt`: `UITestSuite`, `UITest` and `UITestStage`, what a test is built with.
- `UITestStep.kt`: the kinds of steps.
- `UITestInput.kt`: the emulated input steps act through, and `findComponent`.
- `UITestScene.kt`: the browser itself.
- `VerktexUITests.kt` and the files it includes (`ControlUITests.kt`, `LayoutUITests.kt`…): the
  engine's own tests, the best examples to copy from.

## Running the browser

| Platform | Command |
| --- | --- |
| Desktop | `./gradlew :desktopApp:run` |
| Web | `./gradlew :webApp:wasmJsBrowserDevelopmentRun`, then open `http://localhost:8080` |
| Android | install `:androidApp` (`./gradlew :androidApp:installDebug`) and open it |

A test can be opened directly by its path, `suite/test` or `suite/test/subsection`:

```bash
# Desktop: open a test, save a frame and exit
./gradlew :desktopApp:run --args="--test 'Verktex/Controls/Select' --screenshot build/select.png"
```

`--run` runs the test's steps in sequence as soon as it's shown, as Run all does, and the log goes to the
output, so steps can be checked from the command line. The window closes once they ran, after saving the
screenshot when there's one (the screenshot's delay is then the longest they're waited for), and `--rate` plays
them faster (the stage's rate, as the browser's speed select):

```bash
./gradlew :desktopApp:run --args="--test 'Verktex/Controls/Select' --run --rate 4 --screenshot build/select.png"
```

To keep the window off the screen, run it on a virtual display, e.g. with Xvfb:
`env -u WAYLAND_DISPLAY xvfb-run -a -s "-screen 0 1600x900x24" ./gradlew :desktopApp:run --args="…"`.

On the web, the same path goes in the address: `http://localhost:8080/?test=Verktex/Controls/Select`.
From a game that includes Verktex, the tasks are prefixed with `:verktex:`, and the game has its own
browser with its suites and the engine's (see the game's `CLAUDE.md`).

## What the browser shows

```
┌────────────┬────────────┬──────────────── toolbar ⏸ 1x ⟳ ⋮ ┐
│ ⌄ Verktex  │  Run all   │                                     │
│   Text     │ Steps      │              stage                  │
│ ⌄ Controls │  ▶ Step 1  │   (what the test builds,            │
│     Slider │  ▶ Step 2  │    over a grid)                     │
│   ...      │            │                                     │
├────────────┴────────────┴──────────────────────────── log ────┤
```

- **Tests list** (left): a tree of the suites, their tests and the tests' subsections, each suite
  collapsing its tests. Clicking a test builds it on a new stage and lists its subsections under
  it, which are only known once it's been built; clicking it again collapses them.
- **Steps sidebar**: Run all and the test's steps, whose buttons grow with their names. It only
  shows when the test has steps.
- **Stage**: where the test's components are, over a dark gray grid. Scenes the test pushes are
  shown inside it.
- **Toolbar**, from left to right:
  - pause or resume the stage's clock;
  - the speed of the stage's clock (0.25x to 4x), which slows down the steps too;
  - reload the test;
  - ⋮, a menu of the rest: lay out the stage at the window's size or at the stage's (Fit to
    window), keep or ignore the safe area, the simulated cutouts (on desktop and the web, which
    have no real ones), outline the bounds of every component, the stage's background (the grid
    or a plain color) and the accent color of the stage's theme, picked with a color picker (Reset
    gives back the global theme's). The browser's menus are shown over it, never in the stage.
- **Log bar** (bottom): what the test and the browser report, with `log(...)`.

## Writing a test

A suite is a `UITestSuite`, and each test is added with `test(name) { ... }`. The block runs on a
`UITestStage`, a `Container` that fills the stage: build the components into it as you would anywhere
else. It runs again on a new stage every time the test is opened or reloaded, so it can keep its
state in local variables.

```kotlin
object MyUITests : UITestSuite("My app") {

    init {
        test("Counter button") {
            var count = 0

            column {
                section("A button counting its clicks") {
                    textButton {
                        text = "Clicked 0 times"
                        onActionUp = {
                            count++
                            text = "Clicked $count times"
                            log("Clicked $count times")
                        }
                    }
                }
            }
        }
    }
}
```

- `column { }` is the usual layout: a vertical, scrollable column filling the stage.
- `section(title) { }` is a titled row inside it, for a group of components.
- `log(message)` writes to the log bar, to check that callbacks run.

The browser shows the suites an application gives it. On desktop, an application extends
`UITestApplication` and returns them from `createSuites()`; on Android it extends `UITestActivity`,
and on the web `WebUITestApplication`. Verktex's own browsers show `VerktexUITests`. To add a test to
the engine, add it to `VerktexUITests` or to one of the files it includes (`addControlTests()`,
`addLayoutTests()`…), in the group it belongs to.

### Cleaning up

A test can change things outside the stage: the theme, a setting, a global object. Undo it in
`onDispose { }`, which runs when the test is closed or reloaded, after its scenes were left.

```kotlin
test("Dark theme") {
    val previous = Verktex.theme
    Verktex.theme = darkTheme
    onDispose { Verktex.theme = previous }
}
```

`onEachFrame { clock -> }` runs something every frame while the test is shown, for what updates
continuously (a value shown, a component moved by hand).

### Scenes

`scene(MyScene())` pushes a scene into the stage. A scene is tested on its own: the scenes it would
open and going back from it are only logged ("Blocked opening …"). Set `allowsNavigation = true`
for a test of the navigation itself, where pushes and pops happen inside the stage.

### Subsections

A test made of several demos that don't belong on one screen gets a `subsection` each. The browser
shows one at a time, chosen under the test in the tests list, and each adds its own steps. The test's own
block runs first, so what all subsections share goes there.

```kotlin
test("Controls") {
    subsection("Checkbox") { checkboxes() }
    subsection("Slider") { sliders() }
}
```

A subsection can be opened directly: `--test 'Verktex/Controls/Slider'`.

## Steps

What a test lets the user do goes in the steps sidebar, never in buttons inside the test: the stage
shows only the components under test, and the sidebar is where they're driven from. There are
several kinds of steps:

| Function | In the sidebar | What it's for |
| --- | --- | --- |
| `step(name) { }` | a button | an action: click this, show that dialog |
| `toggleStep(name, initial) { on -> }` | a checkbox | switch something on and off |
| `sliderStep(name, min, max, initial, step) { value -> }` | a slider | choose a number |
| `optionStep(name, options, initial) { option -> }` | a select | choose one of several values |
| `colorStep(name, initial, showAlpha) { color -> }` | a swatch opening a color picker | choose a color, opaque unless `showAlpha` |
| `waitStep(name, seconds)` | a pause | wait before the next step |
| `untilStep(name) { condition }` | a pause | wait until something is true |
| `stepLabel(name)` | a title | group the steps after it |

Toggles, sliders, options and colors call their callback with their initial value as soon as they're added,
so the test starts in the state the sidebar shows. Write the test so that this first call sets things
up, rather than setting them up twice.

```kotlin
test("Box") {
    val box = box { width = 100f.dip; height = 100f.dip }

    stepLabel("Appearance")
    toggleStep("Rounded") { box.radius = CornerRadius(if (it) 16f.dip else 0f) }
    sliderStep("Alpha", 0f, 1f, initialValue = 1f, format = UITestSliderStep.PercentFormat) { box.alpha = it }
    optionStep("Size", listOf(50f, 100f, 200f), initialValue = 100f) { box.width = it.dip; box.height = it.dip }
    colorStep("Color", Color4.White) { box.color = it.rgb }
}
```

### Running steps in sequence

**Run all** at the top of the sidebar runs the test's action steps one after another, in the order
they were added; a long press on a step runs the sequence from it. A step's bar fills as it runs.
Each step starts once the one before is done:

- an action, once the gestures it queued (see below) ended and the transforms it started stopped
  animating: at least 0.25 s, and at most 5 s while something keeps animating;
- a `waitStep`, once its time passed;
- an `untilStep`, once its condition is true. If it isn't after 10 s, the sequence gives up.

So write the steps of a test so that they make sense run one after another, as a short story:
"Open the menu", "Choose Hard", "Close the menu". The sequence pauses and speeds up with the stage's
clock, so the toolbar's speed select slows it down to watch it.

## Emulated input

A step acts on components as a person would: through presses, drags, keys and typing, never by
calling the component's functions (`checkbox.value = true`) or setting its state. That way the step
tests what the user does, hit testing and the component's own input handling included, and a bug
there shows up when the steps run.

The stage's `input` (a `UITestInput`) emulates it. Components are given **by reference**, never by
coordinates: where to press is taken from the component's bounds as the gesture starts, so the step
keeps working when the layout changes.

```kotlin
test("Checkbox") {
    lateinit var checkbox: Checkbox

    column {
        section("A checkbox") {
            checkbox = Checkbox().apply { onValueChange = { log("Checked: $it") } }.also { +it }
        }
    }

    step("Check") { if (!checkbox.value) input.click(checkbox) }
    step("Uncheck") { if (checkbox.value) input.click(checkbox) }
}
```

The gestures, all on `input`:

| Gesture | What it does |
| --- | --- |
| `click(component, at)` | presses and releases the component |
| `click(at) { find }` | the same on a component found as the click starts (one that doesn't exist yet) |
| `longPress(component, at, seconds)` | presses and holds |
| `drag(component, from, to, seconds)` | presses and drags, e.g. a slider's thumb or a scrollable list |
| `scroll(component, notches, at)` | turns the mouse wheel over the component |
| `press(key)` | presses and releases a key (`KeyboardEvent.Key`) |
| `type(text)` | types into the focused text input, a character at a time |
| `paste(text)` | pastes into the focused text input at once |
| `erase(count)` | deletes characters with backspace, all of them when `count` is null |
| `confirm()` | presses enter (the soft keyboard's action) on the focused text input |
| `wait(seconds)` | waits before the next gesture, e.g. for a menu to open |
| `waitUntil { condition }` | waits until something is true |

`at`, `from` and `to` are points in fractions of the component's size: `Anchor.Center` (the
default), `Anchor.TopLeft`, or any `Vec2(x, y)` with 0 to 1 inside it. A drag can go past 0 and 1, out
of the component.

**Gestures are queued.** A step calls them and returns at once; they then play one after another, at
a person's pace, on the stage's clock, and the sequence waits for them before the next step. This
also means a component a gesture needs may not exist yet when the step runs, such as an option of a
menu the click before opens. Find it as the gesture starts, with the `click { }` form:

```kotlin
step("Choose Hard") {
    input.click(select)                                   // opens the menu
    input.wait(0.3f)                                      // lets it open
    input.click { select.optionButton("hard") }           // found once the menu is there
}
```

**Finding components.** Keep a reference to what the test builds (`lateinit var`, a list) when you
can. For what's built elsewhere, a dialog's button or a scene's, `findComponent<T>(root) { predicate }`
searches a subtree:

```kotlin
step("Confirm") {
    input.click { findComponent<TextButton>(dialog) { it.text.toString() == "OK" } }
}
```

**Typing.** `type`, `paste`, `erase` and `confirm` act on the focused text input, so click it first.
Each character is checked as the platform checks real input, so a character the input doesn't
allow is rejected:

```kotlin
step("Type a name") {
    input.click(nameInput)
    input.erase()
    input.type("Ana")
    input.confirm()
}
```

**Failures.** A gesture fails when its component is hidden, detached or has no size, or when the
point it presses is covered by something else, and when a text input rejects what's typed. The
failure is logged ("Input failed: …") and the sequence stops, so a broken step is easy to notice.

### While input is emulated

The browser shows a **virtual pointer** where the emulated one is (it shrinks while pressing), and an
alert at the top of the stage: "Emulating input, yours is ignored", with a **Stop** button that
drops the gestures left and stops the sequence. Meanwhile:

- the user's presses, scrolls and hover on the stage are ignored, so they don't interfere with the
  steps;
- the rest of the browser keeps working: the toolbar, the tests list, the sidebar and the keyboard;
- the virtual pointer has a hover of its own, so the user's mouse keeps highlighting the browser
  while the emulated one hovers the stage.

## Tips

- One test per component or behavior, named as the user would look for it.
- Show every state side by side when it fits (each density, each variant) with `section`s, and leave
  steps for what changes over time.
- Prefer the sidebar's steps to buttons inside the test, and emulated input to calling functions.
- Make the steps of a test a sequence that can run on its own, from any state the steps before leave.
- Undo global changes in `onDispose`.
- Check a test with a screenshot: `--test '<path>' --screenshot build/x.png` on desktop, and its steps
  with `--run`: a step that fails logs "Input failed: …".
