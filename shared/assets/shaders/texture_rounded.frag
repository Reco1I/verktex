#version 300 es
precision highp float;

// A texture cut by rounded corners, see texture.frag for those without.

centroid in vec2 vUV;
in mediump vec4 vColor;

uniform sampler2D uTexture;

// Where the fragment is from the center of the mask, the rectangle whose corners cut the texture, half the size of the
// mask, and the radius of its top left, top right, bottom right and bottom left corners. The mask can differ from the
// quad, e.g. a cropped or letterboxed background is cut by the shape of its component.
centroid in vec2 vLocal;
flat in vec2 vHalfSize;
flat in vec4 vRadii;

out vec4 fragColor;

#import "lib/sdf.glsl"
#import "lib/clip.glsl"

void main() {
    mediump float clip = clipCoverage();

    mediump vec4 color = texture(uTexture, vUV) * vColor;

    // Antialiased over a unit, a pixel unless the component is scaled.
    float dist = roundedBoxSDF(vLocal, vHalfSize, vRadii);
    color *= clamp(0.5 - dist, 0.0, 1.0);

    fragColor = applyScrim(color * clip);
}
