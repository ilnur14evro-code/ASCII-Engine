package dev.ascii.engine;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.util.zip.*;
import org.luaj.vm2.LuaError;

public class RegressionTest {
    private static World.Body car(World w,Vehicle[] v){
        World.Body b=w.add(0,1.7,0,1);v[0]=new Vehicle(b.id);return b;
    }
    private static void run(World w,Vehicle v,int steps){
        for(int i=0;i<steps;i++){v.step(w,null,false,1.0/60);w.step(1.0/60);}
    }
    @Test public void vehicleDrivesWhereModelNosePoints(){
        World w=new World();Vehicle[] v=new Vehicle[1];World.Body b=car(w,v);
        b.yaw=Math.PI/2;v[0].throttle=1;run(w,v[0],60);
        assertTrue(b.x<-1);assertEquals(0,b.z,1e-6);
    }
    @Test public void vehicleKeepsGripAndTurnsRight(){
        World w=new World();Vehicle[] v=new Vehicle[1];World.Body b=car(w,v);
        v[0].throttle=.2;v[0].steer=.2;run(w,v[0],60);
        assertTrue(b.yaw<0);assertTrue(b.x>0);
        double side=b.vx*Math.cos(b.yaw)+b.vz*Math.sin(b.yaw);
        assertTrue(Math.abs(side)<.2*Math.hypot(b.vx,b.vz));
    }
    @Test public void bodyComesToRest(){
        World w=new World();World.Body b=w.add(0,3,0,1);
        for(int i=0;i<600;i++)w.step(1.0/60);
        assertEquals(1,b.y,1e-9);assertEquals(0,b.vy,0);
    }
    @Test(expected=IllegalArgumentException.class) public void forceRejectsNaN(){
        World w=new World();w.force(w.add(0,1,0,1).id,Double.NaN,0,0);
    }
    @Test public void brokenTerrainSaveKeepsCurrentTerrain()throws Exception{
        Terrain t=new Terrain();t.set(1,2,5);
        try{t.restore("{\"schema\":1,\"seed\":3,\"edits\":[[1,2,7],[0]]}");fail();}
        catch(org.json.JSONException expected){}
        assertEquals(5,t.height(1,2),0);t.close();
    }
    @Test public void brokenPackageLeavesNoFiles()throws Exception{
        Path dir=Files.createTempDirectory("pkg"),zip=dir.resolve("bad.agame"),out=dir.resolve("out");
        try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip))){
            z.putNextEntry(new ZipEntry("package.json"));z.write("{".getBytes("UTF-8"));z.closeEntry();
        }
        try{new Packages(null).unpack(zip,out,false);fail();}catch(java.io.IOException expected){}
        assertFalse(Files.exists(out));EngineFiles.delete(dir);
    }
    @Test public void luaLimitsStringsAndPatterns()throws Exception{
        Path root=Files.createTempDirectory("lua");LuaRuntime lua=new LuaRuntime(root);
        assertEquals("ab1",lua.evaluate("'a'..'b'..1"));
        assertEquals("12",lua.evaluate("string.match('id=12','=(%d+)')"));
        for(String code:new String[]{
                "local s='x' for i=1,40 do s=s..s end",
                "return string.find(string.rep('a',100000),'.-.-.-b')"}){
            try{lua.evaluate(code);fail(code);}catch(LuaError expected){}
        }
        EngineFiles.delete(root);
    }
}
