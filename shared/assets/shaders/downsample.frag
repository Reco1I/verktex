#version 300 es
precision highp float;

// Shrinks a texture: four fetches at uOffset of each pixel's center, which linear filtering averages over a square,
// so no texel is skipped.

centroid in vec2 vUV;
in vec4 vColor;

uniform sampler2D uTexture;

// How far the fetches are from the center, in UV space: a texel to a quarter of the size, none to half.
uniform vec2 uOffset;

// The part of the texture read, u0, v0, u1 and v1, which fetches are kept in.
uniform vec4 uBounds;

out vec4 fragColor;

#import "lib/clip.glsl"

vec3 tap(vec2 uv) {
    return texture(uTexture, clamp(uv, uBounds.xy, uBounds.zw)).rgb;
}

void main() {
    vec3 color = tap(vUV - uOffset);
    color += tap(vUV + uOffset);
    color += tap(vUV + vec2(uOffset.x, -uOffset.y));
    color += tap(vUV + vec2(-uOffset.x, uOffset.y));

    fragColor = applyScrim(vec4(color * 0.25, 1.0) * vColor * clipCoverage());
}
