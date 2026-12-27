attribute vec2 p;
uniform vec4 box;
uniform float flip;         // -1 ao desenhar o papel de parede na textura
varying vec2 pos, uv;
void main() {
    uv = p;
    pos = box.xy + p * box.zw;
    gl_Position = vec4(pos.x / 800. - 1., (1. - pos.y / 450.) * flip, 0., 1.);
}
