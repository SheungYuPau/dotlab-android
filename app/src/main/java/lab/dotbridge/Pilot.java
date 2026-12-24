package lab.dotbridge;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Result;
import lab.dotbridge.Workspace.Command;
import lab.dotbridge.Workspace.Reply;

/** Process state survives activity recreation. A dead process cannot restore a live task. */
public final class Pilot extends Application {
    final ExecutorService io = Executors.newSingleThreadExecutor();
    final Handler main = new Handler(Looper.getMainLooper());
    PrivateState storage;
    volatile SafFolder folder;
    volatile Task task;
    volatile Suggestion pending;
    Runnable screen;
    boolean busy, choosing, pickingWrite, pickingRemember;
    int page;
    final java.util.EnumSet<Workspace.Right> candidates = java.util.EnumSet.noneOf(Workspace.Right.class);
    boolean rememberChoice;
    boolean comparing;
    Code lastOpen;
    String draft = "", receipt = "", report = "", folderError = "", connectionInfo = "";
    String descriptor = "", purpose = "", vault = "", source = "# Cloud\nA small page.", projectName = "Demo.md";
    String title = "Cloud", projectStatus = "", staged = null;
    Result verified;
    Reply project;
    long backgroundAt;
    private int epoch;
    boolean loading, releaseNeeded, recheckOnly;
    private Runnable expiry;
    private long draftDeadline;
    long uiVersion;

    @Override public void onCreate() {
        super.onCreate();
        storage = new PrivateState(this);
        descriptor = storage.host();
        try {
            if (storage.releaseBlocked()) throw new Problem(Code.ACCESS_DENIED);
            SafFolder restored = SafFolder.restore(this);
            if (!storage.scopeMatches(restored)) throw new Problem(Code.ACCESS_DENIED);
            folder = restored;
            if (folder != null) vault = folder.target().vault;
        } catch (Problem e) { releaseNeeded = true; folderError = "无法恢复目录。请撤回旧授权后重新选择。"; }
        if (storage.saved()) {
            loading = true;
            int generation = epoch;
            io.execute(() -> {
                PrivateState.Saved stored = storage.load();
                main.post(() -> {
                    loading = false;
                    if (generation == epoch && draft.isEmpty()) {
                        if (stored == null || stored.remaining() == 0) {
                            report = "已保存的提案已过期或不可恢复。";
                        } else {
                            draft = stored.line;
                            scheduleExpiry(stored.remaining());
                            report = "已恢复提案。请重新核对后再操作。";
                            if (!stored.receipt.isEmpty()) {
                                recheckOnly = stored.receipt.startsWith("VERIFIED ") ||
                                    stored.receipt.startsWith("REPLAY_VERIFIED ") ||
                                    stored.receipt.startsWith("RECOVERED ");
                                receipt = "HISTORY " + stored.receipt;
                                report += "\n历史回执，未重新读文件\n" + stored.receipt;
                            }
                        }
                        uiVersion++;
                    }
                    refresh();
                });
            });
        }
    }

    void refresh() {
        main.post(() -> { if (screen != null) screen.run(); });
    }

    void clearProposal() {
        epoch++;
        draft = report = receipt = "";
        recheckOnly = false;
        verified = null;
        staged = null;
        lastOpen = null;
        if (storage.saved() || busy || loading) discardDraft();
    }

    void discardDraft() {
        if (expiry != null) main.removeCallbacks(expiry);
        expiry = null;
        draftDeadline = 0;
        if (!storage.invalidate()) report = "未能确认移除缓存，请手动核对。";
        io.execute(() -> {
            if (!storage.removeKey()) main.post(() -> { report = "未能确认移除密钥，请手动核对。"; refresh(); });
            else refresh();
        });
    }

    void scheduleExpiry(long remain) {
        if (expiry != null) main.removeCallbacks(expiry);
        draftDeadline = SystemClock.elapsedRealtime()+remain;
        expiry = () -> {
            discardDraft();
            report = "加密恢复期限已过，本次前台提案仍可核对。";
            refresh();
        };
        main.postDelayed(expiry,remain);
    }

    void resetProject() {
        source = "# Cloud\nA small page.";
        title = "Cloud";
        projectName = "Demo.md";
        projectStatus = "";
        project = null;
    }

    void clearTransient() { clearTransient(false); }

    void clearTransient(boolean keepSavedDraft) {
        if (!keepSavedDraft || !storage.saved()) clearProposal();
        else {
            // Retain the existing expiry. Verification never transfers to a new grant.
            staged = null;
            verified = null;
            lastOpen = null;
            report = "保留了原加密提案，未延长期限。请重新核对。";
            if (!receipt.isEmpty() && !receipt.startsWith("HISTORY ")) receipt = "HISTORY " + receipt;
        }
        resetProject();
        purpose = "";
        descriptor = storage.host();
        if (folder != null && !folder.persistent()) {
            folder.revoke();
            folder = null;
            vault = "";
        }
        if (!releaseNeeded) folderError = "";
        rememberChoice = false;
        candidates.clear();
        page = 0;
        uiVersion++;
    }

    void background() {
        backgroundAt = SystemClock.elapsedRealtime();
        if (task != null && !task.background) finishTask(task, "离开前台，任务已停止");
    }

    void foreground() {
        if (expiry != null && SystemClock.elapsedRealtime() >= draftDeadline) expiry.run();
        if (task != null) {
            try { task.check(); }
            catch (Problem e) { finishTask(task,e.code.name()); }
        }
        if (backgroundAt > 0 && SystemClock.elapsedRealtime()-backgroundAt >= PrivateState.DRAFT_LIFE
                && !busy && task == null) {
            boolean temporary = folder != null && !folder.persistent();
            clearTransient();
            // The OS can keep the temporary tree grant on the activity record. Don't
            // offer a second folder until the user closes that record.
            if (temporary) requireExit();
        }
        backgroundAt = 0;
        SafFolder selected = folder;
        if (selected != null) {
            try { selected.checkGrant(); }
            catch (Problem e) {
                selected.revoke();
                folder = null;
                folderError = "目录授权已失效。请先撤回再重新选择。";
                releaseNeeded = true;
                uiVersion++;
                verified = null;
                resetProject();
            }
        }
    }

    void requireExit() {
        if (folder != null || releaseNeeded) return;
        releaseNeeded = true;
        folderError = "临时目录已停用。请撤回并退出，释放系统临时授权。";
    }

    synchronized void finishTask(Task lease, String reason) {
        if (lease == null || lease != task) return;
        task = null;
        pending = null;
        lease.stop();
        connectionInfo = reason;
        if (lease.background) stopService(new Intent(this,BridgeService.class));
        refresh();
    }

    static final class Suggestion {
        final Task task;
        final Command command;
        Suggestion(Task task, Command command) { this.task = task; this.command = command; }
    }

    synchronized boolean suggest(Task lease, Command command) {
        if (task != lease || pending != null) return false;
        pending = new Suggestion(lease,command);
        refresh();
        return true;
    }

    void audit(String actor, Workspace.Op op, Code result) {
        io.execute(() -> {
            try (LocalJournal journal = new LocalJournal(this)) { journal.audit(actor,op,result); }
            catch (Problem | RuntimeException e) {
                main.post(() -> { connectionInfo = "未能写入审计记录"; refresh(); });
            }
        });
    }

    // Storage availability is deliberately coarse and describes the app's private volume.
    String probe(SafFolder target) {
        String space = "unknown";
        try {
            long free = new StatFs(getFilesDir().getPath()).getAvailableBytes();
            space = free >= (1L<<30) ? ">=1GiB" : free >= (100L<<20) ? "100MiB-1GiB" : "<100MiB";
        } catch (RuntimeException ignored) { /* unsupported */ }
        String tree = target == null ? "none" : target.writable ? "read+create" : "read";
        return "Android API " + Build.VERSION.SDK_INT + " | app storage " + space + " | SAF " + tree +
            " | Android Runtime | Markdown subset -> HTML | title + h1 tests | no shell";
    }
}
