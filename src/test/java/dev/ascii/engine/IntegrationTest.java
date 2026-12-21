package dev.ascii.engine;

import org.junit.*;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.io.*;
import org.luaj.vm2.*;

public class IntegrationTest {
    private Path root;
    @Before public void setup()throws IOException {root=Files.createTempDirectory("ascii-test");}
    @After public void cleanup()throws IOException {EngineFiles.delete(root);}
    @Test public void pathsRejectTraversal()throws Exception {
        assertEquals(root.resolve("scripts/main.lua"),EngineFiles.resolve(root,"scripts/main.lua"));
        for(String bad:new String[]{"../outside","/etc/passwd","a/../b","a\\b","."}){
            try{EngineFiles.resolve(root,bad);fail(bad);}catch(IOException expected){}
        }
    }
    @Test public void luaRequiresOnlyProjectModulesAndStopsLoops()throws Exception {
        EngineFiles.text(root.resolve("module.lua"),"return {value=42}");
        EngineFiles.text(root.resolve("main.lua"),"assert(require('module').value == 42); assert(os == nil and io == nil and luajava == nil)");
        LuaRuntime lua=new LuaRuntime(root);lua.start("main.lua");
        try{lua.evaluate("string.rep('x', 2000000)");fail();}catch(LuaError expected){}
        EngineFiles.text(root.resolve("loop.lua"),"while true do end");
        try{lua.start("loop.lua");fail();}catch(LuaError expected){}
    }
    @Test public void projectManifestMigratesLegacySchema()throws Exception {
        String legacy="{\"schema\":1,\"api\":1,\"id\":\"test\",\"title\":\"Test\",\"version\":\"1.0\",\"entry\":\"main.lua\"}";
        ProjectManifest m=ProjectManifest.parse(legacy);
        m.save(root);
        assertEquals(2,new org.json.JSONObject(EngineFiles.read(root.resolve("manifest.json"))).getInt("schema"));
        assertEquals("test",ProjectManifest.read(root).id);
    }
    @Test public void animationInterpolatesAndRestoresPhysics()throws Exception {
        World world=new World();World.Body b=world.add(0,1,0,1);
        Path clip=root.resolve("clip.json");
        EngineFiles.text(clip,"{\"schema\":1,\"keys\":[{\"time\":0,\"x\":0,\"y\":1,\"z\":0},{\"time\":2,\"x\":4,\"y\":3,\"z\":2,\"yaw\":1}]}");
        Animations anim=new Animations();anim.play(world,b.id,clip,false,1);
        assertFalse(b.dynamic);anim.step(world,1);assertEquals(2,b.x,1e-6);
        anim.step(world,1);assertEquals(4,b.x,1e-6);assertTrue(b.dynamic);
    }
    @Test public void deterministicTerrainAndRay() {
        assertEquals(World.height(12,34,9),World.height(12,34,9),0);
        World w=new World();World.Body b=w.add(0,1,5,1);
        assertEquals(b.id,w.ray(0,1,0,0,0,1,10));
        assertEquals(0,w.ray(0,1,0,1,0,0,10));
    }
}
