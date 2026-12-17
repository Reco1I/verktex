#version 300 es
precision mediump float;

in vec2 vUV;
in vec4 vColor;

uniform sampler2D uTexture;

// One step between taps in UV space, along the blurred axis.
uniform vec2 uDirection;

// The part of the capture being blurred, u0, v0, u1 and v1, which taps are kept in: what's past it isn't
// blurred, read again at every pass it would come back sharp at the edges.
uniform vec4 uBounds;

out vec4 fragColor;

#import "lib/color.glsl"
#import "lib/clip.glsl"

// A 9-tap Gaussian (sigma of 2 steps) in 5 fetches, linear filtering blends each pair of taps.
const float OFFSET_1 = 1.3846153846;
const float OFFSET_2 = 3.2307692308;
const float WEIGHT_0 = 0.2270270270;
const float WEIGHT_1 = 0.3162162162;
const float WEIGHT_2 = 0.0702702703;

vec3 tap(vec2 uv) {
    return texture(uTexture, clamp(uv, uBounds.xy, uBounds.zw)).rgb;
}

void main() {
    vec3 color = tap(vUV) * WEIGHT_0;
    color += tap(vUV + uDirection * OFFSET_1) * WEIGHT_1;
    color += tap(vUV - uDirection * OFFSET_1) * WEIGHT_1;
    color += tap(vUV + uDirection * OFFSET_2) * WEIGHT_2;
    color += tap(vUV - uDirection * OFFSET_2) * WEIGHT_2;

    fragColor = vec4(color, 1.0) * premultiply(vColor) * clipCoverage();
}
