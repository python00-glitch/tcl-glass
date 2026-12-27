precision highp float;
uniform sampler2D art;
uniform vec4 rc;                // centro e meia medida
uniform float px, soft;
uniform mediump float dim, on, shade, alpha;
varying vec2 pos, uv;
float box(vec2 p) {
    vec2 q = abs(p) - rc.zw + 22.;
    return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - 22.;
}
void main() {
    vec2 q = pos - rc.xy;
    float d = box(q), aa = clamp(.5 - d * px, 0., 1.);
    float sh = 0.;
    if (aa < 1.) {
        float s = max(box(q - vec2(0., soft * .4667)), 0.) / soft;
        sh = shade * exp(-s * s) * mix(.7, 1., on);
    }
    mediump vec3 c = vec3(0.);
    if (aa > 0.) {
        vec2 u = vec2(q.x / (rc.w * 3.5556), q.y / (rc.w * 2.)) + .5;     // corta, sem esticar a imagem
        c = texture2D(art, u).rgb * dim;
        float line = smoothstep(2.2, 0., abs(d + 1.2));
        c += line * mix(.16, .75, on);
    }
    gl_FragColor = vec4(c * aa, aa + sh * (1. - aa)) * alpha;
}
