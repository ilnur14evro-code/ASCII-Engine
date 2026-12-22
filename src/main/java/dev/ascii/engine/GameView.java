package dev.ascii.engine;

import android.content.Context;
import android.graphics.*;
import android.hardware.*;
import android.media.MediaPlayer;
import android.os.*;
import android.view.*;
import org.luaj.vm2.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.Path;
import java.util.*;

public final class GameView extends android.widget.FrameLayout implements SensorEventListener, Choreographer.FrameCallback {
    private dev.ascii.engine.runtime.GameRuntime lua; private final Path root; private final Saves saves; private final String id;
    private final World world=new World();
    private final SceneTools tools=new SceneTools();
    private final Terrain terrain=new Terrain();
    private final TextureAtlas textures=new TextureAtlas();
    private final Map<Integer,Integer> materials=new HashMap<>();
    private final Map<Integer,Vehicle> vehicles=new HashMap<>();
    private double rain,day=1;
    private final Map<Integer,float[]> pointLights=new LinkedHashMap<>();
    private float specStrength,shininess=24;
    private final float[] sky={0,0,0};private float clouds;
    private double previousCamX,previousCamZ;
    private final GroundStreamer groundStreamer=new GroundStreamer();
    private final Map<Integer,SceneTools.Mesh> meshes=new HashMap<>();
    private final Map<Integer,SkeletalRig> rigs=new HashMap<>();
    private final Map<Integer,TreeMap<Double,SceneTools.Mesh>> meshLods=new HashMap<>();
    private final Map<Integer,Double> activeLod=new HashMap<>();
    private final Map<Integer,Integer> sphereLod=new HashMap<>();
    private SkeletalRig rig(int id){SkeletalRig r=rigs.get(id);if(r==null)throw new LuaError("Скелет не загружен");return r;}
    private final Map<Integer,Double> animations=new HashMap<>();
    private final Animations tracks=new Animations();
    private double sun=1, fogStart=0; private boolean ground=false; private long seed;
    private final Paint paint=new Paint(); private final Map<Integer,PointF> touches=new LinkedHashMap<>();
    private final Map<String,MediaPlayer> audio=new HashMap<>();
    private final Map<String,double[]> soundPositions=new HashMap<>();
    private final Set<String> readyAudio=new HashSet<>();
    private final int fpsLimit;private long lastFrame;private double frameMs;
    private final SensorManager sensors; private float gx,gy,gz,rx,ry,rz;
    private final GlyphSurface surface;
    private final TouchControls controls;
    private long downTime,lastTap;private float downX,downY,lastTapX,lastTapY,pinch;private String gesture="";
    private int w=100,h=50; private char[] cells; private int[] colors; private double[] depth;
    private int[] palette={0xffdddddd};
    private String ramp=" .,:;irsXA253hMHGS#9B&@"; private boolean color=true,paused,dead;
    private double camX,camY=2,camZ=-5,yaw,pitch,fov=70,elapsed,accum,fog=80;
    private double physicsMs,luaMs,sceneMs,submitMs,fixedDelta=1.0/60;
    private boolean physicsPaused,interpolate=true;private int droppedSteps;
    private final double[] frameSamples=new double[240];private int sampleCount,sampleIndex;
    private long last; private int fps,frames; private long stamp; private final Handler handler=new Handler(Looper.getMainLooper());
    public interface Failure {void failed(Exception e);}
    private final Failure failure;
    public GameView(Context c,Path root,Saves saves,String dataId,String slot,Failure failure)throws IOException{
        super(c);this.root=root;this.saves=saves;this.failure=failure;id=ProjectManifest.validId(dataId);
        String settingsId=saves.isWorkspace()?"dev-"+id:id;
        android.content.SharedPreferences global=c.getSharedPreferences("Main",0), profile=c.getSharedPreferences("game-"+settingsId,0);
        w=Math.max(32,Math.min(240,profile.getInt("gridWidth",global.getInt("gridWidth",60))));
        fpsLimit=profile.getInt("fps",global.getInt("fps",60))==30?30:60;
        surface=new GlyphSurface(c);surface.paletteMode(global.getInt("palette",3));addView(surface,new android.widget.FrameLayout.LayoutParams(-1,-1));
        surface.setFocusable(false);setFocusable(true);
        controls=new TouchControls(c,settingsId);addView(controls,new android.widget.FrameLayout.LayoutParams(-1,-1));
        lua=dev.ascii.engine.runtime.RuntimeRegistry.open(ProjectManifest.read(root),root,EngineFiles.resolve(c.getFilesDir().toPath(),"ASCIIEngine/cache/lua-v1/"+id));sensors=(SensorManager)c.getSystemService(Context.SENSOR_SERVICE);
        ramp=GlyphDensity.measure();
        paint.setTypeface(Typeface.MONOSPACE);paint.setAntiAlias(false);resize();bind();
        try{lua.start(ProjectManifest.read(root).entry);lua.call("init",LuaValue.NONE);
            if(slot!=null){
                try{terrain.restore(saves.load(id,"terrain"));}catch(Exception ignored){}
                lua.call("onLoad",str(saves.load(id,slot)));
            }}
        catch(Exception e){throw new IOException("Ошибка запуска",e);}
        resize();
    }
    private void resize(){cells=new char[w*h];colors=new int[w*h];depth=new double[w*h];}
    private void put(int x,int y,char ch,int col,double d){
        if(x<0||y<0||x>=w||y>=h)return;int n=y*w+x;
        if(d<=depth[n]){depth[n]=d;cells[n]=ch;colors[n]=col;}
    }
    private void text(int x,int y,String s,int col){for(int i=0;i<s.length()&&i<w;i++)put(x+i,y,s.charAt(i),col,-1);}
    private void line(int x,int y,int x2,int y2,char ch,int col){
        if(Math.abs((long)x2-x)>4096||Math.abs((long)y2-y)>4096)return;
        int dx=Math.abs(x2-x),sx=x<x2?1:-1,dy=-Math.abs(y2-y),sy=y<y2?1:-1,e=dx+dy;
        while(true){put(x,y,ch,col,-1);if(x==x2&&y==y2)break;int t=2*e;if(t>=dy){e+=dy;x+=sx;}if(t<=dx){e+=dx;y+=sy;}}
    }
    private void point(double x,double y,double z,int tint){
        x-=camX;y-=camY;z-=camZ;
        double a=x*Math.cos(yaw)-z*Math.sin(yaw),b=x*Math.sin(yaw)+z*Math.cos(yaw);
        double v=y*Math.cos(pitch)-b*Math.sin(pitch),d=y*Math.sin(pitch)+b*Math.cos(pitch);
        if(d<=.05||d>fog)return;
        double scale=w/(2*Math.tan(Math.toRadians(fov/2)));
        int u=(int)(w/2+a*scale/d),t=(int)(h/2-v*scale/d*.5);
        double light=Math.max(0,Math.min(.999,(.8*sun-d/fog*.6)));
        put(u,t,ramp.charAt((int)(light*ramp.length())),tint,d);
    }
    private double[] project(double x,double y,double z){
        x-=camX;y-=camY;z-=camZ;
        double a=x*Math.cos(yaw)-z*Math.sin(yaw),b=x*Math.sin(yaw)+z*Math.cos(yaw);
        double v=y*Math.cos(pitch)-b*Math.sin(pitch),d=y*Math.sin(pitch)+b*Math.cos(pitch);
        if(d<=.05||d>fog)return null;
        double scale=w/(2*Math.tan(Math.toRadians(fov/2)));
        return new double[]{w/2+a*scale/d,h/2-v*scale/d*.5,d};
    }
    private char shade(double l,double d){
        l=Math.max(0,Math.min(.999,l*sun*day*Math.max(.1,1-d/fog)));
        return ramp.charAt((int)(l*ramp.length()));
    }
    private World.Body transformed(World.Body b){
        if(b.parent==0)return b;
        World.Body out=new World.Body();out.id=b.id;out.x=b.x;out.y=b.y;out.z=b.z;
        out.yaw=b.yaw;out.pitch=b.pitch;out.r=b.r;out.scale=b.scale;out.color=b.color;
        int parent=b.parent;
        for(int n=0;parent!=0&&n<2048;n++){
            World.Body p=world.get(parent);double c=Math.cos(p.yaw),s=Math.sin(p.yaw),x=out.x;
            out.x=p.x+x*c-out.z*s;out.z=p.z+x*s+out.z*c;out.y+=p.y;out.yaw+=p.yaw;parent=p.parent;
        }return out;
    }
    private void sphere(World.Body b){
        double[] center=project(b.x,b.y,b.z);if(center==null)return;
        double scale=w/(2*Math.tan(Math.toRadians(fov/2))),d=center[2];
        double rad=scale*b.r/Math.max(.05,d-b.r);
        int x0=Math.max(0,(int)(center[0]-rad-2)),x1=Math.min(w-1,(int)(center[0]+rad+2));
        int y0=Math.max(0,(int)(center[1]-rad*.5-2)),y1=Math.min(h-1,(int)(center[1]+rad*.5+2));
        double cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch);
        double xx=b.x-camX,yy=b.y-camY,zz=b.z-camZ;
        double ax=xx*cy-zz*sy,bz=xx*sy+zz*cy,ay=yy*cp-bz*sp,az=yy*sp+bz*cp;
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
            double u=(x+.5-w/2.0)/scale,v=(h/2.0-y-.5)*2/scale;
            double m=u*u+v*v+1, t=u*ax+v*ay+az,disc=t*t-m*(ax*ax+ay*ay+az*az-b.r*b.r);
            if(disc<0)continue;double hit=(t-Math.sqrt(disc))/m;if(hit<=.05)continue;
            double nx=(u*hit-ax)/b.r,ny=(v*hit-ay)/b.r,nz=(hit-az)/b.r;
            double light=.18+.8*Math.max(0,-nx*.4+ny*.75-nz*.3);
            put(x,y,shade(light,hit),b.color,hit);
        }
    }
    private void drawGround(){
        double step=1;
        for(int z=0;z<80;z++)for(int x=-40;x<40;x++){
            double xx=Math.floor(camX)+x*step,zz=Math.floor(camZ)+z*step;
            point(xx,terrain.height((int)xx,(int)zz),zz,0xffa7b49c);
        }
    }
    private void drawMesh(World.Body b,SceneTools.Mesh mesh){
        double c=Math.cos(b.yaw),s=Math.sin(b.yaw);int budget=500000;
        for(int[] face:mesh.faces){
            double[][] p=new double[3][];double[][] xyz=new double[3][];
            for(int j=0;j<3;j++){
                double[] v=mesh.vertices.get(face[j]);
                xyz[j]=new double[]{b.x+v[0]*c-v[2]*s,b.y+v[1],b.z+v[0]*s+v[2]*c};
                p[j]=project(xyz[j][0],xyz[j][1],xyz[j][2]);
            }
            if(p[0]==null||p[1]==null||p[2]==null)continue;
            double ax=p[0][0],ay=p[0][1],bx=p[1][0],by=p[1][1],cx=p[2][0],cy=p[2][1];
            double det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy);if(Math.abs(det)<1e-8)continue;
            int x0=Math.max(0,(int)Math.floor(Math.min(ax,Math.min(bx,cx))));
            int x1=Math.min(w-1,(int)Math.ceil(Math.max(ax,Math.max(bx,cx))));
            int y0=Math.max(0,(int)Math.floor(Math.min(ay,Math.min(by,cy))));
            int y1=Math.min(h-1,(int)Math.ceil(Math.max(ay,Math.max(by,cy))));
            double ux=xyz[1][0]-xyz[0][0],uy=xyz[1][1]-xyz[0][1],uz=xyz[1][2]-xyz[0][2];
            double vx=xyz[2][0]-xyz[0][0],vy=xyz[2][1]-xyz[0][1],vz=xyz[2][2]-xyz[0][2];
            double nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
            double len=Math.sqrt(nx*nx+ny*ny+nz*nz);
            double light=len==0?.2:.2+.8*Math.max(0,(-nx*.4+ny*.8-nz*.3)/len);
            for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
                if(--budget<=0)return;double u=((by-cy)*(x+.5-cx)+(cx-bx)*(y+.5-cy))/det;
                double v=((cy-ay)*(x+.5-cx)+(ax-cx)*(y+.5-cy))/det,t=1-u-v;
                if(u<0||v<0||t<0)continue;
                double d=1/(u/p[0][2]+v/p[1][2]+t/p[2][2]);put(x,y,shade(light,d),b.color,d);
            }
        }
    }
    private static int i(Varargs a,int n){return a.checkint(n);}
    private static double d(Varargs a,int n){return a.checkdouble(n);}
    private static LuaValue num(double n){return LuaValue.valueOf(n);}
    private static LuaValue str(String s){return LuaValue.valueOf(s);}
    private static Varargs none(){return LuaValue.NONE;}
    private int ink(Varargs a,int index){
        int n=a.optint(index,1);
        if(n<1||n>palette.length)throw new LuaError("Индекс палитры");
        return palette[n-1];
    }
    private void bind(){
        EngineMath.bind(lua);
        Geometry.bind(lua);
        Noise.bind(lua);
        lua.bind("graphics","pixel",a->{put(i(a,1),i(a,2),'#',a.optint(3,0xffdddddd),-1);return none();});
        lua.bind("graphics","rect",a->{
            int x=i(a,1),y=i(a,2),ww=Math.min(w,Math.max(0,i(a,3))),hh=Math.min(h,Math.max(0,i(a,4)));
            String ch=a.optjstring(5,"#");if(!ch.isEmpty())for(int v=0;v<hh;v++)for(int u=0;u<ww;u++)put(x+u,y+v,ch.charAt(0),0xffdddddd,-1);return none();});
        lua.bind("scene","load",a->{try{SceneDocument.read(EngineFiles.resolve(root,a.checkjstring(1))).instantiate(world);return none();}
            catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("scene","ground",a->{ground=a.checkboolean(1);seed=a.optlong(2,0);terrain.seed(seed);return none();});
        lua.bind("scene","light",a->{sun=Math.max(0,Math.min(2,d(a,1)));return none();});
        lua.bind("scene","fog",a->{fog=Math.max(1,d(a,1));return none();});
        lua.bind("resources","texture",a->{try{return num(textures.load(EngineFiles.resolve(root,a.checkjstring(1))));}
            catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("entity","texture",a->{int id=i(a,1);world.get(id);int slot=i(a,2);
            if(slot< -1||slot>=8)throw new LuaError("Неверная текстура");materials.put(id,slot);return none();});
        lua.bind("entity","color",a->{world.get(i(a,1)).color=i(a,2);return none();});
        lua.bind("entity","parent",a->{World.Body b=world.get(i(a,1));int parent=i(a,2),p=parent;
            for(int n=0;p!=0&&n<2048;n++){if(p==b.id)throw new LuaError("Цикл иерархии");p=world.get(p).parent;}b.parent=parent;return none();});
        lua.bind("entity","scale",a->{World.Body b=world.get(i(a,1));double scale=d(a,2);
            if(!Double.isFinite(scale)||scale<=0||scale>1000)throw new LuaError("Неверный масштаб");
            b.scale=scale;return none();});
        lua.bind("entity","rotate",a->{World.Body b=world.get(i(a,1));b.yaw=d(a,2);b.pitch=a.optdouble(3,0);return none();});
        lua.bind("physics","torque",a->{World.Body b=world.get(i(a,1));b.angular+=d(a,2)/Math.max(.001,b.mass*b.r*b.r);return none();});
        lua.bind("physics","material",a->{World.Body b=world.get(i(a,1));b.bounce=Math.max(0,Math.min(1,d(a,2)));b.friction=Math.max(0,d(a,3));return none();});
        lua.bind("physics","impulse",a->{World.Body b=world.get(i(a,1));b.vx+=d(a,2)/b.mass;b.vy+=d(a,3)/b.mass;b.vz+=d(a,4)/b.mass;return none();});
        lua.bind("particles","emit",a->{tools.emit(d(a,1),d(a,2),d(a,3),i(a,4),d(a,5),d(a,6));return none();});
        lua.bind("particles","seed",a->{tools.seed(a.checklong(1));return none();});
        lua.bind("particles","emitter",a->{try{tools.emitter(a.checkjstring(1),d(a,2),d(a,3),d(a,4),d(a,5),d(a,6),d(a,7));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("particles","stop",a->{tools.stopEmitter(a.checkjstring(1));return none();});
        lua.bind("resources","meshLod",a->{try{
            int id=i(a,1);double distance=d(a,3);
            if(!meshes.containsKey(id)||!Double.isFinite(distance)||distance<=0||rigs.containsKey(id))
                throw new IOException("Неверный LOD");
            TreeMap<Double,SceneTools.Mesh> levels=meshLods.computeIfAbsent(id,k->new TreeMap<>());
            if(levels.size()>=4&&!levels.containsKey(distance))throw new IOException("Лимит LOD");
            levels.put(distance,SceneTools.loadObj(EngineFiles.resolve(root,a.checkjstring(2))));return none();
        }catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("resources","rig",a->{try{
            int id=i(a,1);SceneTools.Mesh mesh=meshes.get(id);
            if(mesh==null||meshLods.containsKey(id))throw new IOException("Нужна модель OBJ без LOD");
            rigs.put(id,SkeletalRig.load(EngineFiles.resolve(root,a.checkjstring(2)),mesh));return none();
        }catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigPlay",a->{try{rig(i(a,1)).play(a.checkjstring(2),a.optboolean(3,true),a.optdouble(4,0));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigLayer",a->{try{rig(i(a,1)).layer(a.isnil(2)?null:a.checkjstring(2),a.optdouble(3,1));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigMorph",a->{try{rig(i(a,1)).morph(a.checkjstring(2),d(a,3));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigSeek",a->{try{rig(i(a,1)).seek(d(a,2));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigSpeed",a->{try{rig(i(a,1)).speed(d(a,2));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","rigPause",a->{rig(i(a,1)).pause(a.checkboolean(2));return none();});
        lua.bind("animation","rootMotion",a->{rig(i(a,1)).rootMotion(a.checkboolean(2));return none();});
        lua.bind("animation","play",a->{try{
            tracks.play(world,i(a,1),EngineFiles.resolve(root,a.checkjstring(2)),a.optboolean(3,true),a.optdouble(4,1));return none();
        }catch(IOException|IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("animation","stop",a->{tracks.stop(world,i(a,1));return none();});
        lua.bind("animation","pause",a->LuaValue.valueOf(tracks.pause(i(a,1),true)));
        lua.bind("animation","resume",a->LuaValue.valueOf(tracks.pause(i(a,1),false)));
        lua.bind("animation","speed",a->LuaValue.valueOf(tracks.speed(i(a,1),d(a,2))));
        lua.bind("animation","seek",a->LuaValue.valueOf(tracks.seek(world,i(a,1),d(a,2))));
        lua.bind("animation","state",a->str(tracks.state(i(a,1))));
        lua.bind("animation","spin",a->{int id=i(a,1);world.get(id);animations.put(id,d(a,2));return none();});
        lua.bind("time","start",a->{tools.timer(a.checkjstring(1));return none();});
        lua.bind("time","timer",a->num(tools.time(a.checkjstring(1))));
        lua.bind("ui","button",a->{tools.button(a.checkjstring(1),i(a,2),i(a,3),i(a,4),i(a,5),a.checkjstring(6));return none();});
        lua.bind("ui","pressed",a->LuaValue.valueOf(tools.pressed(a.checkjstring(1))));
        lua.bind("ui","remove",a->{tools.remove(a.checkjstring(1));return none();});
        lua.bind("resources","mesh",a->{try{
            SceneTools.Mesh mesh=SceneTools.loadObj(EngineFiles.resolve(root,a.checkjstring(1)));
            World.Body b=world.add(d(a,2),d(a,3),d(a,4),1);b.dynamic=false;meshes.put(b.id,mesh);return num(b.id);
        }catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("engine","size",a->LuaValue.varargsOf(new LuaValue[]{num(w),num(h)}));
        lua.bind("ascii","setPalette",a->{
            LuaValue t=a.arg(1);t.checktable();int n=t.length();
            if(n<1||n>256)throw new LuaError("Размер палитры");
            int[] next=new int[n];for(int j=0;j<n;j++)next[j]=0xff000000|(t.get(j+1).checkint()&0xffffff);
            palette=next;return none();
        });
        lua.bind("ascii","clear",a->{Arrays.fill(cells,' ');Arrays.fill(colors,palette[0]);Arrays.fill(depth,Double.POSITIVE_INFINITY);return none();});
        lua.bind("ascii","fill",a->{int x=i(a,1),y=i(a,2),ww=Math.min(w,Math.max(0,i(a,3))),hh=Math.min(h,Math.max(0,i(a,4)));
            String ch=a.optjstring(5,"#");if(!ch.isEmpty())for(int v=0;v<hh;v++)for(int u=0;u<ww;u++)put(x+u,y+v,ch.charAt(0),palette[0],-1);return none();});
        lua.bind("ascii","rect",a->{int x=i(a,1),y=i(a,2),ww=i(a,3),hh=i(a,4);String ch=a.optjstring(5,"#");
            if(ww>0&&hh>0&&ww<=4096&&hh<=4096&&!ch.isEmpty()){
                char c=ch.charAt(0);line(x,y,x+ww-1,y,c,palette[0]);line(x,y+hh-1,x+ww-1,y+hh-1,c,palette[0]);
                line(x,y,x,y+hh-1,c,palette[0]);line(x+ww-1,y,x+ww-1,y+hh-1,c,palette[0]);
            }return none();});
        lua.bind("ascii","blit",a->{int x=i(a,1),y=i(a,2);LuaValue rows=a.arg(3);rows.checktable();
            for(int j=1;j<=Math.min(h,rows.length());j++)text(x,y+j-1,rows.get(j).checkjstring(),palette[0]);return none();});
        lua.bind("ascii","text",a->{text(i(a,1),i(a,2),a.checkjstring(3),ink(a,4));return none();});
        lua.bind("ascii","put",a->{String s=a.checkjstring(3);if(!s.isEmpty())put(i(a,1),i(a,2),s.charAt(0),ink(a,4),-1);return none();});
        lua.bind("ascii","get",a->{int x=i(a,1),y=i(a,2);return str(x>=0&&x<w&&y>=0&&y<h?String.valueOf(depth[y*w+x]<=.01?cells[y*w+x]:surface.cell(x,y)):"");});
        lua.bind("ascii","line",a->{String s=a.optjstring(5,"#");if(!s.isEmpty())line(i(a,1),i(a,2),i(a,3),i(a,4),s.charAt(0),palette[0]);return none();});
        lua.bind("ascii","gradient",a->{String s=a.checkjstring(1);if(s.length()<2||s.length()>128||!s.matches("[ -~]+"))throw new LuaError("Неверный градиент");ramp=s;return none();});
        lua.bind("ascii","setGradient",a->{String s=a.checkjstring(1);if(s.length()<2||s.length()>128||!s.matches("[ -~]+"))throw new LuaError("Неверный градиент");ramp=s;return none();});
        lua.bind("ascii","exportTxt",a->{
            String name=a.checkjstring(1);
            if(!name.matches("[A-Za-z0-9_-]{1,64}"))throw new LuaError("Неверное имя экспорта");
            Path target;
            try{target=EngineFiles.resolve(getContext().getFilesDir().toPath(),"ASCIIEngine/exports/"+name+".txt");}
            catch(IOException e){throw new LuaError(e.toString());}
            surface.exportTextAsync("",text->{try{EngineFiles.text(target,text);}catch(IOException e){failure.failed(e);}});
            return LuaValue.TRUE;
        });
        lua.bind("ascii","stability",a->{surface.stability((float)EngineMath.clamp(d(a,1),0,1));return none();});
        lua.bind("graphics","paletteMode",a->{int mode=i(a,1);if(mode<0||mode>4)throw new LuaError("Режим палитры 0–4");surface.paletteMode(mode);return none();});
        lua.bind("graphics","colorMode",a->{color=a.checkboolean(1);return none();});
        lua.bind("camera","set",a->{camX=d(a,1);camY=d(a,2);camZ=d(a,3);yaw=a.optdouble(4,0);pitch=a.optdouble(5,0);return none();});
        lua.bind("camera","screenPointToRay",a->{
            // Normalized screen coordinates, top-left origin, matching the GPU projection.
            double u=d(a,1),v=d(a,2);
            double sx=(2*u-1)*Math.tan(Math.toRadians(fov/2));
            double aspect=getWidth()/(double)Math.max(1,getHeight());
            double sy=(1-2*v)*Math.tan(Math.toRadians(fov/2))/Math.max(.001,aspect);
            double b= Math.cos(pitch)-sy*Math.sin(pitch),dy=sy*Math.cos(pitch)+Math.sin(pitch);
            double dx=sx*Math.cos(yaw)+b*Math.sin(yaw),dz=-sx*Math.sin(yaw)+b*Math.cos(yaw);
            double len=Math.sqrt(dx*dx+dy*dy+dz*dz);
            return LuaValue.varargsOf(new LuaValue[]{num(camX),num(camY),num(camZ),num(dx/len),num(dy/len),num(dz/len)});
        });
        lua.bind("camera","fov",a->{fov=Math.max(20,Math.min(120,d(a,1)));return none();});
        lua.bind("scene","clear",a->{world.clear();pointLights.clear();meshes.clear();rigs.clear();meshLods.clear();activeLod.clear();sphereLod.clear();animations.clear();tracks.clear();vehicles.clear();materials.clear();return none();});
        lua.bind("entity","sphere",a->{World.Body b=world.add(d(a,1),d(a,2),d(a,3),d(a,4));return num(b.id);});
        lua.bind("entity","remove",a->{int id=i(a,1);tracks.stop(world,id);world.remove(id);
            meshes.remove(id);rigs.remove(id);meshLods.remove(id);activeLod.remove(id);sphereLod.remove(id);materials.remove(id);animations.remove(id);vehicles.remove(id);return none();});
        lua.bind("entity","position",a->{World.Body b=world.get(i(a,1));if(a.narg()>=4){b.x=d(a,2);b.y=d(a,3);b.z=d(a,4);b.hasPrevious=false;}return LuaValue.varargsOf(new LuaValue[]{num(b.x),num(b.y),num(b.z)});});
        lua.bind("physics","velocity",a->{World.Body b=world.get(i(a,1));b.vx=d(a,2);b.vy=d(a,3);b.vz=d(a,4);return none();});
        lua.bind("physics","body",a->{World.Body b=world.get(i(a,1));b.mass=Math.max(.001,d(a,2));b.dynamic=a.optboolean(3,true);b.trigger=a.optboolean(4,false);return none();});
        lua.bind("physics","addForce",a->{world.force(i(a,1),d(a,2),d(a,3),d(a,4));return none();});
        lua.bind("physics","addImpulse",a->{World.Body b=world.get(i(a,1));if(b.dynamic){double m=Math.max(.001,b.mass);b.vx+=d(a,2)/m;b.vy+=d(a,3)/m;b.vz+=d(a,4)/m;}return none();});
        lua.bind("physics","raycastAll",a->{LuaTable t=new LuaTable();int n=1;
            for(World.Hit hit:world.rayAll(d(a,1),d(a,2),d(a,3),d(a,4),d(a,5),d(a,6),d(a,7))){
                LuaTable row=new LuaTable();row.set("id",num(hit.id));row.set("distance",num(hit.distance));t.set(n++,row);
            }return t;});
        lua.bind("physics","box",a->{try{world.box(i(a,1),d(a,2),d(a,3),d(a,4));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("physics","capsule",a->{try{world.capsule(i(a,1),d(a,2),d(a,3));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("physics","sphere",a->{try{world.sphere(i(a,1),d(a,2));return none();}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("physics","pause",a->{physicsPaused=a.checkboolean(1);return none();});
        lua.bind("physics","fixedDelta",a->{
            if(a.narg()>0){double h=d(a,1);if(!Double.isFinite(h)||h<.005||h>.05)throw new LuaError("Шаг 0.005–0.05 с");fixedDelta=h;}
            return num(fixedDelta);
        });
        lua.bind("physics","interpolate",a->{interpolate=a.checkboolean(1);return none();});
        lua.bind("physics","step",a->{
            if(!physicsPaused)throw new LuaError("Сначала приостановите физику");
            double h=a.optdouble(1,fixedDelta);if(!Double.isFinite(h)||h<=0||h>.05)throw new LuaError("Неверный шаг");
            world.step(h,ground?terrain:null);return none();
        });
        lua.bind("physics","spring",a->{try{return num(world.spring(i(a,1),i(a,2),d(a,3),d(a,4),d(a,5)));}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("physics","removeJoint",a->{world.removeJoint(i(a,1));return none();});
        lua.bind("physics","moveCharacter",a->{try{return LuaValue.valueOf(world.moveCharacter(i(a,1),d(a,2),d(a,3),d(a,4),a.optdouble(5,.8),ground?terrain:null));}
            catch(IllegalArgumentException e){throw new LuaError(e.toString());}});
        lua.bind("physics","collisionFilter",a->{World.Body b=world.get(i(a,1));b.layer=i(a,2);b.mask=i(a,3);return none();});
        lua.bind("physics","continuous",a->{World.Body b=world.get(i(a,1));
            if(b.shape!=CollisionShapes.SPHERE)throw new LuaError("CCD доступен для сферы");
            b.continuous=a.checkboolean(2);return none();});
        lua.bind("physics","sweepSphere",a->{
            World.Sweep hit=world.sweep(d(a,1),d(a,2),d(a,3),d(a,4),d(a,5),d(a,6),d(a,7),d(a,8),a.optint(9,-1));
            if(hit==null)return LuaValue.NIL;
            LuaTable t=new LuaTable();t.set("id",num(hit.id));t.set("distance",num(hit.distance));
            t.set("nx",num(hit.nx));t.set("ny",num(hit.ny));t.set("nz",num(hit.nz));return t;
        });
        lua.bind("physics","collisions",a->{LuaTable t=new LuaTable();int n=1;
            for(World.ContactEvent e:world.drainContacts()){
                LuaTable row=new LuaTable();row.set("a",num(e.a));row.set("b",num(e.b));
                row.set("phase",str(e.phase));t.set(n++,row);
            }return t;});
        lua.bind("physics","triggers",a->{LuaTable t=new LuaTable();int n=1;
            for(World.TriggerEvent e:world.drainTriggers()){
                LuaTable row=new LuaTable();row.set("a",num(e.a));row.set("b",num(e.b));
                row.set("entered",LuaValue.valueOf(e.entered));t.set(n++,row);
            }return t;});
        lua.bind("physics","overlapSphere",a->{LuaTable t=new LuaTable();int n=1;
            for(int id:world.overlap(d(a,1),d(a,2),d(a,3),d(a,4)))t.set(n++,num(id));return t;});
        lua.bind("physics","gravity",a->{world.gravity=d(a,1);return none();});
        lua.bind("physics","raycast",a->num(world.ray(d(a,1),d(a,2),d(a,3),d(a,4),d(a,5),d(a,6),d(a,7))));
        lua.bind("world","seed",a->{terrain.seed(a.optlong(1,0));return none();});
        lua.bind("world","tile",a->num(terrain.height(i(a,1),i(a,2))));
        lua.bind("world","setHeight",a->{terrain.set(i(a,1),i(a,2),d(a,3));return none();});
        lua.bind("world","biome",a->str(terrain.biome(i(a,1),i(a,2))));
        lua.bind("scene","pointLight",a->{int id=i(a,1);
            if(!pointLights.containsKey(id)&&pointLights.size()>=4)throw new LuaError("Лимит точечных источников");
            float[] light=new float[7];
            for(int j=0;j<7;j++){double v=d(a,j+2);if(!Double.isFinite(v))throw new LuaError("Параметры света");light[j]=(float)v;}
            if(light[3]<=0||light[4]<0||light[5]<0||light[6]<0)throw new LuaError("Параметры света");
            pointLights.put(id,light);return none();});
        lua.bind("scene","removeLight",a->{pointLights.remove(i(a,1));return none();});
        lua.bind("scene","specular",a->{specStrength=(float)EngineMath.clamp(d(a,1),0,1);
            shininess=(float)EngineMath.clamp(d(a,2),1,128);return none();});
        lua.bind("scene","sky",a->{
            // New arrays keep submitted GPU frames immutable.
            for(int j=0;j<3;j++)sky[j]=(float)Math.max(0,Math.min(1,d(a,j+1)));
            clouds=(float)Math.max(0,Math.min(1,a.optdouble(4,0)));return none();
        });
        lua.bind("scene","weather",a->{rain=Math.max(0,Math.min(1,d(a,1)));return none();});
        lua.bind("scene","daylight",a->{day=Math.max(0,Math.min(1,d(a,1)));return none();});
        lua.bind("physics","vehicle",a->{int id=i(a,1);world.get(id);vehicles.put(id,new Vehicle(id));return num(id);});
        lua.bind("physics","drive",a->{Vehicle v=vehicles.get(i(a,1));if(v==null)throw new LuaError("Нет транспорта");
            v.throttle=Math.max(-1,Math.min(1,d(a,2)));v.steer=Math.max(-1,Math.min(1,d(a,3)));v.brake=a.optdouble(4,0);return none();});
        lua.bind("world","height",a->num(World.height(d(a,1),d(a,2),a.optlong(3,0))));
        lua.bind("world","noise",a->num(World.noise(d(a,1),d(a,2),a.optlong(3,0))));
        lua.bind("time","now",a->num(elapsed));
        lua.bind("input","touches",a->{LuaTable t=new LuaTable();for(Map.Entry<Integer,PointF> e:touches.entrySet()){
            LuaTable p=new LuaTable();p.set("x",num(e.getValue().x));p.set("y",num(e.getValue().y));t.set(e.getKey(),p);}return t;});
        lua.bind("input","control",a->{TouchControls.Control c=controls.find(a.checkjstring(1));
            return LuaValue.varargsOf(new LuaValue[]{num(c==null?0:c.dx),num(c==null?0:c.dy),LuaValue.valueOf(c!=null&&c.finger>=0)});});
        lua.bind("input","gesture",a->str(gesture));
        lua.bind("input","sensor",a->LuaValue.varargsOf(new LuaValue[]{num(gx),num(gy),num(gz),num(rx),num(ry),num(rz)}));
        lua.bind("input","vibrate",a->{try{Vibrator v=(Vibrator)getContext().getSystemService(Context.VIBRATOR_SERVICE);if(v!=null)v.vibrate(Math.max(1,Math.min(500,i(a,1))));}catch(Exception ignored){}return none();});
        lua.bind("storage","save",a->{try{saves.save(id,a.checkjstring(1),a.checkjstring(2));return LuaValue.TRUE;}catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("storage","load",a->{try{return str(saves.load(id,a.checkjstring(1)));}catch(IOException e){return LuaValue.NIL;}});
        lua.bind("resources","pack",a->{try{
            Path base=getContext().getFilesDir().toPath().resolve("ASCIIEngine/resources");
            String pack=ProjectManifest.validId(a.checkjstring(1));
            return str(EngineFiles.read(EngineFiles.resolve(EngineFiles.resolve(base,pack),a.checkjstring(2))));
        }catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("resources","read",a->{try{return str(EngineFiles.read(EngineFiles.resolve(root,a.checkjstring(1))));}catch(IOException e){throw new LuaError(e.toString());}});
        lua.bind("audio","play",a->{String name=a.checkjstring(1);try{
            Path p=EngineFiles.resolve(root,name);MediaPlayer old=audio.remove(name);readyAudio.remove(name);if(old!=null)old.release();
            MediaPlayer m=new MediaPlayer();try{m.setDataSource(p.toString());m.setLooping(a.optboolean(2,false));audio.put(name,m);
                m.setOnPreparedListener(player->{if(audio.get(name)!=player)return;readyAudio.add(name);if(!paused&&!dead)player.start();});
                m.setOnCompletionListener(player->{if(audio.get(name)==player){audio.remove(name);readyAudio.remove(name);soundPositions.remove(name);player.release();}});
                m.prepareAsync();}
            catch(Exception e){audio.remove(name);readyAudio.remove(name);m.release();throw e;}return LuaValue.TRUE;
        }catch(Exception e){throw new LuaError(e.toString());}});
        lua.bind("audio","stop",a->{MediaPlayer p=audio.remove(a.checkjstring(1));if(p!=null)p.release();readyAudio.remove(a.checkjstring(1));soundPositions.remove(a.checkjstring(1));return none();});
        lua.bind("audio","position",a->{soundPositions.put(a.checkjstring(1),new double[]{d(a,2),d(a,3),d(a,4),a.optdouble(5,20)});return none();});
        lua.bind("audio","volume",a->{MediaPlayer p=audio.get(a.checkjstring(1));float v=(float)Math.max(0,Math.min(1,d(a,2)));if(p!=null)p.setVolume(v,v);return none();});
        lua.bind("debug","timings",a->{LuaTable t=new LuaTable();
            t.set("physicsCpuMs",num(physicsMs));t.set("luaCpuMs",num(luaMs));
            t.set("sceneCpuMs",num(sceneMs));t.set("submitCpuMs",num(submitMs));
            t.set("frameMs",num(frameMs));t.set("droppedSteps",num(droppedSteps));return t;
        });
        lua.bind("debug","log",a->{try{
            Path p=EngineFiles.resolve(getContext().getFilesDir().toPath(),"ASCIIEngine/logs/game-"+id+".log");
            if(Files.exists(p)&&Files.size(p)>1024*1024)Files.delete(p);
            Files.write(p,(a.checkjstring(1)+"\n").getBytes("UTF-8"),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(IOException e){throw new LuaError(e.toString());}return none();});
    }
    private GlyphSurface.Scene sceneFrame(){
        SceneBatch batch=new SceneBatch();
        if(ground){
            terrain.prefetch(camX,camZ,(camX-previousCamX)*60,(camZ-previousCamZ)*60);
            previousCamX=camX;previousCamZ=camZ;
            int x=(int)Math.floor(camX/8)*8,z=(int)Math.floor(camZ/8)*8;
            float[] groundMesh=groundStreamer.request(terrain,x,z);
            if(groundMesh!=null)batch.append(groundMesh);
        }
        Frustum frustum=new Frustum(camX,camY,camZ,yaw,pitch,fov,getWidth()/(double)Math.max(1,getHeight()),fog);
        for(World.Body local:world.all()){
            World.Body rendered=interpolate?world.interpolated(local,Math.max(0,accum/fixedDelta)):local;
            World.Body b=transformed(rendered);double dx=b.x-camX,dy=b.y-camY,dz=b.z-camZ;
            SceneTools.Mesh mesh=meshes.get(b.id);SkeletalRig rig=rigs.get(b.id);
            double radius=(mesh==null?b.r:mesh.radius)*b.scale;
            if(rig==null&&dx*dx+dy*dy+dz*dz>(fog+radius)*(fog+radius))continue;
            // Animated rigs can move outside their bind-pose bounds.
            if(rig==null&&!frustum.sphere(b.x,b.y,b.z,radius))continue;
            double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            batch.material(materials.getOrDefault(b.id,-1));
            if(mesh==null){
                int lod=sphereLod.getOrDefault(b.id,0);
                double size=radius/Math.max(.05,distance);
                if(lod==0&&size<.05)lod=1;else if(lod==1&&size>.065)lod=0;
                if(lod==1&&size<.018)lod=2;else if(lod==2&&size>.025)lod=1;
                sphereLod.put(b.id,lod);
                if(lod==0)batch.sphere(b);else if(lod==1)batch.sphere(b,5,8);else batch.sphere(b,3,6);
            }else if(rig!=null)batch.mesh(b,mesh,rig.skin());
            else{
                TreeMap<Double,SceneTools.Mesh> levels=meshLods.get(b.id);
                if(levels!=null){
                    double current=activeLod.getOrDefault(b.id,0.0);
                    Map.Entry<Double,SceneTools.Mesh> candidate=levels.floorEntry(distance);
                    double next=candidate==null?0:candidate.getKey();
                    if(next>current&&distance>=next*1.1)current=next;
                    else if(next<current&&distance<current*.9)current=next;
                    activeLod.put(b.id,current);
                    if(current!=0&&levels.containsKey(current))mesh=levels.get(current);
                }
                batch.mesh(b,mesh);
            }
        }
        batch.material(-1);for(SceneTools.Particle p:tools.particles())batch.particle(p);
        float[] lights=new float[16],lightColors=new float[12];int n=0;
        for(float[] light:pointLights.values()){
            System.arraycopy(light,0,lights,n*4,4);System.arraycopy(light,4,lightColors,n*3,3);n++;
        }
        return new GlyphSurface.Scene(batch.finish(),camX,camY,camZ,yaw,pitch,fov,fog,sun*day,ramp,textures.pixels(),sky.clone(),(float)elapsed,clouds,lights,lightColors,specStrength,shininess);
    }
    @Override public void doFrame(long now){
        if(dead||paused)return;
        if(lastFrame!=0&&now-lastFrame<1_000_000_000L/fpsLimit-1_000_000L){
            Choreographer.getInstance().postFrameCallback(this);return;
        }
        lastFrame=now;
        double dt=last==0?0:FrameClock.delta(now-last);frameMs=last==0?0:(now-last)*1e-6;last=now;
        if(!paused)try{
            elapsed+=dt;accum+=dt;
            long physicsStart=System.nanoTime();double fixedLua=0;
            int steps=0;
            while(FrameClock.ready(accum,fixedDelta)&&steps++<8){
                double step=fixedDelta;
                Iterator<Map.Entry<Integer,Vehicle>> vi=vehicles.entrySet().iterator();
                while(vi.hasNext()){Vehicle v=vi.next().getValue();try{if(!physicsPaused)v.step(world,terrain,ground,step);}catch(IllegalArgumentException e){vi.remove();}}
                for(Map.Entry<Integer,SkeletalRig> entry:rigs.entrySet()){
                    SkeletalRig rig=entry.getValue();rig.update(step);
                    double[] delta=rig.rootDelta();World.Body b=world.get(entry.getKey());
                    double c=Math.cos(b.yaw),s=Math.sin(b.yaw);
                    b.x+=delta[0]*c-delta[2]*s;b.y+=delta[1];b.z+=delta[0]*s+delta[2]*c;
                }
                tracks.step(world,step);if(!physicsPaused)world.step(step,ground?terrain:null);tools.step(step);
                for(Map.Entry<Integer,Double> anim:animations.entrySet())try{world.get(anim.getKey()).yaw+=anim.getValue()*step;}catch(IllegalArgumentException ignored){}
                long callStart=System.nanoTime();lua.fixedUpdate(step);
                fixedLua+=(System.nanoTime()-callStart)*1e-6;accum-=step;}
            if(accum>=fixedDelta){droppedSteps+=(int)(accum/fixedDelta);accum%=fixedDelta;}
            physicsMs=(System.nanoTime()-physicsStart)*1e-6-fixedLua;long luaStart=System.nanoTime();
            lua.update(dt);luaMs=(System.nanoTime()-luaStart)*1e-6+fixedLua;
            Arrays.fill(cells,' ');Arrays.fill(colors,0xffdddddd);Arrays.fill(depth,Double.POSITIVE_INFINITY);
            // The world is rasterized into an offscreen GPU framebuffer.
            // Lua drawing and UI remain in the independent cell overlay.
            if(rain>0)for(int n=0;n<(int)(w*h*rain*.04);n++){
                int x=Math.floorMod(n*73856093,w),y=Math.floorMod(n*19349663+(int)(elapsed*50),h);
                put(x,y,'|',0xff8294a8,.01);
            }
            long drawStart=System.nanoTime();lua.render();luaMs+=(System.nanoTime()-drawStart)*1e-6;
            for(SceneTools.Rect r:tools.buttons()){
                line(r.x,r.y,r.x+r.w-1,r.y,'-',0xffdddddd);
                line(r.x,r.y+r.h-1,r.x+r.w-1,r.y+r.h-1,'-',0xffdddddd);
                line(r.x,r.y,r.x,r.y+r.h-1,'|',0xffdddddd);
                line(r.x+r.w-1,r.y,r.x+r.w-1,r.y+r.h-1,'|',0xffdddddd);
                text(r.x+1,r.y+r.h/2,r.text,0xffdddddd);
            }
        }catch(Exception e){dead=true;post(()->failure.failed(e));return;}
        for(Map.Entry<String,double[]> entry:soundPositions.entrySet()){
            MediaPlayer player=audio.get(entry.getKey());if(player==null||!readyAudio.contains(entry.getKey()))continue;
            double[] p=entry.getValue();double x=p[0]-camX,y=p[1]-camY,z=p[2]-camZ;
            double volume=Math.max(0,1-Math.sqrt(x*x+y*y+z*z)/Math.max(1,p[3]));
            double pan=Math.max(-1,Math.min(1,(x*Math.cos(yaw)-z*Math.sin(yaw))/Math.max(1,p[3]*.25)));
            try{player.setVolume((float)(volume*(1-Math.max(0,pan))),(float)(volume*(1+Math.min(0,pan))));}catch(Exception ignored){}
        }
        long sceneStart=System.nanoTime();GlyphSurface.Scene frame=sceneFrame();
        sceneMs=(System.nanoTime()-sceneStart)*1e-6;long submitStart=System.nanoTime();
        surface.submit(w,h,cells,colors,depth,color,frame);submitMs=(System.nanoTime()-submitStart)*1e-6;
        frameSamples[sampleIndex++]=frameMs;sampleIndex%=frameSamples.length;sampleCount=Math.min(frameSamples.length,sampleCount+1);
        if(gesture.length()>0)gesture="";
        frames++;if(now-stamp>1000000000L){fps=frames;frames=0;stamp=now;}
        if(!paused)Choreographer.getInstance().postFrameCallback(this);
    }
    @Override protected void onSizeChanged(int width,int height,int oldw,int oldh){
        super.onSizeChanged(width,height,oldw,oldh);
        if(width>0&&height>0){h=Math.max(1,Math.min(240,(int)(height/(width/(double)w*2))));resize();}
    }

    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked(),idx=e.getActionIndex(),pid=e.getPointerId(idx);
        controls.touch(action,pid,e.getX(idx),e.getY(idx));
        if(action==MotionEvent.ACTION_MOVE)for(int j=0;j<e.getPointerCount();j++)controls.touch(action,e.getPointerId(j),e.getX(j),e.getY(j));
        if(action==MotionEvent.ACTION_DOWN){downTime=e.getEventTime();downX=e.getX();downY=e.getY();gesture="";}
        if(action==MotionEvent.ACTION_UP){
            float distance=(float)Math.hypot(e.getX()-downX,e.getY()-downY);
            if(distance>40)gesture="swipe";
            else if(e.getEventTime()-downTime>500)gesture="hold";
            else if(e.getEventTime()-lastTap<300&&Math.hypot(e.getX()-lastTapX,e.getY()-lastTapY)<60)gesture="double";
            else gesture="tap";
            lastTap=e.getEventTime();lastTapX=e.getX();lastTapY=e.getY();
        }
        if(e.getPointerCount()>=2){
            float distance=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
            if(action==MotionEvent.ACTION_POINTER_DOWN)pinch=distance;
            else if(action==MotionEvent.ACTION_MOVE&&Math.abs(distance-pinch)>15){gesture=distance>pinch?"zoomIn":"zoomOut";pinch=distance;}
        }
        if(action==MotionEvent.ACTION_CANCEL){touches.clear();return true;}
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){touches.remove(pid);event("touchUp",pid,e.getX(idx),e.getY(idx));}
        else {
            for(int k=0;k<e.getPointerCount();k++)touches.put(e.getPointerId(k),new PointF(e.getX(k)/Math.max(1,getWidth()),e.getY(k)/Math.max(1,getHeight())));
            if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
                tools.press(e.getX(idx)/Math.max(1,getWidth())*w,e.getY(idx)/Math.max(1,getHeight())*h);
                event("touchDown",pid,e.getX(idx),e.getY(idx));
            }
            else if(action==MotionEvent.ACTION_MOVE)for(int k=0;k<e.getPointerCount();k++)event("touchMove",e.getPointerId(k),e.getX(k),e.getY(k));
        }return true;
    }
    private void event(String name,int id,float x,float y){
        if(paused||dead)return;
        try{lua.call(name,LuaValue.varargsOf(new LuaValue[]{num(id),num(x/Math.max(1,getWidth())),num(y/Math.max(1,getHeight()))}));}
        catch(Exception e){dead=true;post(()->failure.failed(e));}
    }
    public void pause(boolean p){if(paused==p)return;paused=p;last=0;lastFrame=0;touches.clear();
        if(p){Choreographer.getInstance().removeFrameCallback(this);surface.onPause();}
        else{surface.onResume();Choreographer.getInstance().postFrameCallback(this);}
        for(String name:readyAudio)try{MediaPlayer m=audio.get(name);if(m!=null){if(p)m.pause();else m.start();}}catch(Exception ignored){}
    }
    public void renderMode(int mode){surface.viewMode(mode);}
    public void gpuTiming(boolean enabled){surface.gpuTiming(enabled);}
    public void luaTrace(boolean enabled){lua.trace(enabled);}
    public String luaTraceText(){return lua.traceText();}
    public String gpuProfile(){return surface.gpuProfile();}
    public String profile(){
        double[] samples=Arrays.copyOf(frameSamples,sampleCount);Arrays.sort(samples);
        double p95=sampleCount==0?0:samples[Math.min(sampleCount-1,(int)Math.ceil(sampleCount*.95)-1)];
        return String.format(Locale.ROOT,"%d FPS · p95 %.1f мс\nCPU: физика %.2f · Lua %.2f · сцена %.2f · отправка %.2f мс",
            fps,p95,physicsMs,luaMs,sceneMs,submitMs);
    }
    public void reload()throws IOException{
        dev.ascii.engine.runtime.GameRuntime previous=lua;String state=null;
        try{Varargs v=previous.call("onSave",LuaValue.NONE);if(v.narg()>0)state=v.arg1().tojstring();}catch(Exception ignored){}
        try{
            lua=dev.ascii.engine.runtime.RuntimeRegistry.open(ProjectManifest.read(root),root,EngineFiles.resolve(getContext().getFilesDir().toPath(),"ASCIIEngine/cache/lua-v1/"+id));bind();lua.start(ProjectManifest.read(root).entry);lua.call("init",LuaValue.NONE);
            if(state!=null)lua.call("onLoad",str(state));
        }catch(Exception e){lua=previous;throw new IOException("Ошибка перезагрузки",e);}
    }
    public void checkpoint(){
        try{saves.save(id,"terrain",terrain.serialize());}catch(Exception ignored){}
        try{Varargs v=lua.call("onSave",LuaValue.NONE);if(v.narg()>0&&v.arg1().isstring())saves.save(id,"auto",v.arg1().tojstring());}catch(Exception ignored){}
    }
    public void close(){checkpoint();dead=true;groundStreamer.close();terrain.close();Choreographer.getInstance().removeFrameCallback(this);try{lua.call("shutdown",LuaValue.NONE);}catch(Exception ignored){}
        for(MediaPlayer m:audio.values())m.release();audio.clear();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();
        if(!paused&&!dead)Choreographer.getInstance().postFrameCallback(this);
        for(int type:new int[]{Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_GYROSCOPE}){
            Sensor s=sensors.getDefaultSensor(type);if(s!=null)sensors.registerListener(this,s,SensorManager.SENSOR_DELAY_GAME);
        }
    }
    @Override protected void onDetachedFromWindow(){Choreographer.getInstance().removeFrameCallback(this);sensors.unregisterListener(this);super.onDetachedFromWindow();}
    public void onAccuracyChanged(Sensor s,int a){}
    public void onSensorChanged(SensorEvent e){if(e.values.length<3)return;
        if(e.sensor.getType()==Sensor.TYPE_ACCELEROMETER){gx=e.values[0];gy=e.values[1];gz=e.values[2];}
        else{rx=e.values[0];ry=e.values[1];rz=e.values[2];}
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
            try{lua.call("pointerMotion",LuaValue.varargsOf(new LuaValue[]{num(e.getX()),num(e.getY()),num(e.getAxisValue(MotionEvent.AXIS_X)),num(e.getAxisValue(MotionEvent.AXIS_Y))}));}
            catch(Exception ex){failure.failed(ex);}return true;
        }return super.onGenericMotionEvent(e);
    }
    public void key(int code,boolean down){if(!paused&&!dead)try{lua.call(down?"keyDown":"keyUp",num(code));}catch(Exception e){failure.failed(e);}}
    public void exportFrame(java.util.function.Consumer<String> result){
        StringBuilder b=new StringBuilder();for(int y=0;y<h;y++){b.append(cells,y*w,w);b.append('\n');}
        boolean resume=paused;
        if(resume)surface.onResume();
        surface.exportTextAsync(b.toString(), text -> {
            if(resume && paused && !dead)surface.onPause();
            result.accept(text);
        });
    }
}
