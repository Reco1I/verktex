#version 300 es

// A vertex of a 3D mesh, see com.reco1l.verktex.ui.scene3d.Viewport3D.
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;

uniform vec2 uViewportSize;

// From the mesh's space to the scene's pixels, homogeneous: the camera's projection followed by where the
// viewport is in the scene. The perspective division is left to the GPU.
uniform mat4 uTransform;

// From the mesh's space to the world's, for normals.
uniform mat4 uNormalMatrix;

out vec3 vNormal;
out vec4 vColor;

void main() {
    vec4 scene = uTransform * vec4(aPosition, 1.0);

    // toNDC() of lib/viewport.glsl, times w, which keeps the division by w for the GPU and is defined at w = 0.
    // The depth stays from 0 to w, which every backend keeps.
    gl_Position = vec4(
        scene.x * 2.0 / uViewportSize.x - scene.w,
        scene.w - scene.y * 2.0 / uViewportSize.y,
        scene.z,
        scene.w
    );

    vNormal = (uNormalMatrix * vec4(aNormal, 0.0)).xyz;
    vColor = aColor;
}
