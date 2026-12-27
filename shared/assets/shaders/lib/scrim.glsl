// A scrim folded into the draw, see Renderer.foldScrim: a box of one color over the whole window (a dim)
// maps each pixel v to (1 - a) * v + C * a * v.a, which is linear, as blending is. So instead of filling the
// window again, the renderer applies it to every draw under the box, and to the color the frame is cleared
// to. uScrim is the box's premultiplied color (C * a, a), zero for none.
//
// Fragment shaders only: every built-in one passes its output through applyScrim. A draw without one usually takes
// the shader's variant with NO_SCRIM defined, see Shader.variantFor.

uniform mediump vec4 uScrim;

mediump vec4 applyScrim(mediump vec4 color) {
#ifdef NO_SCRIM
    return color;
#else
    return vec4(color.rgb * (1.0 - uScrim.a) + uScrim.rgb * color.a, color.a);
#endif
}
