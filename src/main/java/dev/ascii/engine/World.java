package dev.ascii.engine;

import java.util.*;

public final class World {
    public static final class Body {
        public int id,parent; public double x,y,z,vx,vy,vz,r=1,mass=1,bounce=.2,friction=.5,yaw,pitch,angular,scale=1;
        public double px,py,pz,previousYaw;public boolean hasPrevious;
        public double hx=1,hy=1,hz=1,half=.5;
        public int shape=CollisionShapes.SPHERE;
        public double fx,fy,fz; public int layer=1,mask=-1; public boolean dynamic=true,trigger,continuous; public int color=0xffdddddd;
    }
    private final Map<Integer,Body> bodies=new LinkedHashMap<>();
    private int next=1,jointId=1;
    private static final class Joint {
        int a,b;double rest,stiffness,damping;
        Joint(int a,int b,double rest,double stiffness,double damping){
            this.a=a;this.b=b;this.rest=rest;this.stiffness=stiffness;this.damping=damping;
        }
    }
    private final Map<Integer,Joint> joints=new LinkedHashMap<>();
    public int spring(int a,int b,double rest,double stiffness,double damping){
        get(a);get(b);
        if(a==b||joints.size()>=2048||!Double.isFinite(rest)||rest<0||
            !Double.isFinite(stiffness)||stiffness<0||!Double.isFinite(damping)||damping<0)
            throw new IllegalArgumentException("Параметры соединения");
        int id=jointId++;joints.put(id,new Joint(a,b,rest,stiffness,damping));return id;
    }
    public void removeJoint(int id){joints.remove(id);}
    private void jointForces(){
        for(Joint j:joints.values()){
            Body a=get(j.a),b=get(j.b);double x=b.x-a.x,y=b.y-a.y,z=b.z-a.z;
            double len=Math.sqrt(x*x+y*y+z*z);if(len<1e-9)continue;
            x/=len;y/=len;z/=len;
            double speed=(b.vx-a.vx)*x+(b.vy-a.vy)*y+(b.vz-a.vz)*z;
            double force=j.stiffness*(len-j.rest)+j.damping*speed;
            if(a.dynamic){a.fx+=x*force;a.fy+=y*force;a.fz+=z*force;}
            if(b.dynamic){b.fx-=x*force;b.fy-=y*force;b.fz-=z*force;}
        }
    }
    private Set<Long> triggerPairs=new HashSet<>(),contactPairs=new HashSet<>();
    public static final class ContactEvent {
        public final int a,b;public final String phase;
        ContactEvent(long pair,String phase){a=(int)(pair>>>32);b=(int)pair;this.phase=phase;}
    }
    private final ArrayDeque<ContactEvent> contactEvents=new ArrayDeque<>();
    private void contactEvent(long pair,String phase){
        if(contactEvents.size()>=8192)contactEvents.removeFirst();
        contactEvents.addLast(new ContactEvent(pair,phase));
    }
    public List<ContactEvent> drainContacts(){
        List<ContactEvent> out=new ArrayList<>(contactEvents);contactEvents.clear();return out;
    }
    private final ArrayDeque<TriggerEvent> triggerEvents=new ArrayDeque<>();
    public static final class TriggerEvent {
        public final int a,b;public final boolean entered;
        TriggerEvent(long pair,boolean entered){a=(int)(pair>>>32);b=(int)pair;this.entered=entered;}
    }
    private void triggerEvent(long pair,boolean entered){
        if(triggerEvents.size()>=8192)triggerEvents.removeFirst();
        triggerEvents.addLast(new TriggerEvent(pair,entered));
    }
    public List<TriggerEvent> drainTriggers(){
        List<TriggerEvent> result=new ArrayList<>(triggerEvents);triggerEvents.clear();return result;
    }
    public Body add(double x,double y,double z,double r){
        if(bodies.size()>=2048)throw new IllegalStateException("Лимит объектов");
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(r))
            throw new IllegalArgumentException("Координаты объекта");
        Body b=new Body();b.id=next++;b.x=x;b.y=y;b.z=z;b.r=Math.max(.001,r);bodies.put(b.id,b);return b;
    }
    public void box(int id,double x,double y,double z){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||x<=0||y<=0||z<=0)
            throw new IllegalArgumentException("Размер коробки");
        Body b=get(id);b.shape=CollisionShapes.BOX;b.continuous=false;b.hx=x;b.hy=y;b.hz=z;b.hasPrevious=false;
    }
    public void capsule(int id,double radius,double half){
        if(!Double.isFinite(radius)||!Double.isFinite(half)||radius<=0||half<0)
            throw new IllegalArgumentException("Размер капсулы");
        Body b=get(id);b.shape=CollisionShapes.CAPSULE;b.continuous=false;b.r=radius;b.half=half;b.hasPrevious=false;
    }
    public void sphere(int id,double radius){
        if(!Double.isFinite(radius)||radius<=0)throw new IllegalArgumentException("Радиус");
        Body b=get(id);b.shape=CollisionShapes.SPHERE;b.r=radius;b.hasPrevious=false;
    }
    public Body get(int id){Body b=bodies.get(id);if(b==null)throw new IllegalArgumentException("Нет объекта "+id);return b;}
    public void remove(int id){bodies.remove(id);joints.values().removeIf(j->j.a==id||j.b==id);for(Body b:bodies.values())if(b.parent==id)b.parent=0;}
    public Collection<Body> all(){return bodies.values();}
    public void clear(){bodies.clear();joints.clear();triggerPairs.clear();triggerEvents.clear();contactPairs.clear();contactEvents.clear();}
    public double gravity=-9.81;
    public Body interpolated(Body b,double alpha){
        if(!b.hasPrevious||!b.dynamic)return b;
        alpha=EngineMath.clamp(alpha,0,1);
        Body out=new Body();out.id=b.id;out.parent=b.parent;out.r=b.r;out.scale=b.scale;out.color=b.color;
        out.x=b.px+(b.x-b.px)*alpha;out.y=b.py+(b.y-b.py)*alpha;out.z=b.pz+(b.z-b.pz)*alpha;
        out.yaw=b.previousYaw+EngineMath.wrapAngle(b.yaw-b.previousYaw)*alpha;out.pitch=b.pitch;
        return out;
    }
    public void step(double dt){step(dt,null);}
    public void step(double dt,Terrain terrain){
        if(!Double.isFinite(dt)||dt<=0||dt>1)throw new IllegalArgumentException("Шаг физики");
        jointForces();
        for(Body b:bodies.values())if(b.dynamic){
            b.px=b.x;b.py=b.y;b.pz=b.z;b.previousYaw=b.yaw;b.hasPrevious=true;
            b.yaw+=b.angular*dt;double inv=1/Math.max(.001,b.mass);b.vx+=b.fx*inv*dt;b.vy+=(gravity+b.fy*inv)*dt;b.vz+=b.fz*inv*dt;b.fx=b.fy=b.fz=0;
            if(b.continuous)moveContinuous(b,dt);
            else {b.x+=b.vx*dt;b.y+=b.vy*dt;b.z+=b.vz*dt;}
            double floor=terrain==null?0:terrain.surface(b.x,b.z);
            double extent=CollisionShapes.vertical(b);
            if(b.y<floor+extent){
                b.y=floor+extent;
                if(b.vy<0){
                    double up=-b.vy*b.bounce;
                    // Отскок меньше, чем гравитация гасит за два шага, — это покой, а не удар.
                    b.vy=up>2*Math.abs(gravity)*dt?up:0;
                }
                b.vx*=Math.max(0,1-b.friction*dt);
                b.vz*=Math.max(0,1-b.friction*dt);
            }
        }
        Set<Long> nextTriggers=new HashSet<>(),nextContacts=new HashSet<>();
        List<Body> a=new ArrayList<>(bodies.values());
        a.sort(Comparator.comparingDouble(b->b.x-CollisionShapes.bound(b)));
        for(int i=0;i<a.size();i++)for(int j=i+1;j<a.size();j++){
            Body p=a.get(i),q=a.get(j);if(q.x-CollisionShapes.bound(q)>p.x+CollisionShapes.bound(p))break;
            if((p.mask&q.layer)==0||(q.mask&p.layer)==0)continue;
            if(!p.trigger&&!q.trigger&&!p.dynamic&&!q.dynamic)continue;
            CollisionShapes.Contact contact=CollisionShapes.contact(p,q);
            if(contact==null)continue;
            if(p.trigger||q.trigger){
                int lo=Math.min(p.id,q.id),hi=Math.max(p.id,q.id);
                if(nextTriggers.size()<8192)nextTriggers.add(((long)lo<<32)|(hi&0xffffffffL));
                continue;
            }
            int lo=Math.min(p.id,q.id),hi=Math.max(p.id,q.id);
            if(nextContacts.size()<8192)nextContacts.add(((long)lo<<32)|(hi&0xffffffffL));
            double x=contact.x,y=contact.y,z=contact.z;
            double u=p.dynamic?1/Math.max(.001,p.mass):0,v=q.dynamic?1/Math.max(.001,q.mass):0;
            double fix=contact.depth/(u+v);
            p.x-=x*fix*u;p.y-=y*fix*u;p.z-=z*fix*u;q.x+=x*fix*v;q.y+=y*fix*v;q.z+=z*fix*v;
            double speed=(q.vx-p.vx)*x+(q.vy-p.vy)*y+(q.vz-p.vz)*z;
            if(speed<0){double k=-(1+Math.min(p.bounce,q.bounce))*speed/(u+v);
                p.vx-=k*x*u;p.vy-=k*y*u;p.vz-=k*z*u;q.vx+=k*x*v;q.vy+=k*y*v;q.vz+=k*z*v;
                double rx=q.vx-p.vx,ry=q.vy-p.vy,rz=q.vz-p.vz,normal=rx*x+ry*y+rz*z;
                double tx=rx-normal*x,ty=ry-normal*y,tz=rz-normal*z,tl=Math.sqrt(tx*tx+ty*ty+tz*tz);
                if(tl>1e-8){double f=Math.min(tl/(u+v),Math.sqrt(p.friction*q.friction)*k)/tl;
                    p.vx+=tx*f*u;p.vy+=ty*f*u;p.vz+=tz*f*u;
                    q.vx-=tx*f*v;q.vy-=ty*f*v;q.vz-=tz*f*v;}
            }
        }
        for(long pair:nextTriggers)if(!triggerPairs.contains(pair))triggerEvent(pair,true);
        for(long pair:triggerPairs)if(!nextTriggers.contains(pair))triggerEvent(pair,false);
        triggerPairs=nextTriggers;
        for(long pair:nextContacts)contactEvent(pair,contactPairs.contains(pair)?"stay":"enter");
        for(long pair:contactPairs)if(!nextContacts.contains(pair))contactEvent(pair,"exit");
        contactPairs=nextContacts;
    }
    public static final class Sweep {
        public final int id;public final double distance,nx,ny,nz;
        Sweep(int id,double distance,double nx,double ny,double nz){
            this.id=id;this.distance=distance;this.nx=nx;this.ny=ny;this.nz=nz;
        }
    }
    /** Sweeps a sphere along a direction. Distance is in world units. */
    public Sweep sweep(double x,double y,double z,double radius,double dx,double dy,double dz,double max,int mask){
        return sweep(x,y,z,radius,dx,dy,dz,max,mask,0,false);
    }
    private Sweep sweep(double x,double y,double z,double radius,double dx,double dy,double dz,double max,int mask,int ignore,boolean staticOnly){
        if(!Double.isFinite(radius)||radius<0||!Double.isFinite(max)||max<0)return null;
        double len=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(!Double.isFinite(len)||len<1e-12)return null;
        dx/=len;dy/=len;dz/=len;Sweep best=null;double limit=max;
        for(Body b:bodies.values()){
            if(b.id==ignore||b.trigger||(b.layer&mask)==0||(staticOnly&&b.dynamic))continue;
            if(b.shape!=CollisionShapes.SPHERE){
                double[] normal=new double[3];double t=0;
                for(int iter=0;iter<64&&t<=limit;iter++){
                    double dist=CollisionShapes.distance(b,x+dx*t,y+dy*t,z+dz*t,normal)-radius;
                    if(dist<1e-5){
                        if(t==0&&normal[0]*dx+normal[1]*dy+normal[2]*dz>=0)break;
                        best=new Sweep(b.id,t,normal[0],normal[1],normal[2]);limit=t;break;
                    }
                    t+=Math.max(1e-5,dist);
                }continue;
            }
            double ox=x-b.x,oy=y-b.y,oz=z-b.z,r=radius+b.r;
            double proj=ox*dx+oy*dy+oz*dz,c=ox*ox+oy*oy+oz*oz-r*r;
            if(c<=1e-9&&proj>=0)continue;
            double disc=proj*proj-c;if(disc<0)continue;
            double t=c<=0?0:-proj-Math.sqrt(disc);
            if(t<0||t>limit)continue;
            double nx=ox+dx*t,ny=oy+dy*t,nz=oz+dz*t,n=Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(n<1e-10){nx=-dx;ny=-dy;nz=-dz;}else{nx/=n;ny/=n;nz/=n;}
            best=new Sweep(b.id,t,nx,ny,nz);limit=t;
        }return best;
    }
    // Continuous motion currently resolves against static, non-trigger spheres.
    private void moveContinuous(Body b,double dt){
        double remaining=dt;
        for(int iter=0;iter<4&&remaining>1e-8;iter++){
            double speed=Math.sqrt(b.vx*b.vx+b.vy*b.vy+b.vz*b.vz);
            if(speed<1e-9)return;
            // Exact continuous movement is available for spheres.
            if(b.shape!=CollisionShapes.SPHERE){b.x+=b.vx*remaining;b.y+=b.vy*remaining;b.z+=b.vz*remaining;return;}
            Sweep hit=sweep(b.x,b.y,b.z,b.r,b.vx,b.vy,b.vz,speed*remaining,b.mask,b.id,true);
            if(hit==null){b.x+=b.vx*remaining;b.y+=b.vy*remaining;b.z+=b.vz*remaining;return;}
            double travel=Math.max(0,hit.distance-1e-5),time=travel/speed;
            b.x+=b.vx*time;b.y+=b.vy*time;b.z+=b.vz*time;remaining-=time;
            double vn=b.vx*hit.nx+b.vy*hit.ny+b.vz*hit.nz;
            if(vn>=-1e-9)return;
            double impulse=-(1+Math.min(b.bounce,get(hit.id).bounce))*vn;
            b.vx+=impulse*hit.nx;b.vy+=impulse*hit.ny;b.vz+=impulse*hit.nz;
            b.x+=hit.nx*1e-5;b.y+=hit.ny*1e-5;b.z+=hit.nz*1e-5;
        }
    }
    /** Moves a kinematic sphere and slides along other spheres. Terrain uses a slope and step limit. */
    public boolean moveCharacter(int id,double dx,double dy,double dz,double maxSlope,Terrain terrain){
        Body b=get(id);if(b.dynamic||b.shape!=CollisionShapes.SPHERE)throw new IllegalArgumentException("Нужна кинематическая сфера");
        if(!Double.isFinite(dx)||!Double.isFinite(dy)||!Double.isFinite(dz)||!Double.isFinite(maxSlope))
            throw new IllegalArgumentException("Неверное перемещение");
        double oldX=b.x,oldZ=b.z;
        for(int iter=0;iter<3;iter++){
            double len=Math.sqrt(dx*dx+dy*dy+dz*dz);if(len<1e-9)break;
            Sweep hit=sweep(b.x,b.y,b.z,b.r,dx,dy,dz,len,b.mask,id,false);
            double f=hit==null?1:Math.max(0,hit.distance-1e-5)/len;
            b.x+=dx*f;b.y+=dy*f;b.z+=dz*f;
            if(hit==null)break;
            dx*=1-f;dy*=1-f;dz*=1-f;
            double dot=dx*hit.nx+dy*hit.ny+dz*hit.nz;
            if(dot>=0)break;
            dx-=dot*hit.nx;dy-=dot*hit.ny;dz-=dot*hit.nz;
        }
        double floor=terrain==null?0:terrain.surface(b.x,b.z);
        double rise=floor+(b.r)-b.y;
        double horizontal=Math.hypot(b.x-oldX,b.z-oldZ);
        double allowed=Math.tan(Math.max(0,Math.min(1.4,maxSlope)))*horizontal+.3;
        if(rise>allowed){b.x=oldX;b.z=oldZ;floor=terrain==null?0:terrain.surface(b.x,b.z);}
        boolean grounded=b.y<=floor+b.r+.03;
        if(grounded)b.y=floor+b.r;
        return grounded;
    }
    public static final class Hit {
        public final int id; public final double distance;
        Hit(int id,double distance){this.id=id;this.distance=distance;}
    }
    public List<Hit> rayAll(double x,double y,double z,double dx,double dy,double dz,double max){
        List<Hit> hits=new ArrayList<>();
        if(!Double.isFinite(max)||max<0)return hits;
        double[] o={x,y,z},d={dx,dy,dz};
        for(Body b:bodies.values()){
            double t;
            if(b.shape==CollisionShapes.SPHERE)t=EngineMath.raySphere(o,d,new double[]{b.x,b.y,b.z},b.r);
            else {
                double len=Math.sqrt(dx*dx+dy*dy+dz*dz);t=Double.POSITIVE_INFINITY;
                if(len>1e-12){
                    double[] normal=new double[3];double at=0;
                    for(int iter=0;iter<64&&at<=max;iter++){
                        double dist=CollisionShapes.distance(b,x+dx/len*at,y+dy/len*at,z+dz/len*at,normal);
                        if(dist<1e-5){t=at;break;}at+=Math.max(1e-5,dist);
                    }
                }
            }
            if(t<=max)hits.add(new Hit(b.id,t));
        }
        hits.sort(Comparator.comparingDouble(h->h.distance));return hits;
    }
    public int ray(double x,double y,double z,double dx,double dy,double dz,double max){
        List<Hit> hits=rayAll(x,y,z,dx,dy,dz,max);return hits.isEmpty()?0:hits.get(0).id;
    }
    public List<Integer> overlap(double x,double y,double z,double radius){
        List<Integer> ids=new ArrayList<>();if(radius<0||!Double.isFinite(radius))return ids;
        for(Body b:bodies.values()){
            double[] normal=new double[3];
            if(CollisionShapes.distance(b,x,y,z,normal)<=radius)ids.add(b.id);
        }return ids;
    }
    public void force(int id,double x,double y,double z){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException("Сила");
        Body b=get(id);if(b.dynamic){b.fx+=x;b.fy+=y;b.fz+=z;}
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
