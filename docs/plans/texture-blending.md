# Texture blending

How Verktex stores textures and blends what it draws, and what's left to do about it. This came out of
a dark border around some sprites (e.g. faded hit circles) on Android, which the gutter and
premultiplied alpha below fixed.

## Current state

- **Premultiplied alpha everywhere.** Textures hold premultiplied pixels (colour already multiplied by
  alpha) and every built-in fragment shader outputs premultiplied colours. Linear filtering then never
  mixes the colour of transparent texels into a sprite's edges.
  - **Android:** bitmaps are premultiplied by default and are uploaded as they are.
    `AndroidTextureSource.premultiplyRows` only runs for bitmaps with `isPremultiplied == false`.
  - **Desktop:** `stb_image` gives straight alpha, `PixelsTextureSource.decode` premultiplies it once.
    `DesktopFontSource` writes glyphs as `(coverage, coverage, coverage, coverage)`.
  - **Colours given to shaders** (vertex colours, `uColor`, border colours) keep straight alpha, so code
    calling the engine is unchanged. Each shader premultiplies them, e.g.
    `texture(uTexture, vUV) * vec4(vColor.rgb * vColor.a, vColor.a)`.
- **Blend modes** (`BlendMode.kt`) blend premultiplied sources:

  | Mode       | RGB                          | Alpha                         |
  |------------|------------------------------|-------------------------------|
  | `Opaque`   | `One, Zero`                  | `One, Zero`                   |
  | `Alpha`    | `One, OneMinusSrcAlpha`      | `One, OneMinusSrcAlpha`       |
  | `Additive` | `One, One`                   | `Zero, One`                   |
  | `Multiply` | `DstColor, OneMinusSrcAlpha` | `DstColor, OneMinusSrcAlpha`  |

  `Additive` keeps the destination's alpha: light covers nothing, so a framebuffer drawn into
  additively and composited later with `Alpha` adds the same light as drawing straight onto what's
  behind it. A `Custom` mode ported from straight alpha uses `One` where it had `SrcAlpha` as the RGB
  source factor (see the game's `HitLightingPiece`).
- **Atlas gutter.** Every atlas region keeps `Texture.regionPadding` (1) pixels free around it,
  filled with copies of its edge pixels when it's uploaded (`extrudePixels`), so filtering at the edge
  of a sprite never reads its neighbour or uninitialized memory (texture storage isn't cleared when
  it's created). A source written in parts (`Texture.Source.writePixels` allows it) gets a whole
  gutter too: each part fills it on the sides where it touches the region's edge. Standalone
  textures (one region the size of the texture) have no gutter, clamping to the edge does the same.
- **Compositing in shaders** is done in premultiplied space: `ui.frag` puts a box's border over its
  fill as `border + fill * (1 - border.a)`.
- **Desktop screenshots** are saved opaque, whatever alpha the frame left in the back buffer.
- **Tests:** the gutter and its extrusion (`TextureUploadsTest`), decoded images and glyphs being
  premultiplied (`PixelsTextureSourceTest`), the blend factors (`BlendModeTest`).

## Pending

1. **Checking the rest on Android.** The border is gone on the Adreno 610 phone. What the desktop UI
   tests didn't cover still needs a look there, on each backend (OpenGL ES 3, OpenGL ES 2, Vulkan):
   - hit lighting (custom blend), the snow effect and the health bar (`Additive`),
   - box borders over a translucent fill (`ui.frag`),
   - blurred backdrops (`Background.Blur`, `blur.frag`),
   - videos (`video.frag`) and particles,
   - anything drawn with `Multiply` (nothing uses it at the moment).

   A mistake shows as translucent things too bright or too dark, or with a dark or light halo.
2. **Merging additive and alpha batches.** With premultiplied colours, additive is `Alpha` with a
   source alpha of 0: `One, OneMinusSrcAlpha` then adds the colour and keeps the destination's alpha,
   as `Additive` does. Drawing additive sprites that way lets them share batches with alpha ones
   instead of splitting on every blend change (the health bar, effects and particles alternate). It
   needs a way to tell the shaders to zero the alpha (a vertex attribute or a flag in the colour) in
   every built-in shader that draws sprites, and is worth doing once a profile shows the batch splits.
3. **More tests.**
   - `AndroidTextureSourceTest` can't check the channel order, Robolectric copies ARGB ints instead of
     RGBA bytes.
   - A test drawing a translucent sprite through a real backend (the desktop one) and reading the
     pixels back would catch a shader that forgets to premultiply.
4. **Mipmaps, if they're ever added.** A 1 pixel gutter is enough for bilinear filtering without
   mipmaps. Mipmapped atlases need gutters of `2^levels` pixels, and the mip levels must be generated
   from the premultiplied pixels (which `glGenerateMipmap` does, as it averages what's stored).

## Rules for new code

- A new shader must output premultiplied colours and premultiply the straight colours it's given.
- A new texture source must write premultiplied pixels (`Texture.PixelTarget` says so).
