#version 300 es
precision highp float;

// Only the interpolated vertex color, for large plain areas (e.g. a fullscreen gradient) where
// the per pixel cost of the UI shader adds up.

centroid in vec2 vUV;
in mediump vec4 vColor;

uniform mediump vec4 uColor;

out vec4 fragColor;

#import "lib/clip.glsl"

void main() {
    fragColor = applyScrim(uColor * vColor * clipCoverage());
}
