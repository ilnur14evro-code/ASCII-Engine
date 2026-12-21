#version 300 es
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 color;
uniform mat4 vp;
uniform vec3 eye, fog;
uniform vec4 sunDir,points[8];
uniform vec3 tints[8];
out vec3 lit;
out float haze;
void main(){
 vec3 n=normalize(normal);
 float day=sunDir.w;
 vec3 direct=mix(vec3(1.,.44,.2),vec3(1.,.93,.84),clamp(sunDir.y*2.,0.,1.));
 vec3 power=mix(vec3(.09,.15,.29),vec3(.39,.52,.67),day);
 power+=direct*max(0.,dot(n,normalize(sunDir.xyz)))*day;
 for(int i=0;i<8;i++){
  float radius=points[i].w;
  if(radius<=0.)continue;
  vec3 delta=points[i].xyz-position;
  float d2=dot(delta,delta);
  if(d2>=radius*radius)continue;
  float edge=1.-d2/(radius*radius);
  float lambert=max(0.,dot(n,delta)*inversesqrt(max(d2,.0001)));
  power+=tints[i]*lambert*edge*edge/(1.+.18*d2);
 }
 vec3 rgb=max(vec3(0.),color*power*fog.z);
 lit=rgb/(vec3(.65)+rgb);
 haze=smoothstep(fog.x,fog.y,length(eye-position));
 gl_Position=vp*vec4(position,1.);
}