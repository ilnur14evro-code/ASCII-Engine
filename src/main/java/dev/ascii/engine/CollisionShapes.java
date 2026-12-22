package dev.ascii.engine;

/** Vertical capsules and yaw-oriented boxes. Normals point from A to B. */
public final class CollisionShapes {
    private CollisionShapes() {}
    public static final int SPHERE=0,BOX=1,CAPSULE=2;
    public static final class Contact {
        public final double x,y,z,depth;
        Contact(double x,double y,double z,double depth){this.x=x;this.y=y;this.z=z;this.depth=depth;}
        Contact reverse(){return new Contact(-x,-y,-z,depth);}
    }
    static double bound(World.Body b){
        return b.shape==BOX?Math.hypot(b.hx,b.hz):b.r;
    }
    static double vertical(World.Body b){return b.shape==BOX?b.hy:b.r+(b.shape==CAPSULE?b.half:0);}
    static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
    static Contact contact(World.Body a,World.Body b){
        if(a.shape==BOX&&b.shape==BOX)return boxes(a,b);
        if(b.shape==BOX)return capsuleBox(a,b);
        if(a.shape==BOX){Contact c=capsuleBox(b,a);return c==null?null:c.reverse();}
        double ah=a.shape==CAPSULE?a.half:0,bh=b.shape==CAPSULE?b.half:0;
        double ay=clamp(b.y,a.y-ah,a.y+ah),by=clamp(ay,b.y-bh,b.y+bh);
        ay=clamp(by,a.y-ah,a.y+ah);
        double x=b.x-a.x,y=by-ay,z=b.z-a.z,d=Math.sqrt(x*x+y*y+z*z),r=a.r+b.r;
        if(d>=r)return null;
        return d<1e-9?new Contact(1,0,0,r):new Contact(x/d,y/d,z/d,r-d);
    }
    private static Contact capsuleBox(World.Body a,World.Body b){
        double c=Math.cos(b.yaw),s=Math.sin(b.yaw),dx=a.x-b.x,dz=a.z-b.z;
        double x=dx*c+dz*s,z=-dx*s+dz*c,half=a.shape==CAPSULE?a.half:0;
        double y=clamp(b.y,a.y-half,a.y+half)-b.y;
        double qx=clamp(x,-b.hx,b.hx),qy=clamp(y,-b.hy,b.hy),qz=clamp(z,-b.hz,b.hz);
        double nx=qx-x,ny=qy-y,nz=qz-z,d=Math.sqrt(nx*nx+ny*ny+nz*nz);
        double depth=a.r-d;
        if(d>=a.r)return null;
        if(d>1e-9){nx/=d;ny/=d;nz/=d;}
        else{
            double ex=b.hx-Math.abs(x),ey=b.hy+half-Math.abs(a.y-b.y),ez=b.hz-Math.abs(z);
            if(ex<=ey&&ex<=ez){nx=x>=0?-1:1;ny=nz=0;depth=a.r+ex;}
            else if(ey<=ez){ny=a.y>=b.y?-1:1;nx=nz=0;depth=a.r+ey;}
            else{nz=z>=0?-1:1;nx=ny=0;depth=a.r+ez;}
        }
        return new Contact(nx*c-nz*s,ny,nx*s+nz*c,depth);
    }
    private static Contact boxes(World.Body a,World.Body b){
        double ac=Math.cos(a.yaw),as=Math.sin(a.yaw),bc=Math.cos(b.yaw),bs=Math.sin(b.yaw);
        double[][] axes={{ac,as},{-as,ac},{bc,bs},{-bs,bc}};
        double dx=b.x-a.x,dz=b.z-a.z,dy=b.y-a.y;
        double best=a.hy+b.hy-Math.abs(dy),nx=0,ny=dy>=0?1:-1,nz=0;
        if(best<=0)return null;
        for(double[] axis:axes){
            double x=axis[0],z=axis[1],sep=dx*x+dz*z;
            double ra=a.hx*Math.abs(x*ac+z*as)+a.hz*Math.abs(-x*as+z*ac);
            double rb=b.hx*Math.abs(x*bc+z*bs)+b.hz*Math.abs(-x*bs+z*bc);
            double depth=ra+rb-Math.abs(sep);
            if(depth<=0)return null;
            if(depth<best){best=depth;double sign=sep>=0?1:-1;nx=x*sign;ny=0;nz=z*sign;}
        }
        return new Contact(nx,ny,nz,best);
    }
    /** Signed distance and outward normal from a shape to a point, for sphere sweeps. */
    static double distance(World.Body b,double x,double y,double z,double[] normal){
        double dx=x-b.x,dy=y-b.y,dz=z-b.z;
        if(b.shape!=BOX){
            if(b.shape==CAPSULE)dy-=clamp(dy,-b.half,b.half);
            double d=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(d>1e-10){normal[0]=dx/d;normal[1]=dy/d;normal[2]=dz/d;}
            else{normal[0]=1;normal[1]=normal[2]=0;}
            return d-b.r;
        }
        double c=Math.cos(b.yaw),s=Math.sin(b.yaw),lx=dx*c+dz*s,lz=-dx*s+dz*c;
        double nx=lx-clamp(lx,-b.hx,b.hx),ny=dy-clamp(dy,-b.hy,b.hy),nz=lz-clamp(lz,-b.hz,b.hz);
        double d=Math.sqrt(nx*nx+ny*ny+nz*nz);
        if(d>1e-10){nx/=d;ny/=d;nz/=d;}
        else{
            double ex=b.hx-Math.abs(lx),ey=b.hy-Math.abs(dy),ez=b.hz-Math.abs(lz);
            d=-Math.min(ex,Math.min(ey,ez));
            if(ex<=ey&&ex<=ez){nx=lx>=0?1:-1;ny=nz=0;}
            else if(ey<=ez){ny=dy>=0?1:-1;nx=nz=0;}
            else{nz=lz>=0?1:-1;nx=ny=0;}
        }
        normal[0]=nx*c-nz*s;normal[1]=ny;normal[2]=nx*s+nz*c;return d;
    }
}
