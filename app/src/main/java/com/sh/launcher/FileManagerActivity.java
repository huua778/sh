package com.sh.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class FileManagerActivity extends Activity {

    public static final String EXTRA_START = "start_path";
    public static final String EXTRA_LOCATE = "locate_path";
    public static final String RESULT_PATH = "result_path";
    public static final String RESULT_RUN = "result_run";

    private static final ArrayList<String> CLIP_PATHS = new ArrayList<>();
    private static boolean CLIP_CUT = false;

    private String currentPath = "/sdcard";
    private String locatePath = null;
    private final List<Shell.Entry> entries = new ArrayList<>();
    private final Set<String> selectedPaths = new HashSet<>();
    private boolean selectionMode = false;

    private EditText pathView;
    private ListView listView;
    private TextView statusView;
    private TextView selStatus;
    private LinearLayout selBar;
    private TextView multiChip;
    private TextView pasteChip;
    private RowAdapter adapter;

    static class RowAdapter extends BaseAdapter {
        private final Context ctx;
        private final List<Shell.Entry> data;
        private final Set<String> selected;
        private final String currentPath;
        private final boolean selectionMode;
        private final String highlightPath;

        RowAdapter(Context ctx, List<Shell.Entry> data, Set<String> selected,
                   String currentPath, boolean selectionMode, String highlightPath) {
            this.ctx = ctx;
            this.data = data;
            this.selected = selected;
            this.currentPath = currentPath;
            this.selectionMode = selectionMode;
            this.highlightPath = highlightPath;
        }

        @Override
        public int getCount() { return data.size(); }

        @Override
        public Object getItem(int position) { return data.get(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padH = GlassUi.dp(ctx, 12);
            int padV = GlassUi.dp(ctx, 10);
            row.setPadding(padH, padV, padH, padV);

            Shell.Entry e = data.get(position);
            String full = FileOps.joinPath(currentPath, e.name);
            boolean isSel = selectionMode && selected.contains(full);
            boolean isHighlight = !selectionMode && highlightPath != null
                    && highlightPath.equals(full);

            if (isSel) {
                row.setBackground(GlassUi.rounded(0x3338BDF8, 0x8838BDF8,
                        GlassUi.dp(ctx, 1), GlassUi.dp(ctx, 12)));
            } else if (isHighlight) {
                row.setBackground(GlassUi.rounded(0x3338BDF8, 0xCC38BDF8,
                        GlassUi.dp(ctx, 1), GlassUi.dp(ctx, 12)));
            } else {
                row.setBackground(GlassUi.rounded(0x0DFFFFFF, 0x1FFFFFFF,
                        GlassUi.dp(ctx, 1), GlassUi.dp(ctx, 12)));
            }

            TextView badge = new TextView(ctx);
            badge.setText(e.isDir ? "DIR" : "FILE");
            badge.setTextSize(9);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(GlassUi.dp(ctx, 6), GlassUi.dp(ctx, 3),
                    GlassUi.dp(ctx, 6), GlassUi.dp(ctx, 3));
            if (e.isDir) {
                badge.setTextColor(GlassUi.ACCENT_CYAN);
                badge.setBackground(GlassUi.rounded(0x2638BDF8, 0x6638BDF8,
                        GlassUi.dp(ctx, 1), GlassUi.dp(ctx, 6)));
            } else {
                badge.setTextColor(GlassUi.ACCENT_PURPLE);
                badge.setBackground(GlassUi.rounded(0x26A78BFA, 0x66A78BFA,
                        GlassUi.dp(ctx, 1), GlassUi.dp(ctx, 6)));
            }
            row.addView(badge);

            View spacer = new View(ctx);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(GlassUi.dp(ctx, 10), 1));
            row.addView(spacer);

            TextView name = new TextView(ctx);
            name.setText(e.name);
            name.setTextColor(GlassUi.TEXT_PRIMARY);
            name.setTextSize(14);
            name.setSingleLine(true);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(name);

            if (selectionMode) {
                TextView check = new TextView(ctx);
                check.setText(isSel ? "✓" : "○");
                check.setTextSize(15);
                check.setTextColor(isSel ? GlassUi.ACCENT_CYAN : GlassUi.TEXT_SECONDARY);
                row.addView(check);
            }

            LinearLayout wrapper = new LinearLayout(ctx);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(GlassUi.dp(ctx, 4), GlassUi.dp(ctx, 3),
                    GlassUi.dp(ctx, 4), GlassUi.dp(ctx, 3));
            wrapper.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, -2));
            return wrapper;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);
        GlassUi.applyWindowColors(this);

        locatePath = getIntent().getStringExtra(EXTRA_LOCATE);

        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.addView(GlassUi.ambientBackground(this),
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(GlassUi.dp(this, 12), GlassUi.dp(this, 12),
                GlassUi.dp(this, 12), GlassUi.dp(this, 10));

        LinearLayout pathCard = new LinearLayout(this);
        pathCard.setOrientation(LinearLayout.VERTICAL);
        pathCard.setPadding(GlassUi.dp(this, 10), GlassUi.dp(this, 10),
                GlassUi.dp(this, 10), GlassUi.dp(this, 8));
        pathCard.setBackground(GlassUi.glassCard(this));

        LinearLayout pathRow = new LinearLayout(this);
        pathRow.setOrientation(LinearLayout.HORIZONTAL);
        pathRow.setGravity(Gravity.CENTER_VERTICAL);

        pathRow.addView(GlassUi.chip(this, "←", false, 0, v -> goUp()));
        pathRow.addView(space());

        pathView = GlassUi.input(this, "/sdcard", true);
        pathView.setTextSize(12);
        pathView.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        pathRow.addView(pathView);

        pathRow.addView(space());
        pathRow.addView(GlassUi.chip(this, "跳转", true, GlassUi.ACCENT_CYAN, v -> {
            String p = pathView.getText().toString().trim();
            if (p.isEmpty()) return;
            if (!p.startsWith("/")) p = "/" + p;
            load(p);
        }));

        pathCard.addView(pathRow);

        HorizontalScrollView quickHsv = new HorizontalScrollView(this);
        quickHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(0, GlassUi.dp(this, 8), 0, 0);

        String[] quickPaths = {"/", "/sdcard", "/data/adb", "/data/local/tmp", "/system", "/vendor"};
        for (final String qp : quickPaths) {
            quickRow.addView(GlassUi.chip(this, qp, false, 0, v -> load(qp)));
            quickRow.addView(spaceSmall());
        }
        quickHsv.addView(quickRow);
        pathCard.addView(quickHsv);

        root.addView(pathCard);

        HorizontalScrollView actHsv = new HorizontalScrollView(this);
        actHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setPadding(0, GlassUi.dp(this, 10), 0, GlassUi.dp(this, 4));

        actRow.addView(GlassUi.chip(this, "上一级", false, 0, v -> goUp()));
        actRow.addView(spaceSmall());
        actRow.addView(GlassUi.chip(this, "刷新", false, 0, v -> load(currentPath)));
        actRow.addView(spaceSmall());

        multiChip = GlassUi.chip(this, "多选", true, GlassUi.ACCENT_PURPLE,
                v -> toggleSelectionMode());
        actRow.addView(multiChip);
        actRow.addView(spaceSmall());

        actRow.addView(GlassUi.chip(this, "全选", false, 0, v -> selectAll()));
        actRow.addView(spaceSmall());
        actRow.addView(GlassUi.chip(this, "新建", false, 0, v -> showNewDialog()));
        actRow.addView(spaceSmall());

        pasteChip = GlassUi.chip(this, "粘贴", true, GlassUi.ACCENT_CYAN,
                v -> pasteClipboard());
        actRow.addView(pasteChip);

        actHsv.addView(actRow);
        root.addView(actHsv);

        HorizontalScrollView selHsv = new HorizontalScrollView(this);
        selHsv.setHorizontalScrollBarEnabled(false);
        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.HORIZONTAL);
        selBar.setGravity(Gravity.CENTER_VERTICAL);
        selBar.setPadding(GlassUi.dp(this, 10), GlassUi.dp(this, 6),
                GlassUi.dp(this, 10), GlassUi.dp(this, 6));
        selBar.setBackground(GlassUi.card(this, 0x33134E4E, 0x662DD4BF, 14));

        selStatus = new TextView(this);
        selStatus.setText("已选 0 项");
        selStatus.setTextColor(GlassUi.ACCENT_CYAN);
        selStatus.setTextSize(12);
        selBar.addView(selStatus);
        selBar.addView(space());

        selBar.addView(GlassUi.chip(this, "分享", true, GlassUi.ACCENT_CYAN, v -> {
            ArrayList<String> sel = requireSelected();
            if (sel != null) {
                ShareHelper.shareMultiple(this, sel, null);
            }
        }));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "复制", false, 0, v -> clipSelected(false)));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "剪切", false, 0, v -> clipSelected(true)));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "删除", true, GlassUi.ACCENT_RED,
                v -> deleteSelected()));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "重命名", false, 0, v -> renameSelected()));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "属性", false, 0, v -> showPropertiesSelected()));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "压缩", true, GlassUi.ACCENT_AMBER, v -> {
            ArrayList<String> sel = requireSelected();
            if (sel != null) {
                ArchiveOps.compressSelected(this, sel, currentPath, () -> {
                    exitSelectionMode(false);
                    load(currentPath);
                });
            }
        }));
        selBar.addView(spaceSmall());
        selBar.addView(GlassUi.chip(this, "取消", false, 0, v -> exitSelectionMode(true)));

        selHsv.addView(selBar);
        LinearLayout.LayoutParams selLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, -2);
        selLp.topMargin = GlassUi.dp(this, 4);
        selLp.bottomMargin = GlassUi.dp(this, 4);
        root.addView(selHsv, selLp);

        LinearLayout listCard = new LinearLayout(this);
        listCard.setOrientation(LinearLayout.VERTICAL);
        listCard.setBackground(GlassUi.terminalCard(this));
        listCard.setPadding(GlassUi.dp(this, 6), GlassUi.dp(this, 6),
                GlassUi.dp(this, 6), GlassUi.dp(this, 6));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setBackgroundColor(Color.TRANSPARENT);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            Shell.Entry e = entries.get(position);
            String full = FileOps.joinPath(currentPath, e.name);
            if (selectionMode) {
                toggleSelected(full);
            } else if (e.isDir) {
                load(full);
            } else if (full.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                ApkInstaller.askInstall(this, full, () -> load(currentPath));
            } else {
                showFileMenu(full, e.name);
            }
        });

        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Shell.Entry e = entries.get(position);
            String full = FileOps.joinPath(currentPath, e.name);
            selectionMode = true;
            toggleSelected(full);
            return true;
        });

        listCard.addView(listView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        listLp.topMargin = GlassUi.dp(this, 6);
        root.addView(listCard, listLp);

        statusView = new TextView(this);
        statusView.setTextColor(GlassUi.TEXT_SECONDARY);
        statusView.setTextSize(11);
        statusView.setPadding(GlassUi.dp(this, 4), GlassUi.dp(this, 8),
                GlassUi.dp(this, 4), 0);
        root.addView(statusView);

        rootFrame.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootFrame);

        String start = getIntent().getStringExtra(EXTRA_START);
        if (start == null || start.isEmpty()) {
            if (locatePath != null) start = FileOps.dirname(locatePath);
            else start = "/sdcard";
        }
        load(start);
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

    private void load(final String path) {
        currentPath = path;
        pathView.setText(path);
        selectionMode = false;
        selectedPaths.clear();

        if (locatePath != null && !FileOps.dirname(locatePath).equals(path)) {
            locatePath = null;
        }

        statusView.setText("加载中...");

        new Thread(() -> {
            final List<Shell.Entry> list = Shell.listDir(path);
            runOnUiThread(() -> {
                entries.clear();
                entries.addAll(list);
                refreshDisplay();

                if (locatePath != null) {
                    int idx = findIndexByFullPath(locatePath);
                    if (idx >= 0) {
                        listView.setSelection(idx);
                        statusView.setText("已定位: " + locatePath);
                    } else {
                        statusView.setText("当前: " + currentPath + "  ·  共 " + entries.size() + " 项");
                    }
                } else {
                    statusView.setText("当前: " + currentPath + "  ·  共 " + entries.size() + " 项");
                }
            });
        }, "fm-load").start();
    }

    private int findIndexByFullPath(String fullPath) {
        for (int i = 0; i < entries.size(); i++) {
            String full = FileOps.joinPath(currentPath, entries.get(i).name);
            if (full.equals(fullPath)) return i;
        }
        return -1;
    }

    private void refreshDisplay() {
        adapter = new RowAdapter(this, entries, selectedPaths, currentPath,
                selectionMode, locatePath);
        listView.setAdapter(adapter);
        selBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        selStatus.setText("已选 " + selectedPaths.size() + " 项");
        multiChip.setText(selectionMode ? "退出多选" : "多选");
        if (CLIP_PATHS.isEmpty()) {
            pasteChip.setText("粘贴(空)");
        } else {
            pasteChip.setText(CLIP_CUT ? "粘贴(剪切)" : "粘贴(复制)");
        }
    }

    private void toggleSelectionMode() {
        selectionMode = !selectionMode;
        if (!selectionMode) selectedPaths.clear();
        refreshDisplay();
    }

    private void exitSelectionMode(boolean refresh) {
        selectionMode = false;
        selectedPaths.clear();
        if (refresh) refreshDisplay();
    }

    private void toggleSelected(String full) {
        if (selectedPaths.contains(full)) selectedPaths.remove(full);
        else selectedPaths.add(full);
        refreshDisplay();
    }

    private void selectAll() {
        selectionMode = true;
        selectedPaths.clear();
        for (Shell.Entry e : entries) {
            selectedPaths.add(FileOps.joinPath(currentPath, e.name));
        }
        refreshDisplay();
    }

    private void goUp() {
        if (currentPath == null || currentPath.equals("/")) return;
        load(FileOps.dirname(currentPath));
    }

    private void showFileMenu(final String full, String name) {
        final String[] items = {
                "设为启动脚本并返回",
                "查看 / 编辑文本",
                "分享文件",
                "复制路径",
                "重命名",
                "复制",
                "剪切 / 移动",
                "删除",
                "修改权限 chmod",
                "属性",
                "压缩包：查看 / 解压",
                "安装 APK（Root）",
                "用系统安装器打开 APK"
        };
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(name);
        b.setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    returnScript(full);
                    break;
                case 1:
                    showTextEditor(full);
                    break;
                case 2:
                    ShareHelper.shareSingle(this, full, null);
                    break;
                case 3:
                    copyPathToClipboard(full);
                    break;
                case 4:
                    showRenameDialog(full);
                    break;
                case 5:
                    CLIP_PATHS.clear();
                    CLIP_PATHS.add(full);
                    CLIP_CUT = false;
                    refreshDisplay();
                    Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
                    break;
                case 6:
                    CLIP_PATHS.clear();
                    CLIP_PATHS.add(full);
                    CLIP_CUT = true;
                    refreshDisplay();
                    Toast.makeText(this, "已剪切，去目标目录点粘贴", Toast.LENGTH_SHORT).show();
                    break;
                case 7: {
                    ArrayList<String> one = new ArrayList<>();
                    one.add(full);
                    confirmDelete(one);
                    break;
                }
                case 8:
                    showChmodDialog(full);
                    break;
                case 9: {
                    ArrayList<String> one = new ArrayList<>();
                    one.add(full);
                    showProperties(one);
                    break;
                }
                case 10:
                    ArchiveOps.showArchiveMenu(this, full, () -> load(currentPath));
                    break;
                case 11:
                    ApkInstaller.installWithRoot(this, full, () -> load(currentPath));
                    break;
                case 12:
                    ApkInstaller.installWithSystem(this, full);
                    break;
            }
        });
        GlassUi.showDialog(b);
    }

    private void copyPathToClipboard(String full) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("path", full));
            Toast.makeText(this, "路径已复制", Toast.LENGTH_SHORT).show();
        }
    }

    private void returnScript(String full) {
        Intent data = new Intent();
        data.putExtra(RESULT_PATH, full);
        data.putExtra(RESULT_RUN, true);
        setResult(RESULT_OK, data);
        finish();
    }

    private ArrayList<String> requireSelected() {
        if (selectedPaths.isEmpty()) {
            Toast.makeText(this, "请先长按或开启多选选择文件", Toast.LENGTH_SHORT).show();
            return null;
        }
        return new ArrayList<>(selectedPaths);
    }

    private void clipSelected(boolean cut) {
        ArrayList<String> sel = requireSelected();
        if (sel == null) return;
        CLIP_PATHS.clear();
        CLIP_PATHS.addAll(sel);
        CLIP_CUT = cut;
        exitSelectionMode(true);
        Toast.makeText(this, cut ? "已剪切 " + sel.size() + " 项" : "已复制 " + sel.size() + " 项",
                Toast.LENGTH_SHORT).show();
    }

    private void deleteSelected() {
        ArrayList<String> sel = requireSelected();
        if (sel == null) return;
        confirmDelete(sel);
    }

    private void confirmDelete(final ArrayList<String> paths) {
        StringBuilder sb = new StringBuilder();
        sb.append("将删除以下 ").append(paths.size()).append(" 项：\n");
        int limit = Math.min(paths.size(), 8);
        for (int i = 0; i < limit; i++) sb.append(paths.get(i)).append("\n");
        if (paths.size() > limit) sb.append("...\n");
        sb.append("\n目录会递归删除，不可恢复，确定继续？");

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("删除确认");
        b.setMessage(sb.toString());
        b.setPositiveButton("删除", (d, w) -> new Thread(() -> {
            for (String p : paths) FileOps.runSu("rm -rf " + FileOps.q(p));
            runOnUiThread(() -> {
                exitSelectionMode(false);
                Toast.makeText(this, "已删除 " + paths.size() + " 项", Toast.LENGTH_SHORT).show();
                load(currentPath);
            });
        }, "fm-delete").start());
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void renameSelected() {
        ArrayList<String> sel = requireSelected();
        if (sel == null) return;
        if (sel.size() != 1) {
            Toast.makeText(this, "重命名仅支持单选一项", Toast.LENGTH_SHORT).show();
            return;
        }
        showRenameDialog(sel.get(0));
    }

    private void showRenameDialog(final String full) {
        final String parent = FileOps.dirname(full);
        final String oldName = FileOps.basename(full);

        final EditText input = GlassUi.input(this, "新名称", false);
        input.setText(oldName);
        input.setSelection(input.getText().length());

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("重命名");
        b.setView(wrapDialogView(input));
        b.setPositiveButton("确定", (d, w) -> {
            String newName = input.getText().toString().trim();
            if (newName.isEmpty() || newName.contains("/") || newName.equals(".") || newName.equals("..")) {
                Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                return;
            }
            if (newName.equals(oldName)) return;
            final String dst = FileOps.joinPath(parent, newName);

            new Thread(() -> {
                if (Shell.existsAsRoot(dst)) {
                    runOnUiThread(() -> confirmOverwriteRename(full, dst));
                } else {
                    FileOps.SuResult r = FileOps.runSu(
                            "mv -f " + FileOps.q(full) + " " + FileOps.q(dst));
                    runOnUiThread(() -> {
                        if (r.code != 0) {
                            Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                        }
                        exitSelectionMode(false);
                        load(parent);
                    });
                }
            }, "fm-rename-check").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void confirmOverwriteRename(final String src, final String dst) {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("目标已存在");
        b.setMessage(dst + "\n\n是否覆盖？");
        b.setPositiveButton("覆盖", (d, w) -> {
            final String parent = FileOps.dirname(src);
            new Thread(() -> {
                FileOps.runSu("rm -rf " + FileOps.q(dst));
                FileOps.SuResult r = FileOps.runSu(
                        "mv -f " + FileOps.q(src) + " " + FileOps.q(dst));
                runOnUiThread(() -> {
                    if (r.code != 0) {
                        Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                    }
                    exitSelectionMode(false);
                    load(parent);
                });
            }, "fm-rename-over").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showNewDialog() {
        String[] items = {"新建文件夹", "新建空文件"};
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("新建");
        b.setItems(items, (dialog, which) -> {
            if (which == 0) showCreateDialog(true);
            else showCreateDialog(false);
        });
        GlassUi.showDialog(b);
    }

    private void showCreateDialog(final boolean isDir) {
        final EditText input = GlassUi.input(this, isDir ? "文件夹名" : "文件名，如 test.sh", false);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(isDir ? "新建文件夹" : "新建文件");
        b.setView(wrapDialogView(input));
        b.setPositiveButton("创建", (d, w) -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || name.contains("/")) {
                Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                return;
            }
            final String full = FileOps.joinPath(currentPath, name);
            new Thread(() -> {
                FileOps.SuResult r;
                if (isDir) r = FileOps.runSu("mkdir -p " + FileOps.q(full));
                else r = FileOps.runSu("echo -n '' > " + FileOps.q(full));
                runOnUiThread(() -> {
                    Toast.makeText(this, r.code == 0 ? "已创建" : "创建失败",
                            Toast.LENGTH_SHORT).show();
                    load(currentPath);
                });
            }, "fm-create").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void pasteClipboard() {
        if (CLIP_PATHS.isEmpty()) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            return;
        }
        final ArrayList<String> srcs = new ArrayList<>(CLIP_PATHS);
        final String destDir = currentPath;
        final boolean cut = CLIP_CUT;

        new Thread(() -> {
            final ArrayList<String> conflicts = new ArrayList<>();
            final ArrayList<String> invalid = new ArrayList<>();
            final ArrayList<String[]> tasks = new ArrayList<>();

            for (String src : srcs) {
                String name = FileOps.basename(src);
                String dst = FileOps.joinPath(destDir, name);

                if (src.equals(dst)) {
                    invalid.add(src + " (目标与源相同)");
                    continue;
                }
                if (FileOps.isSelfOrSubdir(destDir, src)) {
                    invalid.add(src + " (不能粘贴到自身或其子目录)");
                    continue;
                }
                if (!Shell.existsAsRoot(src)) {
                    invalid.add(src + " (源文件不存在)");
                    continue;
                }
                if (Shell.existsAsRoot(dst)) conflicts.add(dst);
                tasks.add(new String[]{src, dst});
            }

            runOnUiThread(() -> {
                if (tasks.isEmpty()) {
                    Toast.makeText(this, "没有可粘贴的项目\n" + FileOps.joinLines(invalid),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (!conflicts.isEmpty()) {
                    AlertDialog.Builder b = new AlertDialog.Builder(this);
                    b.setTitle("目标已存在");
                    b.setMessage("以下目标已存在：\n" + FileOps.joinLines(conflicts) + "\n是否覆盖？");
                    b.setPositiveButton("覆盖", (d, w) ->
                            executePaste(tasks, true, cut, invalid));
                    b.setNegativeButton("取消", null);
                    GlassUi.showDialog(b);
                } else {
                    executePaste(tasks, false, cut, invalid);
                }
            });
        }, "fm-paste-check").start();
    }

    private void executePaste(final ArrayList<String[]> tasks, final boolean overwrite,
                              final boolean cut, final ArrayList<String> invalid) {
        new Thread(() -> {
            int ok = 0;
            int fail = 0;
            for (String[] t : tasks) {
                String src = t[0];
                String dst = t[1];
                if (overwrite) FileOps.runSu("rm -rf " + FileOps.q(dst));
                FileOps.SuResult r;
                if (cut) {
                    r = FileOps.runSu("mv -f " + FileOps.q(src) + " " + FileOps.q(dst));
                } else {
                    r = FileOps.runSu("cp -a " + FileOps.q(src) + " " + FileOps.q(dst)
                            + " 2>/dev/null || cp -rf " + FileOps.q(src) + " " + FileOps.q(dst));
                }
                if (r.code == 0) ok++;
                else fail++;
            }
            if (cut && fail == 0) CLIP_PATHS.clear();

            final int okFinal = ok;
            final int failFinal = fail;
            runOnUiThread(() -> {
                refreshDisplay();
                Toast.makeText(this,
                        "完成: 成功 " + okFinal + " 项, 失败 " + failFinal + " 项"
                                + (invalid.isEmpty() ? "" : ", 跳过 " + invalid.size() + " 项"),
                        Toast.LENGTH_LONG).show();
                exitSelectionMode(false);
                load(currentPath);
            });
        }, "fm-paste").start();
    }

    private void showChmodDialog(final String full) {
        final EditText input = GlassUi.input(this, "例如 755 / 644 / 777", true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("修改权限 chmod");
        b.setMessage(full);
        b.setView(wrapDialogView(input));
        b.setPositiveButton("应用", (d, w) -> {
            String mode = input.getText().toString().trim();
            if (!mode.matches("[0-7]{3,4}")) {
                Toast.makeText(this, "权限格式应为 3~4 位八进制数字", Toast.LENGTH_SHORT).show();
                return;
            }
            new Thread(() -> {
                FileOps.SuResult r = FileOps.runSu(
                        "chmod " + mode + " " + FileOps.q(full));
                runOnUiThread(() -> {
                    Toast.makeText(this, r.code == 0 ? "权限已修改" : "修改失败",
                            Toast.LENGTH_SHORT).show();
                    load(currentPath);
                });
            }, "fm-chmod").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showPropertiesSelected() {
        ArrayList<String> sel = requireSelected();
        if (sel == null) return;
        showProperties(sel);
    }

    private void showProperties(final ArrayList<String> paths) {
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(paths.size(), 10);
            for (int i = 0; i < limit; i++) {
                String p = paths.get(i);
                sb.append("路径: ").append(p).append("\n");
                FileOps.SuResult ls = FileOps.runSu("ls -ld " + FileOps.q(p) + " 2>&1");
                sb.append(ls.text().trim()).append("\n");
                FileOps.SuResult stat = FileOps.runSu("stat " + FileOps.q(p) + " 2>/dev/null");
                if (stat.code == 0 && stat.text().trim().length() > 0) {
                    sb.append(stat.text().trim()).append("\n");
                }
                sb.append("----------------\n");
            }
            if (paths.size() > limit) {
                sb.append("... 仅显示前 ").append(limit).append(" 项\n");
            }
            final String msg = sb.toString();
            runOnUiThread(() -> {
                AlertDialog.Builder b = new AlertDialog.Builder(this);
                b.setTitle("属性");
                b.setMessage(msg);
                b.setPositiveButton("关闭", null);
                GlassUi.showDialog(b);
            });
        }, "fm-prop").start();
    }

    private void showTextEditor(final String path) {
        Toast.makeText(this, "读取中...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            long size = -1;
            FileOps.SuResult stat = FileOps.runSu("stat -c %s " + FileOps.q(path) + " 2>/dev/null");
            if (stat.code == 0) {
                try {
                    size = Long.parseLong(stat.text().trim());
                } catch (Exception ignored) {
                }
            }
            if (size > 1024L * 1024L) {
                final long finalSize = size;
                runOnUiThread(() -> {
                    AlertDialog.Builder b = new AlertDialog.Builder(this);
                    b.setTitle("文件过大");
                    b.setMessage("该文件大小约 " + finalSize + " 字节，超过 1MB，不适合直接文本编辑。");
                    b.setPositiveButton("知道了", null);
                    GlassUi.showDialog(b);
                });
                return;
            }

            FileOps.SuResult res = FileOps.runSu("cat " + FileOps.q(path));
            if (res.code != 0) {
                runOnUiThread(() -> Toast.makeText(this,
                        "读取失败: " + res.text().trim(), Toast.LENGTH_LONG).show());
                return;
            }

            boolean binary = false;
            int checkLen = Math.min(res.data.length, 8192);
            for (int i = 0; i < checkLen; i++) {
                if (res.data[i] == 0) {
                    binary = true;
                    break;
                }
            }
            if (binary) {
                final int len = res.data.length;
                runOnUiThread(() -> {
                    AlertDialog.Builder b = new AlertDialog.Builder(this);
                    b.setTitle("二进制文件");
                    b.setMessage("该文件包含二进制内容（读取到 " + len + " 字节），无法作为文本编辑。");
                    b.setPositiveButton("知道了", null);
                    GlassUi.showDialog(b);
                });
                return;
            }

            final String content = new String(res.data, java.nio.charset.StandardCharsets.UTF_8);
            runOnUiThread(() -> showEditorDialog(path, content));
        }, "fm-read").start();
    }

    private void showEditorDialog(final String path, String content) {
        final EditText edit = new EditText(this);
        edit.setTypeface(Typeface.MONOSPACE);
        edit.setTextSize(13);
        edit.setTextColor(GlassUi.TEXT_PRIMARY);
        edit.setHintTextColor(0xFF64748B);
        edit.setPadding(GlassUi.dp(this, 10), GlassUi.dp(this, 10),
                GlassUi.dp(this, 10), GlassUi.dp(this, 10));
        edit.setBackground(GlassUi.rounded(0x1AFFFFFF, 0x38FFFFFF,
                GlassUi.dp(this, 1), GlassUi.dp(this, 14)));
        edit.setHorizontallyScrolling(true);
        edit.setVerticalScrollBarEnabled(true);
        edit.setMovementMethod(new ScrollingMovementMethod());
        edit.setText(content);
        edit.setMinLines(12);
        edit.setMaxLines(16);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("编辑: " + FileOps.basename(path));
        b.setView(wrapDialogView(edit));
        b.setPositiveButton("保存", (d, w) -> {
            final String newContent = edit.getText().toString();
            new Thread(() -> {
                boolean ok = FileOps.writeText(path, newContent);
                runOnUiThread(() -> Toast.makeText(this,
                        ok ? "已保存" : "保存失败", Toast.LENGTH_SHORT).show());
            }, "fm-save").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private LinearLayout wrapDialogView(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(GlassUi.dp(this, 20), GlassUi.dp(this, 8),
                GlassUi.dp(this, 20), GlassUi.dp(this, 8));
        box.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    @Override
    public void onBackPressed() {
        if (selectionMode) {
            exitSelectionMode(true);
            return;
        }
        if (currentPath != null && !currentPath.equals("/")) {
            goUp();
            return;
        }
        super.onBackPressed();
    }
}
