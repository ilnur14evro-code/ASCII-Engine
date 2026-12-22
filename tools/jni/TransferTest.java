package dev.ascii.engine.ai.inference;
import java.io.*;
public class TransferTest {
    interface Check {void run()throws IOException;}
    static void reject(Check c)throws IOException{
        try{c.run();throw new AssertionError();}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        Transfer.url("https://huggingface.co/model");
        reject(()->Transfer.url("http://example.org"));
        reject(()->Transfer.url("https://a:b@example.org"));
        if(Transfer.total("bytes 4294967296-4294967300/4294967301",4294967296L,5)!=4294967301L)throw new AssertionError();
        reject(()->Transfer.total("bytes 0-5/6",2,6));
        reject(()->Transfer.total("bytes 2-4/6",2,3));
        reject(()->Transfer.verify("abc","def"));
        Transfer.verify("ABC","abc");
        System.out.println("Transfer checks OK");
    }
}
