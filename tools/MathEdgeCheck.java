package dev.ascii.engine;
public class MathEdgeCheck {
    public static void main(String[] args) {
        for(double x:new double[]{Double.MAX_VALUE,Double.MIN_VALUE,1}) {
            double[] v=EngineMath.normalize(new double[]{x,x});
            if(!(Math.abs(Math.hypot(v[0],v[1])-1)<1e-14))throw new AssertionError();
        }
        if(EngineMath.lerp(-Double.MAX_VALUE,Double.MAX_VALUE,.5)!=0)throw new AssertionError();
    }
}
