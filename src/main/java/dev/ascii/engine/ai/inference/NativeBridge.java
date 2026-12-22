package dev.ascii.engine.ai.inference;

final class NativeBridge {
    static { System.loadLibrary("ascii_ai"); }
    private NativeBridge() {}
    static native int configure(long session,long request,int[] values);
    static native int probe(long session, long request, String path);
    static native int load(long session, long request, String path, long budget, long[] info);
    static native int unload(long session);
    static native long open();
    static native int begin(long session, long request);
    static native int check(long session, long request, int passes);
    static native void cancel(long request);
    static native int close(long session);

    static int generate(long session,long request,byte[] prompt,int limit,Stream sink){
        return generate(session,request,prompt,limit,sink,null);
    }
    static native int generate(long session,long request,byte[] prompt,int limit,Stream sink,String grammar);
    static class Stream {
        private final java.nio.ByteBuffer bytes=java.nio.ByteBuffer.allocate(65544);
        private final java.nio.charset.CharsetDecoder decoder=java.nio.charset.StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE);
        final long start=System.nanoTime();
        int tokens;
        void emit(String text){}
        double rate(){return tokens*1e9/Math.max(1L,System.nanoTime()-start);}
        public final void piece(byte[] chunk){
            if(chunk!=null){tokens++;bytes.put(chunk);}
            bytes.flip();
            java.nio.CharBuffer out=java.nio.CharBuffer.allocate(bytes.remaining()+2);
            decoder.decode(bytes,out,chunk==null);
            bytes.compact();out.flip();
            if(out.hasRemaining())emit(out.toString());
        }
    }
}
