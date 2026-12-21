package dev.ascii.engine;
import android.app.Activity;
import android.os.Bundle;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.graphics.*;
import android.view.*;
import static android.opengl.GLES30.*;
import java.util.*;
import java.nio.*;
import java.util.concurrent.*;
import javax.microedition.khronos.opengles.GL10;
import javax.microedition.khronos.egl.EGLConfig;

public final class Landscape extends Activity implements GLSurfaceView.Renderer {
 static {System.loadLibrary("ascii");}
 static native float ground(float x,float z);
 static native int chunk(ByteBuffer b,int x,int z);
 GLSurfaceView view;
 Scene scene;
 SoundBank sound;
 Lighting lighting=new Lighting();
 String script;
 volatile boolean failed;
 int limit;
 long sampleTime;
 int frames,fps;
 boolean hudQueued;
 final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();
 android.widget.TextView overlay;
 void fail(Throwable problem){
  failed=true;
  runOnUiThread(()->{
   if(isFinishing()||isDestroyed())return;
   new android.app.AlertDialog.Builder(this).setTitle("Ошибка 3D").setMessage(problem.toString()).setOnDismissListener(d->finish()).setPositiveButton("Закрыть",null).show();
  });
 }
 void hud(long now){
  frames++;
  if(now-sampleTime<250000000L||!busy.compareAndSet(false,true))return;
  fps=(int)(frames*1e9/Math.max(1L,now-sampleTime));frames=0;sampleTime=now;
  StringBuilder s=new StringBuilder().append(fps).append(" FPS   |   ").append(tiles.size()).append(" чанков");
  int line=0; if(scene!=null)for(int i=0;i<scene.lines;i++){
   int row=Math.max(1,Math.min(60,scene.ly[i]));
   int target=Math.max(line+1,row);while(line<target){s.append('\n');line++;}
   for(int j=0;j<Math.min(120,scene.lx[i]);j++)s.append(' ');
   s.append(scene.labels[i]);
  }
  String text=s.toString();
  overlay.post(()->{overlay.setText(text);busy.set(false);});
 }
 int left=-1,right=-1;
 float lx,ly,rx,ry;
 volatile float forward,side,yaw,pitch=-.16f;
 float x,z;
 int program,asciiProgram,uniform,eye,grid,tex,cols,rows;
 int sceneFbo,sceneColor,sceneDepth,quad;
 long last;
 final float[] projection=new float[16],camera=new float[16],vp=new float[16];
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 final ConcurrentLinkedQueue<Tile> ready=new ConcurrentLinkedQueue<>();
 final Map<Long,Tile> tiles=new HashMap<>();
 final Set<Long> pending=new HashSet<>();
 volatile int generation;
 static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
 static class Tile {
  int x,z,id,count,epoch;
  ByteBuffer data;
  Tile(int a,int b,int e){x=a;z=b;epoch=e;}
 }
 protected void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().getDecorView().setSystemUiVisibility(5894);
  sound=new SoundBank(getCacheDir());view=new GLSurfaceView(this);
  view.setEGLContextClientVersion(3);
  view.setEGLConfigChooser(8,8,8,8,24,0);
  view.setRenderer(this);
  view.setOnTouchListener((v,e)->touch(e));
  script=getIntent().getStringExtra("script");
  limit=Math.max(15,getSharedPreferences("Main",0).getInt("limit",30));
  android.widget.FrameLayout layout=new android.widget.FrameLayout(this);
  layout.addView(view);
  overlay=new android.widget.TextView(this);overlay.setTypeface(Typeface.MONOSPACE);
  overlay.setTextColor(Color.WHITE);overlay.setTextSize(13);overlay.setPadding(24,18,0,0);
  overlay.setShadowLayer(3,1,1,Color.BLACK);
  layout.addView(overlay);setContentView(layout);
 }
 protected void onPause(){super.onPause();forward=side=0;left=right=-1;view.onPause();sound.pause();}
 protected void onResume(){super.onResume();sound.resume();view.onResume();}
 protected void onDestroy(){generation++;worker.shutdownNow();sound.close();super.onDestroy();}
 boolean touch(MotionEvent e){
  int i=e.getActionIndex(),a=e.getActionMasked(),id=e.getPointerId(i);
  float u=e.getX(i),v=e.getY(i),h=Math.max(1,view.getHeight());
  if(a==0||a==5){
   if(u<view.getWidth()*.5f){left=id;lx=u;ly=v;}
   else{right=id;rx=u;ry=v;}
  }
  if(a==2)for(int j=0;j<e.getPointerCount();j++){
   int p=e.getPointerId(j);u=e.getX(j);v=e.getY(j);
   if(p==left){side=(u-lx)*6/h;forward=(ly-v)*6/h;}
   if(p==right){yaw+=(u-rx)*2/h;pitch=Math.max(-1.45f,Math.min(1.45f,pitch-(v-ry)*2/h));rx=u;ry=v;}
  }
  if(a==1||a==6||a==3){
   if(id==left||a==3){left=-1;side=forward=0;}
   if(id==right||a==3)right=-1;
  }
  return true;
 }
 int shader(int type,String name){
  int s=glCreateShader(type);
  try(java.io.InputStream in=getAssets().open(name);Scanner reader=new Scanner(in,"UTF-8")){
   glShaderSource(s,reader.useDelimiter("\\A").next());
  }catch(Exception e){throw new IllegalStateException(e);}
  glCompileShader(s);
  int[] status=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,status,0);
  if(status[0]==0)throw new IllegalStateException(glGetShaderInfoLog(s));
  return s;
 }
 public void onSurfaceCreated(GL10 unused,EGLConfig config){
  try{setup();}catch(RuntimeException|StackOverflowError e){fail(e);}
 }
 void setup(){
  generation++;tiles.clear();pending.clear();ready.clear();last=0;
  program=glCreateProgram();
  int v=shader(GL_VERTEX_SHADER,"world.vert"),f=shader(GL_FRAGMENT_SHADER,"world.frag");
  glAttachShader(program,v);glAttachShader(program,f);glLinkProgram(program);
  glDeleteShader(v);glDeleteShader(f);
  int[] a=new int[1];glGetProgramiv(program,GL_LINK_STATUS,a,0);
  if(a[0]==0)throw new IllegalStateException(glGetProgramInfoLog(program));
  glUseProgram(program);lighting.link(program);uniform=glGetUniformLocation(program,"vp");
  eye=glGetUniformLocation(program,"eye");grid=glGetUniformLocation(program,"cell");
  asciiProgram=glCreateProgram();int av=shader(GL_VERTEX_SHADER,"ascii.vert"),af=shader(GL_FRAGMENT_SHADER,"ascii.frag");
  glAttachShader(asciiProgram,av);glAttachShader(asciiProgram,af);glLinkProgram(asciiProgram);glDeleteShader(av);glDeleteShader(af);
  glGetProgramiv(asciiProgram,GL_LINK_STATUS,a,0);if(a[0]==0)throw new IllegalStateException(glGetProgramInfoLog(asciiProgram));
  Bitmap atlas=Bitmap.createBitmap(32*16,48,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(atlas);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  p.setTypeface(Typeface.MONOSPACE);p.setTextSize(42);p.setColor(Color.WHITE);
  p.setTextAlign(Paint.Align.CENTER);
  String chars=" .:;-~=+!*ox%#@M";
  for(int i=0;i<16;i++)c.drawText(chars.substring(i,i+1),16+32*i,37,p);
  glGenTextures(1,a,0);tex=a[0];glBindTexture(GL_TEXTURE_2D,tex);
  GLUtils.texImage2D(GL_TEXTURE_2D,0,atlas,0);atlas.recycle();
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
  glGenBuffers(1,a,0);quad=a[0];glBindBuffer(GL_ARRAY_BUFFER,quad);
  FloatBuffer screen=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();screen.put(new float[]{-1,-1,1,-1,-1,1,1,1}).flip();glBufferData(GL_ARRAY_BUFFER,32,screen,GL_STATIC_DRAW);
  if(script!=null&&scene==null)scene=new Scene(this,script);
  if(scene!=null)scene.upload();
  glEnable(GL_DEPTH_TEST);glClearColor(0,0,0,1);
 }
 public void onSurfaceChanged(GL10 unused,int w,int h){
  if(failed)return;glViewport(0,0,w,h);
  int[] ids=new int[1];glGenTextures(1,ids,0);sceneColor=ids[0];glBindTexture(GL_TEXTURE_2D,sceneColor);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,null);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
  glGenRenderbuffers(1,ids,0);sceneDepth=ids[0];glBindRenderbuffer(GL_RENDERBUFFER,sceneDepth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,w,h);
  glGenFramebuffers(1,ids,0);sceneFbo=ids[0];glBindFramebuffer(GL_FRAMEBUFFER,sceneFbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,sceneColor,0);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,sceneDepth);
  if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("ASCII scene framebuffer unavailable");glBindFramebuffer(GL_FRAMEBUFFER,0);
  Matrix.perspectiveM(projection,0,67,w/(float)Math.max(h,1),.08f,105);
  cols=Math.max(1,w/9);rows=Math.max(1,h/15);
  glUniform2f(grid,w/(float)cols,h/(float)rows);
 }
 void request(int u,int v){
  long k=key(u,v);
  if(tiles.containsKey(k)||!pending.add(k))return;
  Tile t=new Tile(u,v,generation);
  worker.execute(()->{
   if(t.epoch!=generation)return;
   t.data=ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
   t.count=chunk(t.data,t.x,t.z);
   if(t.epoch==generation)ready.add(t);
  });
 }
 void stream(int cx,int cz){
  int[] id=new int[1];
  Iterator<Tile> it=tiles.values().iterator();
  while(it.hasNext()){
   Tile t=it.next();
   if(Math.abs(t.x-cx)>6||Math.abs(t.z-cz)>6){
    id[0]=t.id;glDeleteBuffers(1,id,0);it.remove();
   }
  }
  for(int i=0;i<4;i++){
   Tile t=ready.poll();if(t==null)break;
   if(t.epoch!=generation)continue;
   long k=key(t.x,t.z);pending.remove(k);
   if(t.count==0||Math.abs(t.x-cx)>6||Math.abs(t.z-cz)>6)continue;
   glGenBuffers(1,id,0);t.id=id[0];glBindBuffer(GL_ARRAY_BUFFER,t.id);
   glBufferData(GL_ARRAY_BUFFER,t.count*36,t.data,GL_STATIC_DRAW);
   t.data=null;tiles.put(k,t);
  }
  for(int r=0;r<=5&&pending.size()<10;r++)
   for(int a=-r;a<=r&&pending.size()<10;a++)
    for(int b=-r;b<=r&&pending.size()<10;b++)
     if(Math.max(Math.abs(a),Math.abs(b))==r)request(cx+a,cz+b);
 }
 public void onDrawFrame(GL10 unused){
  if(failed)return;
  try{render();}catch(RuntimeException|StackOverflowError e){fail(e);}
 }
 void render(){
  long now=System.nanoTime();
  if(last!=0&&now-last<1000000000L/limit-1500000L){
   java.util.concurrent.locks.LockSupport.parkNanos(1000000000L/limit-(now-last));
   now=System.nanoTime();
  }
  float dt=last==0?0:Math.min(.06f,(now-last)*1e-9f);last=now;
  float a=yaw,b=pitch,s=(float)Math.sin(a),q=(float)Math.cos(a),p=(float)Math.cos(b);
  float u=side,v=forward,d=dt*7/Math.max(1,(float)Math.hypot(u,v));
  float nx=x+(q*u+s*v)*d,nz=z+(s*u-q*v)*d;
  if(scene==null||scene.clear(nx,z))x=nx;
  if(scene==null||scene.clear(x,nz))z=nz;
  float y=ground(x,z)+1.65f;
  if(scene!=null)scene.tick(dt,y);
  stream((int)Math.floor(x/16),(int)Math.floor(z/16));
  Matrix.setLookAtM(camera,0,x,y,z,x+s*p,y+(float)Math.sin(b),z-q*p,0,1,0);
  Matrix.multiplyMM(vp,0,projection,0,camera,0);
  glUseProgram(program);lighting.apply(dt);glBindFramebuffer(GL_FRAMEBUFFER,sceneFbo);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
  glUniformMatrix4fv(uniform,1,false,vp,0);glUniform3f(eye,x,y,z);
  for(int i=0;i<3;i++)glEnableVertexAttribArray(i);
  for(Tile t:tiles.values()){
   float dx=t.x*16+8-x,dz=t.z*16+8-z;
   if(dx*dx+dz*dz>9409||(Math.abs(b)<.55f&&dx*s-dz*q< -18))continue;
   glBindBuffer(GL_ARRAY_BUFFER,t.id);
   for(int i=0;i<3;i++)glVertexAttribPointer(i,3,GL_FLOAT,false,36,i*12);
   glDrawArrays(GL_TRIANGLES,0,t.count);
  }
  if(scene!=null)scene.draw();
  glBindFramebuffer(GL_FRAMEBUFFER,0);glDisable(GL_DEPTH_TEST);glUseProgram(asciiProgram);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,sceneColor);
  glUniform1i(glGetUniformLocation(asciiProgram,"scene"),0);glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,tex);glUniform1i(glGetUniformLocation(asciiProgram,"atlas"),1);
  glUniform2f(glGetUniformLocation(asciiProgram,"grid"),cols,rows);glUniform2f(glGetUniformLocation(asciiProgram,"viewport"),view.getWidth(),view.getHeight());glUniform3f(glGetUniformLocation(asciiProgram,"ink"),.82f,.92f,.86f);
  glBindBuffer(GL_ARRAY_BUFFER,quad);int pos=glGetAttribLocation(asciiProgram,"position");glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,2,GL_FLOAT,false,8,0);glDrawArrays(GL_TRIANGLE_STRIP,0,4);glEnable(GL_DEPTH_TEST);
  hud(now);
 }
}
