precision mediump float;
uniform sampler2D art;
uniform float alpha;
varying highp vec2 uv;
void main() { gl_FragColor = texture2D(art, uv) * alpha; }
