package dev.ascii.engine;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.compiler.LuaC;
import java.nio.*;
import static android.opengl.GLES30.*;

final class Scene {
 static final String EXAMPLE="function start()\n  daytime(17,180)\n  light(1,0,ground(0,-8)+3,-8,9,3,1,0.3)\n  for i=-4,4 do\n    local id=box(i*2,ground(i*2,-8)+4,-8,1,1,1,0.9,0.5,0.2)\n    dynamic(id,true)\n  end\nend\nfunction frame(t,dt)\n  local x,y,z=camera()\n  label(2,3,'GPU / '..math.floor(t))\nend";
 static final int MAX=512;
 static final class Body {
  float x,y,z,w,h,d,r,g,b,vx,vy,vz;
  boolean movable,solid=true;
  boolean overlaps(Body a){
   return Math.abs(x-a.x)<w+a.w&&Math.abs(y-a.y)<h+a.h&&Math.abs(z-a.z)<d+a.d;
  }
 }
 final Body[] bodies=new Body[MAX];
 final Landscape host;
 int high,budget,buffer;
 float accumulator,time,camY;
 LuaValue frame,update;
 final FloatBuffer vertices=ByteBuffer.allocateDirect(MAX*36*36).order(ByteOrder.nativeOrder()).asFloatBuffer();
 final String[] labels=new String[32];
 final int[] lx=new int[32],ly=new int[32];
 int lines;
 interface Fn {Varargs call(Varargs a);}
 void bind(Globals g,String name,Fn f){
  g.set(name,new VarArgFunction(){public Varargs invoke(Varargs args){return f.call(args);}});
 }
 static float num(Varargs a,int i){
  double n=a.checkdouble(i);
  if(!Double.isFinite(n)||Math.abs(n)>100000)throw new LuaError("Недопустимая координата");
  return (float)n;
 }
 static float size(Varargs a,int i){return Math.max(.005f,Math.min(500,num(a,i)*.5f));}
 static Varargs triple(float x,float y,float z){
  return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(x),LuaValue.valueOf(y),LuaValue.valueOf(z)});
 }
 Body get(Varargs a){
  int i=a.checkint(1)-1;
  if(i<0||i>=high||bodies[i]==null)throw new LuaError("Нет объекта");
  return bodies[i];
 }
 void color(Body b,Varargs a,int i){
  b.r=num(a,i);b.g=num(a,i+1);b.b=num(a,i+2);
 }
 Scene(Landscape owner,String source){
  host=owner;
  Globals g=new Globals();
  g.load(new BaseLib());g.load(new PackageLib());g.load(new MathLib());g.load(new TableLib());g.load(new StringLib());
  g.load(new DebugLib(){
   public void onInstruction(int pc,LuaValue value,int top){
    if(--budget<0)throw new LuaError("Превышен бюджет Lua");
    super.onInstruction(pc,value,top);
   }
  });
  for(String name:new String[]{"package","require","load","loadfile","dofile","debug","print","pcall","xpcall","collectgarbage","setmetatable"})g.set(name,LuaValue.NIL);
  LuaC.install(g);
  SoundBank audio=host.sound;
  Lighting light=host.lighting;
  bind(g,"tone",a->LuaValue.valueOf(audio.tone(a.checkint(1),a.checkint(2),a.optint(3,0))));
  bind(g,"loaded",a->LuaValue.valueOf(audio.loaded(a.checkint(1))));
  bind(g,"play",a->LuaValue.valueOf(audio.play(a.checkint(1),num(a,2),num(a,3),num(a,4),a.optboolean(5,false))));
  bind(g,"stop",a->{audio.stop(a.checkint(1));return LuaValue.NONE;});
  bind(g,"volume",a->{audio.master(num(a,1));return LuaValue.NONE;});
  bind(g,"sound_at",a->{
   float dx=num(a,2)-host.x,dy=num(a,3)-camY,dz=num(a,4)-host.z;
   float range=Math.max(.1f,num(a,5)),dist=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
   float pan=(float)(dx*Math.cos(host.yaw)+dz*Math.sin(host.yaw))/Math.max(.1f,dist);
   float gain=Math.max(0,1-dist/range);
   return LuaValue.valueOf(gain==0?0:audio.play(a.checkint(1),gain*gain,pan,1,false));
  });
  bind(g,"daytime",a->{
   if(a.narg()>0)light.hour=(num(a,1)%24+24)%24;
   if(a.narg()>1)light.period=Math.max(0,num(a,2));
   return LuaValue.valueOf(light.hour);
  });
  bind(g,"fog",a->{
   light.fogNear=Math.min(72,Math.max(0,num(a,1)));
   light.fogFar=Math.min(76,Math.max(light.fogNear+1,num(a,2)));
   return LuaValue.NONE;
  });
  bind(g,"exposure",a->{light.exposure=Math.max(.1f,Math.min(6,num(a,1)));return LuaValue.NONE;});
  bind(g,"light",a->{
   int i=a.checkint(1)-1;
   if(i<0||i>=8)throw new LuaError("Свет: индекс 1..8");
   if(a.narg()==1)light.set(i,0,0,0,0,0,0,0);
   else light.set(i,num(a,2),num(a,3),num(a,4),num(a,5),num(a,6),num(a,7),num(a,8));
   return LuaValue.NONE;
  });
  bind(g,"box",a->{
   int i=0;while(i<MAX&&bodies[i]!=null)i++;
   if(i==MAX)throw new LuaError("Лимит 512 объектов");
   Body b=new Body();b.x=num(a,1);b.y=num(a,2);b.z=num(a,3);
   b.w=size(a,4);b.h=size(a,5);b.d=size(a,6);color(b,a,7);
   bodies[i]=b;high=Math.max(high,i+1);return LuaValue.valueOf(i+1);
  });
  bind(g,"remove",a->{get(a);bodies[a.checkint(1)-1]=null;return LuaValue.NONE;});
  bind(g,"dynamic",a->{get(a).movable=a.checkboolean(2);return LuaValue.NONE;});
  bind(g,"solid",a->{get(a).solid=a.checkboolean(2);return LuaValue.NONE;});
  bind(g,"color",a->{color(get(a),a,2);return LuaValue.NONE;});
  bind(g,"position",a->{Body b=get(a);
   if(a.narg()>1){b.x=num(a,2);b.y=num(a,3);b.z=num(a,4);}
   return triple(b.x,b.y,b.z);
  });
  bind(g,"velocity",a->{Body b=get(a);
   if(a.narg()>1){b.vx=num(a,2);b.vy=num(a,3);b.vz=num(a,4);}
   return triple(b.vx,b.vy,b.vz);
  });
  bind(g,"ground",a->LuaValue.valueOf(Landscape.ground(num(a,1),num(a,2))));
  bind(g,"camera",a->triple(host.x,camY,host.z));
  bind(g,"screen",a->LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(host.cols),LuaValue.valueOf(host.rows)}));
  bind(g,"label",a->{
   if(lines<32){
    lx[lines]=a.checkint(1);ly[lines]=a.checkint(2);
    String s=a.checkjstring(3);labels[lines++]=s.substring(0,Math.min(128,s.length()));
   }
   return LuaValue.NONE;
  });
  bind(g,"intersects",a->{Body b=get(a);return LuaValue.valueOf(b.overlaps(get(a.arg(2))));});
  bind(g,"raycast",a->ray(num(a,1),num(a,2),num(a,3),num(a,4),num(a,5),num(a,6),num(a,7)));
  budget=200000;g.load(source,"scene").call();
  frame=g.get("frame");update=g.get("update");
  camY=Landscape.ground(host.x,host.z)+1.65f;
  if(g.get("start").isfunction())g.get("start").call();
 }
 Varargs ray(float x,float y,float z,float dx,float dy,float dz,float distance){
  float norm=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
  if(norm<1e-6f)return LuaValue.NIL;
  float[] o={x,y,z},v={dx/norm,dy/norm,dz/norm};
  int hit=0;
  for(int i=0;i<high;i++){
   Body b=bodies[i];if(b==null||!b.solid)continue;
   float lo=0,hi=distance;
   for(int k=0;k<3;k++){
    float center=k==0?b.x:k==1?b.y:b.z;
    float extent=k==0?b.w:k==1?b.h:b.d;
    if(Math.abs(v[k])<1e-7f){if(Math.abs(o[k]-center)>extent){hi=-1;break;}continue;}
    float a=(center-extent-o[k])/v[k],c=(center+extent-o[k])/v[k];
    lo=Math.max(lo,Math.min(a,c));hi=Math.min(hi,Math.max(a,c));
   }
   if(lo<=hi){distance=lo;hit=i+1;}
  }
  return hit==0?LuaValue.NIL:LuaValue.varargsOf(LuaValue.valueOf(hit),LuaValue.valueOf(distance));
 }
 boolean clear(float x,float z){
  float y=Landscape.ground(x,z)+.88f;
  for(int i=0;i<high;i++){
   Body b=bodies[i];if(b==null||!b.solid)continue;
   if(Math.abs(x-b.x)<b.w+.26f&&Math.abs(z-b.z)<b.d+.26f&&Math.abs(y-b.y)<b.h+.84f)return false;
  }
  return true;
 }
 void move(Body b,int axis,float step){
  if(step==0)return;
  if(axis==0)b.x+=step;else if(axis==1)b.y+=step;else b.z+=step;
  if(!b.solid)return;
  for(int i=0;i<high;i++){
   Body a=bodies[i];if(a==null||a==b||!a.solid||!b.overlaps(a))continue;
   if(axis==0){b.x=a.x-Math.copySign(a.w+b.w,step);b.vx=0;}
   if(axis==1){b.y=a.y-Math.copySign(a.h+b.h,step);b.vy=0;}
   if(axis==2){b.z=a.z-Math.copySign(a.d+b.d,step);b.vz=0;}
  }
 }
 void tick(float dt,float y){
  lines=0;budget=120000;camY=y;time+=dt;
  accumulator=Math.min(.1f,accumulator+dt);
  final float h=1f/60;
  while(accumulator>=h){
   accumulator-=h;
   if(update.isfunction())update.call(LuaValue.valueOf(h));
   for(int i=0;i<high;i++){
    Body b=bodies[i];if(b==null||!b.movable)continue;
    b.vy=Math.max(-48,b.vy-9.81f*h);
    move(b,0,b.vx*h);move(b,2,b.vz*h);move(b,1,b.vy*h);
    float floor=Landscape.ground(b.x,b.z)+b.h;
    if(b.y<floor){b.y=floor;b.vy=0;b.vx*=.96f;b.vz*=.96f;}
   }
  }
  if(frame.isfunction())frame.call(LuaValue.valueOf(time),LuaValue.valueOf(dt));
 }
 static final int[] FACES={0,4,6,0,6,2,1,3,7,1,7,5,0,1,5,0,5,4,2,6,7,2,7,3,0,2,3,0,3,1,4,5,7,4,7,6};
 void upload(){
  int[] ids=new int[1];glGenBuffers(1,ids,0);buffer=ids[0];
 }
 void draw(){
  vertices.clear();
  for(int i=0;i<high;i++){
   Body b=bodies[i];if(b==null)continue;
   for(int j=0;j<36;j++){
    int k=FACES[j],axis=j/12;float n=(j/6)%2==0?-1:1;
    vertices.put(b.x+((k&1)==0?-b.w:b.w)).put(b.y+((k&2)==0?-b.h:b.h)).put(b.z+((k&4)==0?-b.d:b.d));
    vertices.put(axis==0?n:0).put(axis==1?n:0).put(axis==2?n:0);
    vertices.put(b.r).put(b.g).put(b.b);
   }
  }
  int floats=vertices.position();if(floats==0)return;
  vertices.flip();glBindBuffer(GL_ARRAY_BUFFER,buffer);
  glBufferData(GL_ARRAY_BUFFER,floats*4,vertices,GL_STREAM_DRAW);
  for(int i=0;i<3;i++)glVertexAttribPointer(i,3,GL_FLOAT,false,36,i*12);
  glDrawArrays(GL_TRIANGLES,0,floats/9);
 }
}
