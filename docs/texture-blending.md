# Texture blending

How Verktex stores textures and blends what it draws. Premultiplied alpha and the atlas gutter came out
of a dark border around some sprites (e.g. faded hit circles) on Android.

## Premultiplied alpha

Textures hold premultiplied pixels (colour already multiplied by alpha) and every built-in fragment
shader outputs premultiplied colours. Linear filtering then never mixes the colour of transparent
texels into a sprite's edges.

- **Android:** bitmaps are premultiplied by default and are uploaded as they are.
  `AndroidTextureSource.premultiplyRows` only runs for bitmaps with `isPremultiplied == false`.
- **Desktop:** `stb_image` gives straight alpha, `PixelsTextureSource.decode` premultiplies it once.
  `DesktopFontSource` writes glyphs as `(coverage, coverage, coverage, coverage)`.
- **Colours given to shaders** (vertex colours, colour uniforms, box border colours) are premultiplied
  by the renderer (`Renderer.transformColorPacked`, `transformColorInto`; `Color4.packedPremultipliedRGBA`),
  so code calling the engine keeps giving straight `Color4`s and `transformColor` keeps the straight,
  inherited colour. Shaders multiply them as they are, e.g. `texture(uTexture, vUV) * vColor`, and
  composite in premultiplied space: `ui.frag` puts a box's border over its fill as
  `border + fill * (1 - border.a)`. Only a shader's own straight colours are premultiplied in it
  (`premultiply`, `lib/color.glsl`), as `particle.vert` does with each particle's colour.

## Blend modes

`BlendMode.kt` blends premultiplied sources:

| Mode       | RGB                          | Alpha                         |
|------------|------------------------------|-------------------------------|
| `Opaque`   | `One, Zero`                  | `One, Zero`                   |
| `Alpha`    | `One, OneMinusSrcAlpha`      | `One, OneMinusSrcAlpha`       |
| `Additive` | `One, One`                   | `Zero, One`                   |
| `Multiply` | `DstColor, OneMinusSrcAlpha` | `DstColor, OneMinusSrcAlpha`  |

`Additive` keeps the destination's alpha: light covers nothing, so a framebuffer drawn into additively
and composited later with `Alpha` adds the same light as drawing straight onto what's behind it. The
renderer never records it, though: under `Additive` it gives colours premultiplied with an alpha of 0,
and records the draw as `Alpha`, whose `One, OneMinusSrcAlpha` then adds the colour and keeps the
destination's alpha just the same. Additive and alpha draws so share commands instead of splitting on
every change (the health bar, effects and particles alternate). The factors in the table are only used
by a draw recorded with `Additive` directly, which none is. A
`Custom` mode ported from straight alpha uses `One` where it had `SrcAlpha` as the RGB source factor
(see the game's `HitLightingPiece`). The window is cleared opaque, and desktop screenshots are saved
opaque whatever alpha the frame left.

## Atlas gutter

Every atlas region keeps `Texture.regionPadding` (1) pixels free around it, filled with copies of its
edge pixels when it's uploaded (`extrudePixels`), so filtering at the edge of a sprite never reads its
neighbour or uninitialized memory (texture storage isn't cleared when it's created). A source written in
parts (`Texture.Source.writePixels` allows it) gets a whole gutter too: each part fills it on the sides
where it touches the region's edge. Standalone textures (one region the size of the texture) have no
gutter, clamping to the edge does the same.

## Blurred backdrops

`BlurCapture` blurs the captured window within a component's shape, a few passes over the framebuffer.
Its taps are clamped to the component's bounds (`blur.frag`'s `uBounds`): what's outside isn't blurred,
and read again at every pass it came back sharp at the edges, as stripes spaced by the passes' steps.

## Rules for new code

- A new shader must output premultiplied colours and take the colours the renderer gives as they are
  (premultiplied, with an alpha of 0 for additive draws), multiplying them into its output. Colours of
  its own with straight alpha are premultiplied in it.
- A new texture source must write premultiplied pixels (`Texture.PixelTarget` says so).

## Tests

- `ShaderBlendingTest` draws with the built-in shaders through OpenGL 3.3 and reads the pixels back: a
  shader that forgets to premultiply, or premultiplies twice, fails it (skipped without a display).
- `RendererCommandsTest`: additive and alpha draws share a command, and colours come premultiplied, with
  an alpha of 0 under `Additive`.
- `TextureUploadsTest`: the gutter and its extrusion. `PixelsTextureSourceTest`: decoded images and
  glyphs are premultiplied. `BlendModeTest`: the blend factors.
- Android's channel order isn't tested on the host: Robolectric's bitmaps copy ARGB ints, and its native
  graphics (the host's Skia) copies BGRA bytes where a device copies RGBA. A swap shows in every texture
  on a device.

## Checked on Android

On an Adreno phone, on OpenGL ES 3, OpenGL ES 2 and Vulkan: the main menu's snow, the default skin's hit
lighting and bursts, the HUD (counters and health bar), blurred backdrops and video, with no halos and
the same result on each. A texture skin's additive pieces (its health bar, its `lighting` texture) weren't
on that phone.

## Not done

- **Mipmaps**, if they're ever added: a 1 pixel gutter is enough for bilinear filtering without them.
  Mipmapped atlases need gutters of `2^levels` pixels, and the levels must be generated from the
  premultiplied pixels (which `glGenerateMipmap` does, as it averages what's stored).
