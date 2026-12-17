# FFmpeg for Android

FFmpeg's shared libraries (`libavutil`, `libswresample`, `libswscale`, `libavcodec`, `libavformat`)
for each ABI the applications ship, packaged by `:natives:android` as its `jniLibs`. Android plays
videos with ExoPlayer, in hardware, and with these through `FFmpegVideoDecoder`
(`shared/src/jvmMain/.../video/ffmpeg/`, the desktop's decoder, over JNA) when ExoPlayer can't
(`FallbackVideoDecoder`), or where external textures aren't supported.

- FFmpeg **n8.1.4** (avutil 60, swresample 6, swscale 9, avcodec 62, avformat 62: the major versions
  `FFmpeg.kt` expects, the ones desktop's `prepareFFmpeg` downloads), LGPL (`LICENSE`).
- Built with NDK 22.1.7171670 for API 24, unversioned sonames, 16 KB pages, by `build.sh`, which has the
  exact `configure` line: only the file protocol and the containers and codecs of osu! videos.
  No AV1: FFmpeg's own AV1 decoder only drives hardware decoders. x86 and x86_64 have no assembly.

## Rebuilding

```bash
git clone --depth 1 --branch n8.1.4 https://github.com/FFmpeg/FFmpeg.git
./build.sh FFmpeg ~/Android/Sdk/ndk/22.1.7171670
```

A new major version also needs `FFmpeg.kt`'s versions and struct offsets updated. `offsets.c` gives
the offsets for an ABI: compile it to assembly against the new headers and read the globals' values,

```bash
clang --target=aarch64-linux-android24 --sysroot=<ndk>/toolchains/llvm/prebuilt/linux-x86_64/sysroot \
    -I<FFmpeg's include folder> -O1 -S -o - offsets.c
```

for `aarch64-linux-android24` (every 64-bit platform), `armv7a-linux-androideabi24` (32-bit ARM) and
`i686-linux-android24` (32-bit x86).
