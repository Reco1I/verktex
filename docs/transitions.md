# Transitions

The Transitions API lets a component animate as its state changes. A component declares a block of
transforms for each state, and the matching block plays when the state changes. The state can be the
interaction state the engine tracks (idle, hovered, pressed and disabled), a state of the component's own of
any type (expanded, the selected tab…), or a result played at a time on a clock that can jump (a hit
object's judgement). It's built on [transforms](transforms.md): a block is a `TransformSequence`
(`scaleTo`, `fadeTo`, `rotateTo`, `translateTo`, `colorTo`, `then`, `delay`…), played as running transforms,
relative to now, or as kept transforms, at an absolute time, see [Running or kept](#running-or-kept). Hover
is described below.

Sources:

- `ui/StateTransitions.kt` defines `StateTransitions<S>`, transitions keyed by a state of any type, played
  running or kept, and `TransitionState<S>`, a component's state of its own that plays them, see
  [Custom states](#custom-states).
- `ui/InteractionState.kt` defines `InteractionState`, `InteractionTransitions` and the `transitions { }` builder.
- `ui/Interactive.kt` defines `Interactive`, the components with an interaction state, and their
  `InteractionController` (`interaction`): hover, transitions and state callbacks.
- `ui/HoverTracker.kt` and `input/InputEvent.kt` (`HoverEvent`) resolve which components are hovered.
- `HoverTest` and `StateTransitionsTest` (`shared/src/desktopTest/`) cover the behavior described here. The "Verktex/Hover and
  transitions" UI test shows it on screen.

## Quick start

```kotlin
textButton {
    text = "Play"
    transitions {
        idle { scaleTo(1f, 0.15f, Easing.OutQuad) }
        hovered { scaleTo(1.08f, 0.15f, Easing.OutQuad) }
        pressed { scaleTo(0.94f, 0.08f, Easing.OutQuad) }
        disabled { fadeTo(0.3f, 0.2f) }
    }
}
```

Any `Interactive` component can have transitions, not only buttons: clickables
(`ClickableContainer`, and so `Button`), controls (`Control`) and form controls (`FormControl`).
A container reacting to hover is a `clickableContainer`:

```kotlin
clickableContainer {
    background = Background.Color(Color4.Pink400)
    transitions {
        idle { rotateTo(0f, 0.3f, Easing.OutBack); colorTo(Color4.White, 0.2f) }
        hovered { rotateTo(8f, 0.3f, Easing.OutBack); colorTo(Color4(0.7f, 0.7f, 1f), 0.2f) }
    }
}
```

Each block is a `TransformSequence` of the component, so `scaleTo(…)` animates the component itself.
Transforms added one after another start together; `then()` and `delay(…)` make the next ones wait, and
`fromStart()` goes back to the start of the block. Durations are in seconds, as with any transform.

## Interaction states

`Interactive.interactionState` gives the current state. When a component reports several states at
once, the higher one in this table wins:

| State      | When                                                                                   |
|------------|----------------------------------------------------------------------------------------|
| `Disabled` | `Button.isEnabled` or `FormControl.isEnabled` is false.                              |
| `Pressed`  | A `ClickableContainer` is pressed (`isPressed`), or a `Checkbox` or `Slider` is. |
| `Hovered`  | `interaction.isHovered`: a mouse is over the component, see [Hover](#hover).          |
| `Idle`     | None of the above.                                                                     |

Components that don't take presses are only ever idle or hovered.

A custom component can report its own state by overriding the property, and should keep the
priorities of the table:

```kotlin
override val interactionState
    get() = if (isLoading) InteractionState.Disabled else super.interactionState
```

## Declaring transitions

`transitions { }` creates an `InteractionTransitions` and sets it as the component's `interaction.transitions`.
It replaces any transitions set before. Inside it:

- `idle { }`, `hovered { }`, `pressed { }` and `disabled { }` set the block for one state.
- `on(state) { … }` sets a block when the state is a variable, `on(a, b) { … }` the same block for several.
- `otherwise { }` sets the block of the states left without one.

A state without a block runs the block of a related state:

- `Pressed` runs `hovered`, or `idle` when there's no `hovered` block. A touch never hovers, but a
  press still shows the hover feedback.
- `Hovered` and `Disabled` run `idle`.
- Without those, the `otherwise` block runs.

`interactionTransitions { }` creates one without setting it, to share between components (e.g. in a
companion object). `interaction.transitions` takes any `StateTransitions<InteractionState>`: one made with
`stateTransitions { }` has only the `otherwise` fallback.

With only an `idle` and a `hovered` block, the component reacts to hover, and keeps the hovered look
while pressed.

Setting `interaction.transitions = null` removes them. Transforms already running finish.

### `onStateChange`

`interaction.onStateChange: ((InteractionState) -> Unit)?` is called on every state change, after the
transitions ran. Use it for reactions that aren't transforms, such as swapping an icon, playing a
sound or logging. It works with or without `transitions`.

## How they run

The state is checked in `Component.update` of `Interactive` components (`InteractionController.update`),
before the transforms advance. It's polled, so every
source of state works without notifying anything: presses, `isEnabled`, hover, and overrides of
`interactionState`. The check is skipped on components with neither `transitions` nor
`onStateChange`.

When the state differs from the last one:

1. The transforms started by the previous state's block that are still running are cancelled. They
   keep the values they reached, and their `after { }` callbacks aren't called.
2. The block of the new state runs. Each transform starts from the property's current value, so an
   interrupted transition continues smoothly from where it was.
3. `onStateChange` is called.

The first update after `transitions` or `onStateChange` is set runs the block of the current state,
even if that state is `Idle`. That way a button that starts disabled looks disabled right away.
Give it durations of 0 to apply the look without animating.

### What is cancelled, and what isn't

Only the transforms the block added to the component itself are tracked, through
`TransformTracker.recordAdded`. Therefore:

- **Other transforms on the component keep running**, e.g. a `fadeIn` when the component is shown.
  They can still conflict with a transition on the same property: transforms apply in the order they
  were added, so the most recent one sets the property each frame.
- **Transforms on other components aren't tracked.** A block that animates a child (`icon.scaleTo(…)`)
  must set that property in every state's block, or the child keeps its last value.
- Steps of the block that haven't started yet (after a `then()` or a `delay`) are cancelled too.
- A block's receiver is the sequence, not the component: it can't clear the component's transforms.

### Built-in feedback

`Button` eases its own scale while pressed and fades to half alpha while disabled. **With
`transitions` set, it stops doing both**, so the declared transitions replace them rather than fight
them. A button with `transitions` that should still fade when disabled needs a `disabled` block.

### Highlight

Controls highlight by default while hovered or pressed: `Button` (and so text buttons, icon
buttons, the buttons of `Select`, `TabSelector` and `Dropdown`), `Checkbox`, `Slider`
and `TextInput`. The highlight is a `StateHighlight` (`ui/StateHighlight.kt`): a translucent layer
in the component's shape, drawn over its background and under its content
(`Component.drawOverBackground`). Buttons draw it in their content color, which is dark on solid
buttons and the accent on the others. The other controls draw it in the accent.

- It follows `interactionState`: hidden when idle or disabled, `hoveredAlpha` when hovered, and
  `pressedAlpha` when pressed. It eases between them in about `duration` seconds. These values come
  from the theme's `highlightStyle` (`Theme.HighlightStyle`).
- Touches show it while pressing, since a press doesn't need hover.
- It isn't a transform, so `transitions` don't replace it. Turn it off on a component with
  `highlight.isEnabled = false`.
- A disabled `FormControl` takes the hover itself, so its control doesn't highlight.

Things that set properties every frame override transitions on the same property. This applies to
`onUpdate` easing like the button's, and to [kept transforms](transforms.md#kept-transforms), which apply
after running ones. Don't combine them on the same property.

## Custom states

`InteractionState` is the state the engine tracks for every interactive component. A component's own
states (expanded or collapsed, the selected tab, loading…) have transitions of their own, keyed by a value
of any type, through a `TransitionState<S>`:

```kotlin
enum class Status { Online, Away, Offline }

val status = indicator.transitionState(initial = Status.Online) {
    on(Status.Online) { colorTo(Colors.Green, 0.2f).fadeTo(1f, 0.2f) }
    on(Status.Away) { colorTo(Colors.Yellow, 0.2f) }
    otherwise { fadeTo(0.4f, 0.2f) }
}

status.value = Status.Away
```

- `on(state) { … }` sets the block of a state (`on(a, b) { … }` of several), and `otherwise { … }` the one
  of every state without its own. A state with neither cancels what the previous block started and runs nothing.
- Setting `value` to another state runs as an interaction state change does (see [How they run](#how-they-run)):
  what the previous block started and is still running is cancelled, keeping its values, and the new block's
  transforms start from the current ones. Setting the same value does nothing.
- The initial state plays nothing: the component should start with its look.
- `follow(bindable)` takes a `Bindable`'s value as the state, now and on each of its changes, until the
  component is detached (through its `bindings`).
- `play(state, time)` plays the state's block as kept transforms instead, see below.
- The transitions are a `StateTransitions<S>` (`stateTransitions { }`), which keeps no state: one instance
  can be shared by every component, with `transitionState(initial, transitions)`.

Unlike the interaction state, a `TransitionState` isn't polled: it only plays when its value is set. It's a
`TransitionSlot` that knows its blocks; an animation that isn't a choice between states (a thumb growing
while dragged and bouncing back) can still use a `transitionSlot()` directly.

## Running or kept

The same `StateTransitions` play either kind of [transform](transforms.md#how-they-run):

| | Running | Kept |
|-|-|-|
| Played with | `transitions.run(component, state)`, `TransitionState.value`, the interaction state | `transitions.play(component, state, time)`, `TransitionState.play(state, time)` |
| Starts | Now | At `time`, on the component's clock |
| The previous state's transforms | Cancelled by a `TransitionState` or the interaction controller (`run` alone cancels nothing) | Kept: seeking back before `time` shows the earlier state again |
| For | UI | A clock that can jump, such as gameplay's |

Kept transitions are how gameplay reacts to a result, e.g. a judgement keyed by the hit result:

```kotlin
private val judgement = stateTransitions<HitResult> {
    on(HitResult.Miss) {
        fadeInFrom(0f, 0.15f).then(0.5f).fadeOut(0.2f)
        fromStart().translateToY(40f, 0.85f, Easing.InQuad)
    }
    on(HitResult.SliderPoint) {}
    otherwise { scaleTo(1.4f, 0.1f).then().scaleTo(1f, 0.1f).delay(0.6f).fadeOut(0.2f) }
}

val endTime = judgement.play(piece, result, hitTime)
```

- `play` returns the time the component's transforms end at (`transformsEndTime()`), or `time` when the
  state has no block, to extend a lifetime with. `run` returns whether the state had a block.
- Nothing is polled: playing is an event at a time. Clear the component's transforms to play it anew.
- `fromStart()` goes back to the time the block started at keeping the kind of transforms the sequence adds,
  where `at(time)` would make a running block add kept ones. `startTime` is that time.
- A reaction that changes several components, or the tree (a hit object's pieces, removed as it's judged),
  isn't a block of one component: write it as code keyed by the state, placing each piece's transforms with
  `transformsAt(time)`, as the game's hit objects do in their `playState`.

## Hover

Hover comes from a pointer that isn't pressing, i.e. a mouse cursor. Touches never hover.

### Which components are hovered

Hover follows the browser's `:hover`, among `Interactive` components. The topmost **hoverable**
component under the cursor is hovered, and so is every interactive ancestor that contains it. Siblings underneath aren't hovered.

1. The engine dispatches a `HoverEvent` once per update, at the last cursor position. It goes
   through the same roots as other input, in the same order: the diagnostics, then the overlays,
   then the scene.
2. As with a press, containers pass it only to the children under the cursor, topmost first.
3. The first hoverable component claims it, after its children had their chance (`claimHover`).
4. A component that consumes it without claiming it blocks the hover below and hovers nothing. Such
   components:
   - a shown `Modal`, within its bounds;
   - the menu of an expanded `Dropdown`;
   - a `Container` that `isInterceptingInput`, as clickables are by default.

Only `Interactive` components are hoverable, and `isHoverable` is true for:

- clickables (`ClickableContainer` and so `Button`) and controls (`Control`);
- other interactive components (`FormControl`) with `onHoverEnter`, `onHoverExit`, `onStateChange` or
  `transitions` on their `interaction`.

Other components, such as a decorative box drawn over a button, don't take the hover. The button
under them is still hovered.

Disabled buttons and form controls are still hovered, so `interaction.isHovered` is true, but their
`interactionState` is `Disabled`.

Hover is resolved every frame, not only when the cursor moves. Content that scrolls or animates
under a still cursor updates the hover. A component removed from the tree stops being hovered on the
next frame. Hit testing uses the layout of the previous frame, so a change shows up one frame later.

### Hover API

On the `interaction` of every `Interactive` component:

- `isHovered`: whether it's hovered. Set by the engine only.
- `onHoverEnter` and `onHoverExit`: callbacks, called once per enter and per exit.

And on `Interactive` itself, `isHoverable`, to make a custom component hoverable (or not). A custom
component becomes interactive by implementing it with `override val interaction = InteractionController(this)`.

On enter, components are hovered from the outermost to the innermost. On exit, from the innermost to
the outermost.

A component that overrides `onInputEvent` and doesn't call `super` for events it doesn't handle
should call `claimHover(event)` once its children didn't consume the event. Otherwise it can't be
hovered. `Container` and the `Component` base already do this, for interactive components.

### Hosts

Hosts give the cursor position in window pixels with `Input.dispatchHover(x, y)`, and call
`Input.dispatchHoverExit()` when there's no cursor anymore:

- **Desktop** (`DesktopGameHost`): every cursor move hovers, with or without a button held. Leaving
  the window (`glfwSetCursorEnterCallback`) exits.
- **Android** (`AndroidGameHost`): `ACTION_HOVER_ENTER` and `ACTION_HOVER_MOVE` hover, and
  `ACTION_HOVER_EXIT` exits. These come through `onGenericMotionEvent`, from a mouse or a stylus.
  Android sends a hover exit when a mouse button goes down, so touch events from
  `InputDevice.SOURCE_MOUSE` keep hovering while it's held.

A single pointer hovers: the engine keeps one position.

## Testing

`HoverTracker` is internal and can be used without a started engine. `tracker.resolve(x, y, listOf(root))`
hovers what is under the point in `root`, and `tracker.clear()` hovers nothing. Update, measure and lay
out the tree with a fixed clock between steps, as `HoverTest` and `MouseInputTest` do. Components
with sizes in density independent pixels (such as `Button`'s themed padding) need the platform,
which unit tests don't attach. Give them pixel sizes, e.g. `padding = Padding.Zero`.
