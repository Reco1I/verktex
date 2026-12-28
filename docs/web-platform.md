# The web platform

Verktex runs in a browser through Kotlin/Wasm (the `wasmJs` target of `:shared`, its platform in
`shared/src/wasmJsMain/`). It needs a browser with WasmGC: current Chrome, Edge and Firefox, and
Safari 18.2 or newer, with WebGL 2.

```bash
# The UI test browser, served by webpack's development server
./gradlew :webApp:wasmJsBrowserDevelopmentRun
# A folder to serve as it is
./gradlew :webApp:wasmJsBrowserDistribution
```

The run configuration **Verktex: UI Tests (Web)** runs the first one.

`?test=Verktex/Text` opens a test first, `?safe-area=CutoutLeft` simulates a phone's safe area.

## One thread

A page runs Kotlin/Wasm on a single thread, the browser's. `Platform.createLoopWorker` gives
`WebLoopWorker`s, which all loop once per animation frame (`requestAnimationFrame`), the update
before the draw, so the display's refresh caps both and they stop while the page is hidden. The tree
lock and atomicfu's locks do nothing. Work in coroutines shares the thread too: long work has to
`yield()` now and then or it holds the frame.

## Files

The engine reads files synchronously, which a page can't do from the browser's storage. So:

- The internal assets (`Provider` with `isExternal = false`) are fetched when the page starts, from
  the `assets/` folder next to it, listed in `assets/assets.txt` one path per line
  (`WebAssets`). An application's build writes both, see `webApp/build.gradle.kts`.
- `Platform.fileSystem` is in memory (Okio's `FakeFileSystem`): `/data` and `/cache`, lost when the
  page is closed. There is no external storage nor downloads folder.
- `Platform.pickFiles` offers the `FileFilter`'s extensions and types to the page's file input, and copies the
  files the user picks into a folder of their own under `/cache/picked`, and so are the files dropped on the page,
  given to `WebGameHost.onFilesDropped`.
- Okio's `openZip`, `gzip` and `inflate` need zlib, which isn't there: `io/Compression.kt` has them
  everywhere (`openZipArchive`, `gunzipped`, `gzipped`, `inflatedRaw`), decoded in common code on the
  web (`io/compression/`), whole entries at once. Gzip is written uncompressed there (stored blocks).

## Graphics

`web/gl/` is the WebGL 2 backend, a port of the desktop's OpenGL 3.3 one: the built-in shaders are
GLSL ES 3.00, WebGL 2's language, compiled as they are (external textures are sampled as 2D ones).
Kotlin's arrays live in the WebAssembly heap, which JavaScript can't see: vertex data is copied into
linear memory and handed to WebGL as a view of it (`JsMemory.kt`), and pixels stay JavaScript typed
arrays (`PixelBuffer` holds a `Uint8Array`).

Images are decoded by the browser, asynchronously: `WebImageSource` reads its size from the file's
header (PNG, JPEG, GIF, BMP, WebP) and is `isReady` once decoded, its region staying transparent
until then (`Texture.Source.isReady`). Fonts are `FontFace`s drawn on a 2D canvas (`WebFontSource`),
with the font's `hhea` metrics as on the other platforms; the host waits for the built-in ones before
starting. A font loaded later draws its first glyphs with a fallback until the page loaded it.

The canvas is multisampled where anti-aliasing is asked for, with as many samples as the browser chooses. The settings
decide it, so the context is created once the platform is attached. See [anti-aliasing.md](anti-aliasing.md).

## Audio

`WebAudioDriver`, over an `AudioContext`, which the browser only starts after the user interacts with
the page. Samples are decoded whole in the background (played before that, they're silent). Streams are
media elements routed through the context (filters, analyser, gain): an element keeps the pitch
while changing the speed, but can't shift the pitch at another tempo. Its time only moves every few
milliseconds, so the position is extrapolated in between. Streams over a URL play on the element
alone, as a server without CORS gives the context silence.

## Not yet

Videos (`Platform.canPlayVideos` is false), persistent storage, context loss.
