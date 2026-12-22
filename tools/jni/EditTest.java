package dev.ascii.engine.ai.tools;
import java.nio.file.*;
import java.util.*;
public class EditTest {
 static ToolRegistry registry;static int serial;
 static void call(boolean ok,String name,String... args){
  Map<String,String> m=new HashMap<>();
  for(int i=0;i<args.length;i+=2)m.put(args[i],args[i+1]);
  ToolRegistry.Result result=registry.structured(""+(++serial),name,m);
  if((result.status==ToolRegistry.Status.OK)!=ok)throw new AssertionError(name+result.status);
 }
 public static void main(String[] args)throws Exception{
  Path files=Files.createTempDirectory("edit"),base=files.resolve("ASCIIEngine/projects"),root=Files.createDirectories(base.resolve("test")),f=root.resolve("a.lua");
  boolean[] accept={true},race={false};
  registry=ToolRegistry.project(base,"test",details->{
   if(race[0])Files.write(f,new byte[]{65});
   return accept[0];
  });
  call(true,"create_directory","path","src");
  call(true,"create_file","path","a.lua","text","x=1%0A");
  String initial=ProjectEdits.version(f);
  call(true,"apply_patch","path","a.lua","sha256",initial,"line","1","before","x=1","text","x=22");
  if(!Arrays.equals(Files.readAllBytes(f),"x=22\n".getBytes("UTF-8")))throw new AssertionError();
  String patched=ProjectEdits.version(f);
  accept[0]=false;
  call(false,"apply_patch","path","a.lua","sha256",patched,"line","0","before","x","text","y");
  accept[0]=true;
  call(false,"apply_patch","path","a.lua","sha256",patched,"line","0","before","2","text","3");
  call(false,"apply_patch","path","a.lua","sha256",initial,"line","1","before","x","text","z");
  call(true,"undo_patch","path","a.lua","sha256",patched);
  if(!ProjectEdits.version(f).equals(initial))throw new AssertionError();
  System.out.println("Patch OK");
  call(false,"create_file","path","../bad","text","bad");
  String v=ProjectEdits.version(f);
  call(true,"edit_file","path","a.lua","sha256",v,"before","1","text","2");
  call(false,"write_file","path","a.lua","sha256",v,"text","bad");
  race[0]=true;
  call(false,"write_file","path","a.lua","sha256",ProjectEdits.version(f),"text","bad");
  if(Files.readAllBytes(f)[0]!=65)throw new AssertionError();
  race[0]=false;
  call(true,"write_file","path","a.lua","sha256",ProjectEdits.version(f),"text","ok");
  v=ProjectEdits.version(f);
  call(true,"rename_file","path","a.lua","sha256",v,"to","b.lua");
  call(true,"move_file","path","b.lua","sha256",v,"to","src/b.lua");
  byte[] hash=ProjectHistory.hash(root);accept[0]=false;
  call(false,"delete_file","path","src/b.lua","sha256",v);
  if(!Arrays.equals(hash,ProjectHistory.hash(root)))throw new AssertionError();
  accept[0]=true;
  call(true,"delete_file","path","src/b.lua","sha256",v);
  if(Files.exists(root.resolve("src/b.lua")))throw new AssertionError();
  ProjectHistory.wipe(files);System.out.println("Edit OK");
 }
}