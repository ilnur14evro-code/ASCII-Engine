package dev.ascii.engine.runtime;

import dev.ascii.engine.LuaRuntime;
import org.luaj.vm2.Varargs;
import java.io.IOException;
import java.nio.file.Path;
import dev.ascii.engine.ProjectManifest;

public final class RuntimeRegistry {
    private RuntimeRegistry(){}

    public static GameRuntime open(ProjectManifest manifest,Path root,Path cache) throws IOException{
        if(!"lua".equals(manifest.runtime))throw new IOException("Неизвестная среда: "+manifest.runtime);
        return new LuaAdapter(new LuaRuntime(root,cache));
    }
}
