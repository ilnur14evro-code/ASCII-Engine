package dev.ascii.engine;

import org.luaj.vm2.*;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.compiler.LuaC;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class LuaRuntime {
    public final Globals globals=new Globals();
    private final Path root; private Path cache; private int budget,checks; private long deadline;
    private final Set<String> loading=new HashSet<>();
    private final ArrayDeque<LuaClosure> calls=new ArrayDeque<>();
    private final ArrayDeque<String> trace=new ArrayDeque<>();
    private final ArrayDeque<LuaValue[]> frames=new ArrayDeque<>();
    private boolean tracing;private String lastLine="";private long estimatedAllocation;
    public void trace(boolean enabled){tracing=enabled;trace.clear();lastLine="";}
    public String traceText(){return android.text.TextUtils.join("\n",trace);}

    private final Map<String,LuaValue> modules=new HashMap<>();
    public LuaRuntime(Path root)throws IOException {
        this.root=root.toAbsolutePath().normalize();
        globals.load(new BaseLib()); globals.load(new PackageLib());
        globals.load(new MathLib()); globals.load(new StringLib()); globals.load(new TableLib());
        globals.load(new DebugLib(){
            @Override public void onCall(LuaClosure c,Varargs args,LuaValue[] stack){
                if(calls.size()>=128)throw new LuaError("Лимит глубины вызовов");
                calls.push(c);frames.push(stack);super.onCall(c,args,stack);
            }
            @Override public void onReturn(){
                super.onReturn();if(!calls.isEmpty()){calls.pop();frames.pop();}
            }
            @Override public void onInstruction(int pc,Varargs v,int top){
                LuaClosure closure=calls.peek();
                if(closure!=null&&pc>=0&&pc<closure.p.code.length){
                    int op=closure.p.code[pc]&63;
                    if(op==Lua.OP_NEWTABLE){
                        int ins=closure.p.code[pc],b=(ins>>>23)&511,c=(ins>>>14)&511;
                        if(b>104||c>104)throw new LuaError("Лимит размера таблицы");
                        long array=b<8?b:((long)((b&7)+8)<<((b>>3)-1));
                        long hash=c<8?c:((long)((c&7)+8)<<((c>>3)-1));
                        if(array+hash>65536)throw new LuaError("Лимит размера таблицы");
                        estimatedAllocation+=64+(array+hash)*32;
                    }else if(op==Lua.OP_CLOSURE)estimatedAllocation+=128;
                    else if(op==Lua.OP_CONCAT){
                        // s=s..s удваивает строку: проверяем размер результата до выделения памяти.
                        int ins=closure.p.code[pc],from=(ins>>>23)&511,to=(ins>>>14)&511;
                        LuaValue[] stack=frames.peek();long size=0;
                        for(int i=from;i<=to&&i<stack.length;i++)
                            if(stack[i]!=null&&stack[i].type()==LuaValue.TSTRING)size+=stack[i].length();
                        if(size>1048576)throw new LuaError("Лимит строки");
                        estimatedAllocation+=128+(size>65536?size:0);
                    }
                    if(estimatedAllocation>16L*1024*1024)throw new LuaError("Лимит выделений Lua за вызов");
                    if(tracing&&closure.p.lineinfo!=null&&pc<closure.p.lineinfo.length){
                        int line=closure.p.lineinfo[pc];
                        String here=closure.p.shortsource()+":"+line+" · "+calls.size();
                        if(!here.equals(lastLine)){
                            if(trace.size()>=512)trace.removeFirst();trace.addLast(here);lastLine=here;
                        }
                    }
                }
                if(--budget<0)throw new LuaError("Превышен лимит инструкций");
                if((budget&1023)==0 && System.nanoTime()>deadline)throw new LuaError("Превышен лимит времени Lua");
                super.onInstruction(pc,v,top);
            }
        });
        for(String k:new String[]{"debug","package","dofile","loadfile","load","collectgarbage","pcall","xpcall","print","module","luajava","io","os","coroutine"})
            globals.set(k,LuaValue.NIL);
        org.luaj.vm2.LoadState.install(globals);
        LuaC.install(globals);
        LuaValue strings=globals.get("string"),rep=strings.get("rep");
        strings.set("rep",new VarArgFunction(){public Varargs invoke(Varargs a){
            String value=a.checkjstring(1);int count=a.checkint(2);
            if(count<0||(long)value.length()*count>1048576)throw new LuaError("Лимит строки");
            return rep.invoke(a);
        }});
        LuaValue format=strings.get("format"),gsub=strings.get("gsub");
        strings.set("format",new VarArgFunction(){public Varargs invoke(Varargs a){
            String fmt=a.checkjstring(1);
            if(fmt.length()>4096||a.narg()>128)throw new LuaError("Лимит форматирования");
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("[0-9]+").matcher(fmt);
            while(m.find())if(m.group().length()>4||Integer.parseInt(m.group())>4096)throw new LuaError("Лимит ширины");
            Varargs result=format.invoke(a);
            if(result.arg1().isstring()&&result.arg1().length()>1048576)throw new LuaError("Лимит строки");
            return result;
        }});
        strings.set("gsub",new VarArgFunction(){public Varargs invoke(Varargs a){
            String src=a.checkjstring(1),pattern=a.checkjstring(2);
            if(src.length()>65536)throw new LuaError("Лимит поиска");
            checkPattern(src.length(),pattern);
            LuaValue replacement=a.arg(3);
            if(!replacement.isstring()||((long)src.length()+1)*Math.max(1,replacement.tojstring().length())>1048576)
                throw new LuaError("Лимит замены");
            return gsub.invoke(a);
        }});
        // Поиск по шаблону выполняется внутри Java и не считается лимитом инструкций.
        for(String fn:new String[]{"find","match","gmatch"}){
            final LuaValue original=strings.get(fn);final boolean isFind=fn.equals("find");
            strings.set(fn,new VarArgFunction(){public Varargs invoke(Varargs a){
                String src=a.checkjstring(1),pattern=a.checkjstring(2);
                if(!(isFind&&a.arg(4).toboolean()))checkPattern(src.length(),pattern);
                return original.invoke(a);
            }});
        }
        LuaValue tables=globals.get("table"),concat=tables.get("concat");
        tables.set("concat",new VarArgFunction(){public Varargs invoke(Varargs a){
            LuaValue t=a.checktable(1);int first=a.optint(3,1),last=a.optint(4,t.length());
            if((long)last-first>100000)throw new LuaError("Лимит таблицы");
            long size=0;for(int i=first;i<=last;i++){
                LuaValue v=t.get(i);if(v.isstring())size+=v.tojstring().length();
                if(size>1048576)throw new LuaError("Лимит строки");
                if(i==Integer.MAX_VALUE)break;
            }
            return concat.invoke(a);
        }});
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
    /** Грубая защита от катастрофического перебора: чем больше повторителей, тем короче строка. */
    private static void checkPattern(int length,String pattern){
        if(length>65536||pattern.length()>256)throw new LuaError("Лимит поиска");
        int repeats=0;
        for(int i=0;i<pattern.length();i++){
            char c=pattern.charAt(i);
            if(c=='%'){i++;continue;}
            if(c=='['){
                i++;if(i<pattern.length()&&pattern.charAt(i)=='^')i++;
                do{if(i<pattern.length()&&pattern.charAt(i)=='%')i++;i++;}while(i<pattern.length()&&pattern.charAt(i)!=']');
                continue;
            }
            if(c=='*'||c=='+'||c=='-')repeats++;
        }
        if((repeats>=3&&length>4096)||(repeats>=5&&length>256))throw new LuaError("Слишком сложный шаблон");
    }
    public LuaRuntime(Path root,Path cache)throws IOException {
        this(root);this.cache=cache;
    }
    public LuaValue compile(Path p)throws IOException{
        if(Files.size(p)>EngineFiles.TEXT_LIMIT)throw new IOException("Слишком большой сценарий");
        if(cache!=null){
            Path compiled=EngineFiles.resolve(cache,EngineFiles.sha(p)+".luac");
            if(Files.isRegularFile(compiled)){
                try(InputStream in=Files.newInputStream(compiled)){
                    return globals.load(in,root.relativize(p).toString(),"b",globals);
                }catch(IOException|LuaError invalid){Files.deleteIfExists(compiled);}
            }
        }
        try(InputStream in=Files.newInputStream(p)){return globals.load(in,root.relativize(p).toString(),"t",globals);}
    }
    private void begin(int instructions,long millis){
        budget=instructions;estimatedAllocation=0;deadline=System.nanoTime()+millis*1_000_000L;
    }
    public void start(String entry)throws IOException{begin(300000,500);compile(EngineFiles.resolve(root,entry)).call();checkHeap();}
    public Varargs call(String name,Varargs args) {
        LuaValue f=globals.get(name);if(f.isnil())return LuaValue.NONE;
        begin(100000,40);Varargs result=f.invoke(args);if(++checks%5==0)checkHeap();return result;
    }
    // Bound the reachable global table graph. Closure upvalues and VM allocations
    // are not included in this estimate, so this is not a process memory limit.
    private void checkHeap(){
        IdentityHashMap<LuaValue,Boolean> seen=new IdentityHashMap<>();
        ArrayDeque<LuaValue> queue=new ArrayDeque<>();queue.add(globals);
        long bytes=0;int entries=0;
        while(!queue.isEmpty()){
            LuaValue v=queue.removeFirst();if(seen.put(v,Boolean.TRUE)!=null)continue;
            if(v.type()==LuaValue.TSTRING){bytes+=v.length();if(bytes>8L*1024*1024)throw new LuaError("Лимит данных Lua");}
            if(!v.istable())continue;
            LuaValue key=LuaValue.NIL;
            while(true){
                Varargs pair=v.next(key);key=pair.arg1();if(key.isnil())break;
                if(++entries>32768)throw new LuaError("Лимит таблиц Lua");
                if(key.istable()||key.type()==LuaValue.TSTRING)queue.addLast(key);
                LuaValue val=pair.arg(2);if(val.istable()||val.type()==LuaValue.TSTRING)queue.addLast(val);
            }
        }
    }
    public void bind(String namespace,String name,Function fn){
        LuaValue table=globals.get(namespace);
        if(!table.istable()){table=new LuaTable();globals.set(namespace,table);}
        table.set(name,new VarArgFunction(){public Varargs invoke(Varargs a){return fn.invoke(a);}});
    }
    public interface Function { Varargs invoke(Varargs args); }
    public String evaluate(String source){
        if(source.length()>131072)throw new LuaError("Слишком длинная команда");
        begin(100000,250);LuaValue chunk;
        try{chunk=globals.load("return "+source,"console");}
        catch(LuaError e){chunk=globals.load(source,"console");}
        LuaValue result=chunk.call();checkHeap();return result.tojstring();
    }
}
