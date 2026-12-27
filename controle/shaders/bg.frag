precision highp float;
// Tela lisa com uma malha de pontos. Um anel nasce de onde você está; em repouso, uma onda leve atravessa a malha.
uniform vec3 ca, cb, ink, acc;
uniform vec2 at, from;          // foco atual; origem da troca de modo
uniform float wave, reveal, near, px, kids;
uniform float drift, amp;      // relógio e força das ondas de repouso
uniform float sea, cover;       // descanso: só o mar de pontos; quanto ele cobre a tela
uniform vec3 deep, foam;        // cores do mar
varying vec2 pos, uv;
void main() {
    float edge = clamp((reveal - length(pos - from)) * px + .5, 0., 1.);
    vec3 c = mix(ca, cb, edge);
    vec2 id = floor(pos / 25.), o = (id + .5) * 25.;
    float T = drift * .01;
    float h = 0.;                                                      // altura da água neste ponto, 0 a 1
    if (amp > 0.) {
        h = .5 + .25 * sin(o.x * .0085 + T + sin(o.y * .009 + T * .4) * 1.3) + .15 * sin(o.y * .017 - T * .8 + o.x * .005)
            + .10 * sin((o.x + o.y) * .011 - T * 1.3);
        o += vec2(sin(T * .9 + o.y * .02), cos(T * .7 + o.x * .02)) * 4.5 * sea;
    }
    float r = length(o - at), x = (r - wave * 1500.) / 95.;
    float ring = wave >= 1. ? 0. : exp(-x * x) * (1. - wave), n = near * exp(-r * r / 52000.);
    float y = (o.x + o.y * .35 + sin(o.y * .012 + drift * .0202683) * 45. - (mod(drift, 3100.) - 400.)) / 100., tide = amp <= 0. ? 0. : (exp(-y * y) + .55 * h * h * h * h) * amp * (1. - sea);
    float rad = 1.25 + 5.2 * ring + 2.4 * n + 1.3 * tide + kids * 1.1;
    float a = clamp((rad - length(pos - o)) * px + .5, 0., 1.) * (.17 + .6 * ring + .5 * n + .22 * tide + kids * .22);
    vec3 pt = mix(ink, acc, clamp(ring * 1.4 + n + tide * .9, 0., 1.));
    if (kids > 0.) {
        float h = mod(id.x * 2. + id.y * 3., 5.);
        pt = h < 1. ? vec3(1., .36, .36) : h < 2. ? vec3(.16, .50, .98) : h < 3. ? vec3(1.) : h < 4. ? vec3(.10, .72, .50) : vec3(.60, .36, .95);
    }
    if (sea > 0.) {
        float big = 1.5 + 5.4 * h * h;
        a = mix(a, clamp((big - length(pos - o)) * px + .5, 0., 1.) * (.42 + .52 * h * h), sea);
        if (kids < .5) pt = mix(pt, mix(deep, foam, smoothstep(.42, .80, h + .12 * sin(o.x * .002 + T * .2))), sea);
    }
    gl_FragColor = vec4(mix(c, pt, min(a, 1.)), 1.) * cover;
}
