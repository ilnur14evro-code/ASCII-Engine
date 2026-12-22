package dev.ascii.engine.ai.inference;

import java.util.concurrent.*;
import static dev.ascii.engine.ai.inference.NativeBridge.*;

public final class Lifecycle {
    static void expect(long actual, long wanted) {
        if (actual != wanted) throw new AssertionError(actual + " != " + wanted);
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
        if (args.length == 1) {
            for (int i=0; i<3; ++i) {
                long request = 100+i;
                long[] info = new long[6];
                expect(begin(first, request), 0);
                expect(load(first, request, args[0], Long.MAX_VALUE, info), 0);
                if (info[0]<=0 || info[3]<=0 || info[3]>2048) throw new AssertionError();
                expect(unload(first), 0);
                cancel(request);
            }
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
