attribute vec2 p;
uniform vec4 box;       // centro e meia medida
uniform vec2 rot;       // cosseno e seno do giro
uniform float flip;
varying vec2 uv;
void main() {
    uv = p;
    vec2 q = (p * 2. - 1.) * box.zw;
    q = vec2(q.x * rot.x - q.y * rot.y, q.x * rot.y + q.y * rot.x) + box.xy;
    gl_Position = vec4(q.x / 800. - 1., (1. - q.y / 450.) * flip, 0., 1.);
}
