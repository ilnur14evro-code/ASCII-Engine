package dev.ascii.engine.ai.inference;

final class NativeBridge {
    static { System.loadLibrary("ascii_ai"); }
    private NativeBridge() {}
    static native long open();
    static native int begin(long session, long request);
    static native int check(long session, long request, int passes);
    static native void cancel(long request);
    static native int close(long session);
}
