package dev.ascii.engine;

/** Camera-space sphere tests matching GpuWorld's forward +Z projection. */
public final class Frustum {
    private final double x,y,z,cy,sy,cp,sp,tx,ty,near,far;
    public Frustum(double x,double y,double z,double yaw,double pitch,double fov,double aspect,double far){
        this.x=x;this.y=y;this.z=z;cy=Math.cos(yaw);sy=Math.sin(yaw);
        cp=Math.cos(pitch);sp=Math.sin(pitch);tx=Math.tan(Math.toRadians(fov/2));
        ty=tx/Math.max(.001,aspect);near=.05;this.far=far;
    }
    public boolean sphere(double px,double py,double pz,double r){
        double dx=px-x,dy=py-y,dz=pz-z;
        double a=dx*cy-dz*sy,b=dx*sy+dz*cy;
        double v=dy*cp-b*sp,d=dy*sp+b*cp;
        if(d+r<near||d-r>far)return false;
        return Math.abs(a)<=d*tx+r*Math.sqrt(1+tx*tx) &&
               Math.abs(v)<=d*ty+r*Math.sqrt(1+ty*ty);
    }
}
