package dev.ascii.engine;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.util.*;

public class AdvancedEngineTest {
    @Test public void sweepAndContinuousMotion(){
        World w=new World();w.gravity=0;
        World.Body wall=w.add(0,5,5,1);wall.dynamic=false;
        World.Body bullet=w.add(0,5,0,.2);bullet.layer=2;bullet.vz=100;bullet.continuous=true;bullet.bounce=0;wall.bounce=0;
        World.Sweep hit=w.sweep(0,5,0,.2,0,0,1,10,1);
        assertNotNull(hit);assertEquals(3.8,hit.distance,1e-6);
        w.step(.1);assertTrue(bullet.z<4);assertEquals(0,bullet.vz,1e-6);
    }
    @Test public void masksAndSpring(){
        World w=new World();w.gravity=0;
        World.Body a=w.add(0,5,0,.1),b=w.add(3,5,0,.1);
        a.mask=0;assertNull(w.sweep(0,5,0,.1,1,0,0,10,0));
        int joint=w.spring(a.id,b.id,1,10,0);w.step(.01);
        assertTrue(a.vx>0);assertTrue(b.vx<0);w.removeJoint(joint);
    }
    @Test public void frustumAndInterpolation(){
        Frustum f=new Frustum(0,0,0,0,0,70,2,100);
        assertTrue(f.sphere(0,0,10,1));assertFalse(f.sphere(100,0,10,1));
        World w=new World();w.gravity=0;World.Body b=w.add(0,5,0,1);b.vx=2;w.step(1);
        assertEquals(1,w.interpolated(b,.5).x,1e-9);
    }
    @Test public void skeletalSkinAndRootMotion()throws Exception{
        Path file=Files.createTempFile("rig",".json");
        try{
            String json="{\"schema\":1,\"bones\":[{\"name\":\"root\"}],\"weights\":[[[0,1]]],"+
                "\"clips\":{\"walk\":{\"duration\":1,\"frames\":["+
                "{\"time\":0,\"bones\":{\"root\":{\"position\":[0,0,0]}}},"+
                "{\"time\":1,\"bones\":{\"root\":{\"position\":[2,0,0]}}}]}}}";
            Files.write(file,json.getBytes("UTF-8"));
            SceneTools.Mesh mesh=new SceneTools.Mesh();mesh.vertices.add(new double[]{0,0,0});
            SkeletalRig rig=SkeletalRig.load(file,mesh);rig.play("walk",true,0);rig.update(.25);
            assertEquals(.5,rig.skin().get(0)[0],1e-8);
            rig.rootMotion(true);rig.update(.25);assertEquals(.5,rig.rootDelta()[0],1e-8);
            assertEquals(0,rig.skin().get(0)[0],1e-8);
        }finally{Files.deleteIfExists(file);}
    }
    @Test public void orientedBoxesCapsulesAndContacts(){
        World w=new World();w.gravity=0;
        World.Body box=w.add(0,5,0,1);box.dynamic=false;w.box(box.id,1,1,2);box.yaw=Math.PI/4;
        World.Body cap=w.add(0,5,0,.4);w.capsule(cap.id,.4,.7);
        assertNotNull(CollisionShapes.contact(cap,box));
        w.step(1.0/60);assertEquals("enter",w.drainContacts().get(0).phase);
        World.Sweep hit=w.sweep(-5,5,0,.2,1,0,0,10,1);
        assertNotNull(hit);
    }
}
