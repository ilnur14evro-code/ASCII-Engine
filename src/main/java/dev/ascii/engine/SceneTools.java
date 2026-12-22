package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class SceneTools {
    public static final class Particle {
        public double x,y,z,vx,vy,vz,life;
        Particle(double x,double y,double z,double vx,double vy,double vz,double life){
            this.x=x;this.y=y;this.z=z;this.vx=vx;this.vy=vy;this.vz=vz;this.life=life;
        }
    }
    private final List<Particle> particles=new ArrayList<>();
    private final Random random=new Random(0);
    private static final class Emitter {
        double x,y,z,rate,speed,life,remainder;
        Emitter(double x,double y,double z,double rate,double speed,double life){
            this.x=x;this.y=y;this.z=z;this.rate=rate;this.speed=speed;this.life=life;
        }
    }
    private final Map<String,Emitter> emitters=new LinkedHashMap<>();
    public void seed(long seed){random.setSeed(seed);}
    public void emitter(String id,double x,double y,double z,double rate,double speed,double life){
        if(id.length()>64||(!emitters.containsKey(id)&&emitters.size()>=64)||
            !Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||
            !Double.isFinite(rate)||rate<0||rate>256||!Double.isFinite(speed)||speed<0||
            !Double.isFinite(life)||life<=0)throw new IllegalArgumentException("Параметры эмиттера");
        emitters.put(id,new Emitter(x,y,z,rate,speed,life));
    }
    public void stopEmitter(String id){emitters.remove(id);}
    private final Map<String,Double> timers=new LinkedHashMap<>();
    private final Map<String,Rect> buttons=new LinkedHashMap<>();
    public static final class Rect {
        public int x,y,w,h; public String text; public boolean pressed;
        Rect(int x,int y,int w,int h,String text){this.x=x;this.y=y;this.w=w;this.h=h;this.text=text;}
    }
    public void emit(double x,double y,double z,int count,double speed,double life){
        for(int i=0;i<Math.min(256,count)&&particles.size()<2048;i++)
            particles.add(new Particle(x,y,z,(random.nextDouble()*2-1)*speed,random.nextDouble()*speed,
                (random.nextDouble()*2-1)*speed,Math.max(.01,life)));
    }
    public void step(double dt){
        for(Emitter e:emitters.values()){
            e.remainder+=e.rate*dt;int count=(int)e.remainder;e.remainder-=count;
            if(count>0)emit(e.x,e.y,e.z,count,e.speed,e.life);
        }
        Iterator<Particle> it=particles.iterator();
        while(it.hasNext()){Particle p=it.next();p.life-=dt;if(p.life<=0){it.remove();continue;}
            p.x+=p.vx*dt;p.y+=p.vy*dt;p.z+=p.vz*dt;p.vy-=9.81*dt;}
        for(Map.Entry<String,Double> t:timers.entrySet())t.setValue(t.getValue()+dt);
    }
    public Collection<Particle> particles(){return particles;}
    public void timer(String name){if(timers.size()>=256&&!timers.containsKey(name))throw new IllegalStateException("Лимит таймеров");timers.put(name,0.0);}
    public double time(String name){return timers.getOrDefault(name,0.0);}
    public void button(String id,int x,int y,int w,int h,String text){
        if(buttons.size()>=128&&!buttons.containsKey(id))throw new IllegalStateException("Лимит элементов");
        buttons.put(id,new Rect(x,y,Math.max(1,w),Math.max(1,h),text));
    }
    public Collection<Rect> buttons(){return buttons.values();}
    public void press(float x,float y){for(Rect r:buttons.values())if(x>=r.x&&x<r.x+r.w&&y>=r.y&&y<r.y+r.h)r.pressed=true;}
    public boolean pressed(String id){Rect r=buttons.get(id);if(r==null)return false;boolean b=r.pressed;r.pressed=false;return b;}
    public void remove(String id){buttons.remove(id);timers.remove(id);}
    public static final class Mesh {
        public final List<double[]> vertices=new ArrayList<>(),uv=new ArrayList<>();
        public double radius;
        public final List<int[]> faces=new ArrayList<>(),faceUV=new ArrayList<>();
    }
    public static Mesh loadObj(Path path)throws IOException{
        Mesh m=new Mesh();
        try(BufferedReader in=Files.newBufferedReader(path)){
            String line;while((line=in.readLine())!=null){
                if(line.length()>65536)throw new IOException("Слишком длинная строка OBJ");
                String[] a=line.trim().split("\\s+");if(a.length==0)continue;
                try{
                    if(a[0].equals("v")&&a.length>=4){
                        if(m.vertices.size()>=50000)throw new IOException("Лимит вершин");
                        double x=Double.parseDouble(a[1]),y=Double.parseDouble(a[2]),z=Double.parseDouble(a[3]);
                        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IOException("Координаты OBJ");
                        m.radius=Math.max(m.radius,Math.sqrt(x*x+y*y+z*z));
                        m.vertices.add(new double[]{x,y,z});
                    }else if(a[0].equals("vt")&&a.length>=3){
                        if(m.uv.size()>=50000)throw new IOException("Лимит UV");
                        m.uv.add(new double[]{Double.parseDouble(a[1]),Double.parseDouble(a[2])});
                    }else if(a[0].equals("f")&&a.length>=4){
                        if(a.length>65)throw new IOException("Слишком большая грань");
                        for(int i=2;i<a.length-1;i++){
                            if(m.faces.size()>=100000)throw new IOException("Лимит граней");
                            int[] f={vertex(a[1],m),vertex(a[i],m),vertex(a[i+1],m)};m.faces.add(f);
                            m.faceUV.add(new int[]{uvIndex(a[1],m),uvIndex(a[i],m),uvIndex(a[i+1],m)});
                        }
                    }
                }catch(NumberFormatException e){throw new IOException("Неверный OBJ",e);}
            }
        }return m;
    }
    private static int uvIndex(String s,Mesh m)throws IOException{
        String[] parts=s.split("/",-1);if(parts.length<2||parts[1].isEmpty())return -1;
        int n=Integer.parseInt(parts[1]),i=n>0?n-1:m.uv.size()+n;
        if(i<0||i>=m.uv.size())throw new IOException("Неверный UV");return i;
    }
    private static int vertex(String s,Mesh m)throws IOException{
        int n=Integer.parseInt(s.split("/")[0]);int i=n>0?n-1:m.vertices.size()+n;
        if(i<0||i>=m.vertices.size())throw new IOException("Неверный индекс OBJ");return i;
    }
}
