#version 300 es
precision highp float;

// A 3D mesh, lit by a directional light, see com.reco1l.verktex.ui.scene3d.Viewport3D.

in vec3 vNormal;
in vec4 vColor;

// The model's and the component's color, premultiplied.
uniform vec4 uTint;

// The direction towards the light, normalized, and how lit faces turned away from it are. A light of
// (0, 0, 0, 1) leaves the colors as they are.
uniform vec4 uLight;

out vec4 fragColor;

#import "lib/clip.glsl"

void main() {
    float diffuse = max(dot(normalize(vNormal), uLight.xyz), 0.0);
    float light = min(uLight.w + (1.0 - uLight.w) * diffuse, 1.0);

    vec4 color = vColor * uTint;
    fragColor = applyScrim(vec4(color.rgb * light, color.a) * clipCoverage());
}
