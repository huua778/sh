package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 1001;
    private static final int REQ_MANAGE = 1002;
    private static final int REQ_EXTERNAL = 1003;
    private static final long RENDER_THROTTLE_MS = 40L;

    private TextView termView;
    private TextView statusPill;
    private TextView terminalSubtitle;
    private ScrollView scrollView;
    private EditText pathInput;
    private EditText inputLine;

    private final TerminalBuffer buffer = new TerminalBuffer();
    private Shell.Session session;

    private final Handler renderHandler = new Handler(Looper.getMainLooper());
    private boolean renderScheduled = false;
    private boolean resolvingExternal = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);
        GlassUi.applyWindowColors(this);

        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.addView(GlassUi.ambientBackground(this),
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = GlassUi.dp(this, 14);
        root.setPadding(pad, GlassUi.dp(this, 12), pad, GlassUi.dp(this, 12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));

        TextView title = new TextView(this);
        title.setText("抖音极速版");
        title.setTextColor(GlassUi.TEXT_PRIMARY);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.08f);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Local Terminal · Script & File Manager");
        sub.setTextColor(GlassUi.TEXT_SECONDARY);
        sub.setTextSize(11);
        titleBox.addView(sub);

        header.addView(titleBox);

        statusPill = GlassUi.pill(this, "● READY", GlassUi.ACCENT_GREEN);
        header.addView(statusPill);
        root.addView(header);

        HorizontalScrollView toolHsv = new HorizontalScrollView(this);
        toolHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout toolRow = new LinearLayout(this);
        toolRow.setOrientation(LinearLayout.HORIZONTAL);
        toolRow.setPadding(0, GlassUi.dp(this, 12), 0, GlassUi.dp(this, 4));

        toolRow.addView(GlassUi.chip(this, "选择脚本", true, GlassUi.ACCENT_CYAN,
                v -> openPicker(REQ_PICK)));
        toolRow.addView(space());
        toolRow.addView(GlassUi.chip(this, "文件管理", false, 0,
                v -> openPicker(REQ_MANAGE)));

        toolHsv.addView(toolRow);
        root.addView(toolHsv);

        LinearLayout pathCard = new LinearLayout(this);
        pathCard.setOrientation(LinearLayout.VERTICAL);
        pathCard.setPadding(GlassUi.dp(this, 12), GlassUi.dp(this, 10),
                GlassUi.dp(this, 12), GlassUi.dp(this, 10));
        pathCard.setBackground(GlassUi.glassCard(this));

        TextView pathLabel = new TextView(this);
        pathLabel.setText("TARGET SCRIPT / 目标脚本");
        pathLabel.setTextColor(GlassUi.TEXT_SECONDARY);
        pathLabel.setTextSize(10);
        pathLabel.setLetterSpacing(0.08f);
        pathCard.addView(pathLabel);

        LinearLayout pathRow = new LinearLayout(this);
        pathRow.setOrientation(LinearLayout.HORIZONTAL);
        pathRow.setGravity(Gravity.CENTER_VERTICAL);
        pathRow.setPadding(0, GlassUi.dp(this, 6), 0, 0);

        pathInput = GlassUi.input(this, "/sdcard/xxx.sh", true);
        pathInput.setTextSize(12);
        pathInput.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        pathRow.addView(pathInput);

        pathRow.addView(space());
        pathRow.addView(GlassUi.chip(this, "浏览", true, GlassUi.ACCENT_CYAN,
                v -> openPicker(REQ_PICK)));

        pathCard.addView(pathRow);
        LinearLayout.LayoutParams pathCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, -2);
        pathCardLp.topMargin = GlassUi.dp(this, 8);
        root.addView(pathCard, pathCardLp);

        LinearLayout terminalCard = new LinearLayout(this);
        terminalCard.setOrientation(LinearLayout.VERTICAL);
        terminalCard.setBackground(GlassUi.terminalCard(this));

        LinearLayout termHeader = new LinearLayout(this);
        termHeader.setOrientation(LinearLayout.HORIZONTAL);
        termHeader.setGravity(Gravity.CENTER_VERTICAL);
        termHeader.setPadding(GlassUi.dp(this, 12), GlassUi.dp(this, 9),
                GlassUi.dp(this, 12), GlassUi.dp(this, 9));

        termHeader.addView(GlassUi.dot(this, GlassUi.ACCENT_RED, 8));
        termHeader.addView(spaceSmall());
        termHeader.addView(GlassUi.dot(this, GlassUi.ACCENT_AMBER, 8));
        termHeader.addView(spaceSmall());
        termHeader.addView(GlassUi.dot(this, GlassUi.ACCENT_GREEN, 8));
        termHeader.addView(space());

        TextView termTitle = new TextView(this);
        termTitle.setText("android@local · pty");
        termTitle.setTextColor(GlassUi.TEXT_SECONDARY);
        termTitle.setTextSize(11);
        termTitle.setTypeface(Typeface.MONOSPACE);
        termTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        termHeader.addView(termTitle);

        terminalSubtitle = new TextView(this);
        terminalSubtitle.setText("空闲");
        terminalSubtitle.setTextColor(GlassUi.ACCENT_CYAN);
        terminalSubtitle.setTextSize(10);
        termHeader.addView(terminalSubtitle);

        terminalCard.addView(termHeader);
        terminalCard.addView(GlassUi.divider(this));

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);

        termView = new TextView(this);
        termView.setTypeface(Typeface.MONOSPACE);
        termView.setTextSize(12);
        termView.setTextColor(GlassUi.TEXT_PRIMARY);
        termView.setPadding(GlassUi.dp(this, 12), GlassUi.dp(this, 10),
                GlassUi.dp(this, 12), GlassUi.dp(this, 10));
        termView.setHorizontallyScrolling(false);
        termView.setSingleLine(false);
        termView.setEllipsize(null);

        termView.addOnLayoutChangeListener((v, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left) != (oldRight - oldLeft)) {
                computeAndApplyCols();
            }
        });

        scrollView.addView(termView, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        terminalCard.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout.LayoutParams terminalLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        terminalLp.topMargin = GlassUi.dp(this, 10);
        root.addView(terminalCard, terminalLp);

        HorizontalScrollView keyHsv = new HorizontalScrollView(this);
        keyHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        keyRow.setPadding(0, GlassUi.dp(this, 10), 0, GlassUi.dp(this, 4));

        String[][] keyDefs = {
                {"ESC", "\u001b"}, {"TAB", "\t"},
                {"↑", "\u001b[A"}, {"↓", "\u001b[B"},
                {"←", "\u001b[D"}, {"→", "\u001b[C"},
                {"CTRL+C", "\u0003"}
        };
        for (String[] k : keyDefs) {
            keyRow.addView(GlassUi.chip(this, k[0], false, 0, v -> {
                if (session != null && session.isAlive()) {
                    session.sendKey(k[1]);
                }
            }));
            keyRow.addView(spaceSmall());
        }
        keyHsv.addView(keyRow);
        root.addView(keyHsv);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        inputLine = GlassUi.input(this, "输入编号 / 命令后回车，如 0", true);
        inputLine.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputLine.setInputType(InputType.TYPE_CLASS_TEXT);
        inputLine.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        inputLine.setOnEditorActionListener((v, actionId, event) -> {
            sendInput();
            return true;
        });
        inputRow.addView(inputLine);

        inputRow.addView(space());
        inputRow.addView(GlassUi.chip(this, "发送", true, GlassUi.ACCENT_CYAN,
                v -> sendInput()));

        root.addView(inputRow);

        rootFrame.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootFrame);

        termView.post(this::computeAndApplyCols);

        buffer.clear();
        appendRaw("Local Launcher 就绪。\n点击「选择脚本」选择并运行脚本，或使用「文件管理」。\n\n");

        handleOpenIntent(getIntent());
    }

    private void computeAndApplyCols() {
        if (termView == null) return;

        int w = termView.getWidth()
                - termView.getPaddingLeft()
                - termView.getPaddingRight();

        if (w <= 0) {
            int screenW = getResources().getDisplayMetrics().widthPixels;
            w = screenW
                    - GlassUi.dp(this, 14) * 2
                    - GlassUi.dp(this, 12) * 2
                    - GlassUi.dp(this, 6) * 2;
        }
        if (w <= 0) w = GlassUi.dp(this, 280);

        float cw = termView.getPaint().measureText("0");
        if (cw <= 0.1f) cw = termView.getTextSize() * 0.6f;

        int cols = (int) Math.floor(w / cw);
        if (cols < 20) cols = 20;
        if (cols > 160) cols = 160;

        buffer.setCols(cols);
        Shell.setTerminalSize(cols, 40);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpenIntent(intent);
    }

    private void handleOpenIntent(final Intent intent) {
        if (intent == null) return;

        final String action = intent.getAction();
        if (!Intent.ACTION_VIEW.equals(action)
                && !Intent.ACTION_SEND.equals(action)
                && !"android.intent.action.SEND_MULTIPLE".equals(action)) {
            return;
        }

        if (resolvingExternal) return;
        resolvingExternal = true;

        Toast.makeText(this, "正在解析文件路径...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            final String path = ExternalFileHelper.resolvePath(MainActivity.this, intent);
            runOnUiThread(() -> {
                resolvingExternal = false;
                if (path == null || path.isEmpty()) {
                    Toast.makeText(MainActivity.this, "无法解析外部文件路径", Toast.LENGTH_SHORT).show();
                    return;
                }

                pathInput.setText(path);
                Toast.makeText(MainActivity.this, "已定位: " + path, Toast.LENGTH_SHORT).show();

                String dir = FileOps.dirname(path);
                Intent i = new Intent(MainActivity.this, FileManagerActivity.class);
                i.putExtra(FileManagerActivity.EXTRA_START, dir);
                i.putExtra(FileManagerActivity.EXTRA_LOCATE, path);
                startActivityForResult(i, REQ_EXTERNAL);
            });
        }, "resolve-external").start();
    }

    private View space() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(GlassUi.dp(this, 8), 1));
        return v;
    }

    private View spaceSmall() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(GlassUi.dp(this, 5), 1));
        return v;
    }

    private void openPicker(int reqCode) {
        Intent i = new Intent(this, FileManagerActivity.class);
        i.putExtra(FileManagerActivity.EXTRA_START, "/sdcard");
        startActivityForResult(i, reqCode);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        String path = data.getStringExtra(FileManagerActivity.RESULT_PATH);
        if (path == null || path.isEmpty()) return;
        pathInput.setText(path);

        boolean shouldRun = data.getBooleanExtra(FileManagerActivity.RESULT_RUN, false);
        if (shouldRun || requestCode == REQ_PICK) {
            startMenu(path);
        } else {
            Toast.makeText(this, "已选择脚本路径", Toast.LENGTH_SHORT).show();
        }
    }

    private void sendInput() {
        String text = inputLine.getText().toString();
        inputLine.setText("");
        if (session == null || !session.isAlive()) {
            appendRaw("\n[会话未启动或已结束]\n");
            return;
        }
        if (!session.isUsingPty()) {
            appendRaw(text + "\n");
        }
        session.sendLine(text);
    }

    private void startMenu(String rawTarget) {
        if (rawTarget == null || rawTarget.trim().isEmpty()) {
            Toast.makeText(this, "未指定脚本路径", Toast.LENGTH_SHORT).show();
            return;
        }

        if (session != null && session.isAlive()) {
            session.close();
        }

        final String target = rawTarget.trim();

        new Thread(() -> {
            if (!Shell.existsAsSystem(target)) {
                runOnUiThread(() -> Toast.makeText(this,
                        "脚本不存在: " + target, Toast.LENGTH_SHORT).show());
                return;
            }

            final boolean isElf = Shell.isElfAsSystem(target);

            int slash = target.lastIndexOf('/');
            String dir = slash > 0 ? target.substring(0, slash) : "/";
            String dirEsc = dir.replace("'", "'\\''");
            String targetEsc = target.replace("'", "'\\''");

            String pathEnv = "/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin:"
                    + "/data/adb:/data/adb/bin:/system/bin:/system/xbin:/vendor/bin:/sbin:$PATH";

            String execPart;
            if (isElf) {
                execPart = "chmod 755 '" + targetEsc + "' 2>/dev/null; exec '" + targetEsc + "'";
            } else {
                execPart = "chmod 755 '" + targetEsc + "' 2>/dev/null; "
                        + "SHEBANG=$(head -n 1 '" + targetEsc + "' 2>/dev/null); "
                        + "if echo \"$SHEBANG\" | grep -qi 'bash' && command -v bash >/dev/null 2>&1; then "
                        + "  exec bash '" + targetEsc + "'; "
                        + "elif [ -x /data/adb/magisk/busybox ]; then "
                        + "  exec /data/adb/magisk/busybox sh '" + targetEsc + "'; "
                        + "elif [ -x /data/adb/ksu/bin/busybox ]; then "
                        + "  exec /data/adb/ksu/bin/busybox sh '" + targetEsc + "'; "
                        + "elif [ -x /data/adb/ap/bin/busybox ]; then "
                        + "  exec /data/adb/ap/bin/busybox sh '" + targetEsc + "'; "
                        + "elif command -v bash >/dev/null 2>&1; then "
                        + "  exec bash '" + targetEsc + "'; "
                        + "elif [ -x /system/bin/sh ]; then "
                        + "  exec /system/bin/sh '" + targetEsc + "'; "
                        + "else "
                        + "  exec sh '" + targetEsc + "'; fi";
            }

            final String cmd = "cd '" + dirEsc + "'"
                    + " && export HOME='" + dirEsc + "'"
                    + " && export PWD='" + dirEsc + "'"
                    + " && export PATH=\"" + pathEnv + "\""
                    + " && " + execPart;

            runOnUiThread(() -> {
                computeAndApplyCols();
                renderHandler.removeCallbacksAndMessages(null);
                renderScheduled = false;
                buffer.clear();
                termView.setText("");
                appendRaw("启动脚本: " + FileOps.basename(target) + "\n\n");
                setRunningUi(true);
                session = Shell.startInteractive(cmd, new Shell.Sink() {
                    @Override
                    public void onOutput(String text) {
                        runOnUiThread(() -> appendAnsi(text));
                    }

                    @Override
                    public void onExit(int code) {
                        runOnUiThread(() -> {
                            session = null;
                            setRunningUi(false);
                            appendRaw("\n[进程结束，返回码: " + code + "]\n");
                        });
                    }
                });
            });
        }, "start-menu").start();
    }

    private void setRunningUi(boolean running) {
        if (statusPill != null) {
            if (running) {
                statusPill.setText("● RUNNING");
                statusPill.setTextColor(GlassUi.ACCENT_CYAN);
                statusPill.setBackground(GlassUi.rounded(
                        0x3338BDF8, 0x8838BDF8, GlassUi.dp(this, 1),
                        GlassUi.dp(this, 14)));
            } else {
                statusPill.setText("● READY");
                statusPill.setTextColor(GlassUi.ACCENT_GREEN);
                statusPill.setBackground(GlassUi.rounded(
                        0x2634D399, 0x7734D399, GlassUi.dp(this, 1),
                        GlassUi.dp(this, 14)));
            }
        }
        if (terminalSubtitle != null) {
            terminalSubtitle.setText(running ? "运行中" : "空闲");
            terminalSubtitle.setTextColor(running ? GlassUi.ACCENT_CYAN : GlassUi.TEXT_SECONDARY);
        }
    }

    private void appendRaw(String s) {
        buffer.feed(s);
        scheduleRender();
    }

    private void appendAnsi(String text) {
        buffer.feed(text);
        scheduleRender();
    }

    private void scheduleRender() {
        if (renderScheduled) return;
        renderScheduled = true;
        renderHandler.postDelayed(() -> {
            renderScheduled = false;
            render();
        }, RENDER_THROTTLE_MS);
    }

    private void render() {
        termView.setText(buffer.toSpannable(), TextView.BufferType.SPANNABLE);
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        renderHandler.removeCallbacksAndMessages(null);
        if (session != null) session.close();
    }
}
