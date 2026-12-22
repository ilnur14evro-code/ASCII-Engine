package dev.ascii.engine.ai.inference;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Bound, private process. Only the worker touches the backend lifecycle. */
public final class InferenceService extends Service {
    public static final int OPEN=1, CHECK=2, CANCEL=3, CLOSE=4;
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
        data.putString("status", status == 0 ? "OK" : status == -1 ? "INVALID_REQUEST"
                : status == -2 ? "CONFLICT" : status == -4 ? "CANCELLED" : "CHECK_FAILED");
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
        if (dead || id <= 0 || op < OPEN || op > CLOSE) {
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
        pending = last = id;
        WORK.execute(() -> execute(to, op, id, passes));
        return true;
    }

    private void execute(Messenger to, int op, long id, int passes) {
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
                        result = stopped == id ? -4 : NativeBridge.check(session, id, passes);
                    } finally {
                        NativeBridge.cancel(id);
                        armed = 0;
                    }
                }
            }
        } catch (LinkageError | RuntimeException ex) { result = -3; }
        final int rc = result;
        MAIN.post(() -> {
            pending = 0;
            int status = stopped == id ? -4 : rc;
            if (op == OPEN && status != 0) release();
            reply(to, op, id, status);
        });
    }

    private int closeStatus;
    private void release() {
        if (closing) return;
        closing = true;
        stop(pending);
        WORK.execute(() -> {
            closeStatus = session == 0 ? 0 : NativeBridge.close(session);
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
