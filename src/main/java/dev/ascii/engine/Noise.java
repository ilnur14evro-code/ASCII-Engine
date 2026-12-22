package dev.ascii.engine;

import org.luaj.vm2.*;

/** Seeded, stateless noise. Coordinates are in lattice units. */
public final class Noise {
    private Noise() {}
    static long mix(long x){x^=x>>>30;x*=0xbf58476d1ce4e5b9L;x^=x>>>27;x*=0x94d049bb133111ebL;return x^(x>>>31);}
    static long hash(long x,long y,long z,long seed){return mix(seed^mix(x+0x9e3779b97f4a7c15L)^mix(y+0x632be59bd9b4e019L)^mix(z+0x85157af5L));}
    static double unit(long h){return (h>>>11)*0x1.0p-53;}
    public static double random(double x,double y,double z,long seed){return unit(hash((long)Math.floor(x),(long)Math.floor(y),(long)Math.floor(z),seed));}
    static double fade(double x){return x*x*x*(x*(x*6-15)+10);}
    static double lerp(double a,double b,double t){return a+(b-a)*t;}
    static double val(long x,long y,long z,long s){return unit(hash(x,y,z,s))*2-1;}
    public static double value2(double x,double y,long seed){
        long ix=(long)Math.floor(x),iy=(long)Math.floor(y);double u=fade(x-ix),v=fade(y-iy);
        return lerp(lerp(val(ix,iy,0,seed),val(ix+1,iy,0,seed),u),lerp(val(ix,iy+1,0,seed),val(ix+1,iy+1,0,seed),u),v);
    }
    static double grad(long x,long y,long z,long seed,double a,double b,double c){
        long h=hash(x,y,z,seed);int k=(int)(h&15);double u=k<8?a:b,v=k<4?b:k==12||k==14?a:c;
        return ((k&1)==0?u:-u)+((k&2)==0?v:-v);
    }
    public static double perlin3(double x,double y,double z,long seed){
        long i=(long)Math.floor(x),j=(long)Math.floor(y),k=(long)Math.floor(z);
        double a=x-i,b=y-j,c=z-k,u=fade(a),v=fade(b),w=fade(c);
        double[] p=new double[4];
        for(int dz=0;dz<2;dz++)for(int dy=0;dy<2;dy++)
            p[dz*2+dy]=lerp(grad(i,j+dy,k+dz,seed,a,b-dy,c-dz),grad(i+1,j+dy,k+dz,seed,a-1,b-dy,c-dz),u);
        return lerp(lerp(p[0],p[1],v),lerp(p[2],p[3],v),w)*0.9;
    }
    public static double perlin2(double x,double y,long seed){return perlin3(x,y,0.371,seed);}
    static double corner(long i,long j,long k,long seed,double x,double y,double z){
        double t=.6-x*x-y*y-z*z;if(t<=0)return 0;t*=t;return t*t*grad(i,j,k,seed,x,y,z);
    }
    public static double simplex3(double x,double y,double z,long seed){
        double s=(x+y+z)/3;long i=(long)Math.floor(x+s),j=(long)Math.floor(y+s),k=(long)Math.floor(z+s);
        double t=(i+j+k)/6.0,a=x-(i-t),b=y-(j-t),c=z-(k-t);
        int rx=0,ry=0,rz=0;if(a>=b)rx++;else ry++;if(a>=c)rx++;else rz++;if(b>=c)ry++;else rz++;
        int i1=rx==2?1:0,j1=ry==2?1:0,k1=rz==2?1:0;
        int i2=rx>=1?1:0,j2=ry>=1?1:0,k2=rz>=1?1:0;
        return 32*(corner(i,j,k,seed,a,b,c)+corner(i+i1,j+j1,k+k1,seed,a-i1+1.0/6,b-j1+1.0/6,c-k1+1.0/6)
            +corner(i+i2,j+j2,k+k2,seed,a-i2+1.0/3,b-j2+1.0/3,c-k2+1.0/3)
            +corner(i+1,j+1,k+1,seed,a-.5,b-.5,c-.5));
    }
    public static double simplex2(double x,double y,long seed){
        double f=(Math.sqrt(3)-1)/2,g=(3-Math.sqrt(3))/6,s=(x+y)*f;
        long i=(long)Math.floor(x+s),j=(long)Math.floor(y+s);double t=(i+j)*g,a=x-i+t,b=y-j+t;
        int u=a>b?1:0,v=1-u;
        return 70*(corner(i,j,0,seed,a,b,0)+corner(i+u,j+v,0,seed,a-u+g,b-v+g,0)
            +corner(i+1,j+1,0,seed,a-1+2*g,b-1+2*g,0));
    }
    public static double worley(double x,double y,double z,long seed){
        long i=(long)Math.floor(x),j=(long)Math.floor(y),k=(long)Math.floor(z);double best=Double.POSITIVE_INFINITY;
        for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++)for(int c=-1;c<=1;c++){
            long h=hash(i+a,j+b,k+c,seed);
            double dx=i+a+unit(h)-x,dy=j+b+unit(mix(h))-y,dz=k+c+unit(mix(h+1))-z;
            best=Math.min(best,dx*dx+dy*dy+dz*dz);
        }return Math.sqrt(best);
    }
    public static double fbm(double x,double y,long seed,int octaves,boolean ridged){
        double sum=0,amp=1,total=0;
        for(int i=0;i<Math.max(1,Math.min(16,octaves));i++){
            double n=simplex2(x,y,seed+i);if(ridged)n=Math.pow(1-Math.min(1,Math.abs(n)),2);
            sum+=n*amp;total+=amp;amp*=.5;x*=2;y*=2;
        }return sum/total;
    }
    public static void bind(LuaRuntime l){
        l.bind("noise","value2",a->LuaValue.valueOf(value2(a.checkdouble(1),a.checkdouble(2),a.optlong(3,0))));
        l.bind("noise","perlin2",a->LuaValue.valueOf(perlin2(a.checkdouble(1),a.checkdouble(2),a.optlong(3,0))));
        l.bind("noise","perlin3",a->LuaValue.valueOf(perlin3(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3),a.optlong(4,0))));
        l.bind("noise","simplex2",a->LuaValue.valueOf(simplex2(a.checkdouble(1),a.checkdouble(2),a.optlong(3,0))));
        l.bind("noise","simplex3",a->LuaValue.valueOf(simplex3(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3),a.optlong(4,0))));
        l.bind("noise","worley",a->LuaValue.valueOf(worley(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3),a.optlong(4,0))));
        l.bind("noise","fbm",a->LuaValue.valueOf(fbm(a.checkdouble(1),a.checkdouble(2),a.optlong(3,0),a.optint(4,5),false)));
        l.bind("noise","ridged",a->LuaValue.valueOf(fbm(a.checkdouble(1),a.checkdouble(2),a.optlong(3,0),a.optint(4,5),true)));
        l.bind("noise","random2",a->LuaValue.valueOf(random(a.checkdouble(1),a.checkdouble(2),0,a.optlong(3,0))));
        l.bind("noise","random3",a->LuaValue.valueOf(random(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3),a.optlong(4,0))));
        l.bind("noise","domainWarp",a->{double x=a.checkdouble(1),y=a.checkdouble(2),s=a.optdouble(4,1);long seed=a.optlong(3,0);
            return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(x+s*simplex2(x,y,seed)),LuaValue.valueOf(y+s*simplex2(x,y,seed+1))});});
    }
}
