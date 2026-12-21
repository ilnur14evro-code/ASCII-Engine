package dev.ascii.engine;

import android.content.Context;
import android.graphics.*;
import android.opengl.*;
import java.nio.*;
import static android.opengl.GLES20.*;

public final class GlyphSurface extends GLSurfaceView implements GLSurfaceView.Renderer {
    private static final String VERT=
        "attribute vec2 pos; varying vec2 uv; void main(){ uv=vec2(pos.x*.5+.5, .5-pos.y*.5); gl_Position=vec4(pos,0.,1.); }";
    private static final String FRAG=
        "precision highp float; varying vec2 uv; uniform sampler2D cells; uniform sampler2D ink; uniform sampler2D atlas; uniform vec2 grid;" +
        "void main(){ vec2 p=min(uv*grid,grid-vec2(.0001)); vec2 cell=floor(p); vec2 at=(cell+.5)/grid;" +
        "float glyph=floor(texture2D(cells,at).r*255.+.5); vec2 tile=vec2(mod(glyph,16.),floor(glyph/16.));" +
        "vec2 local=clamp(fract(p),vec2(.001),vec2(.999)); float a=texture2D(atlas,(tile+local)/vec2(16.,6.)).a;" +
        "gl_FragColor=vec4(texture2D(ink,at).rgb*a,1.); }";
    private final FloatBuffer quad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private int program,pos,gridLoc;private final int[] textures=new int[3];
    private int width=1,height=1;
    private static final class Frame {
        final int w,h; final byte[] glyph,color;
        Frame(int w,int h,byte[] glyph,byte[] color){this.w=w;this.h=h;this.glyph=glyph;this.color=color;}
    }
    private volatile Frame latest; private Frame uploaded;
    private ByteBuffer glyphBuffer,colorBuffer;
    public GlyphSurface(Context c){
        super(c);quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).position(0);
        setEGLContextClientVersion(2);setRenderer(this);setRenderMode(RENDERMODE_WHEN_DIRTY);
    }
    public void submit(int w,int h,char[] chars,int[] colors,boolean colored){
        byte[] g=new byte[w*h*4],c=new byte[w*h*4];
        for(int i=0;i<w*h;i++){
            int ch=chars[i];g[i*4]=(byte)(ch>=32&&ch<=126?ch-32:31);g[i*4+3]=(byte)255;
            int rgb=colored?colors[i]:0xffdddddd;
            c[i*4]=(byte)(rgb>>16);c[i*4+1]=(byte)(rgb>>8);c[i*4+2]=(byte)rgb;c[i*4+3]=(byte)255;
        }
        latest=new Frame(w,h,g,c);requestRender();
    }
    private int shader(int type,String source){
        int s=glCreateShader(type);glShaderSource(s,source);glCompileShader(s);
        int[] ok=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0){String err=glGetShaderInfoLog(s);glDeleteShader(s);throw new IllegalStateException(err);}return s;
    }
    public void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 unused,javax.microedition.khronos.egl.EGLConfig config){
        int v=shader(GL_VERTEX_SHADER,VERT),f=shader(GL_FRAGMENT_SHADER,FRAG);
        program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);glLinkProgram(program);
        int[] ok=new int[1];glGetProgramiv(program,GL_LINK_STATUS,ok,0);
        glDeleteShader(v);glDeleteShader(f);if(ok[0]==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        glUseProgram(program);pos=glGetAttribLocation(program,"pos");gridLoc=glGetUniformLocation(program,"grid");
        glUniform1i(glGetUniformLocation(program,"cells"),0);glUniform1i(glGetUniformLocation(program,"ink"),1);
        glUniform1i(glGetUniformLocation(program,"atlas"),2);glGenTextures(3,textures,0);
        for(int i=0;i<3;i++){
            glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,textures[i]);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,i==2?GL_LINEAR:GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,i==2?GL_LINEAR:GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        }
        Bitmap b=Bitmap.createBitmap(16*32,6*64,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.MONOSPACE);p.setTextSize(44);p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);
        float baseline=32-(p.ascent()+p.descent())/2;
        for(int i=0;i<95;i++)canvas.drawText(String.valueOf((char)(i+32)),(i%16)*32+16,(i/16)*64+baseline,p);
        glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,textures[2]);GLUtils.texImage2D(GL_TEXTURE_2D,0,b,0);
        b.recycle();uploaded=null;
    }
    public void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 unused,int w,int h){
        width=w;height=h;glViewport(0,0,w,h);
    }
    private ByteBuffer buffer(ByteBuffer b,byte[] bytes){
        if(b==null||b.capacity()<bytes.length)b=ByteBuffer.allocateDirect(bytes.length);
        b.clear();b.put(bytes);b.flip();return b;
    }
    public void onDrawFrame(javax.microedition.khronos.opengles.GL10 unused){
        glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
        Frame frame=latest;if(frame==null)return;
        glUseProgram(program);
        if(uploaded!=frame){
            glyphBuffer=buffer(glyphBuffer,frame.glyph);colorBuffer=buffer(colorBuffer,frame.color);
            for(int i=0;i<2;i++){
                glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,textures[i]);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,frame.w,frame.h,0,GL_RGBA,GL_UNSIGNED_BYTE,i==0?glyphBuffer:colorBuffer);
            }uploaded=frame;
        }
        glUniform2f(gridLoc,frame.w,frame.h);quad.position(0);
        glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,2,GL_FLOAT,false,0,quad);
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);glDisableVertexAttribArray(pos);
    }
}
