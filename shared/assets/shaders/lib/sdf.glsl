// Signed distances, in the units of the given point: negative inside, positive outside.

// How much further than its radius a corner's curve reaches along the sides, as iOS's continuous
// corners: a squircle's corner starts curving earlier and more gently than a circle's, without the
// jump of curvature where an arc meets a straight side. Renderer.SQUIRCLE_EXTENT is the same.
const float SQUIRCLE_EXTENT = 1.528;

// The distance to a box centered at the origin with a radius per corner (top left, top right,
// bottom right, bottom left). The y axis points down.
//
// The corners are squircles: each is a superellipse, |x|^n + |y|^n = e^n, over a square of side e
// (SQUIRCLE_EXTENT times the radius, at most half the box). Its exponent puts the middle of the
// curve where a circle of the radius has it, so a corner looks as rounded as before, only smoother.
// A radius of half the box gives n = 2: circles and pills stay round.
float roundedBoxSDF(vec2 p, vec2 halfSize, vec4 radii) {
    float r = p.x > 0.0
        ? (p.y > 0.0 ? radii.z : radii.y)
        : (p.y > 0.0 ? radii.w : radii.x);

    if (r <= 0.0) {
        vec2 d = abs(p) - halfSize;
        return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
    }

    float e = min(r * SQUIRCLE_EXTENT, min(halfSize.x, halfSize.y));

    vec2 q = abs(p) - halfSize + e;
    vec2 m = max(q, 0.0);
    float inside = min(max(q.x, q.y), 0.0);

    // Most of a box, and of what's around it, is outside its corners' squares, where the curve doesn't matter: the
    // distance is to the nearest side (the superellipse's below, with one of m zero).
    if (m.x <= 0.0 || m.y <= 0.0) {
        return max(q.x, q.y) - e;
    }

    // A circle of radius r passes 1 - 1/sqrt(2) of r in from the corner on the diagonal, and the
    // superellipse 1 - 2^(-1/n) of e.
    float n = max(-0.693147 / log(1.0 - 0.292893 * r / e), 2.0);

    // The superellipse's norm, normalized so that pow doesn't overflow, and its gradient, which
    // turns it into about a distance, so that the edge is antialiased over a pixel everywhere.
    float s = max(m.x, m.y);
    vec2 u = m / s;
    float l = s * pow(pow(u.x, n) + pow(u.y, n), 1.0 / n);
    vec2 g = pow(m / l, vec2(n - 1.0));

    return (l - e) / length(g) + inside;
}
