package dev.ascii.engine;

import org.junit.Test;
import static org.junit.Assert.*;

public class MathTest {
    @Test public void inverseAndRotation(){
        double[] q=EngineMath.quaternion(new double[]{0,1,0},Math.PI/2);
        double[] m=EngineMath.transform(new double[]{3,4,5},q,new double[]{2,3,4});
        double[] id=EngineMath.multiply(m,EngineMath.inverse(m));
        for(int i=0;i<16;i++)assertEquals(i%5==0?1:0,id[i],1e-9);
        double[] mid=EngineMath.slerp(new double[]{0,0,0,1},q,.5);
        assertEquals(Math.sin(Math.PI/8),mid[1],1e-9);
        assertArrayEquals(new double[3],EngineMath.normalize(new double[3]),0);
    }
    @Test public void intersections(){
        double[] o={0,0,0},d={0,0,1};
        assertEquals(1,EngineMath.raySphere(o,d,o,1),1e-9);
        assertEquals(2,Geometry.aabb(o,d,new double[]{-1,-1,2},new double[]{1,1,3}),1e-9);
        assertTrue(Double.isInfinite(Geometry.aabb(o,d,new double[]{1,-1,2},new double[]{2,1,3})));
        assertEquals(2,Geometry.triangle(o,d,new double[]{-1,-1,2},new double[]{1,-1,2},new double[]{0,1,2}),1e-9);
    }
    @Test public void noiseAndRandomAreReproducible(){
        EngineMath.RandomStream a=new EngineMath.RandomStream(123),b=new EngineMath.RandomStream(123);
        for(int i=0;i<100;i++)assertEquals(a.uniform(),b.uniform(),0);
        assertEquals(Noise.fbm(-3.2,7.1,42,5,false),Noise.fbm(-3.2,7.1,42,5,false),0);
        assertTrue(Double.isFinite(Noise.simplex3(-1.3,2.4,5.6,42)));
    }
    @Test public void forcesAndRayOrdering(){
        World w=new World();w.gravity=0;
        World.Body a=w.add(0,5,3,1),b=w.add(0,5,8,1);
        w.force(a.id,2,0,0);w.step(.1);
        assertEquals(.2,a.vx,1e-9);
        assertEquals(a.id,w.ray(0,5,0,0,0,1,20));
        assertEquals(b.id,w.rayAll(0,5,0,0,0,1,20).get(1).id);
    }
    @Test public void dependencyScannerIgnoresCommentsAndStrings(){
        java.util.List<LuaDependencies.Ref> refs=LuaDependencies.scan("-- require('bad')\nlocal s = \"require('bad')\"\n--[=[ require('bad') ]=]\nlocal m=require('good')\nresources.read('data.txt')");
        assertEquals(2,refs.size());assertEquals("good",refs.get(0).path);
        assertEquals(4,refs.get(0).line);assertEquals("data.txt",refs.get(1).path);
    }
    @Test public void triggersAndHermite(){
        World w=new World();w.gravity=0;
        World.Body a=w.add(0,5,0,1),b=w.add(0,5,0,1);a.trigger=true;b.dynamic=false;
        w.step(1.0/60);assertTrue(w.drainTriggers().get(0).entered);
        b.x=10;w.step(1.0/60);assertFalse(w.drainTriggers().get(0).entered);
        assertEquals(2,Animations.hermite(0,4,4,4,.5),1e-9);
    }
}
