package dev.ascii.engine.ai.inference;

import java.util.concurrent.*;
import static dev.ascii.engine.ai.inference.NativeBridge.*;

public final class Lifecycle {
    static void expect(long actual, long wanted) {
        if (actual != wanted) throw new AssertionError(actual + " != " + wanted);
    }
    static void memory(String phase, int cycle) throws Exception {
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get("/proc/self/smaps_rollup")))
            if (line.startsWith("Pss:")) System.out.println(cycle + " " + phase + " " + line);
    }
    public static void main(String[] args) throws Exception {
        long first = open();
        if (first <= 0) throw new AssertionError();
        expect(open(), -2);
        java.nio.file.Path broken = java.nio.file.Files.createTempFile("invalid", ".gguf");
        try {
            byte[] data = new byte[64];
            java.nio.file.Files.write(broken, data);
            expect(begin(first, 77), 0);
            expect(load(first, 77, broken.toString(), Long.MAX_VALUE, new long[6]), -3);
            data[0]=71; data[1]=71; data[2]=85; data[3]=70; data[4]=3;
            java.nio.file.Files.write(broken, data);
            expect(load(first, 77, broken.toString(), 1, new long[6]), -5);
            expect(unload(first), 0);
            expect(unload(first), 0);
            cancel(77);
        } finally { java.nio.file.Files.deleteIfExists(broken); }
        if (args.length >= 1) {
            java.nio.file.Path tiny = java.nio.file.Paths.get(args[0]);
            java.nio.file.Path truncated = java.nio.file.Files.createTempFile("cut", ".gguf");
            try {
                byte[] original = java.nio.file.Files.readAllBytes(tiny);
                java.nio.file.Files.write(truncated, java.util.Arrays.copyOf(original, original.length/2));
                expect(begin(first, 90), 0);
                if (load(first, 90, truncated.toString(), Long.MAX_VALUE, new long[6]) >= 0)
                    throw new AssertionError("accepted truncated tensors");
                expect(load(first, 90, args[0], 1, new long[6]), -5);
                cancel(90);
            } finally { java.nio.file.Files.deleteIfExists(truncated); }
            for (int i=0; i<3; ++i) {
                long request = 100+i;
                long[] info = new long[6];
                expect(begin(first, request), 0);
                expect(probe(first, request, args[0]), 0);
                expect(load(first, request, args[0], Long.MAX_VALUE, info), 0);
                if (info[0]<=0 || info[3]<=0 || info[3]>2048) throw new AssertionError();
                if (info[1]!=1 || info[2]!=64 || info[3]!=512) throw new AssertionError();
                memory("loaded", i);
                StringBuilder decoded=new StringBuilder();
                NativeBridge.Stream utf=new NativeBridge.Stream(){
                    @Override void emit(String text){decoded.append(text);}
                };
                for(byte v:"Привет".getBytes(java.nio.charset.StandardCharsets.UTF_8))utf.piece(new byte[]{v});
                utf.piece(null);
                if(!"Привет".contentEquals(decoded))throw new AssertionError();
                for(int rep=0;rep<2;rep++){
                    NativeBridge.Stream out=new NativeBridge.Stream();
                    int rc=NativeBridge.generate(first,request,new byte[]{97},8,out);
                    out.piece(null);
                    if(rc<0||rc==0&&(out.tokens!=8||out.rate()<=0))throw new AssertionError("generation "+rc);
                    System.out.println("generation rc="+rc+" tokens="+out.tokens+" t/s="+out.rate());
                }
                NativeBridge.Stream interrupted=new NativeBridge.Stream(){
                    @Override void emit(String text){NativeBridge.cancel(request);}
                };
                expect(NativeBridge.generate(first,request,new byte[]{97},8,interrupted),-4);
                if(interrupted.tokens<1)throw new AssertionError("no partial output");
                cancel(request);
                expect(NativeBridge.generate(first,request,new byte[]{97},8,new NativeBridge.Stream()),-4);
                expect(unload(first), 0);
                memory("unloaded", i);
                cancel(request);
            }
        }
        if(args.length==2){
            expect(begin(first, 199),0);
            int[] profile={0,40,90,5,110,1024,256,1,32,0};
            profile[6]=1024;
            expect(NativeBridge.configure(first,199,profile),-1);
            profile[6]=256;
            expect(NativeBridge.configure(first,199,profile),0);
            expect(load(first,199,args[1],Long.MAX_VALUE,new long[6]),0);
            NativeBridge.Stream eos=new NativeBridge.Stream();
            expect(NativeBridge.generate(first,199,new byte[]{97},8,eos),1);
            if(eos.tokens!=0)throw new AssertionError("EOS leaked");
            StringBuilder prefix=new StringBuilder();
            NativeBridge.Stream constrained=new NativeBridge.Stream(){
                @Override void emit(String text){prefix.append(text);}
            };
            expect(NativeBridge.generate(first,199,new byte[]{97},5,constrained,dev.ascii.engine.ai.tools.ToolRegistry.GRAMMAR),0);
            if(!prefix.toString().startsWith("{"))throw new AssertionError(prefix);
            System.out.println("Tool grammar OK");
            expect(unload(first),0);
            cancel(199);
            System.out.println("EOS OK");
        }
        expect(begin(first, 1), 0);
        expect(begin(first, 2), -2);
        cancel(2);
        expect(check(first, 1, 2), 0);
        cancel(1);
        cancel(1);
        expect(check(first, 1, 1), -4);
        expect(begin(first, 3), 0);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch started = new CountDownLatch(1);
            Future<Integer> work = worker.submit(() -> {
                started.countDown();
                return check(first, 3, 16384);
            });
            if (!started.await(2, TimeUnit.SECONDS)) throw new AssertionError();
            Thread.sleep(2);
            cancel(3);
            expect(work.get(5, TimeUnit.SECONDS), -4);
        } finally { worker.shutdownNow(); }
        expect(close(first), 0);
        expect(close(first), 0);
        long second = open();
        if (second <= first) throw new AssertionError();
        expect(begin(first, 4), -1);
        expect(close(first), 0);
        expect(begin(second, 5), 0);
        expect(check(second, 5, 1), 0);
        expect(close(second), 0);
        System.out.println("JNI lifecycle OK");
    }
}
