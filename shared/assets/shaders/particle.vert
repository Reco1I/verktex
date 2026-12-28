#version 300 es

// Per vertex: the corner of the quad, between -0.5 and 0.5.
layout(location = 0) in vec2 aCorner;

// Per particle, packed two per attribute: OpenGL ES 2.0 only guarantees eight.
layout(location = 1) in vec4 aMotion;            // Position and velocity.
layout(location = 2) in vec4 aAccelerationLife;  // Acceleration, the time it was born at and how long it lasts.
layout(location = 3) in vec4 aScaleAlpha;        // Scale and alpha, each at the start and at the end of its life.
layout(location = 4) in vec2 aRotation;          // In radians, and in radians per second.
layout(location = 5) in vec4 aColor;

uniform vec2 uViewportSize;
uniform mat4 uTransform;
uniform float uTime;
uniform vec2 uParticleSize;
uniform vec4 uUVRect;
uniform vec4 uColorMultiplier;

// See main.vert.
centroid out vec2 vUV;
out vec4 vColor;

#import "lib/viewport.glsl"
#import "lib/color.glsl"

void main() {
    float age = uTime - aAccelerationLife.z;
    float progress = clamp(age / aAccelerationLife.w, 0.0, 1.0);

    float angle = aRotation.x + aRotation.y * age;
    float cosine = cos(angle);
    float sine = sin(angle);

    vec2 corner = aCorner * uParticleSize * mix(aScaleAlpha.x, aScaleAlpha.y, progress);
    corner = vec2(corner.x * cosine - corner.y * sine, corner.x * sine + corner.y * cosine);

    vec2 position = aMotion.xy + aMotion.zw * age + 0.5 * aAccelerationLife.xy * age * age + corner;
    vec4 transformed = uTransform * vec4(position, 0.0, 1.0);

    gl_Position = vec4(toNDC(transformed.xy, uViewportSize), 0.0, 1.0);

    vUV = mix(uUVRect.xy, uUVRect.zw, aCorner + 0.5);
    // The particle's own colour is straight, the multiplier comes from the renderer premultiplied.
    vec4 color = aColor;
    color.a *= mix(aScaleAlpha.z, aScaleAlpha.w, progress);
    vColor = premultiply(color) * uColorMultiplier;
}
