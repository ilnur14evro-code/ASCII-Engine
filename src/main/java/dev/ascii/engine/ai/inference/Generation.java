package dev.ascii.engine.ai.inference;
import java.util.Arrays;
final class Generation {
    static final String[] names={"Код","Общение","Экономия","Качество"};
    static final int[][] defaults={
        {20,40,90,5,110,2048,512,2,128,0},
        {75,50,95,3,105,2048,512,2,128,0},
        {30,20,85,5,105,1024,256,1,32,0},
        {55,60,95,2,110,2048,1024,4,128,0}};
    static final int[] min={0,0,1,0,50,512,1,1,8,0}, max={200,200,100,100,200,2048,2047,8,256,1};
    static boolean valid(int[] v){
        if(v==null||v.length!=10)return false;
        for(int i=0;i<10;i++)if(v[i]<min[i]||v[i]>max[i])return false;
        return v[6]<v[5];
    }
    static String encode(int[] v){return Arrays.toString(v).replaceAll("[^0-9,]","");}
    static int[] read(String raw,int index){
        try{
            String[] fields=raw.split(",",-1);
            int[] v=new int[fields.length];
            for(int i=0;i<v.length;i++)v[i]=Integer.parseInt(fields[i]);
            if(valid(v))return v;
        }catch(NumberFormatException ignored){}
        return defaults[index].clone();
    }
}
