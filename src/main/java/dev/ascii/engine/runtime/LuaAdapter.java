package dev.ascii.engine.runtime;

import dev.ascii.engine.LuaRuntime;
import org.luaj.vm2.Varargs;
import java.io.IOException;

final class LuaAdapter implements GameRuntime {
    private final LuaRuntime engine;

    LuaAdapter(LuaRuntime engine){
        this.engine=engine;
    }

    public void start(String entry) throws IOException{
        engine.start(entry);
    }

    public Varargs call(String name,Varargs args){
        return engine.call(name,args);
    }

    public void bind(String namespace,String name,LuaRuntime.Function handler){
        engine.bind(namespace,name,handler);
    }

    public void trace(boolean enabled){
        engine.trace(enabled);
    }

    public String traceText(){
        return engine.traceText();
    }
}
