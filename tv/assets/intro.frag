precision highp float;
// Abertura: arcos de luz se acendem, uma lente de vidro nasce com o nome e a câmera mergulha nela até a tela inicial.
uniform sampler2D home, logo;
uniform vec3 paper, ink, acc;
uniform float t, light;         // segundos (0 a 2,7)
varying vec2 pos, uv;
const vec2 S = vec2(1600., 900.);
float ease(float a, float b, float x) { x = clamp((x - a) / (b - a), 0., 1.); return x * x * (3. - 2. * x); }
float hash(vec2 p) { p = fract(p * vec2(.1031, .1130)); p += dot(p, p.yx + 33.33); return fract((p.x + p.y) * p.x); }
vec3 maze(vec2 p) {
    p *= 1.3 - .3 * ease(0., 1.8, t);
    vec2 id = floor(p / 100.), f = p / 100. - id - .5;
    float h = hash(id), t0 = .35 + .9 * hash(id + 7.);
    float a = (step(.5, h) + ease(t0, t0 + .4, t) * step(.4, hash(id + 3.))) * 1.5707963;
    f = vec2(f.x * cos(a) - f.y * sin(a), f.x * sin(a) + f.y * cos(a));
    float d = min(abs(length(f + .5) - .5), abs(length(f - .5) - .5)), r = length((id + .5) * 100.);
    float grow = clamp((t * 1500. - r) / 260., 0., 1.), w = .085 * grow * (2. - grow);
    float x = (r - (t - .30) * 1000.) / 170., ring = exp(-x * x);
    float on = smoothstep(w + .014, w - .014, d) * step(.01, grow) * (mix(.80, .20, ease(.55, 1.15, t)) + .8 * ring);
    return mix(paper, mix(ink, acc, clamp(ring * 1.5, 0., 1.)), min(on, 1.));
}
void main() {
    vec2 p = pos - S * .5;
    float open = ease(.50, .92, t), wide = ease(.86, 1.22, t), dive = clamp((t - 1.72) / .92, 0., 1.);
    open += .10 * sin(clamp((t - .72) / .5, 0., 1.) * 3.14159);
    float s = exp(dive * dive * 3.3);
    vec2 half_ = vec2(mix(135., 480., wide), 135.) * open * s + .001;
    float rad = 135. * open * s;
    vec2 q = abs(p) - half_ + rad;
    float d = length(max(q, 0.)) + min(max(q.x, q.y), 0.) - rad;
    vec3 c = maze(p);
    float in_ = clamp(.5 - d * .8, 0., 1.) * step(.01, open);
    if (in_ > 0.) {
        float RH = min(rad * .8, 74. * sqrt(s)), e = clamp(1. + d / RH, 0., 1.), bend = 1. - sqrt(1. - e * e);
        vec2 g = normalize(max(q, 0.) * sign(p) + .0001 * p), o = -g * bend * 130.;
        vec3 u = maze((p + o * 1.22) * .82), v = maze((p + o * .78) * .82), glass = vec3(u.r, (u.g + v.g) * .5, v.b);
        glass = mix(glass, paper, .45 * (1. - bend));
        float into = ease(.10, .52, dive), z = 1. - dive;
        vec2 hq = (p + o) / (S * (1. - .42 * z * z)) + .5;
        vec3 inside = abs(hq.x - .5) < .5 && abs(hq.y - .5) < .5 ? texture2D(home, vec2(hq.x, 1. - hq.y)).rgb : paper;
        glass = mix(glass, inside, into);
        vec2 l = (p + o * .5) / (s * vec2(860., 215.)) + .5;
        if (abs(l.x - .5) < .5 && abs(l.y - .5) < .5) {
            float n = clamp((t - .98) * 3.2 - l.x * .75, 0., 1.), k = 1. - pow(1. - n, 3.);
            vec4 w = texture2D(logo, vec2(l.x, l.y - (1. - k) * .35)) * k * (1. - ease(.16, .46, dive));
            glass = w.rgb + glass * (1. - w.a);
        }
        float lit = abs(dot(g, vec2(.6, .8))), rim = smoothstep(3.2, 0., abs(d + 1.5)) * (.25 + .6 * lit * lit) * (1. - dive * dive);
        glass = mix(glass + rim, glass * (1. - rim * .7), light);
        glass += acc * exp(d / (26. * sqrt(s))) * .22 * (1. - dive) * (1. - light);
        c = mix(c, glass, in_);
    } else c *= 1. - .35 * exp(-max(d, 0.) / 60.) * open * (1. - light);
    gl_FragColor = vec4(c, 1.);
}
