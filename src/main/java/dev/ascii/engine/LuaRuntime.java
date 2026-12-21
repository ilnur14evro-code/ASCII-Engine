package dev.ascii.engine;

import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.compiler.LuaC;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class LuaRuntime {
    public final Globals globals=new Globals();
    private final Path root; private int budget;
    private final Set<String> loading=new HashSet<>();
    private final Map<String,LuaValue> modules=new HashMap<>();
    public LuaRuntime(Path root)throws IOException {
        this.root=root.toAbsolutePath().normalize();
        globals.load(new BaseLib()); globals.load(new PackageLib());
        globals.load(new MathLib()); globals.load(new StringLib()); globals.load(new TableLib());
        globals.load(new DebugLib(){
            public void onInstruction(int pc,LuaValue v,int top){
                if(--budget<0)throw new LuaError("Превышен лимит инструкций");
                super.onInstruction(pc,v,top);
            }
        });
        for(String k:new String[]{"debug","package","dofile","loadfile","load","collectgarbage","pcall","xpcall","print","module","luajava","io","os","coroutine"})
            globals.set(k,LuaValue.NIL);
        LuaC.install(globals);
        globals.set("require",new OneArgFunction(){public LuaValue call(LuaValue name){
            String n=name.checkjstring();
            if(!n.matches("[A-Za-z_][A-Za-z_0-9]*(\\.[A-Za-z_][A-Za-z_0-9]*)*"))throw new LuaError("Неверное имя модуля");
            if(modules.containsKey(n))return modules.get(n);
            if(!loading.add(n))throw new LuaError("Циклический импорт: "+n);
            try{
                Path p=EngineFiles.resolve(root,n.replace('.','/')+".lua");
                LuaValue v=compile(p).call(); if(v.isnil())v=LuaValue.TRUE;
                modules.put(n,v);return v;
            }catch(IOException e){throw new LuaError(e.toString());}finally{loading.remove(n);}
        }});
    }
    public LuaValue compile(Path p)throws IOException{
        if(Files.size(p)>EngineFiles.TEXT_LIMIT)throw new IOException("Слишком большой сценарий");
        try(InputStream in=Files.newInputStream(p)){return globals.load(in,root.relativize(p).toString(),"t",globals);}
    }
    public void start(String entry)throws IOException{budget=300000;compile(EngineFiles.resolve(root,entry)).call();}
    public Varargs call(String name,Varargs args) {
        LuaValue f=globals.get(name);if(f.isnil())return LuaValue.NONE;
        budget=100000;return f.invoke(args);
    }
    public void bind(String namespace,String name,Function fn){
        LuaValue table=globals.get(namespace);
        if(!table.istable()){table=new LuaTable();globals.set(namespace,table);}
        table.set(name,new VarArgFunction(){public Varargs invoke(Varargs a){return fn.invoke(a);}});
    }
    public interface Function { Varargs invoke(Varargs args); }
    public String evaluate(String source){
        if(source.length()>131072)throw new LuaError("Слишком длинная команда");
        budget=100000;return globals.load(source,"console").call().tojstring();
    }
}
