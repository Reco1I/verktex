# Frame rate

How fast Verktex draws and updates, on each platform, and what's left to do about it.

## Current state

- **Frame sync:** how frames are paced is a `FrameSync` (`graphics/FrameSync.kt`), as osu!framework's: `VSync`,
  `LowLatencyVSync` (Android only), `Limit2x`, `Limit4x`, `Limit8x` (multiples of the display's refresh rate,
  without vsync) and `Unlimited`. It's the `VerktexSettings.FrameSync` setting, by name, applied right away, unless
  the host forces one (`VerktexOptions.frameSync`; the desktop UI test browsers draw `Unlimited`, or `VSync` with
  `--vsync`). A mode the platform doesn't offer (`Verktex.supportedFrameSyncs`) falls back to `VSync`.
- **Limits:** `FrameSync.limits(refreshRate)` gives the vsync mode of the graphics context and the most frames drawn
  and updates run in a second, which `Verktex.applyFrameSync` gives the workers (`LoopWorker.minimumInterval`) and
  the context (`GPUContext.vsyncMode`), again whenever the mode or the refresh rate changes. As osu!framework's, the
  update loop runs at twice the draw limit (four times the refresh rate under vsync), and nothing goes over 1000 a
  second (`FrameSync.MAX_RATE`). In the background (`Verktex.pause()`) nothing is drawn and the update keeps 30 Hz
  whatever the mode, back to the mode's rate as the engine resumes.
- Both caps are minimum intervals of `ThreadLoopWorker`, which schedules each loop from the previous deadline, so
  the time sleeping overshoots is made up and the rate holds.
- **Desktop:** vsync is the swap interval (OpenGL) or FIFO against MAILBOX/IMMEDIATE (Vulkan). No low latency mode.
- **Android:**
  - OpenGL ES: `eglSwapInterval` 1, or 0 without vsync. Every mode but `VSync` stamps each frame with
    `eglPresentationTimeANDROID(now)`, so the compositor shows the newest frame instead of working through the
    queued ones.
  - Vulkan: FIFO with vsync, MAILBOX (then IMMEDIATE) without.
  - Low latency vsync (osu-droid#666, #675, #676): OpenGL ES keeps the swap interval of 1 with presentation times,
    which stop the swap from blocking, and Vulkan presents with MAILBOX (offered only where the surface has it).
    Either way the draw thread then waits for the next refresh on a `VSyncWaiter` (`android/VSyncWaiter.kt`), over
    `Choreographer` frame callbacks with numbered requests, so a late or lost callback can't stall it. Each frame
    is drawn right after a refresh, a refresh newer than under plain vsync; a frame that takes longer is dropped.
    Unlike osu!droid, the update loop needs nothing: it never waits for the draw.
- **Web:** the browser's animation frames pace both loops; only `VSync` is offered.

## Pending

1. **Presented frames in the performance overlay** (osu-droid#687): under the vsync modes, count the frames the
   compositor showed rather than the ones drawn, through `EGL_ANDROID_get_frame_timestamps` (from a native library,
   Android 8 and up: Java has no binding for it), falling back to the frames drawn. Low latency vsync drops late
   frames, which the overlay doesn't see today.
2. **Low latency vsync on desktop**, if a way to keep the queue to one frame proves worth it (e.g. waiting for the
   GPU after presenting).
