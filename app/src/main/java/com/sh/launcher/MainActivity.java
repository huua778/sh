package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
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

import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 1001;
    private static final int REQ_MANAGE = 1002;
    private static final String MENU_PATH = "/sdcard/launcher_menu.sh";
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
        title.setText("GLASS LAUNCHER");
        title.setTextColor(GlassUi.TEXT_PRIMARY);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.08f);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Root Terminal · Script & File Manager");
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
        toolRow.addView(space());
        toolRow.addView(GlassUi.chip(this, "启动菜单", true, GlassUi.ACCENT_GREEN,
                v -> startMenu(pathInput.getText().toString().trim())));
        toolRow.addView(space());
        toolRow.addView(GlassUi.chip(this, "停止", false, 0, v -> stopSession()));
        toolRow.addView(space());
        toolRow.addView(GlassUi.chip(this, "结束SH", true, GlassUi.ACCENT_RED,
                v -> killShProcesses()));
        toolRow.addView(space());
        toolRow.addView(GlassUi.chip(this, "重置菜单", false, 0,
                v -> resetDefaultMenu()));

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

        pathInput = GlassUi.input(this, "/sdcard/launcher_menu.sh", true);
        pathInput.setText(MENU_PATH);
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
        termTitle.setText("root@android · pty");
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

        HorizontalScrollView termHsv = new HorizontalScrollView(this);
        termHsv.setHorizontalScrollBarEnabled(false);

        termView = new TextView(this);
        termView.setTypeface(Typeface.MONOSPACE);
        termView.setTextSize(12);
        termView.setTextColor(GlassUi.TEXT_PRIMARY);
        termView.setPadding(GlassUi.dp(this, 12), GlassUi.dp(this, 10),
                GlassUi.dp(this, 12), GlassUi.dp(this, 10));
        termView.setHorizontallyScrolling(true);
        termView.setMovementMethod(new ScrollingMovementMethod());

        termHsv.addView(termView);
        scrollView.addView(termHsv);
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

        buffer.clear();
        appendRaw("Glass Launcher 就绪。\n选择脚本或直接点击「启动菜单」。\n\n");

        generateDefaultMenu();
        handleOpenIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpenIntent(intent);
    }

    private void handleOpenIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_VIEW.equals(action)
                && !Intent.ACTION_SEND.equals(action)
                && !"android.intent.action.SEND_MULTIPLE".equals(action)) {
            return;
        }

        String path = ExternalFileHelper.resolvePath(this, intent);
        if (path == null || path.isEmpty()) {
            Toast.makeText(this, "无法解析外部文件路径", Toast.LENGTH_SHORT).show();
            return;
        }

        pathInput.setText(path);
        Toast.makeText(this, "已接收: " + FileOps.basename(path), Toast.LENGTH_SHORT).show();

        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".apk")) {
            ApkInstaller.askInstall(this, path, null);
        } else if (lower.endsWith(".sh")) {
            startMenu(path);
        }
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
        if (requestCode == REQ_PICK) {
            startMenu(path);
        } else {
            Toast.makeText(this, "已选择脚本路径", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopSession() {
        if (session != null) {
            session.close();
            session = null;
        }
        setRunningUi(false);
        appendRaw("\n[已停止]\n");
    }

    private void killShProcesses() {
        if (session != null) {
            session.close();
            session = null;
        }
        setRunningUi(false);
        appendRaw("\n[正在结束 sh 进程...]\n");
        new Thread(() -> {
            Shell.killShProcesses();
            runOnUiThread(() -> {
                appendRaw("[已结束 sh 进程]\n");
                Toast.makeText(MainActivity.this, "已结束 sh 进程", Toast.LENGTH_SHORT).show();
            });
        }, "kill-sh").start();
    }

    private void sendInput() {
        String text = inputLine.getText().toString();
        inputLine.setText("");
        if (session == null || !session.isAlive()) {
            appendRaw("\n[会话未启动或已结束，请重新点「启动菜单」]\n");
            return;
        }
        if (!session.isUsingPty()) {
            appendRaw(text + "\n");
        }
        session.sendLine(text);
    }

    private void resetDefaultMenu() {
        generateDefaultMenu();
        Toast.makeText(this, "已重置 " + MENU_PATH, Toast.LENGTH_SHORT).show();
    }

    private void generateDefaultMenu() {
        String menuScript =
                "#!/system/bin/sh\n" +
                "BASE='/sdcard/launcher_scripts'\n" +
                "mkdir -p \"$BASE\" 2>/dev/null\n" +
                "GREEN='\\033[32m'; YELLOW='\\033[33m'; RED='\\033[31m'; NC='\\033[0m'\n" +
                "printf '\\033[2J\\033[H'\n" +
                "while true; do\n" +
                "  printf \"${YELLOW}=== 脚本启动器（无白名单）===${NC}\\n\"\n" +
                "  printf \"脚本目录: $BASE\\n\\n\"\n" +
                "  files=$(ls -1 \"$BASE\" 2>/dev/null)\n" +
                "  idx=1\n" +
                "  if [ -z \"$files\" ]; then\n" +
                "    printf \"${RED}目录为空，请把 .sh 文件放到 $BASE 下${NC}\\n\"\n" +
                "  else\n" +
                "    for f in \"$BASE\"/*; do\n" +
                "      [ -e \"$f\" ] || continue\n" +
                "      printf \"${GREEN}[%d] %s${NC}\\n\" \"$idx\" \"$(basename \"$f\")\"\n" +
                "      idx=$((idx+1))\n" +
                "    done\n" +
                "  fi\n" +
                "  printf \"${RED}[0] 退出${NC}\\n\\n\"\n" +
                "  printf \"[-] 请选择启动方案: \"\n" +
                "  read opt\n" +
                "  [ \"$opt\" = \"0\" ] && exit 0\n" +
                "  case \"$opt\" in ''|*[!0-9]*) printf \"${RED}无效选择${NC}\\n\"; continue ;; esac\n" +
                "  target=$(ls -1 \"$BASE\" 2>/dev/null | sed -n \"${opt}p\")\n" +
                "  if [ -n \"$target\" ] && [ -e \"$BASE/$target\" ]; then\n" +
                "    printf \"${YELLOW}>>> 执行: $BASE/$target${NC}\\n\\n\"\n" +
                "    magic=$(head -c 4 \"$BASE/$target\" 2>/dev/null | od -An -tx1 | tr -d ' \\n')\n" +
                "    if [ \"$magic\" = \"7f454c46\" ]; then\n" +
                "      chmod 755 \"$BASE/$target\" 2>/dev/null\n" +
                "      \"$BASE/$target\"\n" +
                "    else\n" +
                "      sh \"$BASE/$target\"\n" +
                "    fi\n" +
                "    printf \"\\n${GREEN}>>> 执行结束${NC}\\n\\n\"\n" +
                "  else\n" +
                "    printf \"${RED}找不到对应文件${NC}\\n\"\n" +
                "  fi\n" +
                "done\n";
        new Thread(() -> Shell.writeFileAsRoot(MENU_PATH, menuScript),
                "write-menu").start();
    }

    private void startMenu(String rawTarget) {
        if (session != null && session.isAlive()) {
            session.close();
        }
        String target = (rawTarget == null || rawTarget.isEmpty()) ? MENU_PATH : rawTarget;

        new Thread(() -> {
            if (!Shell.existsAsRoot(target)) {
                runOnUiThread(() -> {
                    generateDefaultMenu();
                    Toast.makeText(this, "脚本不存在，已生成默认菜单", Toast.LENGTH_SHORT).show();
                });
                return;
            }

            final boolean isElf = Shell.isElfAsRoot(target);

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
                renderHandler.removeCallbacksAndMessages(null);
                renderScheduled = false;
                buffer.clear();
                termView.setText("");
                appendRaw("启动命令: " + cmd + "\n\n");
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
