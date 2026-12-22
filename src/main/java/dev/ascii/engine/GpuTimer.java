package dev.ascii.engine;

/** Optional asynchronous GPU timer queries. All native calls run on the GL thread. */
public final class GpuTimer {
    private static boolean loaded;
    static {try{System.loadLibrary("ascii");loaded=true;}catch(UnsatisfiedLinkError ignored){}}
    private static native boolean initNative();
    private static native void beginNative(int stage);
    private static native void endNative();
    private static native void pollNative(double[] values);
    private volatile boolean available,enabled;
    private boolean started;
    private final double[] values={-1,-1,-1,-1};
    private volatile double[] published={-1,-1,-1,-1};
    public void init(){available=loaded&&initNative();started=false;java.util.Arrays.fill(values,-1);}
    public void enable(boolean on){enabled=on;}
    public boolean available(){return available;}
    public void poll(){if(available&&enabled){pollNative(values);published=values.clone();}}
    public void begin(int stage){if(available&&enabled){beginNative(stage);started=true;}}
    public void end(){if(started){endNative();started=false;}}
    public double[] values(){return published.clone();}
}
