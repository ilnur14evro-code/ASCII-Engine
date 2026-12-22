package dev.ascii.engine.ai.tools;
import java.util.*;
import static dev.ascii.engine.ai.tools.ToolRegistry.Status.*;
public class RegistryTest {
 public static void main(String[] args){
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
  System.out.println("ToolRegistry OK");
 }
}
