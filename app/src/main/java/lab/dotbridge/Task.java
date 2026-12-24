package lab.dotbridge;

import android.os.SystemClock;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.EnumSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.Workspace.Command;
import lab.dotbridge.Workspace.Op;
import lab.dotbridge.Workspace.Reply;
import lab.dotbridge.Workspace.Right;

/** One short, visible user-approved lease. No restart on process death or device boot. */
final class Task implements Channel.Listener, Runnable {
    private static final int BUDGET = 64;
    final String id = Channel.randomHex(16);
    final Channel.Endpoint endpoint;
    final EnumSet<Right> rights;
    final SafFolder folder;
    final boolean background;
    final String purpose;
    final long deadline;
    private final long wall, duration;
    private final Pilot app;
    private final KeyPair key;
    private final AtomicInteger remaining = new AtomicInteger(BUDGET);
    private volatile Channel connection;
    private volatile boolean ended;
    private volatile boolean visibleNotification;
    volatile Channel.State state = Channel.State.CONNECTING;
    volatile String last = "";
    private Thread worker;
    private final Runnable timeout;

    Task(Pilot app, Channel.Endpoint endpoint, KeyPair key, String purpose, EnumSet<Right> rights,
         SafFolder folder, boolean background, int minutes) throws Problem {
        if (rights.isEmpty() || (minutes != 5 && minutes != 15 && minutes != 30))
            throw new Problem(Code.OUT_OF_SCOPE);
        if (folder == null && !rights.equals(EnumSet.of(Right.PROBE))) throw new Problem(Code.TARGET_DENIED);
        if ((rights.contains(Right.CREATE) || rights.contains(Right.REVISE)) &&
                (folder == null || !folder.writable)) throw new Problem(Code.ACCESS_DENIED);
        if (!rights.contains(Right.READ) && (rights.contains(Right.REVISE) || rights.contains(Right.BUILD)
                || rights.contains(Right.OBSIDIAN) || rights.contains(Right.SHARE)))
            throw new Problem(Code.OUT_OF_SCOPE);
        this.app = app;
        timeout = () -> app.finishTask(this,Code.EXPIRED.name());
        this.endpoint = endpoint;
        this.key = key;
        this.rights = rights.clone();
        this.purpose = purpose;
        this.folder = folder;
        this.background = background;
        duration = minutes * 60_000L;
        wall = System.currentTimeMillis();
        deadline = SystemClock.elapsedRealtime() + duration;
    }

    String auditId() { return NoteEngine.sha("lease\n" + endpoint.pin + "\n" + id); }
    int available() { return Math.max(0, remaining.get()); }
    String fingerprint() { return NoteEngine.sha(key.getPublic().getEncoded()); }

    synchronized void start() {
        if (worker != null || ended) return;
        worker = new Thread(this,"DotLab-transport");
        worker.start();
        app.main.postDelayed(timeout,duration);
    }

    synchronized void stop() {
        ended = true;
        app.main.removeCallbacks(timeout);
        if (worker != null) worker.interrupt();
        Channel current = connection;
        if (current != null) current.close();
    }

    @Override public void check() throws Problem {
        if (ended || app.task != this) throw new Problem(Code.CANCELLED);
        long age = System.currentTimeMillis()-wall;
        if (age < 0 || age >= duration || SystemClock.elapsedRealtime() >= deadline)
            throw new Problem(Code.EXPIRED);
        if (background && visibleNotification && !BridgeService.canNotify(app))
            throw new Problem(Code.ACCESS_DENIED);
        if (folder != null) {
            if (app.folder != folder) throw new Problem(Code.ACCESS_DENIED);
            folder.checkGrant();
        }
    }

    @Override public void admit() throws Problem {
        if (remaining.getAndDecrement() <= 0) throw new Problem(Code.SESSION_LIMIT);
    }

    void notificationStarted() { visibleNotification = true; }

    @Override public void status(Channel.State next) {
        if (ended) return;
        state = next;
        app.refresh();
    }

    @Override public Reply execute(Command c, Channel.Cancellation cancellation) {
        try {
            check();
            Workspace.Guard guard = new Workspace.Guard() {
                @Override public void check() throws Problem {
                    if (cancellation.cancelled()) throw new Problem(Code.CANCELLED);
                    Task.this.check();
                }
                @Override public String environment() { return app.probe(folder); }
            };
            try (LocalJournal journal = new LocalJournal(app)) {
                String peer = endpoint.pin;
                journal.audit(auditId(), c.op, Code.STARTED);
                Reply reply = new Workspace(folder,journal,peer,rights,guard).run(c);
                if (reply.code == Code.PENDING_USER) {
                    guard.check();
                    if (!app.suggest(this,c)) reply = new Reply(Code.BUSY);
                }
                journal.audit(auditId(), c.op, reply.code);
                last = c.op.name() + " · " + reply.code.name();
                app.refresh();
                if (reply.code == Code.ACCESS_DENIED) app.main.post(() -> app.finishTask(this,"目录已失效"));
                return reply;
            }
        } catch (Problem e) { return new Reply(e.code); }
        catch (RuntimeException e) { return new Reply(Code.JOURNAL_ERROR); }
    }

    @Override public void run() {
        int delay = 2;
        String reason = "连接已停止";
        while (!ended) {
            try {
                check();
                Channel next = new Channel(endpoint,key,id,rights,app.io,this);
                connection = next;
                try (Channel session = next) { session.exchange(); }
            } catch (GeneralSecurityException e) {
                reason = "证书、签名或会话未通过核验";
                break;
            } catch (Problem e) {
                reason = e.code.name();
                break;
            } catch (IOException e) {
                if (ended) break;
                if (state == Channel.State.ONLINE) delay = 2;
                status(Channel.State.RETRYING);
                try { Thread.sleep(delay * 1000L + ThreadLocalRandom.current().nextInt(750)); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
                delay = Math.min(60,delay*2);
            } catch (RuntimeException e) { reason = "连接环境不可用"; break; }
        }
        final String finalReason = reason;
        app.main.post(() -> app.finishTask(this,finalReason));
    }
}
