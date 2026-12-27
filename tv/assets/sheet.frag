precision highp float;
// Painel de vidro fosco: borda que refrata, miolo macio para a leitura
uniform sampler2D bg, soft;
uniform vec4 rc;
uniform mediump vec3 paper;
uniform mediump float alpha, light, lite;
uniform float px;
varying vec2 pos, uv;
const vec2 S = vec2(1600., 900.);
float box(vec2 p) { vec2 q = abs(p - rc.xy) - rc.zw + 40.; return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - 40.; }
void main() {
    float d = box(pos), aa = clamp(.5 - d * px, 0., 1.);
    float s = max(box(pos - vec2(0., 18.)), 0.) / 46.;
    float sh = mix(.55, .20, light) * exp(-s * s) * (1. - aa);
    mediump vec3 c = vec3(0.);
    if (aa > 0.) {
        c = texture2D(soft, pos / S).rgb;
        c = mix(c, mix(paper + .055, vec3(1.), light), mix(.66, .66, light));
        if (d > -40.) {
            float e = clamp(1. + d / 40., 0., 1.), bend = (1. - sqrt(1. - e * e)) * (1. - lite);
            vec2 w = pos - rc.xy, k = abs(w) - rc.zw + 40., g = vec2(w.x < 0. ? -1. : 1., w.y < 0. ? -1. : 1.) * (min(k.x, k.y) > 0. ? normalize(k) : k.x > k.y ? vec2(1., 0.) : vec2(0., 1.));
            vec2 q = -g * bend * 74.;
            vec3 r = vec3(texture2D(bg, (pos + q * (1. + bend * .18)) / S).r, texture2D(bg, (pos + q) / S).g, texture2D(bg, (pos + q * (1. - bend * .18)) / S).b);
            c = mix(c, r, smoothstep(0., .55, bend) * .85);
            float l = abs(dot(g, normalize(vec2(.6, .8)))), rim = smoothstep(2.6, 0., abs(d + 1.3)) * (.20 + .5 * l * l);
            c = mix(c + rim, c * (1. - rim * .6), light);
        }
    }
    gl_FragColor = vec4(c * aa, aa + sh) * alpha;
}
