package dev.ascii.engine;

import java.util.*;

public final class SceneBatch {
    // Position, normal and RGB for each vertex.
    private float[] data=new float[12*4096];private int used;
    private static final int LIMIT=12*180000;
    private int material=-1;
    public void material(int slot){material=slot;}
    private void vertex(double x,double y,double z,double nx,double ny,double nz,int color){
        vertex(x,y,z,nx,ny,nz,color,0,0);
    }
    private void vertex(double x,double y,double z,double nx,double ny,double nz,int color,double u,double v){
        if(used+12>LIMIT)return;
        if(used+12>data.length)data=Arrays.copyOf(data,Math.min(LIMIT,data.length*2));
        data[used++]=(float)x;data[used++]=(float)y;data[used++]=(float)z;
        data[used++]=(float)nx;data[used++]=(float)ny;data[used++]=(float)nz;
        data[used++]=((color>>16)&255)/255f;data[used++]=((color>>8)&255)/255f;data[used++]=(color&255)/255f;
        data[used++]=(float)u;data[used++]=(float)v;data[used++]=material;
    }
    private void sphereVertex(World.Body b,double lat,double lon){
        double x=Math.sin(lat)*Math.cos(lon),y=Math.cos(lat),z=Math.sin(lat)*Math.sin(lon);
        vertex(b.x+x*b.r*b.scale,b.y+y*b.r*b.scale,b.z+z*b.r*b.scale,x,y,z,b.color,lon/(Math.PI*2),lat/Math.PI);
    }
    public void sphere(World.Body b){sphere(b,8,12);}
    public void sphere(World.Body b,int latitudes,int longitudes){
        for(int i=0;i<latitudes;i++)for(int j=0;j<longitudes;j++){
            if(used+72>LIMIT)return;
            double a=Math.PI*i/latitudes,c=Math.PI*(i+1)/latitudes,u=Math.PI*2*j/longitudes,v=Math.PI*2*(j+1)/longitudes;
            sphereVertex(b,a,u);sphereVertex(b,c,u);sphereVertex(b,c,v);
            sphereVertex(b,a,u);sphereVertex(b,c,v);sphereVertex(b,a,v);
        }
    }
    public void mesh(World.Body b,SceneTools.Mesh mesh){mesh(b,mesh,mesh.vertices);}
    public void mesh(World.Body b,SceneTools.Mesh mesh,List<double[]> vertices){
        double c=Math.cos(b.yaw),s=Math.sin(b.yaw),cp=Math.cos(b.pitch),sp=Math.sin(b.pitch);
        int faceIndex=0;
        for(int[] f:mesh.faces){
            int[] uv=mesh.faceUV.get(faceIndex++);
            if(used+36>LIMIT)return;
            double[][] p=new double[3][3];
            for(int i=0;i<3;i++){double[] v=vertices.get(f[i]);double vx=v[0]*b.scale,vy=(v[1]*cp-v[2]*sp)*b.scale,vz=(v[1]*sp+v[2]*cp)*b.scale;
                p[i][0]=b.x+vx*c-vz*s;p[i][1]=b.y+vy;p[i][2]=b.z+vx*s+vz*c;}
            double x=p[1][0]-p[0][0],y=p[1][1]-p[0][1],z=p[1][2]-p[0][2];
            double u=p[2][0]-p[0][0],v=p[2][1]-p[0][1],w=p[2][2]-p[0][2];
            double nx=y*w-z*v,ny=z*u-x*w,nz=x*v-y*u,len=Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len<1e-8)continue;nx/=len;ny/=len;nz/=len;
            for(int j=0;j<3;j++){
                double[] q=p[j],t=uv[j]>=0?mesh.uv.get(uv[j]):new double[]{q[0],q[2]};
                vertex(q[0],q[1],q[2],nx,ny,nz,b.color,t[0],1-t[1]);
            }
        }
    }
    private void groundVertex(Terrain t,int x,int z){
        double y=t.height(x,z),dx=t.height(x-1,z)-t.height(x+1,z),dz=t.height(x,z-1)-t.height(x,z+1);
        double n=Math.sqrt(dx*dx+4+dz*dz);
        int color=t.biome(x,z).equals("water")?0xff648ba1:0xff9cae89;
        vertex(x,y,z,dx/n,2/n,dz/n,color);
    }
    /** Concentric terrain rings with skirts covering differences in edge tessellation. */
    public void ground(Terrain t,double x,double z){
        material=-1;
        int cx=(int)Math.floor(x/8)*8,cz=(int)Math.floor(z/8)*8,inner=0;
        int[] radii={24,48,96,160},steps={1,2,4,8};
        for(int ring=0;ring<radii.length;ring++){
            int radius=radii[ring],step=steps[ring];
            for(int dz=-radius;dz<radius;dz+=step)for(int dx=-radius;dx<radius;dx+=step){
                if(Thread.currentThread().isInterrupted())return;
                if(dx>=-inner&&dx+step<=inner&&dz>=-inner&&dz+step<=inner)continue;
                int u=cx+dx,v=cz+dz;
                groundVertex(t,u,v);groundVertex(t,u,v+step);groundVertex(t,u+step,v);
                groundVertex(t,u+step,v);groundVertex(t,u,v+step);groundVertex(t,u+step,v+step);
            }
            if(ring<radii.length-1){
                for(int v=-radius;v<radius;v+=step){
                    skirt(t,cx+v,cz-radius,cx+v+step,cz-radius);
                    skirt(t,cx+v,cz+radius,cx+v+step,cz+radius);
                    skirt(t,cx-radius,cz+v,cx-radius,cz+v+step);
                    skirt(t,cx+radius,cz+v,cx+radius,cz+v+step);
                }
            }
            inner=radius;
        }
    }
    private void skirt(Terrain t,int x,int z,int xx,int zz){
        double a=t.height(x,z),b=t.height(xx,zz);int color=0xff849678;
        vertex(x,a,z,0,1,0,color);vertex(xx,b,zz,0,1,0,color);vertex(xx,b-4,zz,0,1,0,color);
        vertex(x,a,z,0,1,0,color);vertex(xx,b-4,zz,0,1,0,color);vertex(x,a-4,z,0,1,0,color);
    }
    public void particle(SceneTools.Particle p){
        double r=.025;vertex(p.x-r,p.y-r,p.z,0,1,0,0xffffaa55);
        vertex(p.x+r,p.y-r,p.z,0,1,0,0xffffaa55);vertex(p.x,p.y+r,p.z,0,1,0,0xffffaa55);
    }
    public void append(float[] other){
        int n=Math.min(other.length,LIMIT-used);n-=n%36;
        if(used+n>data.length)data=Arrays.copyOf(data,Math.min(LIMIT,used+n));
        System.arraycopy(other,0,data,used,n);used+=n;
    }
    public float[] finish(){return Arrays.copyOf(data,used);}
}
