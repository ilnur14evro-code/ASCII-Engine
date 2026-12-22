package dev.ascii.engine;

import android.content.Context;
import android.graphics.*;
import android.opengl.*;
import java.nio.*;
import java.util.concurrent.*;
import static android.opengl.GLES20.*;

public final class GlyphSurface extends GLSurfaceView implements GLSurfaceView.Renderer {
    private static final String VERT=
        "attribute vec2 pos; varying vec2 uv; void main(){ uv=vec2(pos.x*.5+.5, .5-pos.y*.5); gl_Position=vec4(pos,0.,1.); }";
    private static final String FRAG=
        "precision highp float; varying vec2 uv; uniform sampler2D cells,ink,atlas,world,ramp,history; uniform vec2 grid;" +
        "uniform float colored,encode,historyValid,viewMode,paletteMode,stability;" +
        "uniform vec3 eyeDelta;uniform vec2 anglesNow,anglesPrev,lensNow,lensPrev,farPair;" +
        "vec4 reproject(vec2 q,float depth){float z=depth*farPair.x;" +
        "vec3 v=vec3((q*2.-1.)*lensNow*z,z);float c=cos(anglesNow.y),s=sin(anglesNow.y);" +
        "float y=v.y*c+v.z*s;float b=-v.y*s+v.z*c;" +
        "c=cos(anglesNow.x);s=sin(anglesNow.x);vec3 w=vec3(v.x*c+b*s,y,-v.x*s+b*c);" +
        "if(depth<.999)w+=eyeDelta;" +
        "c=cos(anglesPrev.x);s=sin(anglesPrev.x);float x=w.x*c-w.z*s;b=w.x*s+w.z*c;" +
        "c=cos(anglesPrev.y);s=sin(anglesPrev.y);y=w.y*c-b*s;z=w.y*s+b*c;" +
        "if(z<=.05)return vec4(-1.);vec2 uvp=.5+.5*vec2(x,y)/(z*lensPrev);" +
        "if(any(lessThan(uvp,vec2(0.)))||any(greaterThan(uvp,vec2(1.))))return vec4(-1.);" +
        "vec4 h=texture2D(history,uvp);float expected=depth>=.999?1.:z/farPair.y;" +
        "if(h.b<=0.||abs(h.b-expected)>.016+expected*.02)return vec4(-1.);return h;}" +
        "vec3 pal(vec3 c){vec3 best=vec3(0.);float err=100.; {vec3 v=vec3(0.0,0.0,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.5019607843137255,0.0,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,0.5019607843137255,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.5019607843137255,0.5019607843137255,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,0.0,0.5019607843137255);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.5019607843137255,0.0,0.5019607843137255);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,0.5019607843137255,0.5019607843137255);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.7529411764705882,0.7529411764705882,0.7529411764705882);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.5019607843137255,0.5019607843137255,0.5019607843137255);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(1.0,0.0,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,1.0,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(1.0,1.0,0.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,0.0,1.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(1.0,0.0,1.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(0.0,1.0,1.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}} {vec3 v=vec3(1.0,1.0,1.0);float e=dot(c-v,c-v);if(e<err){err=e;best=v;}}return best;}float level(float c){float v=c*255.;return (v<47.5?0.:v<115.?95.:v<155.?135.:v<195.?175.:v<235.?215.:255.)/255.;}vec3 quant(vec3 c){if(paletteMode<.5)return vec3(.8667);if(paletteMode<1.5)return pal(c);if(paletteMode<2.5){vec3 q=vec3(level(c.r),level(c.g),level(c.b));float g=clamp(floor((dot(c,vec3(.2126,.7152,.0722))*255.-8.)/10.+.5),0.,23.);vec3 gray=vec3((8.+10.*g)/255.);vec3 base=pal(c);vec3 best=distance(c,gray)<distance(c,q)?gray:q;return distance(c,base)<distance(c,best)?base:best;}if(paletteMode>3.5)return vec3(dot(c,vec3(.2126,.7152,.0722)));return c;}" +
        "float lum(vec3 c){return dot(c,vec3(.2126,.7152,.0722));}" +
        "void main(){ vec2 p=min(uv*grid,grid-vec2(.0001)); vec2 cell=floor(p); vec2 at=(cell+.5)/grid;" +
        "if(encode<.5&&viewMode>.5&&viewMode<1.5){gl_FragColor=vec4(texture2D(world,vec2(uv.x,1.-uv.y)).rgb,1.);return;}" +
        "if(encode<.5&&viewMode>3.5&&viewMode<4.5){float z=texture2D(world,vec2(uv.x,1.-uv.y)).a;gl_FragColor=vec4(vec3(z),1.);return;}" +
        "float glyph=floor(texture2D(cells,at).r*255.+.5); vec3 color=texture2D(ink,at).rgb;float l=0.;bool isWorldCell=glyph>254.;" +
        "if(glyph>254.){vec2 q=vec2(at.x,1.-at.y);vec2 stepv=vec2(.3)/grid;" +
        "vec2 off=vec2(.25)/grid;vec3 base=(texture2D(world,q+off).rgb+texture2D(world,q-off).rgb+texture2D(world,q+vec2(off.x,-off.y)).rgb+texture2D(world,q+vec2(-off.x,off.y)).rgb)*.25;l=lum(base);" +
        "float a=lum(texture2D(world,q+vec2(stepv.x,0.)).rgb),b=lum(texture2D(world,q-vec2(stepv.x,0.)).rgb);" +
        "float c=lum(texture2D(world,q+vec2(0.,stepv.y)).rgb),d=lum(texture2D(world,q-vec2(0.,stepv.y)).rgb);" +
        "float da=texture2D(world,q+vec2(stepv.x,0.)).a,db=texture2D(world,q-vec2(stepv.x,0.)).a;" +
        "float dc=texture2D(world,q+vec2(0.,stepv.y)).a,dd=texture2D(world,q-vec2(0.,stepv.y)).a;" +
        "l=(l*2.+a+b+c+d)/6.;l=clamp(l+min(.18,(abs(a-b)+abs(c-d))*.22)+min(.1,(abs(da-db)+abs(dc-dd))*.3),0.,1.);" +
        "float oldGlyph=0.;float delta=1.;" +
        "if(encode>1.5&&historyValid>.5){vec4 prev=reproject(q,texture2D(world,q).a);if(prev.r>=0.){delta=abs(l-prev.r);oldGlyph=floor(prev.g*255.+.5);if(delta<.08*stability)l=mix(l,prev.r,.65*stability);}}" +
        "glyph=floor(texture2D(ramp,vec2((floor(l*255.)+.5)/256.,.5)).r*255.+.5);" +
        "if(encode>1.5&&historyValid>.5&&delta<.018*stability)glyph=oldGlyph;" +
        "if(encode<1.5&&historyValid>.5)glyph=floor(texture2D(history,q).g*255.+.5);" +
        "color=colored>.5?base:vec3(.8667);}" +
        "if(encode>1.5){gl_FragColor=vec4(l,glyph/255.,isWorldCell?texture2D(world,vec2(at.x,1.-at.y)).a:0.,1.);return;}" +
        "if(encode>.5){gl_FragColor=vec4(glyph/255.,0.,0.,1.);return;}" +
        "if(viewMode>1.5&&viewMode<2.5){gl_FragColor=vec4(vec3(l),1.);return;}" +
        "if(viewMode>2.5&&viewMode<3.5){gl_FragColor=vec4(vec3(glyph/94.),1.);return;}" +
         "if(viewMode>4.5&&viewMode<5.5){vec2 f=fract(p);gl_FragColor=vec4(fract(cell.x/16.),fract(cell.y/16.),mod(cell.x+cell.y,2.)*.65+.2,1.);return;}" +
        "if(viewMode>5.5&&viewMode<6.5){vec2 f=fract(p);float g=mod(cell.x+cell.y*16.,95.);vec2 t=vec2(mod(g,16.),floor(g/16.));float a=texture2D(atlas,(t+f)/vec2(16.,6.)).a;gl_FragColor=vec4(vec3(a),1.);return;}" +
        "if(viewMode>6.5){gl_FragColor=vec4(quant(color),1.);return;}" +
        "vec2 tile=vec2(mod(glyph,16.),floor(glyph/16.));vec2 local=clamp(fract(p),vec2(.001),vec2(.999));" +
        "float alpha=texture2D(atlas,(tile+local)/vec2(16.,6.)).a;gl_FragColor=vec4(quant(color)*alpha,1.);}";
    private final FloatBuffer quad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final GpuWorld world=new GpuWorld();
    private final GpuTimer timer=new GpuTimer();
    public void gpuTiming(boolean enabled){timer.enable(enabled);requestRender();}
    public String gpuProfile(){
        if(!timer.available())return "GPU-таймер недоступен";
        double[] v=timer.values();
        if(v[0]<0||v[1]<0||v[2]<0||v[3]<0)return "GPU · ожидание замера";
        return String.format(java.util.Locale.ROOT,"GPU: тени %.2f · сцена %.2f · глифы %.2f · вывод %.2f мс",v[0],v[1],v[2],v[3]);
    }
    private int program,pos,gridLoc,colorLoc,encodeLoc,historyValidLoc,viewModeLoc,paletteLoc,stabilityLoc,deltaLoc,nowLoc,prevLoc,lensNowLoc,lensPrevLoc,farLoc;
    private volatile int viewMode,paletteMode=3;
    private volatile float stability=.7f;
    public void stability(float value){stability=Math.max(0,Math.min(1,value));requestRender();}
    public void paletteMode(int mode){paletteMode=Math.max(0,Math.min(7,mode));requestRender();}
    public void viewMode(int mode){viewMode=Math.max(0,Math.min(7,mode));requestRender();}
    private final int[] historyTex=new int[2],historyFb=new int[2];
    private int historyW,historyH,historyIndex;private Frame historyFrame;private final int[] textures=new int[5];
    private int width=1,height=1;
    public static final class Scene {
        final float[] vertices,sky,lights,lightColors;final float clock,clouds,specStrength,shininess;final byte[] atlas;final double x,y,z,yaw,pitch,fov,fog,light;final String ramp;
        public Scene(float[] vertices,double x,double y,double z,double yaw,double pitch,double fov,double fog,double light,String ramp,byte[] atlas,float[] sky,float clock,float clouds,float[] lights,float[] lightColors,float specStrength,float shininess){
            this.lights=lights;this.lightColors=lightColors;this.specStrength=specStrength;this.shininess=shininess;
            this.sky=sky;this.clock=clock;this.clouds=clouds;this.atlas=atlas;this.vertices=vertices;this.x=x;this.y=y;this.z=z;this.yaw=yaw;this.pitch=pitch;this.fov=fov;this.fog=fog;this.light=light;this.ramp=ramp;
        }
    }
    private static final class Frame {
        final int w,h;final byte[] glyph,color;final boolean colored;final Scene scene;
        Frame(int w,int h,byte[] glyph,byte[] color,boolean colored,Scene scene){
            this.w=w;this.h=h;this.glyph=glyph;this.color=color;this.colored=colored;this.scene=scene;
        }
    }
    private volatile Frame latest,uploaded;
    private final java.util.concurrent.atomic.AtomicBoolean captureRequested=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile char[] captured;private volatile int capturedWidth,capturedHeight;
    private ByteBuffer glyphBuffer,colorBuffer;
    public GlyphSurface(Context c){
        super(c);quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).position(0);
        setEGLContextClientVersion(2);setRenderer(this);setRenderMode(RENDERMODE_WHEN_DIRTY);
    }
    public void submit(int w,int h,char[] chars,int[] colors,double[] depth,boolean colored,Scene scene){
        byte[] g=new byte[w*h*4],c=new byte[w*h*4];
        for(int i=0;i<w*h;i++){
            int ch=chars[i];g[i*4]=(byte)(depth[i]>.01?255:ch>=32&&ch<=126?ch-32:31);g[i*4+3]=(byte)255;
            int rgb=colors[i];c[i*4]=(byte)(rgb>>16);c[i*4+1]=(byte)(rgb>>8);c[i*4+2]=(byte)rgb;c[i*4+3]=(byte)255;
        }
        latest=new Frame(w,h,g,c,colored,scene);requestRender();
    }
    private int shader(int type,String source){
        int s=glCreateShader(type);glShaderSource(s,source);glCompileShader(s);
        int[] ok=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0){String err=glGetShaderInfoLog(s);glDeleteShader(s);throw new IllegalStateException(err);}return s;
    }
    private void texture(int unit,int filter){
        glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,textures[unit]);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }
    public void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 unused,javax.microedition.khronos.egl.EGLConfig config){
        timer.init();
        int v=shader(GL_VERTEX_SHADER,VERT),f=shader(GL_FRAGMENT_SHADER,FRAG);
        program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);glLinkProgram(program);
        int[] ok=new int[1];glGetProgramiv(program,GL_LINK_STATUS,ok,0);
        glDeleteShader(v);glDeleteShader(f);if(ok[0]==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        glUseProgram(program);pos=glGetAttribLocation(program,"pos");gridLoc=glGetUniformLocation(program,"grid");
        colorLoc=glGetUniformLocation(program,"colored");encodeLoc=glGetUniformLocation(program,"encode");
        historyValidLoc=glGetUniformLocation(program,"historyValid");viewModeLoc=glGetUniformLocation(program,"viewMode");paletteLoc=glGetUniformLocation(program,"paletteMode");stabilityLoc=glGetUniformLocation(program,"stability");
        deltaLoc=glGetUniformLocation(program,"eyeDelta");nowLoc=glGetUniformLocation(program,"anglesNow");
        prevLoc=glGetUniformLocation(program,"anglesPrev");lensNowLoc=glGetUniformLocation(program,"lensNow");
        lensPrevLoc=glGetUniformLocation(program,"lensPrev");farLoc=glGetUniformLocation(program,"farPair");
        String[] names={"cells","ink","atlas","world","ramp"};
        glUniform1i(glGetUniformLocation(program,"history"),7);
        for(int i=0;i<names.length;i++)glUniform1i(glGetUniformLocation(program,names[i]),i);
        glGenTextures(5,textures,0);for(int i=0;i<5;i++)texture(i,i==2||i==3?GL_LINEAR:GL_NEAREST);
        Bitmap b=Bitmap.createBitmap(16*32,6*64,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.MONOSPACE);p.setTextSize(44);p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);
        float baseline=32-(p.ascent()+p.descent())/2;
        for(int i=0;i<95;i++)canvas.drawText(String.valueOf((char)(i+32)),(i%16)*32+16,(i/16)*64+baseline,p);
        texture(2,GL_NEAREST);GLUtils.texImage2D(GL_TEXTURE_2D,0,b,0);b.recycle();
        glGenTextures(2,historyTex,0);glGenFramebuffers(2,historyFb,0);
        historyW=historyH=0;historyFrame=null;world.create();uploaded=null;
    }
    public void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 unused,int w,int h){width=w;height=h;glViewport(0,0,w,h);}
    private ByteBuffer buffer(ByteBuffer b,byte[] bytes){
        if(b==null||b.capacity()<bytes.length)b=ByteBuffer.allocateDirect(bytes.length);
        b.clear();b.put(bytes);b.flip();return b;
    }
    private void prepare(Frame frame){
        Scene sc=frame.scene;
        int tex=world.render(sc.vertices,sc.x,sc.y,sc.z,sc.yaw,sc.pitch,sc.fov,sc.fog,sc.light,
            Math.max(32,frame.w*4),Math.max(32,frame.h*8),width,height,sc.atlas,sc.sky,sc.clock,sc.clouds,timer,sc.lights,sc.lightColors,sc.specStrength,sc.shininess);
        glUseProgram(program);texture(3,GL_LINEAR);glBindTexture(GL_TEXTURE_2D,tex);
        if(uploaded!=frame){
            glyphBuffer=buffer(glyphBuffer,frame.glyph);colorBuffer=buffer(colorBuffer,frame.color);
            for(int i=0;i<2;i++){
                texture(i,GL_NEAREST);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,frame.w,frame.h,0,GL_RGBA,GL_UNSIGNED_BYTE,i==0?glyphBuffer:colorBuffer);
            }
            byte[] lut=new byte[256*4];String ramp=sc.ramp;
            for(int i=0;i<256;i++){
                int ch=ramp.charAt(Math.min(ramp.length()-1,(int)(i/256.0*ramp.length())));
                lut[i*4]=(byte)(ch>=32&&ch<=126?ch-32:31);lut[i*4+3]=(byte)255;
            }
            texture(4,GL_NEAREST);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,256,1,0,GL_RGBA,GL_UNSIGNED_BYTE,buffer(null,lut));
            uploaded=frame;
        }
        glUniform2f(gridLoc,frame.w,frame.h);glUniform1f(colorLoc,frame.colored?1:0);
        Scene prev=historyFrame==null?sc:historyFrame.scene;
        float aspect=width/(float)Math.max(1,height);
        float tn=(float)Math.tan(Math.toRadians(sc.fov/2)),tp=(float)Math.tan(Math.toRadians(prev.fov/2));
        glUniform3f(deltaLoc,(float)(sc.x-prev.x),(float)(sc.y-prev.y),(float)(sc.z-prev.z));
        glUniform2f(nowLoc,(float)sc.yaw,(float)sc.pitch);glUniform2f(prevLoc,(float)prev.yaw,(float)prev.pitch);
        glUniform2f(lensNowLoc,tn,tn/aspect);glUniform2f(lensPrevLoc,tp,tp/aspect);
        glUniform2f(farLoc,(float)Math.max(1,sc.fog),(float)Math.max(1,prev.fog));
        glUniform1f(stabilityLoc,stability);timer.begin(2);updateHistory(frame);timer.end();
    }
    private void updateHistory(Frame frame){
        if(historyFrame==frame){
            glActiveTexture(GL_TEXTURE7);glBindTexture(GL_TEXTURE_2D,historyTex[historyIndex]);
            glUniform1f(historyValidLoc,1);return;
        }
        boolean valid=historyW==frame.w&&historyH==frame.h&&historyFrame!=null;
        if(valid){
            Scene a=historyFrame.scene,b=frame.scene;
            double distance=Math.hypot(Math.hypot(a.x-b.x,a.y-b.y),a.z-b.z);
            double turn=Math.hypot(Math.atan2(Math.sin(a.yaw-b.yaw),Math.cos(a.yaw-b.yaw)),a.pitch-b.pitch);
            valid=distance<5&&turn<.7&&a.ramp.equals(b.ramp)&&Math.abs(a.fov-b.fov)<.01&&Math.abs(a.fog-b.fog)<.01;
        }
        if(historyW!=frame.w||historyH!=frame.h){
            historyW=frame.w;historyH=frame.h;
            for(int i=0;i<2;i++){
                glActiveTexture(GL_TEXTURE7);glBindTexture(GL_TEXTURE_2D,historyTex[i]);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,historyW,historyH,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
                glBindFramebuffer(GL_FRAMEBUFFER,historyFb[i]);
                glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,historyTex[i],0);
                if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
                    throw new IllegalStateException("History framebuffer");
            }
        }
        int next=1-historyIndex;
        glActiveTexture(GL_TEXTURE7);glBindTexture(GL_TEXTURE_2D,historyTex[historyIndex]);
        glBindFramebuffer(GL_FRAMEBUFFER,historyFb[next]);glViewport(0,0,frame.w,frame.h);
        glDisable(GL_DITHER);glUniform1f(historyValidLoc,valid?1:0);glUniform1f(encodeLoc,2);quad();
        glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,width,height);glEnable(GL_DITHER);
        historyIndex=next;historyFrame=frame;
        glActiveTexture(GL_TEXTURE7);glBindTexture(GL_TEXTURE_2D,historyTex[historyIndex]);
        glUniform1f(historyValidLoc,1);glUniform1f(encodeLoc,0);
    }
    private void quad(){
        quad.position(0);glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,2,GL_FLOAT,false,0,quad);
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);glDisableVertexAttribArray(pos);
    }
    public void onDrawFrame(javax.microedition.khronos.opengles.GL10 unused){
        glDisable(GL_SCISSOR_TEST);glDisable(GL_BLEND);glDisable(GL_DEPTH_TEST);timer.poll();Frame frame=latest;glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);if(frame==null)return;
        prepare(frame);glUniform1f(viewModeLoc,viewMode);glUniform1f(paletteLoc,paletteMode);glUniform1f(encodeLoc,0);timer.begin(3);quad();timer.end();
        if(captureRequested.getAndSet(false))capture(frame);
    }
    public char cell(int x,int y){
        if(captureRequested.compareAndSet(false,true))requestRender();char[] data=captured;int w=capturedWidth,h=capturedHeight;
        if(data==null||x<0||y<0||x>=w||y>=h||y*w+x>=data.length)return ' ';
        return data[y*w+x];
    }
    private char[] capture(Frame frame){
        int[] fb=new int[1],tex=new int[1];char[] result=null;
        try{
            glGenFramebuffers(1,fb,0);glGenTextures(1,tex,0);
            glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,tex[0]);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,frame.w,frame.h,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
            glBindFramebuffer(GL_FRAMEBUFFER,fb[0]);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex[0],0);
            if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)return null;
            glBindTexture(GL_TEXTURE_2D,textures[0]);glViewport(0,0,frame.w,frame.h);glDisable(GL_DITHER);
            glUniform1f(encodeLoc,1);quad();
            ByteBuffer pixels=ByteBuffer.allocateDirect(frame.w*frame.h*4);
            glReadPixels(0,0,frame.w,frame.h,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
            result=new char[frame.w*frame.h];
            for(int y=0;y<frame.h;y++)for(int x=0;x<frame.w;x++){
                int glyph=pixels.get(((frame.h-1-y)*frame.w+x)*4)&255;
                result[y*frame.w+x]=(char)(32+Math.min(94,glyph));
            }
            capturedWidth=frame.w;capturedHeight=frame.h;captured=result;
        }finally{
            glEnable(GL_DITHER);glUniform1f(encodeLoc,0);glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,width,height);
            if(fb[0]!=0)glDeleteFramebuffers(1,fb,0);if(tex[0]!=0)glDeleteTextures(1,tex,0);
        }
        return result;
    }
    public void exportTextAsync(String fallback, java.util.function.Consumer<String> result) {
        queueEvent(() -> {
            String output=fallback;
            try {
                Frame frame=latest;
                if(frame!=null) {
                    prepare(frame);
                    char[] chars=capture(frame);
                    if(chars!=null) {
                        StringBuilder text=new StringBuilder();
                        for(int y=0;y<frame.h;y++) {
                            text.append(chars,y*frame.w,frame.w);
                            text.append('\n');
                        }
                        output=text.toString();
                    }
                }
            } catch(RuntimeException ignored) {
                // Keep the CPU frame if GPU capture is unavailable.
            }
            String capturedText=output;
            post(() -> result.accept(capturedText));
        });
        requestRender();
    }
}
