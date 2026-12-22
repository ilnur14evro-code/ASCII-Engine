package dev.ascii.engine.ai.tools;
import java.util.*;
import static dev.ascii.engine.ai.tools.ToolRegistry.Status.*;
public class RegistryTest {
 public static void main(String[] args) throws Exception{
  for(boolean nativeCall:new boolean[]{false,true}){
   int[] hits={0};
   ToolRegistry r=new ToolRegistry(n->!n.equals("private_tool"));
   r.register("private_tool",m->{hits[0]++;return "";});
   r.register("count",m->""+(++hits[0]));
   r.register("broken",m->{throw new Exception();});
   String[] names={"count","count","count","private_tool","shell","unknown","broken"};
   ToolRegistry.Status[] expected={OK,DUPLICATE,INVALID,DENIED,UNKNOWN,UNKNOWN,FAILED};
   for(int i=0;i<names.length;i++){
    String id=i==1?"0":""+i;
    String raw="{\"id\":\""+id+"\",\"name\":\""+names[i]+"\",\"arguments\":{"+(i==2?"\"extra\":\"x\"":"")+"}}";
    ToolRegistry.Result result=nativeCall?r.structured(id,names[i],i==2?Collections.singletonMap("extra","x"):Collections.emptyMap()):r.json(raw);
    if(result.status!=expected[i])throw new AssertionError(raw+result.status);
   }
   if(hits[0]!=1||r.journal().size()!=7||!r.schemas().contains("additionalProperties"))throw new AssertionError();
   if(!r.json("{\"id\":\"hash\",\"name\":\"text_sha256\",\"arguments\":{\"text\":\"abc\"}}").data.equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))throw new AssertionError();
  }
  java.nio.file.Path base=java.nio.file.Files.createTempDirectory("scope");
   java.nio.file.Path dir=java.nio.file.Files.createDirectory(base.resolve("a"));
   java.nio.file.Files.write(dir.resolve("main.lua"),("привет\n".repeat(100)+"function ok()\n").getBytes("UTF-8"));
   java.nio.file.Files.write(dir.resolve("lib.lua"),"local x=1".getBytes("UTF-8"));
   java.nio.file.Files.createSymbolicLink(dir.resolve("escape"),base);
   ToolRegistry scope=ToolRegistry.project(base,"a");
   String[][] checks={{"list_files","lib.lua","path",".","page","1"},{"get_project_structure","main.lua","page","1"},
    {"read_file","next_start=101","path","main.lua","page","1"},{"read_file","101: function","path","main.lua","page","2"},
    {"read_lines","100: привет","path","main.lua","start","100","count","1"},{"get_file_info","bytes=","path","lib.lua"},
    {"search_code","lib.lua:1","query","local","page","1"},{"find_definition","main.lua:101","name","ok","page","1"}};
   int serial=0;
   for(String[] row:checks){
    Map<String,String> m=new HashMap<>();
    for(int k=2;k<row.length;k+=2)m.put(row[k],row[k+1]);
    if(!scope.structured(""+(++serial),row[0],m).data.contains(row[1]))throw new AssertionError(row[0]);
   }
   java.nio.file.Files.createDirectory(base.resolve("b"));
   java.nio.file.Files.write(base.resolve("b/key"),new byte[]{65});
   for(String path:new String[]{"../b/key","escape/b/key",base.resolve("b/key").toString()})
    if(scope.structured(""+(++serial),"get_file_info",Collections.singletonMap("path",path)).status==OK)throw new AssertionError(path);
   System.out.println("ToolRegistry OK");
 }
}
