package dev.ascii.engine;

import java.util.*;

public final class World {
    public static final class Body {
        public int id,parent; public double x,y,z,vx,vy,vz,r=1,mass=1,bounce=.2,friction=.5,yaw,pitch,angular;
        public boolean dynamic=true,trigger; public int color=0xffdddddd;
    }
    private final Map<Integer,Body> bodies=new LinkedHashMap<>();
    private int next=1;
    public Body add(double x,double y,double z,double r){
        if(bodies.size()>=2048)throw new IllegalStateException("Лимит объектов");
        Body b=new Body();b.id=next++;b.x=x;b.y=y;b.z=z;b.r=Math.max(.001,r);bodies.put(b.id,b);return b;
    }
    public Body get(int id){Body b=bodies.get(id);if(b==null)throw new IllegalArgumentException("Нет объекта "+id);return b;}
    public void remove(int id){bodies.remove(id);for(Body b:bodies.values())if(b.parent==id)b.parent=0;}
    public Collection<Body> all(){return bodies.values();}
    public void clear(){bodies.clear();}
    public double gravity=-9.81;
    public void step(double dt){step(dt,null);}
    public void step(double dt,Terrain terrain){
        for(Body b:bodies.values())if(b.dynamic){
            b.yaw+=b.angular*dt;b.vy+=gravity*dt;b.x+=b.vx*dt;b.y+=b.vy*dt;b.z+=b.vz*dt;
            double floor=terrain==null?0:terrain.surface(b.x,b.z);
            if(b.y<floor+b.r){
                b.y=floor+b.r;
                if(b.vy<0)b.vy=-b.vy*b.bounce;
                b.vx*=Math.max(0,1-b.friction*dt);
                b.vz*=Math.max(0,1-b.friction*dt);
            }
        }
        List<Body> a=new ArrayList<>(bodies.values());
        a.sort(Comparator.comparingDouble(b->b.x-b.r));
        for(int i=0;i<a.size();i++)for(int j=i+1;j<a.size();j++){
            Body p=a.get(i),q=a.get(j);if(q.x-q.r>p.x+p.r)break;if(p.trigger||q.trigger||(!p.dynamic&&!q.dynamic))continue;
            double x=q.x-p.x,y=q.y-p.y,z=q.z-p.z,d=Math.sqrt(x*x+y*y+z*z),r=p.r+q.r;
            if(d>=r||d<1e-8)continue;
            x/=d;y/=d;z/=d;
            double u=p.dynamic?1/Math.max(.001,p.mass):0,v=q.dynamic?1/Math.max(.001,q.mass):0;
            double fix=(r-d)/(u+v);
            p.x-=x*fix*u;p.y-=y*fix*u;p.z-=z*fix*u;q.x+=x*fix*v;q.y+=y*fix*v;q.z+=z*fix*v;
            double speed=(q.vx-p.vx)*x+(q.vy-p.vy)*y+(q.vz-p.vz)*z;
            if(speed<0){double k=-(1+Math.min(p.bounce,q.bounce))*speed/(u+v);
                p.vx-=k*x*u;p.vy-=k*y*u;p.vz-=k*z*u;q.vx+=k*x*v;q.vy+=k*y*v;q.vz+=k*z*v;}
        }
    }
    public int ray(double x,double y,double z,double dx,double dy,double dz,double max){
        double len=Math.sqrt(dx*dx+dy*dy+dz*dz);if(len==0)return 0;dx/=len;dy/=len;dz/=len;
        int hit=0;double best=max;
        for(Body b:bodies.values()){
            double a=b.x-x,c=b.y-y,e=b.z-z,t=a*dx+c*dy+e*dz,disc=t*t-(a*a+c*c+e*e-b.r*b.r);
            if(disc>=0){double k=t-Math.sqrt(disc);if(k>=0&&k<best){best=k;hit=b.id;}}
        }return hit;
    }
    private static double hash(int x,int y,long seed){
        long n=x*374761393L+y*668265263L+seed*1442695041L;n=(n^(n>>13))*1274126177L;
        return ((n^(n>>16))&0x7fffffff)/1073741824.0-1;
    }
    private static double smooth(double t){return t*t*(3-2*t);}
    public static double noise(double x,double y,long seed){
        int a=(int)Math.floor(x),b=(int)Math.floor(y);double u=smooth(x-a),v=smooth(y-b);
        double l=hash(a,b,seed)*(1-u)+hash(a+1,b,seed)*u,r=hash(a,b+1,seed)*(1-u)+hash(a+1,b+1,seed)*u;
        return l*(1-v)+r*v;
    }
    public static double height(double x,double z,long seed){
        return noise(x*.02,z*.02,seed)*12+noise(x*.07,z*.07,seed+1)*3+noise(x*.2,z*.2,seed+2);
    }
}
