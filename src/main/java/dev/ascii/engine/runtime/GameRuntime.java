package dev.ascii.engine.runtime;

import dev.ascii.engine.LuaRuntime;
import org.luaj.vm2.Varargs;
import java.io.IOException;

public interface GameRuntime {
    void start(String entry) throws IOException;
    Varargs call(String name,Varargs args);
    void bind(String namespace,String name,LuaRuntime.Function handler);
    void update(double dt);
    void fixedUpdate(double step);
    void render();
    void trace(boolean enabled);
    String traceText();
}
