#version 300 es
precision highp float;

centroid in vec2 vUV;
in mediump vec4 vColor;

uniform mediump vec4 uColor;
uniform mediump vec4 uBorderColor;
uniform float uBorderWidth;
uniform float uRadius;
uniform vec2 uSize;

out vec4 fragColor;

#import "lib/sdf.glsl"
#import "lib/clip.glsl"

void main() {
    mediump float clip = clipCoverage();

    vec2 p = (vUV - 0.5) * uSize;
    float r = min(uRadius, min(uSize.x, uSize.y) * 0.5);

    float dist = roundedBoxSDF(p, uSize * 0.5, vec4(r));
    float aa = max(fwidth(dist), 0.0001);

    mediump float alpha = clamp(0.5 - dist / aa, 0.0, 1.0);
    mediump float border = uBorderWidth > 0.0 ? clamp(0.5 + (dist + uBorderWidth) / aa, 0.0, 1.0) : 0.0;

    mediump vec4 finalColor = mix(uColor * vColor, uBorderColor, border);
    fragColor = applyScrim(finalColor * alpha * clip);
}
