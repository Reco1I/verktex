# Anti-aliasing

Boxes, rounded corners, borders, lines, clips and text are antialiased by their shaders, always and at no extra cost.
The edges of other geometry aren't: rotated or skewed textures and plain colors, 3D models (`Viewport3D`) and paths.
Multisampling (MSAA) smooths those. It's **off by default**.

## Enabling it

- As a preference of the user: `Settings[VerktexSettings.AntiAliasing] = AntiAliasing.MSAA4x.name`. It applies on the next
  start, as the graphics backend does.
- As a choice of the application, whatever the setting says: `VerktexOptions(antiAliasing = AntiAliasing.MSAA4x)`.
- In the UI test browser: `--anti-aliasing MSAA4x` on desktop, `?anti-aliasing=MSAA4x` on the web.

The modes are `Off`, `MSAA2x`, `MSAA4x` and `MSAA8x`. A device without the one asked for uses the closest it has, and
`Verktex.graphics.context.sampleCount` tells what it gave once a frame was drawn. On the web the browser chooses the
samples, any mode but `Off` just asks for some.

## What it costs

Memory (the color and depth of every sample), fill rate, and `Renderer.redrawsChangesOnly`: the window keeps the resolved
picture and not its samples, so `GPUContext.bufferAge` is 0 and a frame that changed is drawn whole. A frame where
nothing changed is still skipped.

## How it works

- OpenGL, OpenGL ES and WebGL ask for a multisampled window, which the driver resolves as it's presented or captured. The web's
  executor resolves it itself before a capture, as WebGL can't resolve a canvas without alpha into a texture with it.
- Vulkan draws to a multisampled image of its own, which each render pass resolves to the swapchain's.
- Textures drawn into (`DrawCommand.target`, for blurs) have one sample.

Under multisampling a pixel that a quad covers in part is shaded even if its center is outside of the quad, where texture
coordinates point past the texture's region, to other images of the atlas. The varyings of texture coordinates are
`centroid` for that. OpenGL ES 2 has no such qualifier: a texture drawn much smaller than it is may show a trace of its
neighbours at rotated edges there.

Only edges are smoothed: a color changing inside a shape, as between a path's body and its border, isn't.
