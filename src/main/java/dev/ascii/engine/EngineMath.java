package dev.ascii.engine;

import org.luaj.vm2.*;

/** Double precision, right-handed coordinates, radians, column-major matrices. */
public final class EngineMath {
    private EngineMath() {}

    public static double clamp(double x,double a,double b) {
        if(a>b) throw new IllegalArgumentException("Invalid range");
        return Math.max(a,Math.min(b,x));
    }
    public static double lerp(double a,double b,double t) { return (a<0 && b>0 || a>0 && b<0) ? (1-t)*a+t*b : a+(b-a)*t; }
    public static double inverseLerp(double a,double b,double x) { return a==b?0:(x-a)/(b-a); }
    public static double wrapAngle(double a) { return Math.atan2(Math.sin(a),Math.cos(a)); }
    public static double smooth(double t) { t=clamp(t,0,1); return t*t*(3-2*t); }
    public static double smoother(double t) { t=clamp(t,0,1); return t*t*t*(t*(t*6-15)+10); }

    public static double[] normalize(double[] v) {
        double scale=0;
        for(double x:v) scale=Math.max(scale,Math.abs(x));
        if(!Double.isFinite(scale)||scale==0) return new double[v.length];
        double length=0;
        for(double x:v) length=Math.hypot(length,x/scale);
        double[] out=v.clone();
        if(!Double.isFinite(length)||length==0) return new double[v.length];
        for(int i=0;i<v.length;i++) out[i]=(out[i]/scale)/length;
        return out;
    }
    public static double[] multiply(double[] a,double[] b) {
        double[] c=new double[16];
        for(int col=0;col<4;col++) for(int row=0;row<4;row++)
            for(int k=0;k<4;k++) c[col*4+row]+=a[k*4+row]*b[col*4+k];
        return c;
    }
    public static double[] inverse(double[] m) {
        double[][] a=new double[4][8];
        for(int r=0;r<4;r++) {
            for(int c=0;c<4;c++) a[r][c]=m[c*4+r];
            a[r][r+4]=1;
        }
        for(int c=0;c<4;c++) {
            int pivot=c;
            for(int r=c+1;r<4;r++) if(Math.abs(a[r][c])>Math.abs(a[pivot][c])) pivot=r;
            if(!Double.isFinite(a[pivot][c])||Math.abs(a[pivot][c])<1e-14)
                throw new IllegalArgumentException("Singular matrix");
            double[] tmp=a[c];a[c]=a[pivot];a[pivot]=tmp;
            double scale=a[c][c];
            for(int j=0;j<8;j++) a[c][j]/=scale;
            for(int r=0;r<4;r++) if(r!=c) {
                double f=a[r][c];
                for(int j=0;j<8;j++) a[r][j]-=f*a[c][j];
            }
        }
        double[] out=new double[16];
        for(int r=0;r<4;r++) for(int c=0;c<4;c++) out[c*4+r]=a[r][c+4];
        return out;
    }
    public static double[] slerp(double[] a,double[] b,double t) {
        a=normalize(a);b=normalize(b);
        double dot=0;
        for(int i=0;i<4;i++) dot+=a[i]*b[i];
        if(dot<0){dot=-dot;for(int i=0;i<4;i++)b[i]=-b[i];}
        dot=clamp(dot,-1,1);
        double angle=Math.acos(dot),sin=Math.sin(angle);
        double left=sin<1e-6?1-t:Math.sin((1-t)*angle)/sin;
        double right=sin<1e-6?t:Math.sin(t*angle)/sin;
        double[] out=new double[4];
        for(int i=0;i<4;i++) out[i]=left*a[i]+right*b[i];
        return normalize(out);
    }
    public static double raySphere(double[] origin,double[] direction,double[] center,double radius) {
        double[] d=normalize(direction);
        double b=0,c=-radius*radius;
        for(int i=0;i<3;i++){double v=origin[i]-center[i];b+=v*d[i];c+=v*v;}
        if(d[0]==0&&d[1]==0&&d[2]==0) return Double.POSITIVE_INFINITY;
        double disc=b*b-c;
        if(disc<0) return Double.POSITIVE_INFINITY;
        double near=-b-Math.sqrt(disc),far=-b+Math.sqrt(disc);
        return near>=0?near:far>=0?far:Double.POSITIVE_INFINITY;
    }

    /** Independent deterministic SplitMix64 stream. */
    public static final class RandomStream {
        private long state;
        public RandomStream(long seed){state=seed;}
        public double uniform(){state+=0x9e3779b97f4a7c15L;return (Noise.mix(state)>>>11)*0x1.0p-53;}
        public double normal(){double u=Math.max(0x1.0p-53,uniform());return Math.sqrt(-2*Math.log(u))*Math.cos(2*Math.PI*uniform());}
    }
    public static double[] transform(double[] t,double[] q,double[] scale){
        q=normalize(q);double x=q[0],y=q[1],z=q[2],w=q[3];
        return new double[]{
            (1-2*(y*y+z*z))*scale[0],2*(x*y+z*w)*scale[0],2*(x*z-y*w)*scale[0],0,
            2*(x*y-z*w)*scale[1],(1-2*(x*x+z*z))*scale[1],2*(y*z+x*w)*scale[1],0,
            2*(x*z+y*w)*scale[2],2*(y*z-x*w)*scale[2],(1-2*(x*x+y*y))*scale[2],0,
            t[0],t[1],t[2],1};
    }
    public static double[] quaternion(double[] axis,double angle){
        axis=normalize(axis);double sin=Math.sin(angle/2);
        return new double[]{axis[0]*sin,axis[1]*sin,axis[2]*sin,Math.cos(angle/2)};
    }
    public static double[] quaternionMultiply(double[] a,double[] b){
        return new double[]{a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1],
            a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0],
            a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3],
            a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]};
    }
    private static double[] vector(LuaValue value,int n) {
        value.checktable();
        double[] v=new double[n];
        String[] keys={"x","y","z","w"};
        for(int i=0;i<n;i++) {
            LuaValue x=value.get(i+1);
            if(x.isnil()) x=value.get(keys[i]);
            v[i]=x.checkdouble();
        }
        return v;
    }
    private static LuaValue table(double[] values) {
        LuaTable t=new LuaTable();
        String[] keys={"x","y","z","w"};
        for(int i=0;i<values.length;i++) {
            t.set(i+1,LuaValue.valueOf(values[i]));
            if(i<4) t.set(keys[i],LuaValue.valueOf(values[i]));
        }
        return t;
    }
    private static double[] matrix(LuaValue v) {
        v.checktable();double[] m=new double[16];
        for(int i=0;i<16;i++) m[i]=v.get(i+1).checkdouble();
        return m;
    }
    private static LuaValue matrixTable(double[] m) {
        LuaTable t=new LuaTable();
        for(int i=0;i<16;i++) t.set(i+1,LuaValue.valueOf(m[i]));
        return t;
    }
    public static void bind(LuaRuntime lua) {
        lua.bind("mathx","clamp",a->LuaValue.valueOf(clamp(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3))));
        lua.bind("mathx","lerp",a->LuaValue.valueOf(lerp(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3))));
        lua.bind("mathx","inverseLerp",a->LuaValue.valueOf(inverseLerp(a.checkdouble(1),a.checkdouble(2),a.checkdouble(3))));
        lua.bind("mathx","smoothstep",a->LuaValue.valueOf(smooth(a.checkdouble(1))));
        lua.bind("mathx","smootherstep",a->LuaValue.valueOf(smoother(a.checkdouble(1))));
        lua.bind("mathx","wrapAngle",a->LuaValue.valueOf(wrapAngle(a.checkdouble(1))));
        lua.bind("mathx","saturate",a->LuaValue.valueOf(clamp(a.checkdouble(1),0,1)));
        lua.bind("mathx","remap",a->LuaValue.valueOf(lerp(a.checkdouble(4),a.checkdouble(5),inverseLerp(a.checkdouble(2),a.checkdouble(3),a.checkdouble(1)))));
        lua.bind("mathx","lerpAngle",a->LuaValue.valueOf(a.checkdouble(1)+wrapAngle(a.checkdouble(2)-a.checkdouble(1))*a.checkdouble(3)));
        lua.bind("mathx","safeDivide",a->{double x=a.checkdouble(1),y=a.checkdouble(2);return LuaValue.valueOf(y==0?a.optdouble(3,0):x/y);});
        lua.bind("mathx","isFinite",a->LuaValue.valueOf(Double.isFinite(a.checkdouble(1))));
        lua.bind("mathx","approxEqual",a->{double x=a.checkdouble(1),y=a.checkdouble(2),abs=a.optdouble(3,1e-9),rel=a.optdouble(4,1e-6);
            return LuaValue.valueOf(Double.isFinite(x)&&Double.isFinite(y)&&Math.abs(x-y)<=Math.max(abs,rel*Math.max(Math.abs(x),Math.abs(y))));});
        for(int dim=2;dim<=4;dim++) {
            final int n=dim;
            String name="vec"+n;
            lua.bind(name,"new",a->{double[] v=new double[n];for(int i=0;i<n;i++)v[i]=a.optdouble(i+1,0);return table(v);});
            lua.bind(name,"dot",a->{double[] x=vector(a.arg(1),n),y=vector(a.arg(2),n);double sum=0;for(int i=0;i<n;i++)sum+=x[i]*y[i];return LuaValue.valueOf(sum);});
            lua.bind(name,"length",a->{double sum=0;for(double v:vector(a.arg(1),n))sum=Math.hypot(sum,v);return LuaValue.valueOf(sum);});
            lua.bind(name,"distance",a->{double[] x=vector(a.arg(1),n),y=vector(a.arg(2),n);double sum=0;for(int i=0;i<n;i++)sum=Math.hypot(sum,x[i]-y[i]);return LuaValue.valueOf(sum);});
            lua.bind(name,"lerp",a->{double[] x=vector(a.arg(1),n),y=vector(a.arg(2),n);double t=a.checkdouble(3);for(int i=0;i<n;i++)x[i]=lerp(x[i],y[i],t);return table(x);});
            lua.bind(name,"normalize",a->table(normalize(vector(a.arg(1),n))));
            lua.bind(name,"add",a->{double[] x=vector(a.arg(1),n),y=vector(a.arg(2),n);for(int i=0;i<n;i++)x[i]+=y[i];return table(x);});
            lua.bind(name,"subtract",a->{double[] x=vector(a.arg(1),n),y=vector(a.arg(2),n);for(int i=0;i<n;i++)x[i]-=y[i];return table(x);});
            lua.bind(name,"scale",a->{double[] x=vector(a.arg(1),n);double s=a.checkdouble(2);for(int i=0;i<n;i++)x[i]*=s;return table(x);});
        }
        lua.bind("vec3","cross",a->{
            double[] x=vector(a.arg(1),3),y=vector(a.arg(2),3);
            return table(new double[]{x[1]*y[2]-x[2]*y[1],x[2]*y[0]-x[0]*y[2],x[0]*y[1]-x[1]*y[0]});
        });
        lua.bind("mat4","inverse",a->matrixTable(inverse(matrix(a.arg(1)))));
        lua.bind("mat4","multiply",a->matrixTable(multiply(matrix(a.arg(1)),matrix(a.arg(2)))));
        lua.bind("mat4","transform",a->matrixTable(transform(vector(a.arg(1),3),vector(a.arg(2),4),vector(a.arg(3),3))));
        lua.bind("quat","axisAngle",a->table(quaternion(vector(a.arg(1),3),a.checkdouble(2))));
        lua.bind("quat","multiply",a->table(quaternionMultiply(vector(a.arg(1),4),vector(a.arg(2),4))));
        lua.bind("quat","normalize",a->table(normalize(vector(a.arg(1),4))));
        java.util.Map<String,RandomStream> streams=new java.util.HashMap<>();
        lua.bind("random","seed",a->{String name=a.checkjstring(1);
            if(name.length()>64||(!streams.containsKey(name)&&streams.size()>=64))throw new LuaError("Лимит потоков");
            streams.put(name,new RandomStream(a.checklong(2)));return LuaValue.TRUE;});
        lua.bind("random","uniform",a->{String name=a.checkjstring(1);RandomStream r=streams.get(name);
            if(r==null)throw new LuaError("Поток не создан");return LuaValue.valueOf(r.uniform());});
        lua.bind("random","normal",a->{String name=a.checkjstring(1);RandomStream r=streams.get(name);
            if(r==null)throw new LuaError("Поток не создан");return LuaValue.valueOf(r.normal());});
        lua.bind("quat","slerp",a->table(slerp(vector(a.arg(1),4),vector(a.arg(2),4),a.checkdouble(3))));
    }
}
