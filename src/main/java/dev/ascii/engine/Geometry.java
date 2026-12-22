package dev.ascii.engine;

import org.luaj.vm2.*;

/** Geometry uses double precision. Ray distances are measured along a unit direction. */
public final class Geometry {
    private Geometry() {}
    static double[] vec(LuaValue v) {
        v.checktable();
        return new double[]{v.get(1).checkdouble(),v.get(2).checkdouble(),v.get(3).checkdouble()};
    }
    static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
    static double[] sub(double[] a,double[] b){return new double[]{a[0]-b[0],a[1]-b[1],a[2]-b[2]};}
    static double[] cross(double[] a,double[] b){return new double[]{a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};}
    public static double plane(double[] o,double[] d,double[] n,double offset) {
        d=EngineMath.normalize(d);double den=dot(n,d);
        if(Math.abs(den)<1e-10)return Double.POSITIVE_INFINITY;
        double t=-(dot(n,o)+offset)/den;return t>=0?t:Double.POSITIVE_INFINITY;
    }
    public static double aabb(double[] o,double[] d,double[] min,double[] max) {
        d=EngineMath.normalize(d);if(dot(d,d)==0)return Double.POSITIVE_INFINITY;
        double lo=0,hi=Double.POSITIVE_INFINITY;
        for(int i=0;i<3;i++){
            if(min[i]>max[i])return Double.POSITIVE_INFINITY;
            if(Math.abs(d[i])<1e-12){if(o[i]<min[i]||o[i]>max[i])return Double.POSITIVE_INFINITY;continue;}
            double a=(min[i]-o[i])/d[i],b=(max[i]-o[i])/d[i];
            lo=Math.max(lo,Math.min(a,b));hi=Math.min(hi,Math.max(a,b));
            if(lo>hi)return Double.POSITIVE_INFINITY;
        }return lo;
    }
    public static double triangle(double[] o,double[] d,double[] a,double[] b,double[] c) {
        d=EngineMath.normalize(d);double[] e=sub(b,a),f=sub(c,a),p=cross(d,f);
        double det=dot(e,p);if(Math.abs(det)<1e-10)return Double.POSITIVE_INFINITY;
        double inv=1/det;double[] t=sub(o,a);double u=dot(t,p)*inv;
        if(u<0||u>1)return Double.POSITIVE_INFINITY;
        double[] q=cross(t,e);double v=dot(d,q)*inv;
        if(v<0||u+v>1)return Double.POSITIVE_INFINITY;
        double dist=dot(f,q)*inv;return dist>=0?dist:Double.POSITIVE_INFINITY;
    }
    public static double[] closestSegment(double[] p,double[] a,double[] b) {
        double[] d=sub(b,a);double den=dot(d,d),t=den==0?0:EngineMath.clamp(dot(sub(p,a),d)/den,0,1);
        return new double[]{a[0]+t*d[0],a[1]+t*d[1],a[2]+t*d[2]};
    }
    static LuaValue result(double d){return Double.isFinite(d)?LuaValue.valueOf(d):LuaValue.NIL;}
    public static void bind(LuaRuntime lua){
        lua.bind("geometry","rayPlane",a->result(plane(vec(a.arg(1)),vec(a.arg(2)),vec(a.arg(3)),a.checkdouble(4))));
        lua.bind("geometry","rayAabb",a->result(aabb(vec(a.arg(1)),vec(a.arg(2)),vec(a.arg(3)),vec(a.arg(4)))));
        lua.bind("geometry","rayTriangle",a->result(triangle(vec(a.arg(1)),vec(a.arg(2)),vec(a.arg(3)),vec(a.arg(4)),vec(a.arg(5)))));
        lua.bind("geometry","raySphere",a->result(EngineMath.raySphere(vec(a.arg(1)),vec(a.arg(2)),vec(a.arg(3)),a.checkdouble(4))));
        lua.bind("geometry","closestSegment",a->{double[] p=closestSegment(vec(a.arg(1)),vec(a.arg(2)),vec(a.arg(3)));LuaTable t=new LuaTable();for(int i=0;i<3;i++)t.set(i+1,LuaValue.valueOf(p[i]));return t;});
    }
}
