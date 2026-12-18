# Debug tools

`DebugTools` (`ui/debug/`) looks inside the running application. It's a floating card drawn above everything, in
the engine's diagnostics layer with the performance overlay. It's flat and compact, like the UI test browser
(`Theme.flat`), and modelled on osu!framework's tool windows: drag its title bar to move it and its bottom right
corner to size it. It first shows at the top right corner, and stays inside the window.

## Enabling

`VerktexOptions.debugTools`, given by the host (`GameHost.options`):

- `true`: always enabled
- `false`: never enabled
- `null` (the default): enabled in debug builds only (`Platform.application.isDebug`)

`Verktex.isDebugToolsEnabled` resolves it. When the tools are enabled, F12 toggles the card, and so does the bug
handle at the left edge of the window, for touch screens. F12 is taken before anything else, a focused text
input included.

The card reads what it shows again every 0.25 s while it's open, and reads nothing while it's closed.

## Components

The tree starts from the roots of the engine (`Verktex.debugRoots()`):

1. the diagnostics
2. the overlays
3. the scenes, topmost first (only the topmost one is drawn)
4. the background

A component drawn as a container's background (`Background.Component`) is listed first among that container's
children. Rows show the type, the size, the child count and whether the component is hidden. The filter shows
every component whose type name matches it, wherever it is in the tree.

- **Picking** (crosshair button): the next press on the window selects the component under it, and the press
  doesn't reach anything else. A message at the top of the window says so while it waits. The picked component is the deepest visible one containing the point, topmost
  first, the way a press finds it. With a mouse, the candidate is outlined while hovering. Escape cancels.
- **Hover**: hovering a row outlines its component on the window, as osu!framework's draw visualiser does.
- **Up one parent** (arrow button): selects the parent of the selected component.
- **Selection**: the selected component is outlined on the window. Its ancestors are expanded so its row is
  shown. The inspector shows its properties by section.

Kotlin's common code has no reflection, so a component declares what the inspector shows:

```kotlin
override fun describe(properties: DebugProperties) {
    super.describe(properties)
    properties.section("Slider") {
        add("Value", value)          // Formatted: floats, vectors, colors (with a swatch), dimensions, enums
        anchor("Gravity", gravity)   // By its name when it's one of Anchor's
        text("Label", label)         // Quoted, a String given to add is shown as it is
    }
}
```

`Component` describes its layout, position, transform, appearance and animation state. `Container`,
`LinearContainer`, `ScrollableContainer`, `Sprite`, `Text`, `TextureText`, `Icon`, `Button` and `TextButton`
add their own.

## Textures

The Textures tab lists:

- every texture store's atlases and standalone textures (`Textures.allStores()`, `TextureStore.snapshot()`)
- the glyph pages of every loaded font, including the pages of fonts made with glyph effects

Each row shows the texture's size, its region count, how much of it the regions fill, and its users: how many
components draw from it.

A component tells which textures it draws through `Component.collectDrawnTextures`:

- `Component` itself adds the texture of a `Background.Texture`.
- `Sprite`, `AnimatedSprite` and `TextureText` add their regions' textures.
- `Text` and `Icon` add their fonts' pages.

A component that calls `Renderer.drawTexture` itself should add its texture the same way. Only the roots that
are drawn are counted, so scenes behind the topmost one aren't.

Selecting a texture previews it with its regions outlined, over a checkerboard. Pressing a region shows its
store key, position, size and density. A texture that isn't loaded on the GPU is listed but never drawn,
because drawing a texture its store disposed would create it again.

## Testing

`Verktex/Debug tools` is the UI test: it gives the tools a sample tree of their own, through the constructor's
`roots`. `DebugToolsTest` covers the formatting, the sections and the user counting.
