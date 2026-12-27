precision mediump float;
uniform sampler2D art;
uniform vec3 ink;
varying highp vec2 uv;
void main() { gl_FragColor = vec4(ink, 1.) * texture2D(art, uv).a; }
