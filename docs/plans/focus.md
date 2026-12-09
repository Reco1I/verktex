# Focus and keyboard navigation

## Where it is

One component at a time holds the focus (`Verktex.focusedComponent`), an `IFocusable`
(`ui/IFocusable.kt`), kept by the engine's `FocusManager` (`ui/FocusManager.kt`):

- `focus(reason)` / `blur()` (or `Verktex.requestFocus` / `clearFocus`) move it. The focused component changes
  before the callbacks run, so `onFocusLost` sees that the component isn't focused anymore. A callback that
  moves the focus again wins over the change that called it.
- A press outside of the focused component takes the focus away, unless the press lands on another focusable
  component that takes it when released (`Verktex.onFocusablePressed`, then `requestFocus` on release, or
  `onFocusablePressEnded` when the press ends otherwise). This way the soft keyboard isn't hidden only to
  show again.
- On each update, and as scenes change, a focused component that was detached, hidden (it or an ancestor), left
  in a covered scene, or can't be focused anymore (`canFocus`) loses the focus.
- Keys go first to the focused component (`IFocusable.onFocusedKeyEvent`) and only then to the tree. The text
  inputs' own keys (typing, backspace, enter) still come from the platform's text input
  (`GameHost.attachTextInput`).

Only `TextInput` is focusable so far.

## What's left: keyboard navigation

1. **Bubbling and Escape.** A key the focused component doesn't consume goes to its focusable ancestors
   before the broadcast. Escape on a focused component blurs it (consumed), so only an unfocused Escape goes
   back.
2. **Traversal.** `FocusManager.moveFocus(forward)` on an unconsumed Tab / Shift+Tab walks the active scope's
   subtree in tree order (visible children, depth first), stopping at components with
   `acceptsKeyboardFocus`, with an optional `focusOrder` overriding the order. Arrow keys inside composite
   controls belong to the control (`onFocusedKeyEvent`).
3. **Focus-visible state.** Add `InteractionState.Focused` (Pressed > Focused > Hovered > Idle), set only when the
   focus came from the keyboard (`FocusReason.Keyboard`), with `transitions { focused { … } }` falling back to
   hovered, so `StateHighlight` and `defaultTransitions` show it without code in each control.
4. **Scopes.** A `FocusScope` marker (`Scene`, `Modal`, `Dropdown`): the scope is the topmost visible overlay
   that is a scope, else the current scene, and Tab stays inside it. When a scope closes, focus goes back to the
   component focused before it opened (a stack in `FocusManager`). An overlay opened from the focused
   component (a `Dropdown` from its trigger) keeps the focus while it's open.
5. **Controls**, each made `IFocusable` with `onFocusedKeyEvent`:
   - `ClickableContainer` / `Button` (Enter or Space clicks).
   - `Checkbox` (Space toggles).
   - `SeekBar` (←/→ step, Home/End).
   - `Select`, `TabSelector`, `Dropdown` (arrows move, Enter picks).
   - `ColorPicker`'s fields.
   - `FormControl`s give the focus to their `control`.

   After that, the game's components.
6. **UI tests.** A `Verktex/Focus` test with inputs, buttons and a modal, whose steps click an input, click
   outside, Tab through, press Escape, and open and close the modal, through `UITestInput.press`.
