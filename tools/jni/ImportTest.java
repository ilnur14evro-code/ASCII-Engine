package dev.ascii.engine.ai.inference;
import java.io.*;
import java.nio.file.Files;
public class ImportTest implements ModelStore.Job {
    long limit=Long.MAX_VALUE, stop=Long.MAX_VALUE;
    public void progress(long n)throws IOException{if(n>=stop)throw new InterruptedIOException();}
    public long space(File dir){return limit;}
    public void validate(File f)throws IOException{if(f.length()!=length)throw new IOException();}
    static final long length=(1L<<32)+123;
    static InputStream source(){return new InputStream(){
        long left=length;
        public int read(){throw new AssertionError();}
        public int read(byte[] b,int off,int len){
            if(left==0)return -1;
            int n=(int)Math.min(left,len);
            left-=n;
            return n;
        }
    };}
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("import").toFile();
        ImportTest job=new ImportTest();
        job.stop=524288;
        try{ModelStore.save(dir,source(),-1,job);throw new AssertionError();}catch(InterruptedIOException expected){}
        job.stop=Long.MAX_VALUE;
        job.limit=ModelStore.RESERVE+1;
        try{ModelStore.save(dir,source(),length,job);throw new AssertionError();}catch(IOException expected){}
        if(dir.list().length!=0)throw new AssertionError();
        job.limit=Long.MAX_VALUE;
        for(int i=0;i<2;i++){
            String result=ModelStore.save(dir,source(),i==0?length:-1,job);
            if(dir.list().length!=1 || dir.listFiles()[0].length()!=length ||
                (i==1 && !result.startsWith("Уже")))throw new AssertionError();
        }
        Files.delete(dir.listFiles()[0].toPath());
        Files.delete(dir.toPath());
        System.out.println("4 GiB+123 transfer OK");
    }
}
