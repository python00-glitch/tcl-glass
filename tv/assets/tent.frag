precision mediump float;
// Segundo passo do desfoque, ainda na imagem minúscula: o painel só precisa ler um ponto
uniform sampler2D art;
varying highp vec2 pos, uv;
void main() {
    highp vec2 p = pos / vec2(1600., 900.), o = vec2(17.) / vec2(1600., 900.);
    vec3 c = texture2D(art, p).rgb * .25 + (texture2D(art, p + o).rgb + texture2D(art, p - o).rgb
        + texture2D(art, p + vec2(o.x, -o.y)).rgb + texture2D(art, p - vec2(o.x, -o.y)).rgb) * .1875;
    gl_FragColor = vec4(mix(vec3(dot(c, vec3(.299, .587, .114))), c, 1.5), 1.);
}
