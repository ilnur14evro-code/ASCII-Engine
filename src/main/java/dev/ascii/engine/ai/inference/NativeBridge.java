package dev.ascii.engine.ai.inference;

final class NativeBridge {
    static { System.loadLibrary("ascii_ai"); }
    private NativeBridge() {}
    static native int probe(long session, long request, String path);
    static native int load(long session, long request, String path, long budget, long[] info);
    static native int unload(long session);
    static native long open();
    static native int begin(long session, long request);
    static native int check(long session, long request, int passes);
    static native void cancel(long request);
    static native int close(long session);
}
