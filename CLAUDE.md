# CLAUDE.md

Guidance for working on Verktex, a Kotlin Multiplatform game engine. It is its own Gradle build:
applications include it (`includeBuild`) and depend on `com.reco1l.verktex:<module>`, see
`docs/extraction.md`.

## Build Commands

```bash
# Everything
./gradlew build

# Tests
./gradlew :shared:desktopTest :shared:testAndroidHostTest

# The native audio core's tests (CMake and a C++17 compiler)
cmake -S natives/audio -B build/audio -DVERKTEX_AUDIO_TESTS=ON && cmake --build build/audio && ctest --test-dir build/audio

# The UI test browser on desktop; --test opens a test, --screenshot saves a frame and exits, --run runs its steps
# and exits once they ran (--rate 4 plays them four times faster), --anti-aliasing MSAA4x smooths edges
./gradlew :desktopApp:run --args="--test 'Verktex/Text' --screenshot build/text.png"

# The UI test browser on the web (?test=Verktex/Text opens a test)
./gradlew :webApp:wasmJsBrowserDevelopmentRun
```

Requires **Java 17**, and for the Android target the **Android NDK 22.1.7171670** and the **android-36.1**
SDK platform, with `sdk.dir` in `local.properties` or `ANDROID_HOME`. From an application that
includes this build the same tasks are `:verktex:<project>:<task>`. The Android host tests
(Robolectric, which can't read the class files of newer JDKs) run on a Java 17 toolchain whatever
JDK runs Gradle, downloaded by the foojay resolver when the machine lacks one.

## Modules

- `:shared` (`shared/`): the engine, one Kotlin Multiplatform module with an `android`, a
  `desktop` and a `wasmJs` target, which applications depend on as `com.reco1l.verktex:shared`. Its source sets:
  - `commonMain`: everything platform independent: rendering, audio, input, clocks (`time/`), the UI
    components (`Component`, `Container`, `Scene`, `Sprite`…), settings, localization and
    networking.
  - `jvmMain`: what Android and desktop share because both run on a JVM (`ThreadLoopWorker`, the
    actual `PixelBuffer`, the HTTP engine, the Vulkan backend's Kotlin side in `vulkan/`, and
    `FFmpegVideoDecoder`, over FFmpeg's libraries through JNA, in `video/ffmpeg/`).
  - `androidMain`: the Android platform (`com/reco1l/verktex/android/`): the graphics backends
    (OpenGL ES 2 and 3, Vulkan), the audio backends: BASS (`com.un4seen.bass`, in Java, and its
    natives in `jniLibs/`) and Oboe (`android/oboe/`, see `docs/plans/audio-backends.md`), and video:
    ExoPlayer, in hardware, falling back to FFmpeg for what it can't play (`FallbackVideoDecoder`), with
    FFmpeg's libraries prebuilt in `natives/android/ffmpeg/`.
  - `desktopMain`: the desktop platform: OpenGL 3.3 through LWJGL (or the experimental Vulkan
    backend, `desktop/vulkan/`), BASS through JNA and FFmpeg video (its libraries downloaded by `prepareFFmpeg`), see `docs/desktop-platform.md`.
  - `wasmJsMain`: the web platform (`com/reco1l/verktex/web/`): WebGL 2, Web Audio, the browser's
    single thread, assets fetched when the page starts and files in memory, see `docs/web-platform.md`.
  - `desktopTest` (the common and desktop tests) and `androidHostTest` (Robolectric).
  - `assets/`: the built-in shaders and fonts, a plain folder each platform packages.
- `:androidApp`, `:desktopApp` and `:webApp`: the applications, with only their entry points: the
  browsers of the engine's own UI tests (`VerktexUITestActivity`, `VerktexUITestsMain`). The layout follows
  https://kotlinlang.org/docs/multiplatform/multiplatform-project-recommended-structure.html.
- `:natives:android` (`natives/android/`): what the Android platform needs from the NDK, which the Kotlin Multiplatform
  Android plugin can't build: the native library of the Vulkan backend (its sources are shared with
  desktop in `natives/vulkan/`, see `docs/plans/vulkan-backend.md`), the one of the Oboe audio backend
  (the native audio core of `natives/audio/` and Oboe, built from source), and the Vulkan validation
  layer of debug builds. FFmpeg's libraries are prebuilt and committed in `natives/android/ffmpeg/`
  (rebuilt with its `build.sh`, see its README).
- `:natives:desktop` (`natives/desktop/`): its desktop counterpart, a plain JVM module whose resources are the Vulkan
  backend's library, built from `natives/vulkan/` with CMake (Linux x64 so far, skipped without the
  tools).
- The Vulkan library of both compiles shaders to SPIR-V at runtime with glslang
  (`natives/vulkan/vk_shader_compiler.cpp`, `natives/vulkan/glslang.cmake`, built from source at the
  tag `glslang` of `gradle/libs.versions.toml`): `VKShader` translates each stage with
  `GLSL450VulkanTranslator` (`commonMain/.../shaders/`, with `ShaderImports`), which gives its uniform
  layout, and compiles the translation (`VKNative.compileShader`), keeping the SPIR-V in the cache
  directory (`VKShaderCache`, by the hash of the translation, per glslang version). The driver's pipeline
  cache is kept there too (`VKPipelineCache`: loaded as the renderer starts, saved a while after
  pipelines are created and before the context is destroyed). Nothing about shaders runs in the
  build; `BuiltInShadersVulkanTest` compiles every built-in one. Building the natives needs git and
  Python 3 (glslang's build).

## Conventions

- Verktex never depends on an application, in code or in its build: no paths outside this folder.
- `commonMain` never depends on Android or the JVM (including `org.json`). What differs per
  platform is expected there and actual in each target's source set: `Platform` is an
  `expect object`, which `AndroidGameHost`, `DesktopGameHost` and `WebGameHost` attach themselves to
  (`Platform.attach`). Nothing in it may block waiting for another thread: on the web there is one. Everything else comes from multiplatform libraries.
- Interfaces are kept where a platform has several implementations or tests replace them:
  `Renderer`, `AudioDriver`, `VideoDecoder`, `Logger.Implementation`.
- The audio driver (`Verktex.audio`) opens audio files (`createSampleSource`, `createStreamSource`) and reads how loud one is along its time (`readWaveform`, null where the platform can't, as the web),
  not `Provider`: the backend is `VerktexSettings.AudioBackend`, read when the engine starts.
- The desktop target compiles against the API of Java 11 (`-Xjdk-release=11`): `PixelBuffer` is
  expected abstract, as `java.nio.ByteBuffer` is on Android and up to Java 16.
- API only the platform sources should use is public under `@VerktexPlatformApi`.
- `Verktex.pause()` (the application in the background) stops drawing but not updating: the update worker goes on at
  30 Hz (`LoopWorker.minimumInterval`) and `Verktex.isActive` goes false on the update thread, for what shouldn't go
  on unseen to pause itself, as osu!framework's `IsActive`.
- Engine-wide behavior an application chooses (e.g. a right click as a long press, the distance of a
  wheel notch) is a `VerktexOptions` field: the host gives them (`GameHost.options`) and
  `Verktex.initialize` keeps them in `Verktex.options`. User preferences are `VerktexSettings` instead.
- An application made for a fixed resolution gives a `ResolutionPolicy` as `Verktex.resolutionPolicy` (or
  `VerktexOptions.resolutionPolicy`): `Fit` (with bars), `Fill` (cut), `FixedWidth` or `FixedHeight`; `Window`, the
  default, is the window's own. The scenes of the stack, the overlays and the diagnostics are laid out in it and
  drawn scaled to the window (`RootSpace`, applied by `Scene.layoutInWindow` and the roots' transformation), with the
  window's safe area taken into it. The policy also says what a dip is worth (`pixelsPerDip`), so neither the
  display's density nor `Platform.resolutionScale` change the layout of a fixed one. The background stays in window
  pixels, as does a scene with `followsResolutionPolicy` off. Input needs nothing: components take window points into
  their space through their transformations.
- Input from a platform's own thread is queued (`Input.enqueuePointerEvent`, `enqueueKeyboardEvent`,
  `enqueueScrollEvent`) and dispatched in order by the update worker at the start of each update
  (`Input.dispatchPendingEvents`), as osu!framework does: the platform's thread never waits for the
  component tree the update and draw workers hold. The platform tells its system a queued event was
  consumed, and gives what the system would have done with one nothing consumes as its `onUnconsumed`,
  run then (Android's back press finishing the activity: `AndroidGameHost.unconsumedKeyAction`). The
  `Input.dispatch*Event` functions dispatch right away: the web's single thread and the UI tests use them.
- Hover (`interaction.isHovered`) follows a mouse, never touches: hosts give its position
  (`Input.dispatchHover`), and each update a `HoverEvent` hit-tested like a press finds the topmost
  `isHoverable` component, which is hovered with its interactive ancestors. Components that block
  presses block it too. Only `Interactive` components (`ui/Interactive.kt`: clickables, controls and
  form controls) have an interaction state: reactions to hover, presses and being disabled go through
  `interactionState`, with `transitions { hovered { … } }` (`ui/InteractionState.kt`), which replace
  built-in feedback, kept in their `InteractionController` (`interaction`).
- One `IFocusable` at a time holds the focus (`Verktex.focusedComponent`, `focus()`/`blur()`), kept by
  `FocusManager`: it changes before `onFocusLost` runs, a press outside, detaching or hiding takes it away,
  and keys go to the focused component first (`onFocusedKeyEvent`). Keyboard navigation is planned in
  `docs/plans/focus.md`.
- `Component` delegates what isn't its own: its theme is a `ThemeScope` (`theme.override`,
  `theme.resolved`, `theme.bind`, `theme.reapply`), what depends on the strings of the locale a `LocaleScope`
  (`locale.bind`), both `BindingScope`s, applied again on the component's next update
  after a global change (`Verktex.themeVersion`, `Localization.version`), its clock a `Timing` (`timing.source`, `timing.time`; a `FrameStabilityContainer` is the clock of its children and updates them with it, a frame-stable step at a time, calling `onFrame` before and `onFrameUpdated` after, and `fastForward` plays its children forward to a time, a bounded time per update, through `FrameStableClock.processFrameAt`, as `rewind` plays them backwards, their frames' elapsed time negative), a
  `Background` draws, lays out and attaches itself, and a `Padding` covering its parent's padding or
  extending into the safe area (`Padding.CoverParent`, `Padding.SafeArea`) places its component through
  a `PaddingLayout`.
- Frames are paced by a `FrameSync` (`graphics/FrameSync.kt`, the `VerktexSettings.FrameSync` setting unless
  `VerktexOptions.frameSync` forces one): `Verktex.applyFrameSync` sets the workers' intervals
  (`LoopWorker.minimumInterval`) and the context's `GPUContext.vsyncMode`, see `docs/plans/frame-rate.md`.
- Multisampling is an option, off by default: an `AntiAliasing` (`graphics/AntiAliasing.kt`), the `VerktexSettings.AntiAliasing`
  setting unless `VerktexOptions.antiAliasing` forces one, read as the graphics context is created (`GPUContext.sampleCount` is
  what the device gave). It smooths the edges of geometry (rotated sprites, 3D, paths); boxes, clips and text antialias
  themselves in their shaders, always. A multisampled window has no `bufferAge`, so its frames are drawn whole. Varyings that
  sample an atlas are `centroid`, or the pixels at a quad's edge would read other regions. See `docs/anti-aliasing.md`.
- Values others follow are `Bindable`s (`bindables/`): `bindValueChanged`, `bindTo`
  and `getBoundCopy` to share a value, `BindableNumber`s (`BindableInt`, `BindableFloat`…) clamped to
  their range, and `BindableList`. Listeners run on the thread that sets the value. A component follows
  a longer-lived one through its `bindings` (`bindings.bind(bindable) { … }`), released as it's detached.
- What lives over a span of time is a `LifetimeEntry` (`ui/lifetime/`): a
  `LifetimeEntryManager` tells which entries become alive or dead as its time moves, either way. Components
  made often are pooled (`ComponentPool` of `PoolableContainer`s: `get`, then `free`), and a
  `PoolableContainerWithLifetime` is applied to an entry (`onApply`, `onFree`), which keeps what must outlive a
  use; `PooledContainerWithLifetime` shows its entries' components while they live.
- The debug tools (`ui/debug/DebugTools`, `docs/debug-tools.md`), a floating card moved by its title bar, open with F12 or the handle at the left edge when
  `VerktexOptions.debugTools` enables them (debug builds by default): a component tree with a picker and an
  inspector, and the texture atlases with their regions and users. Kotlin's common code has no reflection, so a
  component lists what the inspector shows in `describe(DebugProperties)` (calling `super` first), and a component
  drawing a texture itself adds it in `collectDrawnTextures`.
- Dependency and plugin versions go in `gradle/libs.versions.toml`.
- UI is a tree of `Component`s measured and laid out through `LayoutConstraints`, animated with
  transforms (`docs/transforms.md`): running ones, relative to now, for UI, and kept ones, placed at
  an absolute time (`transformsAt`), for anything whose state must depend only on the time.
  Children are placed by containers: `LinearContainer` (a row or a column), `GridContainer` (cells
  of `columns`, or of at least `minColumnWidth`), and `RecyclerContainer`, which only keeps
  components for the visible items of its `data`, in one column or a grid, appends with `addData`,
  drops the first items with `removeFirstData` (keeping what's shown in place) and, as any
  `ScrollableContainer`, calls `onScrolledToEnd` near the end of its content. A
  `ScrollableContainer` with `isAnchoredToEnd` starts from the end, as a chat's: short content sits
  at its end, and the scroll follows the content's growth while at the end.
- A `Padding` can also make its component cover the parent's padding, ignoring it, content included
  (`coverParentPadding()`), or keep its content out of the safe area (`extendIntoSafeArea()`): on the
  sides placed against the safe area the component grows to the edges and is inset by the safe area.
  Combined (`coverParentPadding().extendIntoSafeArea()`) a component reaches the edges of the window
  with its content in the safe area, as modals do. Scenes have `extendIntoSafeArea()` by default, the
  safe area being shifted by the on-screen keyboard. Layouts read the padding they keep from
  `measurePadding` (measuring) and `layoutPadding` (laying out), never from `padding` itself.
- Animations are started when a state changes, never computed in `onUpdate`: transforms
  (`ui/Transforms.kt`; the latest to start on a property replaces the others, and
  `animate`/`animateColor` reach any property through `AnimatableFloat`/`AnimatableColor`), a
  `TransitionSlot` per animated state (expanded, checked, shown…), and transitions for a component's states
  (`ui/StateTransitions.kt`, `docs/transitions.md`): a `TransformSequence` block per state, of any type
  (`stateTransitions { on(state) { … } }`), run relative to now or played as kept transforms at a time
  (`play(component, state, time)`), through a `TransitionState` for a state of the component's own
  (`transitionState(initial) { … }`) and `transitions { hovered { … } }`/`defaultTransitions` for the interaction
  state. `FrameClock.interpolateFloat` is only for values
  following a target that keeps moving (a dragged thumb, a menu following its trigger).
- On a clock that can jump (gameplay), reactions to a state or result are kept transforms
  played at a time: transitions' `play`, or code keyed by the state placing each piece's transforms with
  `transformsAt(time)` when it changes several components (`docs/transitions.md#running-or-kept`). A component drawn in another layer
  than its parent's is drawn through a `Proxy` (`docs/proxies.md`).
- `moveTo` animates a component's position and `translateTo` its translation, which is only drawn: it needs no layout.
  `Component.position` gets the position in pixels.
- An icon is an `IconSource`: a `GlyphIcon` of an icon font or a `TextureIcon`. Every component showing icons
  (`leadingIcon`/`trailingIcon`, `Icon`, `SpannedText`) takes either.
- A menu shown over a scene is a `Scene` with `showsSceneBelow`, pushed over it: the scene below is drawn and updated
  but gets no input, and `Verktex.isShown(scene)` tells if a scene is still seen.
- A container limits its children to its content size: `limitsChildren = false` lets them be as large as they want, for
  a container that only groups them. A `ClickableContainer` in a list that scrolls by itself lets a dragged press go
  with `dragTolerance`; in a `ScrollableContainer` it needs nothing.
- A control dragged with the finger (a slider, the color picker's areas) follows it through a `DragGesture`
  (`ui/DragGesture.kt`), never from the press by itself: in a `ScrollableContainer` that can scroll, the drag starts by
  moving along the control where the container doesn't scroll, or by holding it, and a tap applies as it's released, so
  scrolling from a control changes nothing. A press on a list moving fast only stops it, on
  a slow one it also goes to what's under it.
- A component's color is a `Color3` (`Component.color`) and its opacity its own `alpha`, so changing
  one never changes the other (`colorTo`/`fadeTo`). Colors with an opacity of their own (backgrounds,
  borders, shadows, vertex colors) are `Color4`s; `Color3.alpha(a)` gives one and `Color4.rgb` takes
  it back. The default palette is `Colors`, and `rgb()`/`oklch()` give `Color3`s.
- A component's color and alpha always multiply into its whole subtree, as osu!framework's `Colour` does: white is
  neutral, so content that should take a parent's color is left white (a button's text and icon), and a `colorTo` on
  a container tints everything in it (the game dims hit objects that way). A container's own background and border
  are tinted by its ancestors only. `Text` and `Icon` are white by default too: text in the theme's color sets it
  (`color = themed { palette.accent }`).
- Textures, the colours the renderer gives shaders and shader outputs are premultiplied; an additive draw gets
  colours with an alpha of 0 and is recorded as an alpha one, so the two share commands. See `docs/texture-blending.md`.
- Textures are kept in `TextureStore`s (`Textures.store(name)`, `Textures.default` when none is given), each
  with atlases of its own, so a store is unloaded at once by releasing them (`unloadAll()`); sounds likewise
  in `SoundStore`s. Components draw a `TextureReference`, which lasts: a store keeps one per
  key (`store.reference(key)`, loaded or not), and what changes is its `region`, the immutable `Texture.Region` the
  image is in now, or null while there's none (unloaded, or not loaded yet), which draws nothing. Loading a key again,
  unloading it or an atlas packing itself again only change regions, so never keep a `Texture.Region`: keep the
  reference, and read its `region` once per draw.
- An application choosing its textures its own way (e.g. a skin's) makes a reference with
  `lookupTexture(revision) { … }`, which draws whichever one is chosen now, looked up again only as `revision` changes.
  It's made with `Lookup(revision) { … }` (`data`), a cached value of anything: an `AnimatedSprite` takes one of its
  list of frames, whose number may change too.
- To show a part of a texture use the sprite's `scaleType` (`Crop`, or `None` to keep its size) with its `gravity`, or
  a clipping container with `limitsChildren = false`, rather than another region.
- `Provider.createTextureSource` decodes an image scaled down to fit a `maxWidth` x `maxHeight`, keeping only its scaled
  pixels (Android samples it as it decodes, desktop resizes with stb_image_resize, the web decodes to a canvas of that
  size), and `Provider.writeImage` writes a source it decoded as a JPEG, for a cache of thumbnails (false on the web).
- A sound effect is a `Sample` over a stored `AudioSample`. Each play is a `SampleChannel` of its
  own (`play()`, or `getChannel()` to set it up first), with up to `concurrency` plays overlapping
  (2 by default; one more stops the oldest) on playbacks it keeps and reuses, since backends only
  release a playback with its sample. `Sounds.sampleVolume` scales every channel.
- 3D is drawn inside a component, a `Viewport3D` (`ui/scene3d/`: `Camera`, `Mesh`, `Model3D`, over `Vec3` and `Mat4`), laid out and
  hit tested in 2D as any other: it's hit where its models are, picked by a ray. See `docs/3d.md`.
- Shaders are GLSL ES 3.00 in `shared/assets/shaders/`, sharing code from `lib/*.glsl` with
  `#import "lib/x.glsl"`, expanded before any translation (`ShaderImports`). Built-in fragment
  shaders multiply their output by `clipCoverage()` (`lib/clip.glsl`), which clips to rounded and
  transformed components (`Renderer.pushClip`), and pass their output through `applyScrim` (`lib/scrim.glsl`): a
  box of one color covering the window (a dim) isn't drawn, the renderer folds it into the draws recorded under it
  and the frame's clear color (`Renderer.foldScrim`), as the box over them gives the same pixels, saving a
  full-screen layer. A shader that doesn't apply it keeps such boxes drawn. See `docs/plans/shaders.md`.
- A command is executed with the cheapest variant of its shader (`DrawCommand.executedShader`, `Shader.variantFor`): the
  built-in ones importing `lib/clip.glsl` are compiled again with `NO_CLIP`, and with `NO_CLIP` and `NO_SCRIM`, one variant a
  frame, the whole shader drawing until they're loaded. Colours in fragment shaders are `mediump`, coordinates and distances
  `highp`. A shader's cost is that of all of its code, run or not (the registers each pixel takes), so what few draws need goes
  in a shader of its own (`texture_rounded.frag`), and the inside of a box over an eighth of the window is drawn by the
  color shader (`Renderer.isLargeFill`).
- What's drawn under a rounded clip is drawn without it where it cuts nothing (`Renderer.splitsClips`, `ClipSplitter`), as
  commands are executed: a command between the clip's corners at once, a large one that reaches them in pieces, each in a
  scissor of its own. It needs the clip to be axis aligned.
- Commands with the same state are drawn as one although others were recorded between them, when those don't draw in the
  same pixels (`Renderer.mergesCommands`, `graphics/CommandMerger.kt`), as `Renderer.end()` starts: after the frame was compared
  with the last one, so `FrameRepeat` and `FrameDamage` see the commands as recorded. A scissor and a clip that cut nothing of
  a command don't count as its state. Nothing crosses a depth clear, a capture, a `DrawCommand.target` or a command using the
  depth buffer. A layout whose vertices start with their position in window pixels says so (`VertexLayout.isInPixels`), others
  are never merged. `PerformanceStats.drawCommands` are those recorded, `executedCommands` the draw calls made.
- What a large opaque box covers isn't shaded (`Renderer.cullsOccluded`, `graphics/Occluders.kt`): its inside is written
  to the depth buffer before the frame is drawn, and each command is tested at a depth of its own (`DrawCommand.depth`, the
  viewport's depth range, so shaders don't know of it). It stops at the first command using the depth buffer (3D, paths),
  a capture or a `DrawCommand.target`. An opaque box over the whole window drops everything recorded under it.
- A frame that would draw what the window already shows isn't executed nor presented (`Renderer.skipsRepeatedFrames`,
  `graphics/FrameRepeat.kt`; `PerformanceStats.skippedFrames` counts them): it's recorded as always, and a hash of all its
  commands (`DrawFingerprint`) compared with the last one's. What a command draws with must be in that hash, and what makes
  the window lose its picture must call `Renderer.invalidateFrame()`. A backend skips by calling `skipFrame()` as its `end()`
  starts; Vulkan draws every frame, having acquired its image already. The draw worker then waits a refresh itself
  (`LoopWorker.delayNextLoop`), as it's presenting that waits under vsync. Videos are always drawn.
- Of a frame that changed, only what changed is drawn (`Renderer.redrawsChangesOnly`, `graphics/FrameDamage.kt`): its commands
  are compared with the last frame's, down to each quad, giving up to four rectangles (`DamageRects`), joined with those of the
  frames the window's buffer missed, as `GPUContext.bufferAge` tells (EGL's on Android, GLX's on Linux, 0 elsewhere, which draws
  it all; Vulkan and the web don't have it). Each command is executed once per rectangle it reaches, in a scissor. A frame with
  a capture or a `DrawCommand.target` and the next one are drawn whole, as is one changing most of the window. Vertices of
  the layouts that are `VertexLayout.isInPixels` (`Default`, `UI`, `RoundedTexture`) must be in window pixels, whatever the shader: that's how what a command covers is known.
  `PerformanceStats.redrawnPart` is the part drawn (REDRAWN in the performance overlay).
- `Background.Blur` is made on a copy of the window a quarter of its size, drawing into textures (`DrawCommand.target`,
  where `Renderer.supportsRenderTargets`: every OpenGL backend; Vulkan still blurs over the window at full size).
- UI tests are `UITestSuite`s (`commonMain/.../testing/`), browsed by `UITestActivity` on Android,
  `UITestApplication` on desktop and `WebUITestApplication` on the web; `VerktexUITests` covers the engine's components. On desktop
  the browser gives the window a phone's safe area (`SimulatedSafeArea`, `--safe-area <name>`). What a test lets the
  user do goes in the steps sidebar next to the stage, never in buttons of the test: `step` (an action), `toggleStep`,
  `sliderStep`, `optionStep` and `colorStep` (which apply their initial value as they're added), grouped by `stepLabel`. The sidebar
  runs the actions in sequence (Run all, or a long press on a step to run from it), each once what it started stopped
  animating, paced by `waitStep` and `untilStep`: a test's steps should make sense run one after another. Steps act on components as a person would, through the stage's `input` (`UITestInput`: `click`, `longPress`, `drag`, `scroll`, `press`, `type`, `erase`…), which dispatches real input at components given by reference (`findComponent` finds one in a subtree), never by calling their functions or by coordinates; its gestures play on the stage's clock and the sequence waits for them, while the browser shows a virtual pointer and an alert and ignores the user's input on the stage meanwhile. A test made
  of several demos has a `subsection` each, shown one at a time and chosen under its test in the tests list, opened directly as
  `suite/test/subsection` (`--test 'Verktex/Shapes/Circle'`). How to write one is explained in `docs/ui-tests.md`.

## Docs

All available under `/docs` directory.