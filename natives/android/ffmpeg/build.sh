#!/usr/bin/env bash
# Builds FFmpeg's shared libraries for Android's ABIs into this folder, see README.md.
#
# Usage: build.sh <FFmpeg source checkout> <NDK folder>
# e.g.   git clone --depth 1 --branch n8.1.4 https://github.com/FFmpeg/FFmpeg.git
#        ./build.sh FFmpeg ~/Android/Sdk/ndk/22.1.7171670
set -euo pipefail

SOURCE=$(realpath "$1")
NDK=$(realpath "$2")
HERE=$(dirname "$(realpath "$0")")
API=24
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

# Only what osu! videos use: their containers and their codecs. AV1 isn't there, FFmpeg's own AV1
# decoder only drives hardware decoders.
DEMUXERS=mov,matroska,avi,flv,asf,ogg,mpegps,mpegts,mpegvideo,m4v,h264,hevc
DECODERS=h264,hevc,vp8,vp9,mpeg4,flv,h263,mpeg1video,mpeg2video,msmpeg4v1,msmpeg4v2,msmpeg4v3,wmv1,wmv2,wmv3,vc1,mjpeg,theora
PARSERS=h264,hevc,vp8,vp9,mpeg4video,mpegvideo,h263,vc1,mjpeg

build() {
    local abi=$1 arch=$2 cpu=$3 triple=$4
    shift 4

    local build="$WORK/$abi"
    mkdir -p "$build"
    cd "$build"

    "$SOURCE/configure" \
        --prefix="$build/out" \
        --target-os=android --arch="$arch" --cpu="$cpu" --enable-cross-compile \
        --sysroot="$TOOLCHAIN/sysroot" \
        --cc="$TOOLCHAIN/bin/$triple$API-clang" \
        --cxx="$TOOLCHAIN/bin/$triple$API-clang++" \
        --ar="$TOOLCHAIN/bin/llvm-ar" --nm="$TOOLCHAIN/bin/llvm-nm" \
        --ranlib="$TOOLCHAIN/bin/llvm-ranlib" --strip="$TOOLCHAIN/bin/llvm-strip" \
        --extra-ldflags="-Wl,-z,max-page-size=16384" \
        --enable-shared --disable-static --enable-pic \
        --disable-programs --disable-doc --disable-debug --disable-network \
        --disable-avdevice --disable-avfilter --disable-autodetect \
        --disable-everything \
        --enable-protocol=file \
        --enable-demuxer=$DEMUXERS --enable-decoder=$DECODERS --enable-parser=$PARSERS \
        "$@"

    make -j"$(nproc)"
    make install

    mkdir -p "$HERE/$abi"
    for library in avutil swresample swscale avcodec avformat; do
        "$TOOLCHAIN/bin/llvm-strip" --strip-unneeded -o "$HERE/$abi/lib$library.so" "$build/out/lib/lib$library.so"
    done
}

build arm64-v8a aarch64 armv8-a aarch64-linux-android --enable-neon
build armeabi-v7a arm armv7-a armv7a-linux-androideabi --enable-neon --enable-thumb
# No assembly on the emulators' ABIs: there's no nasm, and x86's inline assembly has text relocations.
build x86_64 x86_64 x86-64 x86_64-linux-android --disable-x86asm
build x86 x86 i686 i686-linux-android --disable-asm

cp "$SOURCE/COPYING.LGPLv2.1" "$HERE/LICENSE"
