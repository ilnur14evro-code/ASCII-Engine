package dev.ascii.engine;

import java.util.concurrent.*;

/** Builds immutable terrain batches off the game thread. Only the newest request is published. */
public final class GroundStreamer implements AutoCloseable {
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"terrain-mesh");t.setDaemon(true);return t;
    });
    private static final class Result {
        final long generation;final float[] vertices;
        Result(long generation,float[] vertices){this.generation=generation;this.vertices=vertices;}
    }
    private volatile long generation;
    private volatile Result ready;
    private Future<?> task;
    private int x,z;private long revision=Long.MIN_VALUE;
    private float[] current;
    public float[] request(Terrain terrain,int x,int z){
        Result r=ready;
        if(r!=null&&r.generation==generation){current=r.vertices;ready=null;}
        long rev=terrain.revision();
        if(this.x==x&&this.z==z&&revision==rev)return current;
        this.x=x;this.z=z;revision=rev;
        long g=++generation;
        if(task!=null)task.cancel(true);
        Terrain snapshot=terrain.snapshot();
        task=worker.submit(()->{
            try{
                SceneBatch batch=new SceneBatch();batch.ground(snapshot,x,z);
                if(!Thread.currentThread().isInterrupted()&&generation==g)ready=new Result(g,batch.finish());
            }finally{snapshot.close();}
        });
        return current;
    }
    public void close(){generation++;if(task!=null)task.cancel(true);worker.shutdownNow();ready=null;current=null;}
}
