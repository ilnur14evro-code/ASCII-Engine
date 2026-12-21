package dev.ascii.engine;
import static android.opengl.GLES30.*;
final class Lighting {
 float hour=10,period=0,fogNear=29,fogFar=74,exposure=1;
 final float[] positions=new float[32],colors=new float[24];
 int sun,sky,points,tints,fog;
 void link(int p){
  sun=glGetUniformLocation(p,"sunDir");
  sky=glGetUniformLocation(p,"skyColor");
  points=glGetUniformLocation(p,"points[0]");
  tints=glGetUniformLocation(p,"tints[0]");
  fog=glGetUniformLocation(p,"fog");
 }
 void set(int i,float x,float y,float z,float radius,float r,float g,float b){
  int j=i*4,k=i*3;
  positions[j]=x;positions[j+1]=y;positions[j+2]=z;positions[j+3]=Math.max(0,radius);
  colors[k]=Math.max(0,r);colors[k+1]=Math.max(0,g);colors[k+2]=Math.max(0,b);
 }
 void apply(float dt){
  if(period>0)hour=(hour+24*dt/period)%24;
  double a=(hour-6)*Math.PI/12;
  float y=(float)Math.sin(a),x=(float)Math.cos(a);
  float daylight=Math.min(1,Math.max(0,(y+.18f)*2.8f));
  float dusk=Math.max(0,1-Math.abs(y)*4)*daylight;
  float r=.012f+.10f*daylight+.22f*dusk,g=.021f+.17f*daylight+.036f*dusk,b=.044f+.24f*daylight;
  glClearColor(r,g,b,1);glUniform3f(sky,r,g,b);
  glUniform4f(sun,x,y,.32f,daylight);
  glUniform4fv(points,8,positions,0);glUniform3fv(tints,8,colors,0);
  glUniform3f(fog,fogNear,fogFar,exposure);
 }
}