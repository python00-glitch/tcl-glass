precision highp float;
// Desenha a malha calculada em cell.frag: uma leitura e uma distância por pixel.
uniform sampler2D cells;
uniform mediump vec3 ca, cb;
uniform vec2 from;
uniform float reveal, px, sea, cover, clock;
varying vec2 pos, uv;
void main() {
    vec2 id = floor(pos * .04), o = (id + .5) * 25.;
    mediump vec4 k = texture2D(cells, (id + .5) / vec2(64., 36.));
    if (sea > 0.) o += vec2(sin(clock * .9 + o.y * .02), cos(clock * .7 + o.x * .02)) * 4.5 * sea;
    mediump vec3 c = cb;
    if (reveal < 4000.) c = mix(ca, cb, clamp((reveal - length(pos - from)) * px + .5, 0., 1.));
    mediump float on = clamp((k.a * 9. - length(pos - o)) * px + .5, 0., 1.);
    gl_FragColor = vec4(mix(c, k.rgb, on), 1.) * cover;
}
