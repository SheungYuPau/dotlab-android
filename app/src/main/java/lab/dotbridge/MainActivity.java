package lab.dotbridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Request;
import lab.dotbridge.NoteEngine.Result;

/** A share is an untrusted proposal. The picker, commit and open are separate foreground taps. */
public final class MainActivity extends Activity {
    private static final int PICK = 11;
    private static final int INK = 0xff152e2a, GRAY = 0xff4b625e, GREEN = 0xff075747;
    private static final int LIGHT = 0xffdfefe7, PAPER = 0xfff5f6f2, WHITE = 0xffffffff;
    private static final int ALERT = 0xff873716;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private ScrollView scroll;
    private LinearLayout body;
    private EditText input;
    private TextView preview, directory, outcome, stage;
    private Button pick, commit, open, copy;
    private SafFolder folder;
    private Request draft;
    private Result verified;
    private String receipt;
    private boolean busy;
    private int pauseCount;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        Object kept = getLastNonConfigurationInstance();
        receive(getIntent(), kept instanceof Request ? (Request) kept : null);
    }

    // A configuration change can occur even during the very first frame. Only an already
    // parsed proposal survives in memory. No grant, approval or result is carried over.
    @Override public Object onRetainNonConfigurationInstance() {
        return draft;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (busy || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        folder = null;
        directory.setText("新提案需要重新选定空测试目录。复核原编号时请选择原目录。");
        scroll.scrollTo(0, 0);
        receive(intent, null);
    }

    private void receive(Intent incoming, Request kept) {
        String proposed = null;
        try {
            if (kept != null) {
                proposed = kept.source + " " + kept.id + " " + kept.text;
            } else if (Intent.ACTION_SEND.equals(incoming.getAction())) {
                proposed = plainProposal(incoming);
            }
        } catch (RuntimeException ignored) { proposed = ""; }
        // Don't reflect any incoming Intent, flags or extras to another app.
        setIntent(new Intent(Intent.ACTION_MAIN));
        if (proposed != null) {
            try {
                NoteEngine.parse(proposed);
                input.setText(proposed);
            } catch (Problem e) {
                input.setText("");
                showError(Code.BAD_REQUEST);
            }
        } else {
            updateDraft();
        }
        refresh();
    }

    private static String plainProposal(Intent incoming) {
        if (!"text/plain".equals(incoming.getType()) || incoming.getData() != null ||
                incoming.hasExtra(Intent.EXTRA_STREAM)) return "";
        CharSequence raw = incoming.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (raw == null || raw.length() > 220) return "";
        // Some senders provide a styled selection. Keep only its plain characters.
        String text = raw.toString();
        ClipData clip = incoming.getClipData();
        if (clip != null) {
            if (clip.getItemCount() != 1) return "";
            ClipData.Item item = clip.getItemAt(0);
            if (item.getUri() != null || item.getIntent() != null || item.getText() == null ||
                    !text.contentEquals(item.getText())) return "";
        }
        return text;
    }

    @Override protected void onPause() {
        pauseCount++;
        super.onPause();
    }

    private void buildUi() {
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAPER);
        scroll.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setFocusableInTouchMode(true);
        body.setPadding(dp(20), dp(18), dp(20), dp(30));
        scroll.addView(body, -1, -2);
        if (Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((v,insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() |
                    WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(scroll);
        TextView eyebrow = label("DOTLAB    /    本机试写", 13, GREEN, 0, true);
        eyebrow.setLetterSpacing(0.06f);
        label("留下一条虚构想法", 25, INK, 5, true);
        label("离线运行 · 不读剪贴板 · 仅限空测试目录", 13, GRAY, 4, false);

        label("1   核对这条请求", 16, INK, 19, true);
        input = new EditText(this);
        input.setHint("粘贴一行请求，或从聊天分享纯文本");
        input.setHintTextColor(GRAY);
        input.setTextColor(INK);
        input.setTextSize(16);
        input.setMinLines(2);
        input.setMaxLines(6);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE |
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        input.setBackground(shape(WHITE, 0xffbdcec7));
        input.setPadding(dp(13),dp(10),dp(13),dp(10));
        input.setContentDescription("纯文本请求");
        add(input, 8);
        preview = label("", 13, GRAY, 6, false);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable e) { updateDraft(); }
        });

        label("2   选择测试目录", 16, INK, 17, true);
        directory = label("请在设备存储或 Documents 下准备独立的 DotLab 库和空子目录 DotTest。只选子目录。", 14, GRAY, 5, false);
        pick = control("选择 DotTest 子目录", false, 9, v -> choose());
        label("3   在本机确认", 16, INK, 19, true);
        commit = control("确认写入并读回", true, 9, v -> check(false));
        outcome = label("", 15, INK, 12, false);
        outcome.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        outcome.setVisibility(View.GONE);
        open = control("在 Obsidian 打开同一条", true, 9, v -> check(true));
        stage = label("", 14, GRAY, 7, false);
        stage.setVisibility(View.GONE);
        copy = control("复制回执（不含正文）", false, 9, v -> copyReceipt());
        label("来源是自报标签。写入后只留去重摘要。退出会结束这次目录选择，测试文件会保留。", 12, GRAY, 16, false);
        control("结束本次试写", false, 8, v -> { if (!busy) finish(); });
        body.requestFocus();
    }

    private void updateDraft() {
        clearReport();
        draft = null;
        String value = input.getText().toString();
        try {
            draft = NoteEngine.parse(value);
            preview.setText("仅写正文到 " + draft.filename);
            preview.setTextColor(GREEN);
        } catch (Problem e) {
            preview.setText(value.isEmpty() ? "示例格式  dot A7K4N6P9 虚构：月球图书馆借出一朵云。" :
                "格式不符。用 dot、chat 或 codex，加 8 位大写字母或数字，再加虚构：开头的短句。");
            preview.setTextColor(value.isEmpty() ? GRAY : ALERT);
        }
        refresh();
    }

    private void choose() {
        if (busy) return;
        clearReport();
        folder = null;
        directory.setText("仅选择 DotLab 下的空文件夹 DotTest，也可用 DotTest-02 或 DotTest-03。");
        refresh();
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
        try { startActivityForResult(SafFolder.picker(), PICK); }
        catch (RuntimeException e) { showError(Code.TARGET_DENIED); }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int response, Intent data) {
        super.onActivityResult(request, response, data);
        if (request != PICK) return;
        folder = null;
        if (response != RESULT_OK) {
            directory.setText("已取消选择，未写入。");
        } else {
            try {
                folder = SafFolder.bind(this, data);
                NoteEngine.Target t = folder.target();
                String display = (t.opaqueId.startsWith("primary:DotLab/") ? "" : "Documents/") +
                        t.vault + "/" + t.folder;
                directory.setText("已选择  " + display +
                    "\n请确认这是独立测试库，且没有开启同步。");
            } catch (Problem e) {
                directory.setText("此目录未获准。只选设备存储里的 DotLab / DotTest。");
                showError(e.code);
            }
        }
        refresh();
    }

    private void check(boolean opening) {
        if (busy || draft == null || folder == null || (opening && verified == null)
                || !hasWindowFocus()) return;
        final Request approved = draft;
        final SafFolder selected = folder;
        final int epoch = pauseCount;
        final long start = SystemClock.elapsedRealtime();
        busy = true;
        refresh();
        message(opening ? "正在重新核对笔记…" : "正在检查目录、写入并重新读取…", false);
        IO.execute(() -> {
            Result result;
            try (LocalJournal journal = new LocalJournal(getApplicationContext())) {
                result = NoteEngine.check(approved, selected, journal, true, opening);
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) { busy = false; showError(Code.JOURNAL_ERROR); }
                });
                return;
            }
            long ms = SystemClock.elapsedRealtime() - start;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                if (draft != approved || folder != selected) { clearReport(); refresh(); return; }
                if (result.note == null) { showError(result.code); return; }
                if (!opening) {
                    verified = result;
                    receipt = result.receipt();
                    stage.setVisibility(View.GONE);
                }
                String text = verified.code == Code.VERIFIED ? "写入后已读回" :
                    (verified.code == Code.RECOVERED ? "中断后已核对，未重写" : "重复请求，已复核且未重写");
                message(text + "  ·  " + result.note.size + " 字节\n" + result.note.readback +
                    "\n" + (opening ? "再次核对" : "本机处理") + "用时 " + ms + " ms", false);
                if (opening) {
                    Code status = NoteEngine.openAfterCheck(result, pauseCount == epoch, new ObsidianOpen(this));
                    stage.setVisibility(View.VISIBLE);
                    stage.setTextColor(status == Code.OPEN_DISPATCHED ? GREEN : ALERT);
                    stage.setText(explain(status) + "\n" + status.name());
                    receipt = verified.receipt() + " open=" + status.name();
                }
                refresh();
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            });
        });
    }

    private void clearReport() {
        verified = null;
        receipt = null;
        outcome.setVisibility(View.GONE);
        stage.setVisibility(View.GONE);
    }

    private void message(String text, boolean error) {
        outcome.setVisibility(View.VISIBLE);
        outcome.setBackground(shape(error ? 0xffffebe1 : LIGHT, 0));
        outcome.setTextColor(error ? ALERT : GREEN);
        outcome.setPadding(dp(13),dp(12),dp(13),dp(12));
        outcome.setText(text);
    }

    private void showError(Code code) {
        clearReport();
        receipt = code.name();
        message(explain(code) + "\n" + code.name(), true);
        refresh();
    }

    private static String explain(Code code) {
        switch (code) {
            case BAD_REQUEST: return "只接收符合格式的一行虚构想法，不接受链接、命令或附件。";
            case APPROVAL_REQUIRED: return "请回到前台，再亲自点按。";
            case TARGET_DENIED: return "当前提供方或目录不在本次许可内。不会改用更大的权限。";
            case ACCESS_DENIED: return "目录访问已失效。请重新选同一目录，用原编号复核。";
            case NOT_EMPTY: return "目录已有内容，未覆盖任何文件。请用另一个空测试目录。";
            case ID_CONFLICT: return "该编号绑定了不同内容、来源或目录。请核对原请求和原目录。";
            case MISSING_OR_MOVED: return "文件身份或目录内容已改变。停止操作，请人工核对。";
            case MISMATCH: return "实际内容与请求不一致。未显示差异或自动重写，请人工核对。";
            case UNCERTAIN: return "之前的创建可能已发生。请人工核对，不会自动重建。";
            case JOURNAL_ERROR: return "去重记录异常。请保留原编号和文件，先人工核对。";
            case OPEN_DISPATCHED: return "已请求打开。请在 Obsidian 核对标题和正文。";
            case APP_UNAVAILABLE: return "未找到可用的 Obsidian。读回仍然有效。";
            case APP_UNTRUSTED: return "应用签名与核过的发行版不同，已停止跳转。";
            case OPEN_DENIED: return "系统未允许本次打开。回到前台后可单独重试打开。";
            default: return "操作没有完成。请检查文件，用相同编号复核，勿重复新建。";
        }
    }

    private void refresh() {
        input.setEnabled(!busy);
        pick.setEnabled(!busy);
        commit.setEnabled(!busy && draft != null && folder != null);
        commit.setText(verified == null ? "确认写入并读回" : "复核原请求（不重写）");
        open.setVisibility(verified != null ? View.VISIBLE : View.GONE);
        copy.setVisibility(receipt != null ? View.VISIBLE : View.GONE);
        open.setEnabled(!busy);
        copy.setEnabled(!busy);
    }

    private void copyReceipt() {
        if (receipt == null) return;
        ClipData result = ClipData.newPlainText("DotLab", receipt);
        PersistableBundle flags = new PersistableBundle();
        flags.putBoolean("android.content.extra.IS_SENSITIVE", true);
        result.getDescription().setExtras(flags);
        try {
            getSystemService(ClipboardManager.class).setPrimaryClip(result);
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(this,"已复制回执",Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            Toast.makeText(this,"系统未允许复制",Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int outline) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(13));
        if (outline != 0) d.setStroke(dp(1), outline);
        return d;
    }
    private void add(View view, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(gap);
        body.addView(view,p);
    }
    private TextView label(String text, int sp, int color, int gap, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setLineSpacing(dp(2),1);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        add(tv,gap);
        return tv;
    }
    private Button control(String text, boolean primary, int gap, View.OnClickListener click) {
        Button b = new Button(this) {
            @Override public void setEnabled(boolean enabled) {
                super.setEnabled(enabled);
                setAlpha(enabled ? 1f : 0.48f);
            }
        };
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setMinHeight(dp(48));
        b.setTextColor(primary ? WHITE : GREEN);
        b.setBackground(shape(primary ? GREEN : WHITE, primary ? 0 : 0xffb5ccc2));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(click);
        add(b,gap);
        return b;
    }
}
