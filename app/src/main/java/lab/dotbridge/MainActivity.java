package lab.dotbridge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.security.KeyPair;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.function.Consumer;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Request;
import lab.dotbridge.NoteEngine.Result;
import lab.dotbridge.Workspace.Command;
import lab.dotbridge.Workspace.Op;
import lab.dotbridge.Workspace.Reply;
import lab.dotbridge.Workspace.Right;

/** All grants and UI dispatches originate in a separate visible user action. */
public final class MainActivity extends Activity {
    private static final int PICK = 11;
    private static final int INK = 0xff142f2a, GRAY = 0xff455d58, GREEN = 0xff075747;
    private static final int LIGHT = 0xffdfefe7, PAPER = 0xfff5f6f2, WHITE = 0xffffffff, ALERT = 0xff873716;
    private static final String LOCAL = NoteEngine.sha("local-ui");
    private static final String[] TABS = {"笔记","项目","连接","应用"};
    private Pilot app;
    private ScrollView scroll;
    private LinearLayout body, root;
    private EditText input;
    private TextView preview, directory, outcome, stage, banner, details, activityLog, projectInfo;
    private Button pick, writePick, commit, open, copy, revoke, keepDraft, persist, begin, stop, review;
    private CheckBox remember, background;
    private RadioGroup duration;
    private int epoch;
    private boolean resumed;
    private Runnable afterDialog;
    private long uiVersion;
    private final EnumMap<Right,CheckBox> caps = new EnumMap<>(Right.class);
    private final Runnable refreshScreen = this::refresh;
    private final Runnable tick = () -> {
        if (resumed && app.page == 2 && app.task != null) refresh();
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = (Pilot)getApplication();
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        if (state != null && state.getBoolean("temporary")) app.requireExit();
        if (state != null && state.getBoolean("choosing") && !app.releaseNeeded && app.folder == null) {
            app.choosing = true;
            app.pickingWrite = state.getBoolean("writing");
            app.pickingRemember = state.getBoolean("remember");
        }
        receive(getIntent(), state == null);
        buildUi();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("choosing",app.choosing);
        state.putBoolean("writing",app.pickingWrite);
        state.putBoolean("remember",app.pickingRemember);
        state.putBoolean("temporary", app.releaseNeeded || (app.folder != null && !app.folder.persistent()));
    }

    private void receive(Intent incoming, boolean first) {
        if (first && Intent.ACTION_SEND.equals(incoming.getAction()) && !app.busy && !app.choosing && app.task == null)
            app.staged = ShareActivity.proposal(incoming);
        setIntent(new Intent(Intent.ACTION_MAIN));
        if (app.staged == null || app.busy || app.task != null) return;
        String proposal = app.staged;
        app.staged = null;
        app.page = 0;
        if (app.loading && !proposal.isEmpty()) {
            app.staged = proposal;
        } else if (proposal.isEmpty()) {
            app.report = explain(Code.BAD_REQUEST) + "\nBAD_REQUEST";
        } else if (app.draft.equals(proposal)) {
            // The same share must not discard a verified receipt or re-enable writing.
            if (app.receipt.isEmpty()) app.report = "收到相同提案，请核对来源和正文。";
        } else if (app.draft.isEmpty()) {
            app.draft = proposal;
            app.report = "来自分享，请核对来源和正文。";
            app.verified = null;
            app.receipt = "";
        } else {
            app.staged = proposal;
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        receive(intent, true);
        buildUi();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT < 33) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        resumed = true;
        app.foreground();
        app.screen = refreshScreen;
        refresh();
    }

    @Override protected void onPause() {
        epoch++;
        afterDialog = null;
        app.main.removeCallbacks(tick);
        resumed = false;
        if (Build.VERSION.SDK_INT < 33) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (app.screen == refreshScreen) app.screen = null;
        super.onPause();
    }

    @Override protected void onStop() {
        if (!isChangingConfigurations()) app.background();
        super.onStop();
    }

    private boolean active() {
        return resumed && !isFinishing() && !isDestroyed() && hasWindowFocus();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) resumeDialogAction();
    }

    private void resumeDialogAction() {
        if (!active() || afterDialog == null) return;
        Runnable action = afterDialog;
        afterDialog = null;
        action.run();
    }

    private void buildUi() {
        uiVersion = app.uiVersion;
        afterDialog = null;
        caps.clear();
        root = column();
        root.setBackgroundColor(PAPER);
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((v,insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() |
                WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        LinearLayout top = row();
        top.setPadding(dp(16),dp(8),dp(14),dp(3));
        banner = text("",13,GREEN,true);
        banner.setLetterSpacing(.025f);
        top.addView(banner,new LinearLayout.LayoutParams(0,-2,1));
        stop = button("停止任务",false,v -> { app.finishTask(app.task,"已手动停止"); buildUi(); });
        stop.setTextColor(ALERT);
        top.addView(stop,new LinearLayout.LayoutParams(-2,dp(44)));
        root.addView(top);
        LinearLayout tabs = row();
        tabs.setPadding(dp(12),dp(6),dp(12),dp(8));
        for (int i=0; i<TABS.length; ++i) {
            final int page = i;
            Button b = button(TABS[i],page==app.page,v -> {
                hideKeyboard();
                app.page = page;
                buildUi();
            });
            b.setSelected(i == app.page);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,dp(48),1);
            lp.setMargins(dp(3),0,dp(3),0);
            tabs.addView(b,lp);
        }
        root.addView(tabs);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = column();
        body.setPadding(dp(18),dp(4),dp(18),dp(26));
        body.setFocusableInTouchMode(true);
        scroll.addView(body,-1,-2);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        if (app.page == 0) notePage();
        else if (app.page == 1) projectPage();
        else if (app.page == 2) connectPage();
        else appsPage();
        body.requestFocus();
        refresh();
    }

    private void notePage() {
        heading("本机试写");
        hint("使用独立、非同步测试目录。默认离线。");
        if (app.staged != null) {
            label("新分享待核对\n" + app.staged,14,INK,10,false);
            control("载入分享并移除原提案",false,8,v -> {
                if (app.busy) return;
                String next = app.staged;
                app.clearProposal(); app.draft = next;
                buildUi();
            });
            control("忽略分享",false,6,v -> { app.staged = null; buildUi(); });
        }
        label("提案",16,INK,15,true);
        input = edit("从聊天分享，或输入一行虚构想法",app.draft,220,2,s -> {
            if (app.draft.equals(s)) return;
            String incoming = app.staged;
            app.clearProposal();
            app.staged = incoming;
            app.draft = s;
            refresh();
        });
        preview = label("",13,GRAY,6,false);
        control("填入虚构示例",false,8,v -> {
            if (!app.busy) input.setText("dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。");
        });
        scopeControls();
        commit = control("确认写入并读回",true,14,v -> check(false));
        outcome = card();
        label("可选 · 打开同一篇",16,INK,18,true);
        vaultField();
        open = control("在 Obsidian 打开",true,8,v -> check(true));
        stage = label("",14,GRAY,7,false);
        copy = control("复制回执（不含正文）",false,8,v -> copyReceipt());
        label("保留与退出",16,INK,18,true);
        hint("普通切后台保留当前提案。进程被回收时，仅主动保存的提案可恢复。");
        persist = control("",false,8,v -> saveDraft());
        control("结束试写并清除提案",false,8,v -> {
            if (app.busy) return;
            app.finishTask(app.task,"已结束");
            app.clearTransient();
            finishAndRemoveTask();
        });
        hint("结束后保留文件、去重摘要和明确记住的目录。需要时请单独撤回。");
    }

    private void scopeControls() {
        label("目录授权",16,INK,15,true);
        directory = label("",14,GRAY,5,false);
        remember = option("记住此目录及所选模式，直到撤回",app.rememberChoice);
        remember.setOnCheckedChangeListener((b,c) -> app.rememberChoice = c);
        pick = control("选择只读目录",false,7,v -> choose(false));
        writePick = control("选择读写目录",false,7,v -> choose(true));
        revoke = control("撤回目录并退出，清除提案",false,7,v -> revoke(false));
        keepDraft = control("撤回目录并退出，保留加密提案",false,7,v -> revoke(true));
    }

    private void vaultField() {
        hint("填写在 Obsidian 已打开的设备存储库名。库可以是当前目录或它的上级目录。");
        edit("库名，例如 DotLab",app.vault,64,1,s -> app.vault = s);
    }

    private String folderLabel() {
        SafFolder folder = app.folder;
        if (!app.folderError.isEmpty()) return app.folderError;
        if (folder == null) return "未授权。仅支持主存储中的独立子目录，最多 96 项。";
        return "已选择  " + folder.target().display + "\n" +
            (folder.writable ? "可读写 · 只新建" : "只读") + (folder.persistent() ? " · 已记住" : " · 临时授权");
    }

    private void choose(boolean write) {
        if (app.busy || app.releaseNeeded || app.task != null || app.folder != null) return;
        hideKeyboard();
        app.choosing = true;
        app.pickingWrite = write;
        app.pickingRemember = remember.isChecked();
        try { startActivityForResult(TreePicker.launch(this,write,app.pickingRemember),PICK); }
        catch (RuntimeException e) { app.choosing = false; error(Code.TARGET_DENIED); }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int response, Intent data) {
        super.onActivityResult(request,response,data);
        if (request != PICK || !app.choosing || app.task != null || app.releaseNeeded || app.folder != null) return;
        app.choosing = false;
        app.folderError = "";
        app.verified = null;
        app.receipt = app.report = "";
        if (response == RESULT_FIRST_USER) {
            Code code = TreePicker.error(data);
            app.folderError = explain(code) + "  ·  " + code;
        } else if (response != RESULT_OK) {
            app.folderError = "已取消选择，未写入。";
        } else {
            try {
                SafFolder selected = SafFolder.bind(this,data,app.pickingWrite);
                SafFolder.trimOffer(this,data,app.pickingWrite,app.pickingRemember);
                if (app.pickingRemember) {
                    if ((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0)
                        throw new Problem(Code.ACCESS_DENIED);
                    try {
                        selected.remember();
                        if (!app.storage.confirmScope(selected)) throw new Problem(Code.ACCESS_DENIED);
                    } catch (Problem e) {
                        selected.revoke();
                        app.releaseNeeded = true;
                        app.storage.markReleasing(true);
                        SafFolder.forgetAll(this);
                        if (app.storage.markReleasing(false)) app.releaseNeeded = false;
                        throw e;
                    }
                }
                app.folder = selected;
                app.vault = selected.target().vault;
                app.rememberChoice = false;
            } catch (Problem e) {
                app.folderError = explain(e.code) + "  ·  " + e.code;
                try { SafFolder.trimOffer(this,data,false,false); }
                catch (Problem release) {
                    app.releaseNeeded = true;
                    app.folderError += "\n不能确认释放，请先撤回并退出。";
                }
            }
        }
        buildUi();
    }

    private void revoke(boolean preserve) {
        if (preserve && (app.busy || app.loading || !app.storage.saved())) return;
        app.finishTask(app.task,"已停止并撤回目录");
        if (app.folder != null) app.folder.revoke();
        app.folder = null;
        app.vault = "";
        app.clearTransient(preserve);
        app.rememberChoice = false;
        app.choosing = false;
        app.releaseNeeded = true;
        boolean marked = app.storage.markReleasing(true);
        try {
            SafFolder.forgetAll(this);
            if (!marked || !app.storage.markReleasing(false)) throw new Problem(Code.ACCESS_DENIED);
            app.releaseNeeded = false;
            app.folderError = "已撤回。原文件仍在。";
            // Android keeps temporary picker grants until their owning task finishes.
            Toast.makeText(this,"目录已撤回，原文件仍在。",Toast.LENGTH_SHORT).show();
            finishAndRemoveTask();
        } catch (Problem e) {
            app.folderError = "系统尚未确认撤回，请再次撤回或手动检查。";
            buildUi();
        }
    }

    private Request request() {
        try { return NoteEngine.parse(app.draft); }
        catch (Problem e) { return null; }
    }

    private void check(boolean opening) {
        Request r = request();
        SafFolder chosen = app.folder;
        if (!active() || app.busy || r == null || chosen == null || (opening && app.verified == null)) return;
        int previous = epoch;
        String vault = app.vault;
        boolean verifyOnly = opening || !chosen.writable || app.recheckOnly || app.verified != null;
        String submitted = app.draft;
        int token = app.storage.token();
        app.busy = true;
        app.report = "正在核对文件…";
        refresh();
        app.io.execute(() -> {
            long start = SystemClock.elapsedRealtime();
            try (LocalJournal journal = new LocalJournal(app)) {
                Op op = verifyOnly ? Op.READ : Op.CREATE;
                journal.audit(LOCAL,op,Code.STARTED);
                Result result = NoteEngine.check(r,chosen,journal,true,verifyOnly);
                journal.audit(LOCAL,op,result.code);
                boolean remembered = app.storage.record(submitted,result.receipt(),token);
                long ms = SystemClock.elapsedRealtime()-start;
                app.main.post(() -> {
                    app.busy = false;
                    if (app.folder != chosen) { app.refresh(); return; }
                    if (result.note == null) {
                        if (result.code == Code.MISMATCH || result.code == Code.MISSING_OR_MOVED)
                            app.recheckOnly = true;
                        error(result.code);
                        return;
                    }
                    app.verified = result;
                    app.recheckOnly = true;
                    app.receipt = result.receipt();
                    String verb = result.code == Code.VERIFIED ? "写入后已读回" :
                        result.code == Code.RECOVERED ? "中断后已核对，未重写" : "重复请求，已复核且未重写";
                    app.report = verb + " · " + result.note.size + " 字节 · " + ms + " ms\n" + result.note.readback;
                    if (!remembered) app.report += "\n历史回执未更新。";
                    app.lastOpen = null;
                    if (opening) {
                        Code status = NoteEngine.openAfterCheck(result,active() && epoch == previous &&
                            app.page == 0 && vault.equals(app.vault),new ObsidianOpen(this,vault));
                        app.lastOpen = status;
                        app.receipt += " open=" + status;
                        app.audit(LOCAL,Op.OBSIDIAN,status);
                    }
                    app.refresh();
                    if (active() && app.page==0) outcome.post(() -> scroll.smoothScrollTo(0,outcome.getTop()-dp(72)));
                });
            } catch (Problem | RuntimeException e) {
                app.main.post(() -> { app.busy = false; error(Code.JOURNAL_ERROR); });
            }
        });
    }

    private void error(Code code) {
        app.verified = null;
        app.lastOpen = null;
        app.receipt = code.name();
        app.report = explain(code) + "\n" + code.name();
        app.refresh();
    }

    private void saveDraft() {
        if (!active() || app.busy || request() == null) return;
        if (app.storage.saved()) {
            app.report = "已移除加密提案。";
            app.discardDraft();
            refresh();
            return;
        }
        String line = app.draft;
        String receipt = app.verified == null ? "" : app.verified.receipt();
        int token = app.storage.token();
        app.busy = true;
        refresh();
        app.io.execute(() -> {
            boolean ok;
            try { app.storage.save(line,receipt,token); ok = true; }
            catch (Exception e) { ok = false; }
            boolean saved = ok;
            app.main.post(() -> {
                app.busy = false;
                if (token == app.storage.token()) {
                    if (saved) app.scheduleExpiry(PrivateState.DRAFT_LIFE);
                    app.report = saved ? "提案和回执已用本机密钥加密，30 分钟内可恢复。" :
                        "本机加密存储不可用。";
                }
                app.refresh();
            });
        });
    }

    private void projectPage() {
        heading("本机项目");
        hint("普通文本 · Markdown 静态页 · 无脚本执行");
        label(folderLabel(),14,GREEN,10,true);
        if (app.folder == null) control("前往笔记页授权目录",true,8,v -> { app.page=0; buildUi(); });
        projectInfo = card();
        control("查看本机开发条件",false,8,v -> project(Op.PROBE));
        label("源文件",16,INK,14,true);
        edit("测试文件名，例如 Demo.md",app.projectName,78,1,s -> {
            app.projectName = s; app.project = null;
        });
        control("读取这份文件",false,7,v -> project(Op.READ));
        edit("首行用 # 加空格和标题",app.source,Workspace.MAX_BYTES,3,s -> app.source=s);
        boolean writable = app.folder != null && app.folder.writable;
        if (writable) {
            hint("直接子文件，最多 16 KiB。新建不覆盖。修改后建立单独版本。");
            control("新建并核对",true,9,v -> project(Op.CREATE));
            control("基于已读文件另存新版本",false,7,v -> project(Op.REVISE));
        } else if (app.folder != null) {
            hint("只读。可读取并在内存中测试已保存的 Markdown，不能新建、另存或输出页面。");
        }
        label("构建与测试",16,INK,16,true);
        hint("先读取或新建。测试会编译已保存的源文件，分别核对页面标题和一级标题。");
        edit("预期标题",app.title,128,1,s -> app.title=s);
        control("运行标题测试",false,8,v -> project(Op.TEST));
        if (writable) control("构建并读回 HTML",true,7,v -> project(Op.BUILD));
        vaultField();
        control("在 Obsidian 中打开已读文件",false,8,v -> project(Op.OBSIDIAN));
        control("清空项目预览",false,8,v -> {
            if (!app.busy) { app.resetProject(); buildUi(); }
        });
    }

    private void project(Op op) {
        if (!active() || app.busy) return;
        SafFolder folder = app.folder;
        if (op != Op.PROBE && folder == null) { projectError(Code.TARGET_DENIED); return; }
        if ((op == Op.CREATE || op == Op.REVISE || op == Op.BUILD) && !folder.writable) {
            projectError(Code.ACCESS_DENIED); return;
        }
        boolean needsVersion = op == Op.REVISE || op == Op.BUILD || op == Op.TEST || op == Op.OBSIDIAN;
        if (needsVersion && (app.project == null || !app.project.name.equals(app.projectName))) {
            projectError(Code.NOT_VERIFIED); return;
        }
        if (needsVersion && op != Op.REVISE && !app.project.hash.equals(NoteEngine.sha(app.source))) {
            projectError(Code.STALE_BASE); return;
        }
        String name = op == Op.PROBE ? "" : app.projectName;
        String version = needsVersion ? app.project.version : "";
        String content = op==Op.CREATE || op==Op.REVISE ? app.source : op==Op.TEST ? app.title : "";
        String tree = folder == null ? "" : folder.target().canonical;
        String id = NoteEngine.sha(tree+"\n"+op+"\n"+name+"\n"+version+"\n"+content)
            .substring(0,12).toUpperCase(Locale.ROOT);
        Command c = new Command(id,op,name,version,content);
        int previous = epoch;
        String vault = app.vault;
        app.busy = true;
        app.projectStatus = "正在本机处理…";
        refresh();
        hideKeyboard();
        app.io.execute(() -> {
            Reply result;
            try (LocalJournal journal = new LocalJournal(app)) {
                journal.audit(LOCAL,op,Code.STARTED);
                Workspace.Guard guard = new Workspace.Guard() {
                    @Override public String environment() { return app.probe(folder); }
                    @Override public void check() throws Problem {
                        if (app.folder != folder) throw new Problem(Code.ACCESS_DENIED);
                        if (folder != null) folder.checkGrant();
                    }
                };
                result = new Workspace(folder,journal,LOCAL,EnumSet.allOf(Right.class),guard).run(c);
                journal.audit(LOCAL,op,result.code);
            } catch (Problem | RuntimeException e) { result = new Reply(Code.JOURNAL_ERROR); }
            Reply r = result;
            app.main.post(() -> {
                app.busy = false;
                if (app.folder != folder) { app.refresh(); return; }
                app.projectStatus = r.code.name() + "\n" + explain(r.code);
                if (r.code == Code.ENVIRONMENT) app.projectStatus = r.data;
                if (r.code == Code.READ) {
                    app.project = r;
                    app.source = r.data;
                    app.projectStatus = "已读取 " + r.name + " · " + r.size + " 字节";
                }
                if (r.code == Code.VERIFIED || r.code == Code.RECOVERED || r.code == Code.REPLAY_VERIFIED) {
                    if (op != Op.BUILD) {
                        app.project = r;
                        app.projectName = r.name;
                        app.source = content;
                    }
                    app.projectStatus = r.code + " · " + r.size + " 字节\n" + r.name;
                }
                if (r.code == Code.PENDING_USER) {
                    Code status = dispatchObsidian(folder,vault,r.name,previous,1);
                    app.projectStatus = status + "\n" + explain(status);
                    app.audit(LOCAL,op,status);
                }
                app.uiVersion++;
                app.refresh();
            });
        });
    }

    private void projectError(Code code) {
        app.projectStatus = code + "\n" + explain(code);
        projectInfo.setText(app.projectStatus);
        projectInfo.setVisibility(View.VISIBLE);
        scroll.smoothScrollTo(0,0);
    }

    private Code dispatchObsidian(SafFolder folder,String vault,String name,int previous,int page) {
        if (!active() || epoch != previous || app.page != page || !vault.equals(app.vault)
                || app.folder != folder) return Code.APPROVAL_REQUIRED;
        try {
            folder.checkGrant();
            new ObsidianOpen(this,vault).open(folder.target(),name);
            return Code.OPEN_DISPATCHED;
        } catch (Problem e) { return e.code; }
        catch (RuntimeException e) { return Code.OPEN_DENIED; }
    }

    private void appsPage() {
        heading("应用建议");
        // Surface the pending review first when the user opens this page. Never launch in background.
        boolean pendingFirst = app.pending != null;
        if (pendingFirst) reviewControls();
        hint("选择候选只会在连接页显示对应选项。不会读取屏幕、授予文件访问或代为点击。");
        label("本次可选入口",16,INK,14,true);
        CheckBox obs = candidate(Right.OBSIDIAN,"Obsidian · 已有测试库内的笔记");
        CheckBox share = candidate(Right.SHARE,"Android 系统分享 · 纯文本预览");
        control("全选以上候选",false,6,v -> { obs.setChecked(true); share.setChecked(true); });
        control("清空候选并停止任务",false,6,v -> {
            app.finishTask(app.task,"已撤销应用建议");
            app.candidates.clear();
            buildUi();
        });
        label("按需求选择",16,INK,16,true);
        hint("打开 Markdown 需要读取和打开建议权。分享文本需要读取和分享建议权。两者均要在手机再次确认。");
        TextView availability = label("",14,GREEN,5,false);
        control("检查 Obsidian 签名与可用性",false,8,v -> {
            Code code = ObsidianOpen.inspect(getPackageManager());
            availability.setText(code == Code.VERIFIED ? "已发现签名匹配的 Obsidian。" : explain(code));
        });
        control("按当前文件推荐最少权限",false,7,v -> {
            String name = app.project != null ? app.project.name :
                app.verified != null ? app.verified.note.request.filename : "";
            if (!Workspace.sourceName(name)) {
                availability.setText("先在本机试写或读取测试文件。仅查看当前预览无需配对。");
            } else if (name.endsWith(".md") && ObsidianOpen.inspect(getPackageManager()) == Code.VERIFIED) {
                availability.setText(name + " 可在 Obsidian 打开。自己打开无需联网授权。若由主机提议，只选读取和打开建议。");
            } else {
                availability.setText(name + " 可留在项目页查看。确实需要交给其他应用时，再选读取和分享建议。");
            }
        });
        if (!pendingFirst) reviewControls();
        hint("不读取其他应用的屏幕或聊天。未启用无障碍、自动发送、录屏或受保护内容访问。");
    }

    private void reviewControls() {
        label("待本人处理",16,INK,18,true);
        details = card();
        vaultField();
        review = control("核对提议和文件",true,8,v -> review());
        control("拒绝待处理提议",false,8,v -> {
            Pilot.Suggestion waiting = app.pending;
            if (waiting != null) {
                app.pending = null;
                app.audit(waiting.task.auditId(),waiting.command.op,Code.USER_DECLINED);
                app.connectionInfo = "已拒绝";
                refresh();
            }
        });
    }

    private CheckBox candidate(Right right, String label) {
        CheckBox item = option(label,app.candidates.contains(right));
        item.setOnCheckedChangeListener((b,on) -> {
            if (on) app.candidates.add(right);
            else {
                app.candidates.remove(right);
                if (app.task != null && app.task.rights.contains(right)) app.finishTask(app.task,"已撤回建议权");
            }
        });
        return item;
    }

    private void review() {
        Pilot.Suggestion waiting = app.pending;
        if (waiting == null || !active() || app.busy) return;
        Task task = waiting.task;
        Command c = waiting.command;
        if (!app.candidates.contains(Right.valueOf(c.op.name()))) return;
        String vault = app.vault;
        int previous = epoch;
        app.busy = true;
        refresh();
        app.io.execute(() -> {
            Reply snapshot;
            try (LocalJournal journal = new LocalJournal(app)) {
                Workspace.Guard guard = new Workspace.Guard() {
                    @Override public String environment() { return ""; }
                    @Override public void check() throws Problem {
                        task.check();
                        if (app.pending != waiting) throw new Problem(Code.CANCELLED);
                    }
                };
                snapshot = new Workspace(task.folder,journal,task.endpoint.pin,task.rights,guard)
                    .run(new Command(c.id,Op.READ,c.name,"",""));
            } catch (RuntimeException e) { snapshot = new Reply(Code.JOURNAL_ERROR); }
            Reply result = snapshot;
            app.main.post(() -> {
                app.busy = false;
                app.refresh();
                if (!active() || epoch != previous || app.page != 3 || app.pending != waiting) return;
                if (result.code != Code.READ || !result.version.equals(c.version)) {
                    Code failure = result.code == Code.READ ? Code.STALE_BASE : result.code;
                    app.pending = null;
                    app.connectionInfo = explain(failure);
                    app.audit(task.auditId(),c.op,failure);
                    refresh();
                    return;
                }
                boolean show = c.op == Op.OBSIDIAN;
                String info = show ? "仅向 Obsidian 提交库名和文件名。" :
                    "将把以下全文交给系统分享面板。选中目标应用可能立即向它交付文本。";
                dialog(show ? "打开这篇笔记" : "打开系统分享面板", info + "\n\n" + c.name + "\n\n" + result.data,
                    show ? "确认打开" : "授权分享全文",() -> confirmAction(waiting,vault,previous,result));
            });
        });
    }

    private void confirmAction(Pilot.Suggestion waiting,String vault,int previous,Reply snapshot) {
        Task task = waiting.task;
        Command c = waiting.command;
        if (app.pending != waiting || app.task != task || previous != epoch || !active() || app.page != 3) return;
        app.pending = null;
        app.busy = true;
        app.io.execute(() -> {
            // Confirm the same file/version again after any time spent in the dialog.
            Reply verified;
            try (LocalJournal journal = new LocalJournal(app)) {
                verified = new Workspace(task.folder,journal,task.endpoint.pin,task.rights,new Workspace.Guard() {
                    @Override public void check() throws Problem { task.check(); }
                    @Override public String environment() { return ""; }
                }).run(c);
            } catch (RuntimeException e) { verified = new Reply(Code.JOURNAL_ERROR); }
            Reply result = verified;
            app.main.post(() -> {
                app.busy = false;
                Code answer;
                try {
                    task.check();
                    if (!active() || epoch != previous || app.page != 3) throw new Problem(Code.APPROVAL_REQUIRED);
                    if (result.code != Code.PENDING_USER) throw new Problem(result.code);
                    if (c.op == Op.OBSIDIAN) answer = dispatchObsidian(task.folder,vault,c.name,previous,3);
                    else {
                        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT,snapshot.data);
                        startActivity(Intent.createChooser(send,"选择接收应用"));
                        answer = Code.OPEN_DISPATCHED;
                    }
                } catch (Problem e) { answer = e.code; }
                catch (RuntimeException e) { answer = Code.OPEN_DENIED; }
                app.connectionInfo = answer == Code.OPEN_DISPATCHED ?
                    (c.op == Op.SHARE ? "已请求系统分享面板，未确认接收。" :
                     "已请求 Obsidian 打开，仍需本人核对。") : explain(answer);
                app.audit(task.auditId(),c.op,answer);
                app.refresh();
            });
        });
    }

    private void connectPage() {
        heading("限时连接");
        hint("只连接你控制的配对端。相同主机账户下的工具共享这次权限。");
        details = card();
        if (app.task == null) {
            label("1   核对主机",16,INK,13,true);
            EditText host = edit("粘贴配对端显示的 D2 地址和证书指纹",app.descriptor,128,2,s -> app.descriptor=s);
            host.setEnabled(app.storage.host().isEmpty());
            hint("只支持本机回环或私网 IPv4。请先对照完整指纹。更换主机前要先忘记配对。");
            if (!app.storage.host().isEmpty()) control("忘记配对并移除本机密钥",false,8,v -> forgetPeer());
            label("2   选择本次范围",16,INK,18,true);
            label(folderLabel(),14,GREEN,5,false);
            edit("本次用途，仅本机显示",app.purpose,50,1,s -> app.purpose=s);
            capability(Right.LIST,"列出直接子文件名");
            capability(Right.READ,"读取符合规则的文件正文");
            capability(Right.CREATE,"新建并核对文件");
            capability(Right.REVISE,"另存版本（需读取）");
            capability(Right.PROBE,"查看 Android 版本和开发条件");
            capability(Right.BUILD,"测试静态页（构建还需新建）");
            if (app.candidates.contains(Right.OBSIDIAN)) capability(Right.OBSIDIAN,"建议在 Obsidian 打开");
            if (app.candidates.contains(Right.SHARE)) capability(Right.SHARE,"建议分享文本");
            hint("应用建议按需到应用页选择候选，需读取权和单次确认。");
            label("3   设置有效期",16,INK,14,true);
            duration = new RadioGroup(this);
            duration.setOrientation(LinearLayout.HORIZONTAL);
            for (int minutes : new int[]{5,15,30}) {
                RadioButton option = new RadioButton(this);
                option.setId(View.generateViewId());
                option.setTag(minutes);
                option.setText(minutes+" 分钟");
                option.setTextColor(INK);
                option.setSaveEnabled(false);
                option.setFilterTouchesWhenObscured(true);
                option.setMinHeight(dp(48));
                duration.addView(option,new RadioGroup.LayoutParams(0,-2,1));
                if (minutes==5) option.setChecked(true);
            }
            add(duration,5);
            background = option("切后台继续，显示常驻停止通知",false);
            hint("默认离开前台即停。最多 64 个请求。退出进程、重启、撤回或到期均需重新授权。");
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                control("可选 · 申请后台任务通知",false,8,v -> {
                    if (active()) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},31);
                });
            }
            begin = control("核对并启动",true,10,v -> authorize());
        } else {
            begin = null;
            hint("首次连接时，请在配对端核对本机公钥指纹。切换目录、权限或主机前请先停止。");
        }
        label("操作记录",16,INK,18,true);
        hint("本机最多保留 40 条，展示最近 12 条。记录时间、本机或配对任务摘要、动作与结果。");
        activityLog = label("",13,INK,6,false);
        control("查看最近操作",false,6,v -> app.io.execute(() -> {
            String rows;
            try (LocalJournal journal = new LocalJournal(app)) { rows = journal.recent(); }
            catch (RuntimeException e) { rows = "记录暂不可用"; }
            String display = rows;
            app.main.post(() -> {
                if (active() && app.page == 2) activityLog.setText(display.isEmpty() ? "暂无记录" : display);
            });
        }));
    }

    private void capability(Right right, String label) {
        CheckBox box = option(label,false);
        if (right != Right.PROBE && (app.folder == null ||
                ((right == Right.CREATE || right == Right.REVISE) && !app.folder.writable))) box.setEnabled(false);
        caps.put(right,box);
    }

    private void forgetPeer() {
        if (app.task != null || app.busy || !active()) return;
        app.busy = true;
        refresh();
        app.io.execute(() -> {
            try {
                app.storage.forgetPeer();
                app.main.post(() -> {
                    app.busy = false;
                    app.descriptor = "";
                    app.connectionInfo = "已忘记。主机端也可单独撤销。";
                    if (resumed) buildUi();
                });
            } catch (Exception e) { connectionFailure("移除密钥失败，请重试。"); }
        });
    }

    private void authorize() {
        if (!active() || app.busy || app.task != null) return;
        hideKeyboard();
        Channel.Endpoint endpoint;
        String descriptor = app.descriptor.trim();
        try { endpoint = new Channel.Endpoint(descriptor); }
        catch (Problem e) { connectionFailure(explain(e.code)); return; }
        String purpose = app.purpose.trim();
        try { Workspace.safeText(purpose); }
        catch (Problem e) { connectionFailure("请填写简短的纯文本用途。"); return; }
        EnumSet<Right> approved = EnumSet.noneOf(Right.class);
        StringBuilder summary = new StringBuilder();
        for (Right cap : caps.keySet()) {
            if (caps.get(cap).isChecked() && caps.get(cap).isEnabled()) {
                approved.add(cap);
                summary.append("• ").append(caps.get(cap).getText()).append('\n');
            }
        }
        if (approved.isEmpty()) { connectionFailure("请至少选择一项能力。"); return; }
        if (!approved.contains(Right.READ) && (approved.contains(Right.REVISE) ||
                approved.contains(Right.BUILD) || approved.contains(Right.OBSIDIAN) || approved.contains(Right.SHARE))) {
            connectionFailure("版本、构建测试或应用建议还需要读取权。"); return;
        }
        boolean allowBackground = background.isChecked();
        if (allowBackground && !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            connectionFailure("请先本人允许通知，或使用仅前台模式。"); return;
        }
        SafFolder scope = app.folder;
        int minutes = (int)duration.findViewById(duration.getCheckedRadioButtonId()).getTag();
        int now = epoch;
        String reviewText = "用途  " + purpose + "\n本机目录  " + folderLabel() +
            "\n\n本次主机仅可\n" + summary +
            "\n" + minutes + " 分钟 · " + (allowBackground ? "允许后台" : "仅前台") +
            "\n主机  " + endpoint.address + "  /  " + endpoint.port + "\n" + endpoint.pin +
            "\n\n保存配对不等于长期授权。只有以上能力可在任务限时内免逐次确认。应用建议仍需本人操作。";
        dialog("确认授权范围",reviewText,app.storage.host().isEmpty() ? "保存配对并开始" : "仅授权本次",() -> {
            if (!active() || epoch != now || app.page != 2 || app.task != null || app.folder != scope) return;
            app.busy = true;
            app.connectionInfo = "正在准备配对…";
            refresh();
            app.io.execute(() -> {
                try {
                    if (scope != null) scope.checkGrant();
                    KeyPair key = app.storage.pair(descriptor);
                    Task lease = new Task(app,endpoint,key,purpose,approved,scope,allowBackground,minutes);
                    app.main.post(() -> {
                        app.busy = false;
                        if (!resumed || epoch != now || app.page != 2 || app.folder != scope || app.task != null) {
                            connectionFailure("已离开授权页。请回到前台重新确认。"); return;
                        }
                        app.task = lease;
                        app.connectionInfo = "";
                        if (allowBackground) {
                            try {
                                startForegroundService(new Intent(this,BridgeService.class).putExtra("task",lease.id));
                            } catch (RuntimeException e) { app.finishTask(lease,"未获准使用前台服务"); }
                        } else lease.start();
                        buildUi();
                    });
                } catch (Problem e) { connectionFailure(explain(e.code)); }
                catch (Exception e) { connectionFailure("密钥或目录不可用，请检查本机环境。"); }
            });
        });
    }

    private void connectionFailure(String message) {
        app.main.post(() -> {
            app.busy = false;
            app.connectionInfo = message;
            app.refresh();
            if (resumed && app.page==2) scroll.smoothScrollTo(0,0);
        });
    }

    private String connection() {
        Task task = app.task;
        if (task == null) return app.connectionInfo.isEmpty() ?
            (app.storage.host().isEmpty() ? "未配对 · 未授权任务" : "已保存主机 · 未授权任务") : app.connectionInfo;
        String state;
        switch (task.state) {
            case ONLINE: state = "已连接"; break;
            case RETRYING: state = "连接中断，限时重试"; break;
            case COMPARE: state = "请在主机核对下方本机指纹"; break;
            default: state = "正在连接";
        }
        long left = Math.max(0,(task.deadline-SystemClock.elapsedRealtime()+59999)/60000);
        return state + " · 剩余约 " + left + " 分钟\n" +
            "任务 " + task.auditId().substring(0,12) + " · 余 " + task.available() + " 次\n" +
            task.purpose + " · " +
            (task.background ? "允许后台" : "仅前台") + "\n" + "本机目录  " + folderLabel() + "\n主机能力  " + task.rights +
            "\n主机  " + task.endpoint.address + "\n本机公钥指纹\n" + task.fingerprint() +
            (task.last.isEmpty() ? "" : "\n最近  " + task.last);
    }

    private void refresh() {
        if (isDestroyed() || isFinishing() || banner == null) return;
        if (uiVersion != app.uiVersion) { buildUi(); return; }
        boolean busy = app.busy;
        Task task = app.task;
        app.main.removeCallbacks(tick);
        if (resumed && app.page==2 && task != null) app.main.postDelayed(tick,30_000);
        banner.setText("DOTLAB  /  " + (task == null ? "离线" :
            app.pending != null ? "应用提议待确认" : task.state == Channel.State.ONLINE ? "已连接" : "连接中"));
        stop.setVisibility(task == null ? View.GONE : View.VISIBLE);
        if (app.page == 0) {
            if (!input.getText().toString().equals(app.draft)) input.setText(app.draft);
            input.setEnabled(!busy && !app.loading);
            Request proposal = request();
            preview.setText(proposal != null ? "文件  " + proposal.filename :
                app.draft.isEmpty() ? "格式  dot A7K4N6P9 虚构：今天借出一朵云。" : explain(Code.BAD_REQUEST));
            preview.setTextColor(proposal != null ? GREEN : app.draft.isEmpty() ? GRAY : ALERT);
            directory.setText(folderLabel());
            boolean none = app.folder == null;
            for (View v : new View[]{pick,writePick,remember}) {
                v.setVisibility(none ? View.VISIBLE : View.GONE);
                v.setEnabled(!busy && task == null && !app.releaseNeeded);
            }
            revoke.setVisibility(!none || app.releaseNeeded ? View.VISIBLE : View.GONE);
            keepDraft.setVisibility((!none || app.releaseNeeded) && app.storage.saved() ? View.VISIBLE : View.GONE);
            keepDraft.setEnabled(!busy && !app.loading);
            commit.setEnabled(!busy && proposal != null && !none);
            commit.setText(app.recheckOnly || app.verified != null || !none && !app.folder.writable ?
                "只复核本版已写提案" : "确认写入并读回");
            outcome.setText(app.report);
            outcome.setVisibility(app.report.isEmpty() ? View.GONE : View.VISIBLE);
            open.setVisibility(app.verified != null ? View.VISIBLE : View.GONE);
            open.setEnabled(!busy);
            stage.setVisibility(app.lastOpen == null || app.verified == null ? View.GONE : View.VISIBLE);
            if (app.lastOpen != null) stage.setText(explain(app.lastOpen)+"\n"+app.lastOpen);
            copy.setVisibility(app.receipt.isEmpty() ? View.GONE : View.VISIBLE);
            persist.setEnabled(!busy && proposal != null);
            persist.setText(app.storage.saved() ? "移除加密提案" : "加密保留提案 30 分钟");
        } else if (app.page==1) {
            projectInfo.setText(app.projectStatus);
            projectInfo.setVisibility(app.projectStatus.isEmpty() ? View.GONE : View.VISIBLE);
            for (int i=0; i<body.getChildCount(); ++i) {
                View item = body.getChildAt(i);
                if (item instanceof EditText || item instanceof Button) item.setEnabled(!busy);
            }
        } else if (app.page==2) {
            if ((begin == null) != (task != null)) { buildUi(); return; }
            details.setText(connection());
            if (begin != null) begin.setEnabled(!busy);
        } else {
            Pilot.Suggestion pending = app.pending;
            details.setText(pending == null ? "暂无提议。" + app.connectionInfo :
                pending.command.op + "  ·  " + pending.command.name + "\n未打开，未分享。");
            review.setEnabled(pending != null && !busy);
        }
    }

    private static String explain(Code code) {
        switch (code) {
            case BAD_REQUEST: return "请用 dot、chat 或 codex 加 8 位大写字母或数字，再加虚构：开头的短句。";
            case APPROVAL_REQUIRED: return "回到前台后请再次核对并点按。";
            case TARGET_DENIED: return "请用系统文件选择器选择独立测试目录。";
            case PROVIDER_DENIED: return "请选择本机主存储。当前提供方无法验证，未申请更大权限。";
            case LOCATION_DENIED: return "检查公开根目录、隐藏名、特殊字符或库名。支持字母、数字、汉字、空格、下划线与连字符。";
            case ACCESS_DENIED: return "访问已失效或权限不足。请核对当前模式，再决定是否重新授权。";
            case NOT_EMPTY: return "同名文件已存在，未覆盖。可在项目页按文件名读取。";
            case ID_CONFLICT: return "编号已绑定其他内容或目录，请核对原请求。";
            case MISSING_OR_MOVED: return "目标文件不存在、被移动或身份已变化。未重建。";
            case MISMATCH: return "实际内容不同，已停止。请本人核对原件。";
            case UNCERTAIN: return "可能已创建。请核对文件，勿换编号重试。";
            case JOURNAL_ERROR: return "记录异常。请保留原编号和文件，先人工核对。";
            case INVALID_FILE: return "仅支持安全的 .md 和 .txt 纯文本。构建需以 # 和空格开头的标题。";
            case TOO_LARGE: return "内容超过 16 KiB。";
            case DIRECTORY_TOO_LARGE: return "独立目录最多 96 项，包含隐藏项。新建前需留出一项。";
            case STALE_BASE: return "文件版本或编辑内容已变化。重新读取后再操作。";
            case REVISION_EXISTS: return "此版本已派生新文件。请读取新版本再编辑。";
            case NOT_VERIFIED: return "先在本版试写，或在项目页读取现有文件。";
            case TEST_FAILED: return "标题不匹配或源文件不适用。未写入。";
            case TEST_PASSED: return "页面标题和一级标题都符合预期。未写入。";
            case OPEN_DISPATCHED: return "已请求打开。请核对 Obsidian 中的标题和正文。";
            case APP_UNAVAILABLE: return "未找到可用的 Obsidian。文件操作仍可独立使用。";
            case APP_UNTRUSTED: return "签名不匹配，已停止跳转。";
            case OPEN_DENIED: return "系统未允许打开。请回到前台再试。";
            case INVALID_PAIRING: return "配对信息无效。请核对私网地址、端口和完整证书指纹。";
            default: return "未确认完成。请先检查文件，保留原编号。";
        }
    }

    private void copyReceipt() {
        if (app.receipt.isEmpty()) return;
        ClipData clip = ClipData.newPlainText("DotLab",app.receipt);
        PersistableBundle flags = new PersistableBundle();
        flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
        clip.getDescription().setExtras(flags);
        try {
            getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(this,"已复制回执",Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) { Toast.makeText(this,"系统未允许复制",Toast.LENGTH_SHORT).show(); }
    }

    private void dialog(String title,String text,String yes,Runnable confirmed) {
        int opened = epoch;
        View owner = root;
        AlertDialog question = new AlertDialog.Builder(this).setTitle(title).setMessage(text)
            .setNegativeButton("取消",null).setPositiveButton(yes,null).create();
        question.show();
        Button button = question.getButton(AlertDialog.BUTTON_POSITIVE);
        button.setFilterTouchesWhenObscured(true);
        button.setOnClickListener(v -> {
            if (!question.getWindow().getDecorView().hasWindowFocus() || !resumed ||
                    opened != epoch || root != owner || isFinishing() || isDestroyed()) {
                question.dismiss();
                return;
            }
            // A posted runnable alone can run before the Activity regains focus.
            // Never retain an approval across pause, navigation, recreation or a long delay.
            long tapped = SystemClock.elapsedRealtime();
            afterDialog = () -> {
                if (opened == epoch && root == owner && SystemClock.elapsedRealtime() - tapped <= 3000)
                    confirmed.run();
            };
            question.dismiss();
            owner.post(this::resumeDialogAction);
        });
    }

    private void hideKeyboard() {
        InputMethodManager kb = getSystemService(InputMethodManager.class);
        if (kb != null) kb.hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int outline) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        if (outline != 0) d.setStroke(dp(1),outline);
        return d;
    }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }
    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }
    private void add(View view, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = dp(gap);
        body.addView(view,lp);
    }
    private TextView text(String value,int sp,int color,boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(dp(2),1);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }
    private TextView label(String value,int size,int color,int gap,boolean bold) {
        TextView tv = text(value,size,color,bold);
        add(tv,gap);
        return tv;
    }
    private void heading(String value) { label(value,24,INK,6,true); }
    private void hint(String value) { label(value,13,GRAY,5,false); }
    private TextView card() {
        TextView card = label("",14,GREEN,10,false);
        card.setBackground(shape(LIGHT,0));
        card.setPadding(dp(12),dp(10),dp(12),dp(10));
        card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return card;
    }
    private CheckBox option(String label,boolean value) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextSize(14);
        box.setTextColor(INK);
        box.setMinHeight(dp(48));
        box.setFilterTouchesWhenObscured(true);
        box.setSaveEnabled(false);
        box.setChecked(value);
        add(box,3);
        return box;
    }
    private EditText edit(String prompt,String value,int limit,int lines,Consumer<String> action) {
        EditText field = new EditText(this);
        field.setHint(prompt);
        field.setContentDescription(prompt);
        field.setHintTextColor(GRAY);
        field.setTextColor(INK);
        field.setTextSize(15);
        field.setMinLines(lines);
        field.setMaxLines(lines == 1 ? 1 : 7);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
            (lines == 1 ? 0 : InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);
        field.setBackground(shape(WHITE,0xffbdcec7));
        field.setPadding(dp(12),dp(10),dp(12),dp(10));
        field.setText(value);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable s) { action.accept(s.toString()); }
        });
        add(field,7);
        return field;
    }
    private Button button(String name,boolean primary,View.OnClickListener click) {
        Button b = new Button(this) {
            @Override public void setEnabled(boolean enabled) {
                super.setEnabled(enabled);
                setAlpha(enabled ? 1f : 0.48f);
            }
        };
        b.setText(name);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setMinHeight(dp(48));
        b.setTextColor(primary ? WHITE : GREEN);
        b.setBackground(shape(primary ? GREEN : WHITE,primary ? 0 : 0xffb5ccc2));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(click);
        return b;
    }
    private Button control(String name,boolean primary,int gap,View.OnClickListener click) {
        Button b = button(name,primary,click);
        add(b,gap);
        return b;
    }
}
