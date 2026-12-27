package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 1001;
    private static final String MENU_PATH = "/sdcard/launcher_menu.sh";
    private static final long RENDER_THROTTLE_MS = 40L;

    private TextView termView;
    private ScrollView scrollView;
    private EditText inputLine;
    private final TerminalBuffer buffer = new TerminalBuffer();
    private Shell.Session session;

    private final Handler renderHandler = new Handler(Looper.getMainLooper());
    private boolean renderScheduled = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(8, 16, 8, 8);

        HorizontalScrollView topHsv = new HorizontalScrollView(this);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);

        Button pick = new Button(this);
        pick.setText("选择脚本");
        pick.setOnClickListener(v -> openBrowser());
        top.addView(pick);

        Button start = new Button(this);
        start.setText("启动菜单");
        start.setOnClickListener(v -> startMenu(null));
        top.addView(start);

        Button reset = new Button(this);
        reset.setText("重置菜单");
        reset.setOnClickListener(v -> {
            generateDefaultMenu();
            Toast.makeText(this, "已重置 " + MENU_PATH, Toast.LENGTH_SHORT).show();
        });
        top.addView(reset);

        Button stop = new Button(this);
        stop.setText("停止");
        stop.setOnClickListener(v -> {
            if (session != null) {
                session.close();
                session = null;
            }
            appendRaw("\n[已停止]\n");
        });
        top.addView(stop);

        Button killSh = new Button(this);
        killSh.setText("结束SH进程");
        killSh.setOnClickListener(v -> killShProcesses());
        top.addView(killSh);
        
        Button fm = new Button(this);
fm.setText("文件管理");
fm.setOnClickListener(v -> {
    Intent i = new Intent(this, FileManagerActivity.class);
    i.putExtra(FileManagerActivity.EXTRA_START, "/sdcard");
    startActivityForResult(i, REQ_PICK);
});
top.addView(fm);

        topHsv.addView(top);
        root.addView(topHsv);

        scrollView = new ScrollView(this);
        termView = new TextView(this);
        termView.setTypeface(Typeface.MONOSPACE);
        termView.setTextSize(13);
        termView.setTextColor(Color.WHITE);
        termView.setBackgroundColor(Color.BLACK);
        termView.setMovementMethod(new ScrollingMovementMethod());
        scrollView.addView(termView);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.HORIZONTAL);

        String[][] keyDefs = {
                {"Esc", "\u001b"}, {"Tab", "\t"},
                {"▲", "\u001b[A"}, {"▼", "\u001b[B"},
                {"◀", "\u001b[D"}, {"▶", "\u001b[C"},
                {"Ctrl+C", "\u0003"}
        };
        for (String[] k : keyDefs) {
            Button b = new Button(this);
            b.setText(k[0]);
            b.setTextSize(12);
            b.setOnClickListener(v -> {
                if (session != null && session.isAlive()) {
                    session.sendKey(k[1]);
                }
            });
            keys.addView(b);
        }
        hsv.addView(keys);
        root.addView(hsv);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);

        inputLine = new EditText(this);
        inputLine.setHint("输入编号后回车，如 0");
        inputLine.setSingleLine(true);
        inputLine.setTextColor(Color.WHITE);
        inputLine.setHintTextColor(Color.GRAY);
        inputLine.setBackgroundColor(Color.rgb(20, 20, 20));
        inputLine.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        inputLine.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputLine.setOnEditorActionListener((v, actionId, event) -> {
            sendInput();
            return true;
        });
        inputRow.addView(inputLine);

        Button send = new Button(this);
        send.setText("发送");
        send.setOnClickListener(v -> sendInput());
        inputRow.addView(send);

        root.addView(inputRow);
        setContentView(root);

        generateDefaultMenu();
    }

    private void killShProcesses() {
        if (session != null) {
            session.close();
            session = null;
        }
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

    private void openBrowser() {
        Intent i = new Intent(this, FileBrowserActivity.class);
        i.putExtra(FileBrowserActivity.EXTRA_START, "/sdcard");
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null) {
            String path = data.getStringExtra(FileBrowserActivity.RESULT_PATH);
            if (path != null) startMenu(path);
        }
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

    private void startMenu(String path) {
        if (session != null && session.isAlive()) {
            session.close();
        }
        final String target = (path == null || path.isEmpty()) ? MENU_PATH : path;

        new Thread(() -> {
            if (!Shell.existsAsRoot(target)) {
                runOnUiThread(() -> {
                    generateDefaultMenu();
                    Toast.makeText(this, "脚本不存在，已生成默认菜单", Toast.LENGTH_SHORT).show();
                });
                return;
            }

            int slash = target.lastIndexOf('/');
            String dir = slash > 0 ? target.substring(0, slash) : "/";
            String dirEsc = dir.replace("'", "'\\''");
            String targetEsc = target.replace("'", "'\\''");

            final String cmd = "cd '" + dirEsc + "'"
                    + " && export HOME='" + dirEsc + "'"
                    + " && export PWD='" + dirEsc + "'"
                    + " && export PATH=\"/system/bin:/system/xbin:/data/adb:/data/adb/bin:/vendor/bin:/sbin:$PATH\""
                    + " && sh '" + targetEsc + "'";

            runOnUiThread(() -> {
                renderHandler.removeCallbacksAndMessages(null);
                renderScheduled = false;
                buffer.clear();
                termView.setText("");
                appendRaw("启动命令: " + cmd + "\n\n");
                session = Shell.startInteractive(cmd, new Shell.Sink() {
                    @Override
                    public void onOutput(String text) {
                        runOnUiThread(() -> appendAnsi(text));
                    }

                    @Override
                    public void onExit(int code) {
                        runOnUiThread(() -> {
                            session = null;
                            appendRaw("\n[进程结束，返回码: " + code + "]\n");
                        });
                    }
                });
            });
        }, "start-menu").start();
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
