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
            v[6]=v[5];if(Generation.valid(v))throw new AssertionError();
        }
        System.out.println("Generation profiles OK");
    }
}
