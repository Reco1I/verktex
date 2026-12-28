#version 300 es
precision highp float;

centroid in vec2 vUV;
in mediump vec4 vColor;

uniform sampler2D uTexture;

out vec4 fragColor;

#import "lib/clip.glsl"

void main() {
    fragColor = applyScrim(texture(uTexture, vUV) * vColor * clipCoverage());
}
