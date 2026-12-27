precision mediump float;
uniform sampler2D art;
uniform highp float v;          // 0..1
uniform float leaving;
uniform vec3 ink;               // o texto vem só como transparência: um quarto do tamanho
varying highp vec2 uv;
void main() {
    // as letras sobem uma depois da outra, da esquerda para a direita
    highp float t = clamp(v * (leaving > .5 ? 2.6 : 1.8) - uv.x * .8, 0., 1.), e = 1. - (1. - t) * (1. - t) * (1. - t);
    if (leaving < .5) gl_FragColor = vec4(ink, 1.) * texture2D(art, vec2(uv.x, uv.y - (1. - e) * .32)).a * e;
    else gl_FragColor = vec4(ink, 1.) * texture2D(art, vec2(uv.x, uv.y + t * t * .16)).a * (1. - e) * (1. - t);
}
