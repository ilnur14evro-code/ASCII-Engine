#version 300 es
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 color;
uniform mat4 vp;
uniform vec3 eye;
out vec3 lit;
out float haze;
void main(){
 vec3 delta=eye-position;
 float dist=length(delta);
 vec3 sun=normalize(vec3(-.6,.8,-.4));
 float light=max(dot(normal,sun),0.);
 float local=max(dot(normal,delta/max(dist,.01)),0.)/(1.+dist*dist*.08);
 lit=color*(vec3(.32,.43,.63)+vec3(1.,.89,.68)*light+vec3(1.5,1.2,.8)*local);
 haze=smoothstep(29.,74.,dist);
 gl_Position=vp*vec4(position,1.);
}