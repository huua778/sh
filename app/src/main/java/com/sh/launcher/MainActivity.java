package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.ScrollingMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;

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

    // ==================== 增强版终端缓冲区 ====================

    static class TerminalBuffer {

        static final int MAX_ROWS = 2000;
        static final int DEFAULT_COLS = 80;
        static final int DEFAULT_FG = Color.WHITE;
        static final int DEFAULT_BG = Color.TRANSPARENT;
        static final int WIDE_CONT = -1;

        static class ScreenState {
            ArrayList<Row> rows = new ArrayList<>();
            int cursorRow = 0;
            int cursorCol = 0;
            boolean pendingWrap = false;
        }

        static class Row {
            int[] cps = new int[0];
            int[] fgs = new int[0];
            int[] bgs = new int[0];
            int width = 0;

            void ensure(int col) {
                if (col < cps.length) return;
                int newLen = Math.max(col + 1, Math.max(16, cps.length * 2));
                int[] nc = new int[newLen];
                int[] nf = new int[newLen];
                int[] nb = new int[newLen];
                Arrays.fill(nf, DEFAULT_FG);
                Arrays.fill(nb, DEFAULT_BG);
                System.arraycopy(cps, 0, nc, 0, cps.length);
                System.arraycopy(fgs, 0, nf, 0, fgs.length);
                System.arraycopy(bgs, 0, nb, 0, bgs.length);
                cps = nc;
                fgs = nf;
                bgs = nb;
            }
        }

        private final ScreenState main = new ScreenState();
        private final ScreenState alt = new ScreenState();
        private ScreenState active = main;
        private boolean inAltScreen = false;

        private int currentFg = DEFAULT_FG;
        private int currentBg = DEFAULT_BG;
        private boolean bold = false;
        private boolean underline = false;
        private boolean cursorVisible = true;
        private boolean wrapEnabled = true;

        private int savedRow = 0;
        private int savedCol = 0;

        // ANSI parser state: 0=normal, 1=ESC, 2=CSI, 3=OSC
        private int state = 0;
        private final StringBuilder csi = new StringBuilder();

        void clear() {
            main.rows.clear();
            main.cursorRow = 0;
            main.cursorCol = 0;
            main.pendingWrap = false;

            alt.rows.clear();
            alt.cursorRow = 0;
            alt.cursorCol = 0;
            alt.pendingWrap = false;

            active = main;
            inAltScreen = false;

            currentFg = DEFAULT_FG;
            currentBg = DEFAULT_BG;
            bold = false;
            underline = false;
            cursorVisible = true;
            wrapEnabled = true;

            savedRow = 0;
            savedCol = 0;

            state = 0;
            csi.setLength(0);
        }

        private Row ensureRow(int r) {
            if (r < 0) r = 0;
            if (r >= MAX_ROWS) {
                r = MAX_ROWS - 1;
                active.cursorRow = r;
            }
            ArrayList<Row> rows = active.rows;
            while (rows.size() <= r) {
                rows.add(new Row());
            }
            if (rows.size() > MAX_ROWS) {
                int excess = rows.size() - MAX_ROWS;
                rows.subList(0, excess).clear();
                active.cursorRow = Math.max(0, active.cursorRow - excess);
                if (active.cursorRow >= rows.size()) {
                    active.cursorRow = Math.max(0, rows.size() - 1);
                }
            }
            int idx = Math.min(r, rows.size() - 1);
            return rows.get(idx);
        }

        void feed(String s) {
            if (s == null || s.isEmpty()) return;
            int i = 0;
            int len = s.length();
            while (i < len) {
                int cp = s.codePointAt(i);
                int charCount = Character.charCount(cp);

                if (state == 0) {
                    if (cp == 0x1b) {
                        state = 1;
                    } else {
                        putCodePoint(cp);
                    }
                } else if (state == 1) {
                    if (cp == '[') {
                        state = 2;
                        csi.setLength(0);
                    } else if (cp == ']') {
                        state = 3;
                        csi.setLength(0);
                    } else {
                        state = 0;
                    }
                } else if (state == 2) {
                    if (cp >= 0x40 && cp <= 0x7E) {
                        handleCsi(csi.toString(), (char) cp);
                        state = 0;
                    } else if (cp != 0x1b) {
                        csi.appendCodePoint(cp);
                    }
                } else if (state == 3) {
                    if (cp == 0x07) {
                        state = 0;
                    } else if (cp == 0x1b) {
                        state = 1;
                    }
                }
                i += charCount;
            }
        }

        private void putCodePoint(int cp) {
            if (cp == '\r') {
                active.cursorCol = 0;
                active.pendingWrap = false;
                return;
            }
            if (cp == '\n') {
                active.cursorRow++;
                active.cursorCol = 0;
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
                return;
            }
            if (cp == '\b') {
                if (active.pendingWrap) {
                    active.pendingWrap = false;
                } else if (active.cursorCol > 0) {
                    active.cursorCol--;
                }
                return;
            }
            if (cp == '\t') {
                int next = ((active.cursorCol / 8) + 1) * 8;
                active.cursorCol = Math.min(DEFAULT_COLS - 1, next);
                active.pendingWrap = false;
                return;
            }
            if (cp < 0x20 || cp == 0x7f) return;

            int w = codePointWidth(cp);
            if (w == 0) return;

            if (active.pendingWrap) {
                active.cursorRow++;
                active.cursorCol = 0;
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
            }

            if (wrapEnabled && active.cursorCol + w > DEFAULT_COLS) {
                active.cursorRow++;
                active.cursorCol = 0;
                ensureRow(active.cursorRow);
            }

            ensureRow(active.cursorRow);
            putCell(active.cursorRow, active.cursorCol, cp, w, currentFg, currentBg);
            active.cursorCol += w;

            if (wrapEnabled && active.cursorCol >= DEFAULT_COLS) {
                active.pendingWrap = true;
            } else {
                active.pendingWrap = false;
            }
        }

        private void putCell(int r, int col, int cp, int cells, int fg, int bg) {
            ArrayList<Row> rows = active.rows;
            if (r < 0) r = 0;
            if (r >= rows.size()) {
                while (rows.size() <= r) rows.add(new Row());
            }
            Row row = rows.get(r);
            row.ensure(col + cells);

            // 清除被覆盖的宽字符左半
            if (col > 0 && row.cps[col] == WIDE_CONT) {
                row.cps[col - 1] = 0;
                row.fgs[col - 1] = DEFAULT_FG;
                row.bgs[col - 1] = DEFAULT_BG;
            }

            // 清除当前格原本宽字符的右半
            if (col + 1 < row.cps.length && row.cps[col] > 0 && row.cps[col + 1] == WIDE_CONT) {
                row.cps[col + 1] = 0;
                row.fgs[col + 1] = DEFAULT_FG;
                row.bgs[col + 1] = DEFAULT_BG;
            }

            if (cells == 2) {
                // 清除 col+1 原本宽字符的右半
                if (col + 2 < row.cps.length && row.cps[col + 1] > 0 && row.cps[col + 2] == WIDE_CONT) {
                    row.cps[col + 2] = 0;
                    row.fgs[col + 2] = DEFAULT_FG;
                    row.bgs[col + 2] = DEFAULT_BG;
                }
                row.cps[col] = cp;
                row.fgs[col] = fg;
                row.bgs[col] = bg;
                row.cps[col + 1] = WIDE_CONT;
                row.fgs[col + 1] = fg;
                row.bgs[col + 1] = bg;
                row.width = Math.max(row.width, col + 2);
            } else {
                row.cps[col] = cp;
                row.fgs[col] = fg;
                row.bgs[col] = bg;
                row.width = Math.max(row.width, col + 1);
            }
        }

        private void truncateRow(Row row, int fromCol) {
            if (fromCol < 0) fromCol = 0;
            int start = Math.min(fromCol, row.width);
            for (int i = start; i < row.width && i < row.cps.length; i++) {
                row.cps[i] = 0;
                row.fgs[i] = DEFAULT_FG;
                row.bgs[i] = DEFAULT_BG;
            }
            row.width = start;
            if (fromCol > 0 && fromCol < row.cps.length && row.cps[fromCol] == WIDE_CONT) {
                row.cps[fromCol - 1] = 0;
                row.fgs[fromCol - 1] = DEFAULT_FG;
                row.bgs[fromCol - 1] = DEFAULT_BG;
                row.width = Math.max(0, Math.min(row.width, fromCol - 1));
            }
        }

        private void clearRange(Row row, int fromCol, int toCol) {
            if (fromCol < 0) fromCol = 0;
            if (toCol > row.width) toCol = row.width;
            if (fromCol >= toCol) return;
            for (int i = fromCol; i < toCol && i < row.cps.length; i++) {
                row.cps[i] = 0;
                row.fgs[i] = DEFAULT_FG;
                row.bgs[i] = DEFAULT_BG;
            }
            if (fromCol > 0 && fromCol < row.cps.length && row.cps[fromCol] == WIDE_CONT) {
                row.cps[fromCol - 1] = 0;
                row.fgs[fromCol - 1] = DEFAULT_FG;
                row.bgs[fromCol - 1] = DEFAULT_BG;
            }
        }

        private void setAltScreen(boolean enable) {
            if (enable == inAltScreen) return;
            if (enable) {
                alt.rows.clear();
                alt.cursorRow = 0;
                alt.cursorCol = 0;
                alt.pendingWrap = false;
                active = alt;
                inAltScreen = true;
            } else {
                active = main;
                inAltScreen = false;
            }
        }

        private void handleCsi(String params, char cmd) {
            // 私有模式: ?25l/h, ?7l/h, ?1049h/l 等
            if (params.startsWith("?")) {
                String p = params.substring(1);
                boolean enable = (cmd == 'h');
                if (cmd == 'h' || cmd == 'l') {
                    for (String part : p.split(";")) {
                        int mode = parseIntSafe(part);
                        if (mode == 25) {
                            cursorVisible = enable;
                        } else if (mode == 7) {
                            wrapEnabled = enable;
                        } else if (mode == 1049 || mode == 47 || mode == 1047) {
                            setAltScreen(enable);
                        }
                    }
                }
                return;
            }

            if (cmd == 'm') {
                applySgr(params);
                return;
            }

            if (cmd == 'J') {
                int mode = parseIntSafe(params);
                if (params.isEmpty() || mode == 2 || mode == 3) {
                    active.rows.clear();
                    active.cursorRow = 0;
                    active.cursorCol = 0;
                    active.pendingWrap = false;
                    ensureRow(0);
                } else if (mode == 0) {
                    Row r = ensureRow(active.cursorRow);
                    truncateRow(r, active.cursorCol);
                    while (active.rows.size() > active.cursorRow + 1) {
                        active.rows.remove(active.rows.size() - 1);
                    }
                } else if (mode == 1) {
                    for (int i = 0; i < active.cursorRow && i < active.rows.size(); i++) {
                        active.rows.set(i, new Row());
                    }
                    Row r = ensureRow(active.cursorRow);
                    clearRange(r, 0, active.cursorCol + 1);
                }
                return;
            }

            if (cmd == 'K') {
                int mode = parseIntSafe(params);
                Row r = ensureRow(active.cursorRow);
                if (params.isEmpty() || mode == 0) {
                    truncateRow(r, active.cursorCol);
                } else if (mode == 1) {
                    clearRange(r, 0, active.cursorCol + 1);
                } else if (mode == 2) {
                    truncateRow(r, 0);
                }
                return;
            }

            if (cmd == 'H' || cmd == 'f') {
                int r = 1, c = 1;
                if (!params.isEmpty()) {
                    String[] parts = params.split(";");
                    if (parts.length >= 1 && !parts[0].isEmpty()) r = parseIntSafe(parts[0]);
                    if (parts.length >= 2 && !parts[1].isEmpty()) c = parseIntSafe(parts[1]);
                }
                active.cursorRow = Math.max(0, Math.min(r - 1, MAX_ROWS - 1));
                active.cursorCol = Math.max(0, Math.min(c - 1, DEFAULT_COLS - 1));
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
                return;
            }

            if (cmd == 'A') {
                int n = Math.max(1, parseIntSafe(params));
                active.cursorRow = Math.max(0, active.cursorRow - n);
                active.pendingWrap = false;
            } else if (cmd == 'B') {
                int n = Math.max(1, parseIntSafe(params));
                active.cursorRow = Math.min(MAX_ROWS - 1, active.cursorRow + n);
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
            } else if (cmd == 'C') {
                int n = Math.max(1, parseIntSafe(params));
                int maxCol = wrapEnabled ? DEFAULT_COLS - 1 : 1023;
                active.cursorCol = Math.min(maxCol, active.cursorCol + n);
                active.pendingWrap = false;
            } else if (cmd == 'D') {
                int n = Math.max(1, parseIntSafe(params));
                active.cursorCol = Math.max(0, active.cursorCol - n);
                active.pendingWrap = false;
            } else if (cmd == 'G') {
                int c = Math.max(1, parseIntSafe(params)) - 1;
                active.cursorCol = Math.max(0, Math.min(c, DEFAULT_COLS - 1));
                active.pendingWrap = false;
            } else if (cmd == 'd') {
                int r = Math.max(1, parseIntSafe(params)) - 1;
                active.cursorRow = Math.max(0, Math.min(r, MAX_ROWS - 1));
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
            } else if (cmd == 's') {
                savedRow = active.cursorRow;
                savedCol = active.cursorCol;
            } else if (cmd == 'u') {
                active.cursorRow = Math.max(0, Math.min(savedRow, MAX_ROWS - 1));
                active.cursorCol = Math.max(0, Math.min(savedCol, DEFAULT_COLS - 1));
                active.pendingWrap = false;
                ensureRow(active.cursorRow);
            }
        }

        private void applySgr(String params) {
            if (params == null || params.isEmpty()) params = "0";
            String[] parts = params.split(";", -1);
            int i = 0;
            while (i < parts.length) {
                int code = parseIntSafe(parts[i]);
                if (code == 0) {
                    currentFg = DEFAULT_FG;
                    currentBg = DEFAULT_BG;
                    bold = false;
                    underline = false;
                    i++;
                } else if (code == 1) {
                    bold = true;
                    i++;
                } else if (code == 22) {
                    bold = false;
                    i++;
                } else if (code == 4) {
                    underline = true;
                    i++;
                } else if (code == 24) {
                    underline = false;
                    i++;
                } else if (code == 39) {
                    currentFg = DEFAULT_FG;
                    i++;
                } else if (code == 49) {
                    currentBg = DEFAULT_BG;
                    i++;
                } else if (code >= 30 && code <= 37) {
                    currentFg = ansi16(code - 30, bold);
                    i++;
                } else if (code >= 90 && code <= 97) {
                    currentFg = ansi16(code - 90 + 8, false);
                    i++;
                } else if (code >= 40 && code <= 47) {
                    currentBg = ansi16(code - 40, false);
                    i++;
                } else if (code >= 100 && code <= 107) {
                    currentBg = ansi16(code - 100 + 8, false);
                    i++;
                } else if (code == 38) {
                    if (i + 1 < parts.length) {
                        int mode = parseIntSafe(parts[i + 1]);
                        if (mode == 5 && i + 2 < parts.length) {
                            currentFg = xterm256(parseIntSafe(parts[i + 2]));
                            i += 3;
                        } else if (mode == 2 && i + 4 < parts.length) {
                            int r = clamp255(parseIntSafe(parts[i + 2]));
                            int g = clamp255(parseIntSafe(parts[i + 3]));
                            int b = clamp255(parseIntSafe(parts[i + 4]));
                            currentFg = Color.rgb(r, g, b);
                            i += 5;
                        } else {
                            i += 2;
                        }
                    } else {
                        i++;
                    }
                } else if (code == 48) {
                    if (i + 1 < parts.length) {
                        int mode = parseIntSafe(parts[i + 1]);
                        if (mode == 5 && i + 2 < parts.length) {
                            currentBg = xterm256(parseIntSafe(parts[i + 2]));
                            i += 3;
                        } else if (mode == 2 && i + 4 < parts.length) {
                            int r = clamp255(parseIntSafe(parts[i + 2]));
                            int g = clamp255(parseIntSafe(parts[i + 3]));
                            int b = clamp255(parseIntSafe(parts[i + 4]));
                            currentBg = Color.rgb(r, g, b);
                            i += 5;
                        } else {
                            i += 2;
                        }
                    } else {
                        i++;
                    }
                } else {
                    i++;
                }
            }
        }

        SpannableStringBuilder toSpannable() {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            ArrayList<Row> rows = active.rows;
            int renderRowCount = Math.max(rows.size(), active.cursorRow + 1);
            if (renderRowCount > MAX_ROWS) renderRowCount = MAX_ROWS;

            for (int r = 0; r < renderRowCount; r++) {
                Row row = r < rows.size() ? rows.get(r) : null;
                int colLimit = row != null ? row.width : 0;

                // 计算本行需要渲染到哪一列（裁剪尾部空白，但保留光标）
                int renderCols = colLimit;
                if (cursorVisible && r == active.cursorRow && active.cursorCol >= renderCols) {
                    renderCols = active.cursorCol + 1;
                }
                if (renderCols > DEFAULT_COLS && wrapEnabled) {
                    renderCols = DEFAULT_COLS;
                }
                while (renderCols > 0) {
                    int c = renderCols - 1;
                    boolean isCur = cursorVisible && r == active.cursorRow && c == active.cursorCol;
                    if (isCur) break;
                    int cp = (row != null && c < row.cps.length) ? row.cps[c] : 0;
                    if (cp != 0) break;
                    renderCols--;
                }

                int segStart = sb.length();
                int segFg = -1;
                int segBg = -2;

                for (int c = 0; c < renderCols; c++) {
                    int cp = (row != null && c < row.cps.length) ? row.cps[c] : 0;
                    int fg = (row != null && c < row.fgs.length) ? row.fgs[c] : DEFAULT_FG;
                    int bg = (row != null && c < row.bgs.length) ? row.bgs[c] : DEFAULT_BG;

                    boolean isCur = cursorVisible && r == active.cursorRow && c == active.cursorCol;
                    if (isCur) {
                        if (cp == WIDE_CONT) {
                            // 宽字符右半不画光标，避免破坏宽度
                            continue;
                        }
                        fg = Color.BLACK;
                        bg = Color.WHITE;
                        if (cp
