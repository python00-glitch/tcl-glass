precision highp float;
// Painel de vidro fosco: borda que refrata, miolo macio para a leitura
uniform sampler2D bg, soft;
uniform vec4 rc;
uniform vec3 paper;
uniform float alpha, light, px, lite;
varying vec2 pos, uv;
const vec2 S = vec2(1600., 900.);
float box(vec2 p) { vec2 q = abs(p - rc.xy) - rc.zw + 40.; return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - 40.; }
void main() {
    float d = box(pos), aa = clamp(.5 - d * px, 0., 1.);
    float s = max(box(pos - vec2(0., 18.)), 0.) / 46.;
    float sh = mix(.55, .20, light) * exp(-s * s) * (1. - aa);
    vec3 c = vec3(0.);
    if (aa > 0.) {
        vec2 p = pos / S, o = vec2(17., 17.) / S;
        c = texture2D(soft, p).rgb * .25 + (texture2D(soft, p + o).rgb + texture2D(soft, p - o).rgb
            + texture2D(soft, p + vec2(o.x, -o.y)).rgb + texture2D(soft, p - vec2(o.x, -o.y)).rgb) * .1875;
        c = mix(vec3(dot(c, vec3(.299, .587, .114))), c, 1.5);
        c = mix(c, mix(paper + .055, vec3(1.), light), mix(.66, .66, light));
        if (d > -40.) {
            float e = clamp(1. + d / 40., 0., 1.), bend = (1. - sqrt(1. - e * e)) * (1. - lite);
            vec2 g = normalize(vec2(box(pos + vec2(1., 0.)) - d, box(pos + vec2(0., 1.)) - d) + .0001);
            vec2 q = -g * bend * 74.;
            vec3 r = vec3(texture2D(bg, (pos + q * (1. + bend * .18)) / S).r, texture2D(bg, (pos + q) / S).g, texture2D(bg, (pos + q * (1. - bend * .18)) / S).b);
            c = mix(c, r, smoothstep(0., .55, bend) * .85);
            float l = abs(dot(g, normalize(vec2(.6, .8)))), rim = smoothstep(2.6, 0., abs(d + 1.3)) * (.20 + .5 * l * l);
            c = mix(c + rim, c * (1. - rim * .6), light);
        }
    }
    gl_FragColor = vec4(c * aa, aa + sh) * alpha;
}
