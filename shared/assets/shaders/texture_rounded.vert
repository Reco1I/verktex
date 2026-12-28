#version 300 es

// Textures cut by rounded corners, see texture_rounded.frag. The corners are vertex attributes instead of uniforms, so
// images of any shape on the same texture share a draw call.

layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aUV;
layout(location = 2) in vec4 aColor;
// The position from the center of the mask, and half the size of the mask.
layout(location = 3) in vec4 aMask;
// The radius of the top left, top right, bottom right and bottom left corners, no larger than half the mask.
layout(location = 4) in vec4 aRadii;

uniform vec2 uViewportSize;

// See main.vert.
centroid out vec2 vUV;
out vec4 vColor;
centroid out vec2 vLocal;
flat out vec2 vHalfSize;
flat out vec4 vRadii;

#import "lib/viewport.glsl"

void main() {
    gl_Position = vec4(toNDC(aPosition, uViewportSize), 0.0, 1.0);

    vUV = aUV;
    vColor = aColor;
    vLocal = aMask.xy;
    vHalfSize = aMask.zw;
    vRadii = aRadii;
}
