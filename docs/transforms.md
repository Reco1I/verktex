# Transforms

Transforms are timed changes to a component's properties: scale, alpha, rotation, translation and
color. They're the one way to animate components, in two forms:

- **Running transforms** start relative to now (`fadeTo(…)`, `transformSequence { }`). Each runs once
  from the property's current value to a target and is then removed. They're for UI.
- **Kept transforms** are placed at an absolute time on the component's clock
  (`transformsAt(time) { }`). They're kept until cleared and the component's state is computed from
  the time alone, so seeking and going back in time work. They're for timelines on a clock that can
  jump, such as the hit objects of gameplay, their effects and storyboards. See
  [Kept transforms](#kept-transforms).

For animations that follow how the user interacts with a component (hover, press, disabled), use
[transitions](transitions.md), which are built on running transforms.

Sources:

- `shared/src/commonMain/kotlin/com/reco1l/verktex/ui/Transforms.kt`.
- `TransformsTest` and `KeptTransformsTest`
  (`shared/src/desktopTest/.../ui/`) cover the behavior described here.

## Quick start

```kotlin
// Grow and fade in over 0.3 seconds, at the same time.
box.scaleTo(1.2f, 0.3f, Easing.OutBack)
box.fadeIn(0.3f)

// One after another.
box.transformSequence {
    scaleTo(1.5f, 0.3f, Easing.OutBack)
    then()
    scaleTo(1f, 0.3f, Easing.OutQuad)
}

// Do something when it ends.
toast.fadeOut(0.2f).after { it.removeSelf() }
```

## Functions

Every function is an extension of `Component`. Durations are in seconds. A duration of 0, the
default, sets the value on the next update.

| Function                      | Animates                                                            |
|-------------------------------|---------------------------------------------------------------------|
| `scaleTo(value)`              | `scaleX` and `scaleY`, together.                                    |
| `fadeTo(value)`               | `alpha`.                                                            |
| `fadeIn()` / `fadeOut()`      | `alpha` to 1 / 0.                                                   |
| `translateTo(x, y)`           | `translationX` and `translationY`, in pixels.                       |
| `translateToX(value)`         | `translationX`, in pixels.                                          |
| `moveTo(x, y)`                | `x` and `y`, the actual position, in pixels.                        |
| `moveToX(value)`              | `x`, in pixels.                                                     |
| `widthTo(value)`              | `width`, in pixels.                                                 |
| `heightTo(value)`             | `height`, in pixels.                                                |
| `rotateTo(degrees)`           | `rotationZ`.                                                        |
| `colorTo(color)`              | The RGB channels of `color`. Its alpha is left to `fadeTo`.         |
| `backgroundColorTo(color)`    | The color of `background`, its alpha included.                      |
| `delay(duration)`             | Nothing. Use it to run code later, with `after`.                    |

All of them take an optional `easing` as their third (or fourth) argument, `Easing.None` (linear) by
default. `Easing` has the usual families, each with `In`, `Out` and `InOut` variants: `Quad`,
`Cubic`, `Quart`, `Quint`, `Sine`, `Expo`, `Circ`, `Elastic`, `Back` and `Bounce`. There are also
`OutElasticHalf` and `OutElasticQuarter`. `Easing` is a functional interface, so
`Easing { x -> x * x }` defines a custom easing.

Each function returns the `Transform`, which can be chained with:

- `after { component -> … }` to call back when it ends;
- `eased(easing)` to change its easing;
- `then()` to start a sequence that begins when it ends, e.g.
  `box.fadeIn(0.2f).then().scaleTo(1.1f, 0.2f)`.

Translation is given in pixels and is set as `translationX = value.px`. A translation the component
had in another unit, such as a percentage of its size, is resolved to pixels when the transform
starts. The same goes for a position or a size.

`translateTo` offsets what is drawn without a layout, `moveTo`, `widthTo` and `heightTo` change the layout: prefer
`translateTo` for an effect that comes back to where the component is, and `moveTo` to leave it somewhere else, e.g. in
code that then reads `position`.

## Sequences

`transformSequence(delay = 0f) { … }` groups transforms on one component. Inside the block:

- **Transforms added one after another run at the same time**, starting at the sequence's cursor.
- `then()` moves the cursor to the end of the transforms that end last, so the next ones wait for
  all of them. `then(delay)` moves it `delay` seconds after that end.
- `delay(duration)` moves the cursor later by `duration`, from where it is.
- `at(time)` moves the cursor to an absolute time, starts a new chain for `then` and `after`, and
  makes the sequence add kept transforms from then on.
- `fromStart()` moves the cursor back to where the sequence started (`startTime`) and starts a new chain,
  keeping the kind of transforms it adds: a chain alongside the first one, e.g. a scale running while a
  fade in, hold and fade out play one after another.
- `after { … }` calls back when the transforms added so far (since the last `at`) have ended. On an
  empty sequence, it calls back on the next update.

Besides the functions above, a sequence has `scaleXTo`/`scaleYTo`, `translateToY`, `moveToY`, `colorTo(r, g, b)`,
`animate`/`animateColor`, and `fadeInFrom(from)`, which fades in from `from` whatever the alpha was.

```kotlin
target.transformSequence(delay = 0.5f) {
    translateToX(-100f, 0.3f, Easing.OutQuad)
    then()
    translateToX(100f, 0.6f, Easing.InOutQuad)
    then()
    translateToX(0f, 0.3f, Easing.InQuad)
    after { log("Back in place") }
}
```

The `delay` argument of `transformSequence` starts the whole sequence later. A negative delay starts
it in the past, as if it had already been running for that long.

## How they run

Each component keeps its transforms in a `TransformTracker`, created with the first one. They
advance in `Component.update`, before `onUpdate`:

- **A transform takes its start value when it starts**, not when it's created. A delayed `fadeTo`
  starts from the alpha the component has once its delay ends.
- **The latest transform to start on a property replaces the others.** Starting a `scaleTo` while
  another is running takes over smoothly from the current value, and the older one is removed
  without calling its callback.
- **A finished transform is removed**, then its `after` callback is called. Callbacks can add or
  clear transforms.
- `clearTransforms()` stops all of them where they are, running and kept, without calling their
  callbacks.
- `finishTransforms()` brings the running ones to their end at once, in the order they end: each sets
  its end value and calls its callback, and the transforms the callbacks add are finished too. Kept
  ones are left to the time.
- `isAnimating` is true while a running transform is left, or a kept one hasn't ended.

### Time

By default transforms follow the engine's frame time: each update adds the frame's elapsed time.
That count restarts at 0 whenever the component has no transforms left.

When the component or one of its ancestors has a clock (`Component.timing.source`, see `timing.active`),
transforms use that clock's time instead. They then pause when it pauses and follow its rate.
Running transforms don't rewind, though: going back before one's start only holds it, and doesn't
restore the earlier value. For animations that must follow a clock both ways, use
[kept transforms](#kept-transforms). `transformTime` is the time transforms are placed at.

`ignoreUpdate = true` freezes a component and its children, including their transforms.

### Things that override transforms

Transforms set properties during the update, so anything that sets the same property later in the
frame wins:

- the component's `onUpdate`, such as `Button` easing its scale while pressed;
- its kept transforms, which apply after running ones;
- code that sets the property directly every frame.

Give each property one owner.

## Kept transforms

A transform placed at an absolute time is kept: it stays after it ends, until the transforms are
cleared, and the component's state is computed from the time alone. The result doesn't depend on
the frames played before, and seeking or going back in time just works.

```kotlin
// Times are in seconds on the clock of the component, e.g. the gameplay clock.
circle.timing.source = gameplayClock

circle.transformsAt(hitTime - preempt) { fadeIn(fadeInDuration) }
circle.transformsAt(hitTime) {
    fadeOut(0.2f)
    scaleTo(1.5f, 0.2f, Easing.OutQuad)
}
```

| Function                    | Starts the kept transforms at                               |
|-----------------------------|-------------------------------------------------------------|
| `transformsAt(time) { … }`  | `time`.                                                     |
| `transformsNow { … }`       | The current time of the component's clock (`transformTime`). |
| `at(time)` in any sequence  | `time`, and the sequence keeps what it adds from then on.   |

On each update, for each property:

- **Each kept transform starts from where the previous kept one on the same property ends**, in the
  order they were added, or from the property's value when it's added if it's the first. Add those
  of a property in chronological order. `fadeInFrom(from)` starts from `from` instead.
- **The latest added that has started sets the value.** It interpolates from its start to its end
  value, and once it ends holds its end value. A reaction added later, at an earlier time (e.g. a
  hit before an object's scheduled fade out), takes over from then on.
- **Before its first kept transform starts, a property is held at the value it starts from.** E.g.
  `fadeInFrom(0f)` at a future time makes the component transparent until then.
- **Properties without kept transforms are left alone**, and kept transforms apply after running
  ones, so a property with kept transforms ignores running ones. Give each property one owner.
- `after { }` callbacks of kept transforms are called once, the first time the time passes them, not
  again when the time goes back and passes them again.

### Fixed starts and loops

Two modifiers of a sequence change the transform added last, kept or running:

- `from(x)`, `from(x, y)` (the second value of a `scaleTo` or a `translateTo`), `from(color)` (a `colorTo`'s
  `Color3` or an `animateColor`'s `Color4`) make it start from the value given instead of where the
  previous kept transform on its property ends, as `fadeInFrom` does for alpha. The property is held at
  that value before it starts if it's the first. Timelines that give each step both its values, such as
  osu! storyboard commands, use it.
- `loop(iterations, period)` plays it `iterations` times, starting again every `period` seconds from its
  start (osu!framework's `Loop`, whose pause is `period` minus the duration). Between two iterations it
  holds its end value, and it ends once the last iteration does: `then()`, `after { }`,
  `transformsEndTime()` and `isAnimating` follow that end. A loop is a single transform whatever the
  number of iterations, and seeking into any of them works.
- While a component has a looped kept transform, which transform sets a property is the one whose
  iteration playing started last (the latest added among those starting together), as osu!framework
  decides, rather than the latest added: loops of several transforms on a property (out, then back)
  take turns. Without loops the rule above stays.

```kotlin
// Pulses three times, at 10, 14 and 18 seconds, from half its size each time.
sprite.transformsAt(10f) { scaleTo(1f, 1f, Easing.OutQuad).from(0.5f).loop(3, 4f) }
```

Clearing and reusing:

- `clearTransforms()` removes them and pools them, so a pooled component (e.g. a hit object's piece)
  gets new ones without allocating. Set the properties' starting values before adding again.
- A `TransitionSlot` can hold kept transforms too: running it again cancels those it added, and the
  next kept transforms start from where the remaining ones end.
- `transformsEndTime()` is when the last transform of a component ends, and
  `latestTransformEndTime()` the same for a component and its descendants, e.g. to end the lifetime
  of a hit object once everything its pieces play has ended, as osu!lazer's `LatestTransformEndTime`.
- `resetAnimatedState()` clears them and gives back the defaults of what they change (alpha, color,
  scale, rotation and translation), for a pooled component before it's used again. Its descendants
  are left as they are.

### Transitions keyed by a state

[Transitions](transitions.md) play a block of transforms per state, as running transforms or, with
`play(component, state, time)`, as kept ones at a time, e.g. the judgement of a hit object keyed by its
result. See [Running or kept](transitions.md#running-or-kept).

### Testing

Give the component a `ManualClock`, set its time, and update the component with a `FramedClock`
over it, as `KeptTransformsTest` does:

```kotlin
val time = ManualClock()
val frames = FramedClock(time, false)
component.timing.source = time

fun seek(to: Float) {
    time.time = to
    frames.processFrame()
    component.update(frames)
}
```

## Choosing between running transforms, kept transforms and transitions

|                    | Running transforms               | Kept transforms                          | Transitions                  |
|--------------------|----------------------------------|------------------------------------------|------------------------------|
| For                | UI animations                    | Timelines tied to a clock, e.g. gameplay | Reactions to a state         |
| Created with       | `fadeTo(…)`, `transformSequence` | `transformsAt`, `transformsNow`, `at`    | `stateTransitions`, `transitions { }`, `transitionState` |
| Start value        | The current value when it starts | The previous kept one's end value        | As the kind they're played as |
| Going back in time | Not supported                    | Supported, the state depends on the time | Supported when played at a time (`play`) |
| When finished      | Removed                          | Kept until cleared                       | As the kind they're played as |
| Times              | Relative to now                  | Absolute, on the component's clock       | The state change, or the time given to `play` |
