package dev.ascii.engine;

import java.nio.*;
import static android.opengl.GLES20.*;

public final class GpuWorld {
    private static final String LIGHT_SPACE=
        "uniform vec2 shadowCenter;" +
        "vec3 lightSpace(vec3 p){vec3 q=p-vec3(shadowCenter.x,0.,shadowCenter.y);" +
        "vec3 dir=normalize(vec3(-.4,.8,-.3));vec3 right=normalize(vec3(.6,0.,-.8));" +
        "vec3 up=normalize(cross(dir,right));return vec3(dot(q,right)/45.,dot(q,up)/45.,.5-dot(q,dir)/120.);}";
    private static final String SHADOW_VERT=
        "attribute vec3 p;varying float d;"+LIGHT_SPACE+
        "void main(){vec3 v=lightSpace(p);d=v.z;gl_Position=vec4(v.xy,v.z*2.-1.,1.);}";
    private static final String SHADOW_FRAG=
        "precision highp float;varying float d;void main(){vec2 v=fract(d*vec2(1.,255.));v.x-=v.y/255.;gl_FragColor=vec4(v,0.,1.);}";
    private static final String VERT=
        "attribute vec3 p; attribute vec3 n; attribute vec3 rgb;attribute vec3 uvslot;varying vec3 texcoord; uniform vec3 eye; uniform vec2 angle; uniform vec2 lens;" +
        "uniform float farZ; varying vec3 col; varying vec3 normal; varying float dist;varying vec3 shadowCoord,worldPos;"+LIGHT_SPACE+
        "void main(){ vec3 q=p-eye; float cy=cos(angle.x),sy=sin(angle.x),cp=cos(angle.y),sp=sin(angle.y);" +
        "float x=q.x*cy-q.z*sy;float b=q.x*sy+q.z*cy;float y=q.y*cp-b*sp;float z=q.y*sp+b*cp;" +
        "gl_Position=vec4(x*lens.x,y*lens.y,((farZ+.05)/(farZ-.05))*z-(.1*farZ/(farZ-.05)),z);" +
        "col=rgb;normal=n;dist=z;worldPos=p;shadowCoord=lightSpace(p);texcoord=uvslot;}";
    private static final String FRAG=
        "precision highp float; varying vec3 col;varying vec3 normal;varying float dist;varying vec3 shadowCoord;" +
        "uniform float sun;uniform float farZ;uniform sampler2D shadowMap,materials;varying vec3 texcoord,worldPos;" +
        "uniform vec3 eye,pointColor[4];uniform vec4 pointPos[4];uniform vec2 specular;" +
        "float depthAt(vec2 uv){return dot(texture2D(shadowMap,uv).rg,vec2(1.,1./255.));}" +
        "void main(){float l=.22+.78*max(0.,dot(normalize(normal),normalize(vec3(-.4,.8,-.3))));" +
        "vec2 uv=shadowCoord.xy*.5+.5;float vis=1.;" +
        "if(uv.x>.002&&uv.y>.002&&uv.x<.998&&uv.y<.998&&shadowCoord.z>0.&&shadowCoord.z<1.){" +
        "vis=0.;for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){" +
        "float d=depthAt(uv+vec2(float(i),float(j))/512.);vis+=step(shadowCoord.z-.0025,d)/9.;}}" +
        "vec3 surface=col;if(texcoord.z>=0.){float id=floor(texcoord.z+.5);" +
        "vec2 tile=vec2(mod(id,4.),floor(id/4.));vec2 tileUV=fract(texcoord.xy);" +
        "tileUV=(tile+vec2(.016)+tileUV*.968)/vec2(4.,2.);surface*=texture2D(materials,tileUV).rgb;}" +
        "vec3 lit=surface*l*sun*(.35+.65*vis);vec3 n=normalize(normal),view=normalize(eye-worldPos);" +
        "for(int i=0;i<4;i++){vec3 d=pointPos[i].xyz-worldPos;float len=length(d),r=pointPos[i].w;" +
        "if(r>0.&&len<r&&len>.0001){vec3 dir=d/len;float att=(1.-len/r);att=att*att/(1.+len*len*.05);" +
        "float diffuse=max(0.,dot(n,dir));float spec=pow(max(0.,dot(n,normalize(dir+view))),specular.y)*specular.x;" +
        "lit+=pointColor[i]*att*(surface*diffuse+vec3(spec));}}" +
        "float fog=clamp(dist/farZ,0.,1.);gl_FragColor=vec4(lit*(1.-fog*.75),fog);}";
    private static final String SKY_VERT=
        "attribute vec2 p;varying vec2 uv;void main(){uv=p;gl_Position=vec4(p,1.,1.);}";
    private static final String SKY_FRAG=
        "precision highp float;varying vec2 uv;uniform vec3 tint;uniform vec2 angle;uniform float clock,clouds;" +
        "float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}" +
        "float valueNoise(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);" +
        "return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);}" +
        "void main(){float h=clamp(uv.y*.5+.5+angle.y*.2,0.,1.);" +
        "vec2 p=vec2(uv.x*2.+angle.x,uv.y*2.+angle.y)+vec2(clock*.025,0.);" +
        "float n=valueNoise(p*2.)*.65+valueNoise(p*5.)*.35;float cloud=smoothstep(.55,.9,n)*clouds;" +
        "gl_FragColor=vec4(tint*(.35+.65*h)+vec3(cloud)*.22,1.);}";
    private int skyProgram,skyPos,skyTint,skyAngle,skyClock,skyClouds;
    private final FloatBuffer skyQuad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private int program,fb,texture,depth,pa,na,ca,eye,angle,lens,farZ,sun,center,pointPos,pointColor,specular;
    private int shadowProgram,shadowFb,shadowTex,shadowDepth,shadowPos,shadowCenter,uvLoc,materialTex;
    private byte[] uploadedAtlas;private boolean materialReady;
    private FloatBuffer vertices;private int width,height;
    private int shader(int type,String source){
        int s=glCreateShader(type);glShaderSource(s,source);glCompileShader(s);
        int[] ok=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException(glGetShaderInfoLog(s));return s;
    }
    private int link(String vert,String frag){
        int v=shader(GL_VERTEX_SHADER,vert),f=shader(GL_FRAGMENT_SHADER,frag);
        int p=glCreateProgram();glAttachShader(p,v);glAttachShader(p,f);glLinkProgram(p);
        int[] a=new int[1];glGetProgramiv(p,GL_LINK_STATUS,a,0);glDeleteShader(v);glDeleteShader(f);
        if(a[0]==0)throw new IllegalStateException(glGetProgramInfoLog(p));return p;
    }
    public void create(){
        program=link(VERT,FRAG);shadowProgram=link(SHADOW_VERT,SHADOW_FRAG);skyProgram=link(SKY_VERT,SKY_FRAG);
        skyPos=glGetAttribLocation(skyProgram,"p");skyTint=glGetUniformLocation(skyProgram,"tint");
        skyAngle=glGetUniformLocation(skyProgram,"angle");skyClock=glGetUniformLocation(skyProgram,"clock");
        skyClouds=glGetUniformLocation(skyProgram,"clouds");
        skyQuad.position(0);skyQuad.put(new float[]{-1,-1,1,-1,-1,1,1,1});skyQuad.position(0);
        pa=glGetAttribLocation(program,"p");na=glGetAttribLocation(program,"n");ca=glGetAttribLocation(program,"rgb");
        eye=glGetUniformLocation(program,"eye");angle=glGetUniformLocation(program,"angle");lens=glGetUniformLocation(program,"lens");
        farZ=glGetUniformLocation(program,"farZ");sun=glGetUniformLocation(program,"sun");center=glGetUniformLocation(program,"shadowCenter");
        glUseProgram(program);glUniform1i(glGetUniformLocation(program,"shadowMap"),6);
        glUniform1i(glGetUniformLocation(program,"materials"),5);uvLoc=glGetAttribLocation(program,"uvslot");
        int[] mat=new int[1];glGenTextures(1,mat,0);materialTex=mat[0];uploadedAtlas=null;materialReady=false;
        pointPos=glGetUniformLocation(program,"pointPos[0]");pointColor=glGetUniformLocation(program,"pointColor[0]");
        specular=glGetUniformLocation(program,"specular");
        shadowPos=glGetAttribLocation(shadowProgram,"p");shadowCenter=glGetUniformLocation(shadowProgram,"shadowCenter");
        int[] a=new int[1];glGenFramebuffers(1,a,0);fb=a[0];glGenTextures(1,a,0);texture=a[0];glGenRenderbuffers(1,a,0);depth=a[0];
        glGenFramebuffers(1,a,0);shadowFb=a[0];glGenTextures(1,a,0);shadowTex=a[0];glGenRenderbuffers(1,a,0);shadowDepth=a[0];
        glActiveTexture(GL_TEXTURE6);glBindTexture(GL_TEXTURE_2D,shadowTex);
        params(GL_NEAREST);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,512,512,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        glBindRenderbuffer(GL_RENDERBUFFER,shadowDepth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT16,512,512);
        glBindFramebuffer(GL_FRAMEBUFFER,shadowFb);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,shadowTex,0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,shadowDepth);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Shadow framebuffer");
        glBindFramebuffer(GL_FRAMEBUFFER,0);width=height=0;
    }
    private void params(int filter){
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }
    private void resize(int w,int h){
        if(width==w&&height==h)return;width=w;height=h;
        glActiveTexture(GL_TEXTURE3);glBindTexture(GL_TEXTURE_2D,texture);params(GL_LINEAR);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        glBindRenderbuffer(GL_RENDERBUFFER,depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT16,w,h);
        glBindFramebuffer(GL_FRAMEBUFFER,fb);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depth);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Scene framebuffer");
    }
    private void attribute(int loc,int offset){
        vertices.position(offset);glEnableVertexAttribArray(loc);glVertexAttribPointer(loc,3,GL_FLOAT,false,48,vertices);
    }
    public int render(float[] data,double x,double y,double z,double yaw,double pitch,double fov,double fog,double light,int w,int h,int screenW,int screenH,byte[] atlas,float[] sky,float clock,float clouds,GpuTimer timer,float[] lights,float[] colors,float specStrength,float shininess){
        resize(w,h);glEnable(GL_DEPTH_TEST);glDisable(GL_DITHER);
        if(data.length>0){
            if(vertices==null||vertices.capacity()<data.length)vertices=ByteBuffer.allocateDirect(data.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            vertices.clear();vertices.put(data);vertices.flip();
        }
        timer.begin(0);
        glBindFramebuffer(GL_FRAMEBUFFER,shadowFb);glViewport(0,0,512,512);glClearColor(1,1,1,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        if(data.length>0){
            glUseProgram(shadowProgram);glUniform2f(shadowCenter,(float)x,(float)z+15);
            attribute(shadowPos,0);glDrawArrays(GL_TRIANGLES,0,data.length/12);glDisableVertexAttribArray(shadowPos);
        }
        timer.end();timer.begin(1);
        glBindFramebuffer(GL_FRAMEBUFFER,fb);glViewport(0,0,w,h);glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        if(sky[0]>0||sky[1]>0||sky[2]>0||clouds>0){
            glDisable(GL_DEPTH_TEST);glUseProgram(skyProgram);
            glUniform3f(skyTint,sky[0],sky[1],sky[2]);glUniform2f(skyAngle,(float)yaw,(float)pitch);
            glUniform1f(skyClock,clock);glUniform1f(skyClouds,clouds);
            skyQuad.position(0);glEnableVertexAttribArray(skyPos);glVertexAttribPointer(skyPos,2,GL_FLOAT,false,0,skyQuad);
            glDrawArrays(GL_TRIANGLE_STRIP,0,4);glDisableVertexAttribArray(skyPos);glEnable(GL_DEPTH_TEST);
        }
        if(data.length>0){
            glUseProgram(program);glActiveTexture(GL_TEXTURE6);glBindTexture(GL_TEXTURE_2D,shadowTex);
            glUniform2f(center,(float)x,(float)z+15);glUniform3f(eye,(float)x,(float)y,(float)z);
            glUniform4fv(pointPos,4,lights,0);glUniform3fv(pointColor,4,colors,0);glUniform2f(specular,specStrength,shininess);
            glUniform2f(angle,(float)yaw,(float)pitch);
            float sx=(float)(1/Math.tan(Math.toRadians(fov/2)));
            glUniform2f(lens,sx,sx*screenW/Math.max(1,screenH));glUniform1f(farZ,(float)Math.max(1,fog));glUniform1f(sun,(float)light);
            glActiveTexture(GL_TEXTURE5);glBindTexture(GL_TEXTURE_2D,materialTex);
            if(uploadedAtlas!=atlas||!materialReady){
                params(GL_LINEAR);
                ByteBuffer pixels=null;if(atlas!=null){pixels=ByteBuffer.allocateDirect(atlas.length);pixels.put(atlas).flip();}
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,512,256,0,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
                uploadedAtlas=atlas;materialReady=true;
            }
            attribute(pa,0);attribute(na,3);attribute(ca,6);attribute(uvLoc,9);glDrawArrays(GL_TRIANGLES,0,data.length/12);
            glDisableVertexAttribArray(pa);glDisableVertexAttribArray(na);glDisableVertexAttribArray(ca);glDisableVertexAttribArray(uvLoc);
        }
        timer.end();glDisable(GL_DEPTH_TEST);glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,screenW,screenH);return texture;
    }
}
