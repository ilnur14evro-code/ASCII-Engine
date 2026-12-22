package dev.ascii.engine.ai.tools;

import java.util.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** One instance per task. Only trusted application code registers handlers. */
public final class ToolRegistry {
    public interface Handler { String run(Map<String,String> args) throws Exception; }
    public interface Permission { boolean allows(String tool); }
    public enum Status { OK, INVALID, UNKNOWN, DENIED, DUPLICATE, FAILED, LIMIT }
    public static final class Result {
        public final Status status;
        public final String data;
        private Result(Status status,String data){this.status=status;this.data=data;}
    }
    private static final String NAME="[a-z][a-z0-9_]{0,47}";
    private static final String ID="[A-Za-z0-9_-]{1,64}";
    private static final Pattern CALL=Pattern.compile(
        "\\{\"id\":\"("+ID+")\",\"name\":\"("+NAME+")\",\"arguments\":\\{(.*)\\}\\}");
    private static final Pattern FIELD=Pattern.compile(
        "\"("+NAME+")\":\"([^\"\\\\\\p{Cntrl}]{0,4096})\"");
    public static final String GRAMMAR=
        "root ::= \"{\\\"id\\\":\\\"\" [A-Za-z0-9_-]{1,64} \"\\\",\\\"name\\\":\\\"\" key \"\\\",\\\"arguments\\\":{\" (field (\",\" field){0,15})? \"}}\"\n"+
        "key ::= [a-z] [a-z0-9_]{0,47}\n"+
        "field ::= \"\\\"\" key \"\\\":\\\"\" [^\"\\\\\\x00-\\x1f\\x7f]{0,4096} \"\\\"\"\n";
    private final Map<String,Handler> handlers=new LinkedHashMap<>();
    private final Map<String,Set<String>> fields=new LinkedHashMap<>();
    private final Set<String> used=new HashSet<>();
    private final Deque<String> log=new ArrayDeque<>();
    private final Permission permission;
    public ToolRegistry(Permission permission){
        this.permission=Objects.requireNonNull(permission);
        register("text_sha256",args->{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(args.get("text").getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();
            for(byte b:hash)out.append(String.format(Locale.ROOT,"%02x",b&255));
            return out.toString();
        },"text");
    }
    synchronized void register(String name,Handler handler,String... keys){
        if(!name.matches(NAME)||handlers.containsKey(name)||keys.length>16||
           name.matches(".*(shell|exec|command|system|process|terminal|cmd).*|sh|bash"))
            throw new IllegalArgumentException();
        Set<String> set=new LinkedHashSet<>();
        for(String key:keys)if(!key.matches(NAME)||!set.add(key))throw new IllegalArgumentException();
        handlers.put(name,Objects.requireNonNull(handler));fields.put(name,set);
    }
    public synchronized String schemas(){
        StringJoiner list=new StringJoiner(",","[","]");
        for(String name:fields.keySet()){
            StringJoiner props=new StringJoiner(","),required=new StringJoiner(",");
            for(String key:fields.get(name)){
                required.add("\""+key+"\"");
                props.add("\""+key+"\":{\"type\":\"string\",\"maxLength\":4096}");
            }
            list.add("{\"name\":\""+name+"\",\"parameters\":{\"type\":\"object\",\"properties\":{"+props+
                "},\"required\":["+required+"],\"additionalProperties\":false}}");
        }
        return list.toString();
    }
    public synchronized List<String> journal(){return new ArrayList<>(log);}
    private Result done(String id,String name,Status status,String data){
        if(log.size()==256)log.removeFirst();
        log.addLast(System.currentTimeMillis()+" "+id+" "+name+" "+status);
        return new Result(status,data);
    }
    public synchronized Result json(String raw){
        if(raw==null||raw.length()>16384)return done("-","-",Status.INVALID,"");
        Matcher m=CALL.matcher(raw);
        if(!m.matches())return done("-","-",Status.INVALID,"");
        String body=m.group(3);
        Map<String,String> args=new LinkedHashMap<>();
        Matcher f=FIELD.matcher(body);
        for(int i=0;i<body.length();){
            if(!f.region(i,body.length()).lookingAt()||args.size()>=16||args.put(f.group(1),f.group(2))!=null)
                return done(m.group(1),m.group(2),Status.INVALID,"");
            i=f.end();
            if(i<body.length()&&(body.charAt(i++)!=','||i==body.length()))
                return done(m.group(1),m.group(2),Status.INVALID,"");
        }
        return structured(m.group(1),m.group(2),args);
    }
    public synchronized Result structured(String id,String name,Map<?,?> args){
        if(id==null||id.length()>64||!id.matches(ID)||name==null||name.length()>48||!name.matches(NAME))
            return done("-","-",Status.INVALID,"");
        if(used.contains(id))return done(id,name,Status.DUPLICATE,"");
        if(used.size()>=1024)return done(id,name,Status.LIMIT,"");
        used.add(id);
        if(!handlers.containsKey(name))return done(id,name,Status.UNKNOWN,"");
        if(args==null||args.size()>16||!fields.get(name).equals(args.keySet()))
            return done(id,name,Status.INVALID,"");
        Map<String,String> copy=new LinkedHashMap<>();
        int total=0;
        for(String key:fields.get(name)){
            Object value=args.get(key);
            if(!(value instanceof String))return done(id,name,Status.INVALID,"");
            String v=(String)value;
            if(v.length()>4096||(total+=v.length())>16384||v.matches("(?s).*\\p{Cntrl}.*"))
                return done(id,name,Status.INVALID,"");
            copy.put(key,v);
        }
        try{
            if(!permission.allows(name))return done(id,name,Status.DENIED,"");
            String data=handlers.get(name).run(Collections.unmodifiableMap(copy));
            if(data!=null&&data.length()<=65536)return done(id,name,Status.OK,data);
        }catch(Exception ignored){ /* Never expose exception messages to model. */ }
        return done(id,name,Status.FAILED,"");
    }
}
