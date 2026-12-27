precision highp float;
uniform vec4 seg;               // da cabeça à cauda
uniform vec3 acc;
uniform float r, px;
uniform vec2 sq;                // achatamento do ponto (1 = redondo)
varying vec2 pos, uv;
void main() {
    vec2 a = (pos - seg.xy) / sq, b = (seg.zw - seg.xy) / sq;
    float h = clamp(dot(a, b) / max(dot(b, b), .001), 0., 1.);
    float d = length(a - b * h) - r * (1. - .55 * h * clamp(length(b) / r - .15, 0., 1.));
    float k = clamp(.5 - d * px, 0., 1.);
    gl_FragColor = vec4(acc, 1.) * k;
}
