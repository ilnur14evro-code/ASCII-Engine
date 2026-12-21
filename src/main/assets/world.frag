#version 300 es
precision highp float;
in vec3 lit;
in float haze;
uniform vec3 skyColor;
out vec4 frag;
void main(){ frag=vec4(mix(lit,skyColor,haze),1.); }
