// Textures, the colours the renderer gives (vertex colours and colour uniforms) and the output are
// premultiplied, and mediump in fragment shaders: half floats are enough for 8 bits a channel and take half the
// registers and time on phones. Coordinates and distances stay highp. An additive draw gives its colours with an alpha of 0: they add light over what's
// behind without covering it, under the same blending as the others.

// For straight colours of a shader's own, e.g. per-particle colours.

vec4 premultiply(vec4 color) {
    return vec4(color.rgb * color.a, color.a);
}
