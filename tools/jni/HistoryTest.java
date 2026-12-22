package dev.ascii.engine.ai.tools;
import java.nio.file.*;
import java.io.*;
import java.util.*;
public class HistoryTest {
 static class Crash extends Error {}
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  Path files=Files.createTempDirectory("history");
  Path root=Files.createDirectories(files.resolve("ASCIIEngine/projects/demo"));
  Files.createDirectories(root.resolve("empty"));
  Files.write(root.resolve("a"),new byte[]{1});
  Files.write(root.resolve("b"),new byte[]{2});
  byte[] before=ProjectHistory.hash(root);
  ProjectHistory.Edit change=p->{Files.write(p.resolve("a"),new byte[]{3});Files.delete(p.resolve("b"));};
  ProjectHistory normal=new ProjectHistory(files,"demo",1024);
  for(String phase:new String[]{"prepared","active","staged","detached","installed","committed"}){
   try{
    new ProjectHistory(files,"demo",1024,s->{if(s.equals(phase))throw new Crash();}).transaction(change);
    throw new AssertionError();
   }catch(Crash expected){}
   ProjectHistory.recoverAll(files);ProjectHistory.recoverAll(files);
   ok(Arrays.equals(before,ProjectHistory.hash(root))!=phase.equals("committed"));
  }
  String key=normal.history().get(0);
  normal.restore(key,"a");
  ok(Files.readAllBytes(root.resolve("a"))[0]==1&&!Files.exists(root.resolve("b")));
  normal.restore(key,null);
  ok(Arrays.equals(before,ProjectHistory.hash(root)));
  try{new ProjectHistory(files,"demo",33).transaction(change);throw new AssertionError();}
  catch(IOException expected){}
  ok(Arrays.equals(before,ProjectHistory.hash(root)));
  ProjectHistory small=new ProjectHistory(files,"demo",34);
  small.transaction(change);ok(small.history().size()==1);
  small.restore(small.history().get(0),null);
  ok(Arrays.equals(before,ProjectHistory.hash(root)));
  ProjectHistory.wipe(files);
  System.out.println("History OK");
 }
}