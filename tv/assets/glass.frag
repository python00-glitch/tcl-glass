precision highp float;
uniform sampler2D bg, art;
uniform int mode;           // 1 botão de vidro, 2 gota líquida
uniform vec4 rc, rc2;       // centro e meia medida (rc2 = cauda da gota)
uniform mediump vec3 led;
uniform mediump float glow, press, alpha, lite, light, run;
uniform float px;
uniform vec2 art2;          // meia medida do desenho do botão, que não estica
varying vec2 pos, uv;
const vec2 S = vec2(1600., 900.);
// Configuração escolhida: desfoque 0, opacidade 0
const float RH = 36., RA = 68., CA = .50, VIB = 1.67, DP = .77;

float box(vec2 p, vec4 r) {
    float rad = min(r.w, 34.);
    vec2 q = abs(p - r.xy) - r.zw + rad;
    return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - rad;
}
float shape(vec2 p) {
    float a = box(p, rc);
    if (mode != 2) return a;
    float b = box(p, rc2), h = clamp(.5 + .5 * (b - a) / 70., 0., 1.);
    return mix(b, a, h) - 70. * h * (1. - h);      // união líquida
}
// Só a borda refrata; o miolo é transparente e deixa ver o fundo na nitidez total.
vec2 slope(float d) {
    if (mode == 2) return vec2(shape(pos + vec2(1., 0.)) - d, shape(pos + vec2(0., 1.)) - d);
    vec2 p = pos - rc.xy, q = abs(p) - rc.zw + min(rc.w, 34.), s = vec2(p.x < 0. ? -1. : 1., p.y < 0. ? -1. : 1.);
    return s * (min(q.x, q.y) > 0. ? normalize(q) : q.x > q.y ? vec2(1., 0.) : vec2(0., 1.));
}
mediump vec4 glass(float d) {
    if (d < -RH) return vec4(0.);
    float e = clamp(1. + d / RH, 0., 1.), bend = (1. - sqrt(1. - e * e)) * (1. - lite);
    vec2 gr = normalize(slope(d) + DP * normalize(pos - rc.xy + .001));
    vec2 o = -gr * bend * RA;
    float k = CA * bend * .35;
    mediump vec3 g = vec3(texture2D(bg, (pos + o * (1. + k)) / S).r, texture2D(bg, (pos + o) / S).g,
                  texture2D(bg, (pos + o * (1. - k)) / S).b);
    float w = smoothstep(.0, .10, bend);
    g = mix(vec3(dot(g, vec3(.299, .587, .114))), g, mix(1., VIB, bend));
    float l = abs(dot(gr, normalize(vec2(.6, .8))));
    float rim = smoothstep(2.6, 0., abs(d + 1.3)) * (.22 + .55 * l * l);
    g = mix(g + rim, g * (1. - rim * .75), light);
    return vec4(g * max(w, rim), max(w, rim));
}
void main() {
    float d = shape(pos), aa = clamp(.5 - d * px, 0., 1.);
    if (mode == 2) {
        vec4 g = glass(d);
        float l = .08 + .45 * smoothstep(14., 0., -d);
        gl_FragColor = vec4(g.rgb + led * l, max(g.a, l * light)) * aa * alpha;
        return;
    }
    float h0 = glow < .003 ? 0. : glow * .50 * exp(-max(d, 0.) / 20.) * smoothstep(60., 22., d);
    float shade = (.40 - .25 * light) * glow * smoothstep(46., 0., d);
    vec4 c = vec4(0.);
    if (aa > 0.) {
        vec2 q = pos - rc.xy, h = rc.zw;
        c = glass(d);
        float s = mix(.30 * glow, .0, light);
        c = vec4(c.rgb * (1. - s), c.a + (1. - c.a) * s);
        c = mix(c, vec4(1.), light * .30);
        if (glow > .003 || press < 1.) {
        // LED dentro do vidro, embaixo, e a linha de luz que percorre a borda
        vec2 l = (q - vec2(0., h.y * .80)) * vec2(.62, 1.25);
        float src = exp(-dot(l, l) / (h.y * h.y * .95));
        float line = smoothstep(3.2, 0., abs(d + 2.4));
        float ph = fract(atan(q.y / h.y, q.x / h.x) / 6.2831853 - run * 1.25);
        float comet = ph * ph * ph * ph;
        float L = glow * (.10 + src * .80 + line * .40);
        float W = glow * line * comet * 1.3 * sin(3.14159 * clamp(run, 0., 1.));
        if (press < 1.) W += .55 * exp(-pow((length(q) - press * h.x * 1.5) / 11., 2.)) * (1. - press);
        vec3 hot = mix(mix(led, vec3(1.), .65), led * .55, light);
        c = vec4(c.rgb * (1. - light * min(1., L + W)) + led * L + hot * W, max(c.a, light * min(1., L + W)));
        }
        vec2 au = q / (2. * art2) + .5;
        vec4 t = texture2D(art, au) * step(abs(au.x - .5), .5) * step(abs(au.y - .5), .5);
        c = vec4(t.rgb + c.rgb * (1. - t.a), t.a + c.a * (1. - t.a));
    }
    float ho = (1. - aa) * shade;
    gl_FragColor = vec4(c.rgb * aa + led * h0 * (1. - aa), max(c.a * aa + ho, light * h0 * (1. - aa))) * alpha;
}
