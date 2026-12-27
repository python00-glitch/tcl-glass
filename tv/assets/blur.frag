precision highp float;
// Desfoque largo numa imagem minúscula (160x90): custa quase nada
uniform sampler2D art;
varying vec2 pos, uv;
void main() {
    vec3 c = vec3(0.);
    float t = 0.;
    for (int y = -3; y <= 3; y++) for (int x = -3; x <= 3; x++) {
        vec2 o = vec2(float(x), float(y));
        float w = exp(-dot(o, o) / 7.);
        c += texture2D(art, (pos + o * 17.) / vec2(1600., 900.)).rgb * w;
        t += w;
    }
    gl_FragColor = vec4(c / t, 1.);
}
