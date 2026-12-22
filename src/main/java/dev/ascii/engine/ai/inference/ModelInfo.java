package dev.ascii.engine.ai.inference;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class ModelInfo {
    String name, arch="?", quant="?";
    final File file;
    static int word(RandomAccessFile r)throws IOException{return Integer.reverseBytes(r.readInt());}
    static long count(RandomAccessFile r)throws IOException{
        long n=Long.reverseBytes(r.readLong());
        if(n<0 || n>Integer.MAX_VALUE)throw new IOException();
        return n;
    }
    static String str(RandomAccessFile r)throws IOException{
        long n=count(r);
        if(n>65536)throw new IOException();
        byte[] b=new byte[(int)n]; r.readFully(b);
        return new String(b,StandardCharsets.UTF_8);
    }
    static void skip(RandomAccessFile r,int type,long n)throws IOException{
        if(type==8){
            if(n>2000000)throw new IOException();
            while(n-->0)r.seek(r.getFilePointer()+count(r)+8);
            return;
        }
        int[] widths={1,1,2,2,4,4,4,1,0,0,8,8,8};
        if(type<0||type>=widths.length||widths[type]==0)throw new IOException();
        r.seek(r.getFilePointer()+n*widths[type]);
    }
    ModelInfo(File f){
        file=f; name=f.getName().substring(0,Math.min(12,f.getName().length()));
        try(RandomAccessFile r=new RandomAccessFile(f,"r")){
            if(r.readInt()!=0x47475546)throw new IOException();
            r.seek(16);
            long keys=count(r);
            if(keys>100000)throw new IOException();
            for(int j=0;j<keys;j++){
                String key=str(r); int type=word(r);
                if(type==8 && key.equals("general.name")) name=str(r);
                else if(type==8 && key.equals("general.architecture")) arch=str(r);
                else if(type==4 && key.equals("general.file_type")){
                    int q=word(r);
                    String[] types={"F32","F16","Q4_0","Q4_1",null,null,null,"Q8_0","Q5_0","Q5_1","Q2_K","Q3_K_S","Q3_K_M","Q3_K_L","Q4_K_S","Q4_K_M","Q5_K_S","Q5_K_M","Q6_K"};
                    quant=q==32?"BF16":q>=0&&q<types.length&&types[q]!=null?types[q]:"GGUF #"+q;
                }else if(type==9)skip(r,word(r),count(r));
                else skip(r,type,1);
                if(!arch.equals("?")&&!quant.equals("?")&&!name.equals(f.getName().substring(0,Math.min(12,f.getName().length()))))break;
            }
        }catch(IOException e){arch="Ошибка метаданных";}
    }
}
