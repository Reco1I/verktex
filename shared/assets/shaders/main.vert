#version 300 es

layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aUV;
layout(location = 2) in vec4 aColor;

uniform vec2 uViewportSize;

// Under multisampling, a pixel the quad covers only in part can have its center outside of it: without centroid it would
// sample the texture past the quad, where an atlas has other images.
centroid out vec2 vUV;
out vec4 vColor;

#import "lib/viewport.glsl"

// The inside of a large box is drawn by another shader than its edges (Renderer.addSlicedUIBox): their vertices must
// be at the very same place, or there would be a gap between them.
invariant gl_Position;

void main() {
    gl_Position = vec4(toNDC(aPosition, uViewportSize), 0.0, 1.0);

    vUV = aUV;
    vColor = aColor;
}