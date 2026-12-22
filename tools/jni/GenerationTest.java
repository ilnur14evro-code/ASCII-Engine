package dev.ascii.engine.ai.inference;
import java.util.Arrays;
public class GenerationTest {
    public static void main(String[] args){
        for(int i=0;i<4;i++){
            int[] v=Generation.defaults[i].clone();v[0]++;
            if(!Arrays.equals(v,Generation.read(Generation.encode(v),i)))throw new AssertionError();
            for(int k=0;k<10;k++){
                int[] x=v.clone();x[k]=Generation.min[k]-1;
                if(Generation.valid(x))throw new AssertionError();
                x[k]=Generation.max[k]+1;if(Generation.valid(x))throw new AssertionError();
            }
            for(int k=0;k<10;k++){
                for(int edge:new int[]{Generation.min[k],Generation.max[k]}){
                    int[] x=v.clone();
                    x[5]=2048;x[6]=1;x[k]=edge;
                    if(!Generation.valid(x)||!Arrays.equals(x,Generation.read(Generation.encode(x),i)))
                        throw new AssertionError("boundary "+i+":"+k+":"+edge);
                }
            }
            for(String corrupt:new String[]{"","1,2","x","0,40,90,5,100,512,512,1,32,0"}){
                int[] fallback=Generation.read(corrupt,i);
                if(fallback==Generation.defaults[i]||!Arrays.equals(fallback,Generation.defaults[i]))
                    throw new AssertionError("unsafe fallback");
            }
            v[6]=v[5];if(Generation.valid(v))throw new AssertionError();
        }
        System.out.println("Generation profiles OK");
    }
}
