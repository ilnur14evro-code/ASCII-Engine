#version 300 es
precision highp float;
in vec3 lit;
in float haze;
uniform vec2 cell;
uniform sampler2D atlas;
out vec4 frag;
void main(){
 vec2 uv=fract(gl_FragCoord.xy/cell);
 float l=dot(lit,vec3(.2126,.7152,.0722));
 float glyph=clamp(floor(sqrt(l)*18.),1.,15.);
 float mask=texture(atlas,vec2((glyph+.03+.94*uv.x)/16.,.98-.96*uv.y)).a;
 vec3 rgb=lit*(.16+1.65*mask);
 frag=vec4(mix(rgb,vec3(.055,.095,.15),haze),1.);
}