package dev.ascii.engine.ai.tools;

import java.util.*;
import java.nio.file.*;
import java.io.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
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
        "field ::= \"\\\"\" key \"\\\":\\\"\" [^\"\\\\\\x00-\\x1f\\x7f]* \"\\\"\"\n";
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

    public interface Approval {boolean confirm(String details)throws Exception;}
    public static ToolRegistry project(Path base,String id){return project(base,id,null);}
    public static ToolRegistry project(Path base,String id,Approval approval){
        Set<String> allow=new HashSet<>(Arrays.asList("text_sha256","list_files","read_file","read_lines",
                "search_code","get_file_info","get_project_structure","find_definition"));
        ToolRegistry tools=new ToolRegistry(allow::contains);
        if(id==null||id.isEmpty()||id.equals(".")||id.equals("..")||id.matches("(?s).*[/:\\\\\\p{Cntrl}].*"))return tools;
        ReaderScope scope=new ReaderScope(base.resolve(id));
        if(approval!=null)new ProjectEdits(base,id,approval).install(tools,allow);
        tools.register("get_file_info",m->{
            Path f=scope.file(m.get("path"));
            return "bytes="+Files.size(f)+" modified_ms="+Files.getLastModifiedTime(f,NOFOLLOW_LINKS).toMillis()+" sha256="+ProjectEdits.version(f);
        },"path");
        tools.register("read_file",m->{
            int page=number(m,"page",100000);
            return scope.read(m.get("path"),(page-1)*100+1,100);
        },"path","page");
        tools.register("read_lines",m->scope.read(m.get("path"),number(m,"start",10000000),number(m,"count",100)),
                "path","start","count");
        tools.register("list_files",m->scope.scan(m.get("path"),1,null,false,number(m,"page",100000)),"path","page");
        tools.register("get_project_structure",m->scope.scan(".",32,null,false,number(m,"page",100000)),"page");
        tools.register("search_code",m->scope.scan(".",32,m.get("query"),false,number(m,"page",100000)),"query","page");
        tools.register("find_definition",m->scope.scan(".",32,m.get("name"),true,number(m,"page",100000)),"name","page");
        return tools;
    }
    private static int number(Map<String,String> m,String key,int max){
        String s=m.get(key);
        if(!s.matches("[1-9][0-9]{0,7}")||Integer.parseInt(s)>max)throw new IllegalArgumentException();
        return Integer.parseInt(s);
    }
    private static final class ReaderScope{
        final Path root;
        ReaderScope(Path root){this.root=root;}
        Path resolve(String name)throws IOException{
            Path base=root.getParent();
            if(Files.isSymbolicLink(base.getParent())||Files.isSymbolicLink(base)||!Files.isDirectory(root,NOFOLLOW_LINKS))
                throw new IOException();
            if(name.equals("."))return root;
            if(name.length()>1024||name.contains("\\")||name.contains(":"))throw new IOException();
            Path p=root;
            for(String part:name.split("/",-1)){
                if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException();
                p=p.resolve(part);
                if(Files.isSymbolicLink(p))throw new IOException();
            }
            if(!p.toRealPath().startsWith(root.toRealPath()))throw new IOException();
            return p;
        }
        Path file(String name)throws IOException{
            Path f=resolve(name);
            if(!Files.isRegularFile(f,NOFOLLOW_LINKS))throw new IOException();
            return f;
        }
        BufferedReader open(Path f)throws IOException{
            return new BufferedReader(new InputStreamReader(Files.newInputStream(f,StandardOpenOption.READ,NOFOLLOW_LINKS),
                    StandardCharsets.UTF_8.newDecoder()));
        }
        String line(BufferedReader in)throws IOException{
            StringBuilder v=new StringBuilder();
            int ch;
            while((ch=in.read())!=-1&&ch!='\n'){
                if(ch==0||v.length()>=65536)throw new IOException();
                v.append((char)ch);
            }
            if(ch==-1&&v.length()==0)return null;
            if(v.length()>0&&v.charAt(v.length()-1)=='\r')v.setLength(v.length()-1);
            return v.toString();
        }
        String read(String path,int start,int count)throws IOException{
            try(BufferedReader in=open(file(path))){
                StringBuilder out=new StringBuilder();
                for(int n=1;n<start+count;n++){
                    String row=line(in);
                    if(row==null)return out.append("EOF").toString();
                    if(n<start)continue;
                    if(out.length()+row.length()>64000){
                        if(out.length()==0)throw new IOException();
                        return out.append("next_start=").append(n).toString();
                    }
                    out.append(n).append(": ").append(row).append('\n');
                }
                return out.append(in.read()==-1?"EOF":"next_start="+(start+count)).toString();
            }
        }
        String scan(String path,int depth,String q,boolean definition,int page)throws IOException{
            Path dir=resolve(path);
            if(!Files.isDirectory(dir,NOFOLLOW_LINKS)||q!=null&&(q.isEmpty()||q.length()>256))throw new IOException();
            Pattern def=null;
            if(definition){
                if(!q.matches("[a-zA-Z_][a-zA-Z0-9_]*"))throw new IOException();
                def=Pattern.compile("^\\s*(?:local\\s+)?(?:function\\s+(?:[\\w]+[.:])*"+q+"\\s*\\(|(?:\\w+[.:])*"+q+"\\s*=\\s*function\\s*\\()");
            }
            List<String> names=new ArrayList<>();
            try(java.util.stream.Stream<Path> stream=Files.walk(dir,depth)){
                Iterator<Path> it=stream.iterator();
                while(it.hasNext()){
                    Path f=it.next();
                    if(f.equals(dir)||Files.isSymbolicLink(f))continue;
                    String rel=root.relativize(f).toString();
                    if(names.size()>=10000||rel.length()>1024)throw new IOException();
                    names.add(rel);
                }
            }
            Collections.sort(names);
            int skip=(page-1)*32,seen=0;
            StringBuilder out=new StringBuilder();
            for(String name:names){
                Path f=resolve(name);
                if(q==null){
                    if(seen++<skip)continue;
                    if(seen>skip+32)return out.append("next_page=").append(page+1).toString();
                    out.append(name).append(Files.isDirectory(f,NOFOLLOW_LINKS)?"/\n":"\n");
                }else if(Files.isRegularFile(f,NOFOLLOW_LINKS)&&name.matches("(?i).*\\.(lua|json|txt|md|glsl|frag|vert|xml|cfg|js|java|cpp|h)$")){
                    try(BufferedReader in=open(f)){
                        int n=0;
                        for(String row;(row=line(in))!=null;){
                            n++;
                            if(definition?!def.matcher(row).find():!row.contains(q))continue;
                            if(seen++<skip)continue;
                            if(seen>skip+32)return out.append("next_page=").append(page+1).toString();
                            out.append(name).append(':').append(n).append(": ").append(row,0,Math.min(400,row.length())).append('\n');
                        }
                    }
                }
            }
            return out.append("EOF").toString();
        }
    }
}
