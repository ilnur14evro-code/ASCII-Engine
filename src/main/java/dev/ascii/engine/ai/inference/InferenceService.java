package dev.ascii.engine.ai.inference;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Bound, private process. Only the worker touches the backend lifecycle. */
public final class InferenceService extends Service {
    public static final int OPEN=1, CHECK=2, CANCEL=3, CLOSE=4, LOAD=5, UNLOAD=6, DELETE=7, GENERATE=8, CHUNK=9, METRICS=10;
    private String loaded;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private final Messenger port = new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private volatile long session;
    private long pending, last;
    private volatile long stopped;
    private boolean closing;
    private volatile boolean dead;
    private volatile long armed;
    private IBinder owner;
    private final IBinder.DeathRecipient death = () -> MAIN.post(this::release);

    @Override public IBinder onBind(Intent intent) { return port.getBinder(); }

    private static void reply(Messenger to, int op, long id, int status) {
        Message out = Message.obtain(null, op);
        Bundle data = new Bundle();
        data.putLong("requestId", id);
        data.putString("status", status == 0 ? "OK" : status==-21?"Файл модели недоступен":status==-22?"Ошибка параметров модели":status==-23?"Запрос не помещается в контекст":status == -1 ? "INVALID_REQUEST"
                : status == -2 ? "CONFLICT" : status == -5 ? "LOW_MEMORY" : status == -6 ? "UNSUPPORTED_MODEL" : status == -4 ? "CANCELLED" : "CHECK_FAILED");
        out.setData(data);
        try { to.send(out); } catch (RemoteException ignored) { /* death releases owner */ }
    }

    private void stop(long id) {
        if (id <= 0 || pending != id) return;
        stopped = id;
        if (armed == id) NativeBridge.cancel(id);
    }

    private boolean receive(Message msg) {
        Messenger to = msg.replyTo;
        if (to == null) return true;
        int op = msg.what, passes = msg.arg1;
        long id = msg.getData().getLong("requestId");
        if (dead || id <= 0 || op < OPEN || op > GENERATE) {
            reply(to, op, id, -1); return true;
        }
        if (owner == null && op == OPEN && !closing) {
            try { to.getBinder().linkToDeath(death, 0); owner = to.getBinder(); }
            catch (RemoteException ex) { return true; }
        }
        if (owner == null || !owner.equals(to.getBinder())) {
            reply(to, op, id, op == CLOSE && owner == null ? 0 : -2); return true;
        }
        if (op == CANCEL) { stop(id); return true; }
        if (op == CLOSE) {
            release();
            WORK.execute(() -> reply(to, op, id, closeStatus));
            return true;
        }
        if (closing || pending != 0 || id <= last || (op == OPEN) != (session == 0)) {
            reply(to, op, id, -2); return true;
        }
        String key = msg.getData().getString("modelId");
        String prompt=msg.getData().getString("prompt");
        boolean tool=msg.getData().getBoolean("toolCall",false);
        int[] generation=msg.getData().getIntArray("generation");
        if(generation==null)generation=Generation.defaults[0];
        if(!Generation.valid(generation)){reply(to,op,id,-1);return true;}
        final int[] settings=generation.clone();
        pending = last = id;
        WORK.execute(() -> execute(to, op, id, passes, key, prompt,settings,tool));
        return true;
    }

    private void execute(Messenger to, int op, long id, int passes, String key, String prompt,int[] settings,boolean tool) {
        long[] info = new long[6];
        long before = op == LOAD || op == UNLOAD ? Debug.getPss() : 0;
        int result = -3;
        try {
            if (dead || stopped == id) result = -4;
            else if (op == OPEN) {
                long handle = NativeBridge.open();
                if (handle > 0) { session = handle; result = 0; }
                else result = (int)handle;
            } else {
                result = NativeBridge.begin(session, id);
                if (result == 0) {
                    armed = id;
                    try {
                        if (stopped == id) result = -4;
                        else if(op==GENERATE) result=stream(to,id,prompt,passes,tool);
                        else if (op == DELETE) {
                            if(key==null || !key.matches("[0-9a-f]{64}")) result=-1;
                            else if(key.equals(loaded)) result=-2;
                            else result=new java.io.File(getFilesDir(),"ai/models/"+key).delete()?0:-3;
                        }
                        else if (op == LOAD) {
                            if(loaded!=null){
                                result=NativeBridge.unload(session);
                                if(result==0)loaded=null;
                            }
                            if(result==0)result=NativeBridge.configure(session,id,settings);
                            if(result==-1)result=-22;
                            if(result==0)result = load(key, id, info);
                            if(result==0) loaded=key;
                        }
                        else if (op == UNLOAD) { result = NativeBridge.unload(session); if(result==0) loaded=null; }
                        else result = NativeBridge.check(session, id, passes);
                    } finally {
                        NativeBridge.cancel(id);
                        armed = 0;
                    }
                }
            }
        } catch (LinkageError | RuntimeException ex) { result = -3; }
        if (op == LOAD || op == UNLOAD)
            android.util.Log.i("AsciiMemory", "PSS KiB " + before + " -> " + Debug.getPss()
                    + " estimate bytes " + info[0]);
        final int rc = result;
        MAIN.post(() -> {
            pending = 0;
            int status = stopped == id && op != UNLOAD ? -4 : rc;
            if (op == LOAD && rc == 0 && status == -4) {
                WORK.execute(() -> {
                    NativeBridge.unload(session);
                    loaded=null;
                    reply(to, op, id, -4);
                });
                return;
            }
            if (op == OPEN && status != 0) release();
            reply(to, op, id, status);
        });
    }

    private int stream(Messenger to,long id,String prompt,int limit,boolean tool){
        if(prompt==null||prompt.length()>32768)return -1;
        NativeBridge.Stream sink=new NativeBridge.Stream(){
            @Override void emit(String text){
                Message chunk=Message.obtain(null,CHUNK);
                chunk.getData().putLong("requestId",id);
                chunk.getData().putString("text",text);
                try{to.send(chunk);}catch(RemoteException ex){NativeBridge.cancel(id);}
            }
        };
        int rc=NativeBridge.generate(session,id,prompt.getBytes(java.nio.charset.StandardCharsets.UTF_8),limit,sink,tool?dev.ascii.engine.ai.tools.ToolRegistry.GRAMMAR:null);
        sink.piece(null);
        Message stats=Message.obtain(null,METRICS);
        stats.getData().putLong("requestId",id);
        stats.getData().putInt("tokens",sink.tokens);
        stats.getData().putDouble("tokensPerSecond",sink.rate());
        stats.getData().putString("reason",rc==1?"EOS":rc==0?"LIMIT":rc==-4?"CANCELLED":"ERROR");
        try{to.send(stats);}catch(RemoteException ignored){}
        return rc==1?0:rc;
    }

    private int load(String key, long id, long[] info) {
        if (key == null || !key.matches("[0-9a-f]{64}")) return -1;
        java.io.File file = new java.io.File(getFilesDir(), "ai/models/" + key);
        try {
            java.io.File root=new java.io.File(getFilesDir(),"ai/models").getCanonicalFile();
            file=new java.io.File(root,key);
            if (!file.isFile() || !file.equals(file.getCanonicalFile())) return -21;
            android.app.ActivityManager.MemoryInfo mem = new android.app.ActivityManager.MemoryInfo();
            getSystemService(android.app.ActivityManager.class).getMemoryInfo(mem);
            if (mem.lowMemory) return -5;
            return NativeBridge.load(session, id, file.getPath(),
                    mem.availMem - Math.max(mem.threshold, 384L << 20), info);
        } catch (java.io.IOException ex) { return -3; }
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL
                || level >= TRIM_MEMORY_MODERATE) release();
    }

    private int closeStatus;
    private void release() {
        if (closing) return;
        closing = true;
        stop(pending);
        WORK.execute(() -> {
            closeStatus = session == 0 ? 0 : NativeBridge.close(session);
            loaded=null;
            session = 0;
            MAIN.post(() -> {
                if (owner != null) owner.unlinkToDeath(death, 0);
                owner = null;
                last = stopped = 0;
                closing = false;
            });
        });
    }
    @Override public void onDestroy() {
        dead = true;
        release();
        super.onDestroy();
    }
}
