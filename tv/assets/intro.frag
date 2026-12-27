precision highp float;
// Abertura: arcos de luz se acendem, uma lente de vidro nasce com o nome e a câmera mergulha nela até a tela inicial.
// O que é igual em um arco inteiro (giro, espessura, brilho) chega pronto na textura "cells", calculado uma vez por quadro
// (Opening.java). Aqui sobra só o que muda de ponto para ponto.
uniform sampler2D home, logo, cells;
uniform vec3 paper, ink, acc;
uniform vec2 lens;              // meia medida da lente
uniform vec3 look;              // aproximação dos arcos, brilho de base, raio da lente
uniform vec4 dive;              // avanço, escala, quanto da tela inicial, tamanho da tela inicial
uniform float t, light, open, fade, thick;
varying vec2 pos, uv;
const vec2 S = vec2(1600., 900.);
mediump vec3 maze(vec2 p) {
    p *= look.x * .01;
    vec2 id = floor(p), f = p - id - .5;
    mediump vec4 k = texture2D(cells, (id + 16.5) / 32.);      // cosseno, seno, espessura, brilho da onda
    mediump vec2 r = floor(k.xy * 255. + .5) / 127. - 1.;
    f = vec2(f.x * r.x - f.y * r.y, f.x * r.y + f.y * r.x);
    float d = min(abs(length(f + .5) - .5), abs(length(f - .5) - .5)), w = .085 * k.z;
    mediump float on = smoothstep(w + .014, w - .014, d) * step(.004, k.z) * (look.y + .8 * k.w);
    return mix(paper, mix(ink, acc, min(k.w * 1.5, 1.)), min(on, 1.));
}
void main() {
    vec2 p = pos - S * .5, q = abs(p) - lens + look.z;
    float d = length(max(q, 0.)) + min(max(q.x, q.y), 0.) - look.z;
    mediump float in_ = clamp(.5 - d * .8, 0., 1.) * step(.01, open);
    mediump vec3 c = vec3(0.);
    if (in_ < 1.) c = maze(p) * (in_ > 0. ? 1. : 1. - .35 * exp(-max(d, 0.) / 60.) * open * (1. - light));
    if (in_ > 0.) {
        float e = clamp(1. + d / thick, 0., 1.), bend = 1. - sqrt(1. - e * e);
        vec2 g = normalize(max(q, 0.) * sign(p) + .0001 * p), o = -g * bend * 130.;
        mediump vec3 glass = paper;
        if (dive.z < 1.) {
            if (bend > .004) {                                  // só a borda separa as cores
                mediump vec3 u = maze((p + o * 1.22) * .82), v = maze((p + o * .78) * .82);
                glass = vec3(u.r, (u.g + v.g) * .5, v.b);
            } else glass = maze(p * .82);
            glass = mix(glass, paper, .45 * (1. - bend));
        }
        if (dive.z > 0.) {
            vec2 hq = (p + o) / (S * dive.w) + .5;
            mediump vec3 inside = abs(hq.x - .5) < .5 && abs(hq.y - .5) < .5 ? texture2D(home, vec2(hq.x, 1. - hq.y)).rgb : paper;
            glass = mix(glass, inside, dive.z);
        }
        vec2 l = (p + o * .5) / (dive.y * vec2(860., 215.)) + .5;
        if (fade > 0. && abs(l.x - .5) < .5 && abs(l.y - .5) < .5) {
            mediump float n = 1. - clamp((t - .98) * 3.2 - l.x * .75, 0., 1.), k = 1. - n * n * n;
            mediump vec4 w = texture2D(logo, vec2(l.x, l.y - (1. - k) * .35)) * k * fade;
            glass = w.rgb + glass * (1. - w.a);
        }
        mediump float lit = abs(dot(g, vec2(.6, .8))), rim = smoothstep(3.2, 0., abs(d + 1.5)) * (.25 + .6 * lit * lit) * (1. - dive.x * dive.x);
        glass = mix(glass + rim, glass * (1. - rim * .7), light);
        glass += acc * exp(d / (thick * .3514)) * .22 * (1. - dive.x) * (1. - light);
        c = mix(c, glass, in_);
    }
    gl_FragColor = vec4(c, 1.);
}
