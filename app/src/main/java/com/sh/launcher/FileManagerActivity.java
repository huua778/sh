package com.sh.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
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

    private static final String PREF_QUICK = "fm_quick_paths";
    private static final ArrayList<String> CLIP_PATHS = new ArrayList<>();
    private static boolean CLIP_CUT = false;

    private Pane leftPane;
    private Pane rightPane;
    private ArrayList<QuickPath> quickPaths = new ArrayList<>();

    static class QuickPath {
        String name;
        String path;

        QuickPath(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }

    class Pane {
        LinearLayout container;
        EditText pathView;
        LinearLayout quickRow;
        ListView listView;
        TextView statusView;
        HorizontalScrollView selHsv;
        LinearLayout selBar;
        TextView selStatus;
        RowAdapter adapter;

        final List<Shell.Entry> entries = new ArrayList<>();
        final Set<String> selectedPaths = new HashSet<>();

        String currentPath = "/sdcard";
        String locatePath = null;
        boolean selectionMode = false;

        Pane other() {
            return this == leftPane ? rightPane : leftPane;
        }

        void goUp() {
            if (currentPath == null || "/".equals(currentPath)) return;
            load(FileOps.dirname(currentPath));
        }

        void jumpFromInput() {
            String p = pathView.getText().toString().trim();
            if (p.isEmpty()) return;
            if (!p.startsWith("/")) p = "/" + p;
            load(p);
        }

        void load(final String path) {
            if (path == null) return;
            currentPath = path;
            if (pathView != null) pathView.setText(path);
            selectionMode = false;
            selectedPaths.clear();
            if (locatePath != null && !FileOps.dirname(locatePath).equals(path)) {
                locatePath = null;
            }
            if (statusView != null) statusView.setText("加载中...");

            final Pane self = this;
            new Thread(() -> {
                final List<Shell.Entry> list = Shell.listDir(path);
                FileManagerActivity.this.runOnUiThread(() -> {
                    if (!path.equals(self.currentPath)) return;
                    self.entries.clear();
                    self.entries.addAll(list);
                    refreshPane(self);
                    if (self.locatePath != null) {
                        int idx = findIndex(self, self.locatePath);
                        if (idx >= 0) {
                            self.listView.setSelection(idx);
                            self.statusView.setText("已定位: " + self.locatePath);
                        } else {
                            self.statusView.setText("当前: " + self.currentPath
                                    + " · " + self.entries.size() + " 项");
                        }
                    } else {
                        self.statusView.setText("当前: " + self.currentPath
                                + " · " + self.entries.size() + " 项");
                    }
                });
            }, "fm-load").start();
        }

        void toggleSelected(String full) {
            if (selectedPaths.contains(full)) selectedPaths.remove(full);
            else selectedPaths.add(full);
            refreshPane(this);
        }

        void exitSelection() {
            selectionMode = false;
            selectedPaths.clear();
            refreshPane(this);
        }
    }

    class RowAdapter extends BaseAdapter {
        final Pane pane;

        RowAdapter(Pane pane) {
            this.pane = pane;
        }

        @Override
        public int getCount() {
            return pane.entries.size();
        }

        @Override
        public Object getItem(int position) {
            return pane.entries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = new LinearLayout(FileManagerActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(5), dp(6), dp(5), dp(6));

            Shell.Entry e = pane.entries.get(position);
            String full = FileOps.joinPath(pane.currentPath, e.name);
            boolean isSel = pane.selectionMode && pane.selectedPaths.contains(full);
            boolean isHighlight = !pane.selectionMode && pane.locatePath != null
                    && pane.locatePath.equals(full);

            if (isSel) {
                row.setBackground(GlassUi.rounded(0x3338BDF8, 0x8838BDF8, dp(1), dp(10)));
            } else if (isHighlight) {
                row.setBackground(GlassUi.rounded(0x3338BDF8, 0xCC38BDF8, dp(1), dp(10)));
            } else {
                row.setBackground(GlassUi.rounded(0x0DFFFFFF, 0x1FFFFFFF, dp(1), dp(10)));
            }

            TextView badge = new TextView(FileManagerActivity.this);
            badge.setText(e.isDir ? "D" : "F");
            badge.setTextSize(8);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(4), dp(2), dp(4), dp(2));
            if (e.isDir) {
                badge.setTextColor(GlassUi.ACCENT_CYAN);
                badge.setBackground(GlassUi.rounded(0x2638BDF8, 0x6638BDF8, dp(1), dp(5)));
            } else {
                badge.setTextColor(GlassUi.ACCENT_PURPLE);
                badge.setBackground(GlassUi.rounded(0x26A78BFA, 0x66A78BFA, dp(1), dp(5)));
            }
            row.addView(badge);
            addSpacer(row, 6);

            TextView name = new TextView(FileManagerActivity.this);
            name.setText(e.name);
            name.setTextColor(GlassUi.TEXT_PRIMARY);
            name.setTextSize(12);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(name);

            if (pane.selectionMode) {
                TextView check = new TextView(FileManagerActivity.this);
                check.setText(isSel ? "✓" : "○");
                check.setTextSize(13);
                check.setTextColor(isSel ? GlassUi.ACCENT_CYAN : GlassUi.TEXT_SECONDARY);
                row.addView(check);
            }
            return row;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);
        GlassUi.applyWindowColors(this);

        loadQuickPaths();

        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.addView(GlassUi.ambientBackground(this),
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(10), dp(8), dp(8));

        LinearLayout panesRow = new LinearLayout(this);
        panesRow.setOrientation(LinearLayout.HORIZONTAL);

        leftPane = new Pane();
        rightPane = new Pane();
        initPane(leftPane);
        initPane(rightPane);

        panesRow.addView(leftPane.container,
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        View divider = new View(this);
        divider.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                dp(2), LinearLayout.LayoutParams.MATCH_PARENT);
        dlp.setMargins(dp(3), dp(4), dp(3), dp(4));
        panesRow.addView(divider, dlp);

        panesRow.addView(rightPane.container,
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        root.addView(panesRow,
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        rootFrame.addView(root,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootFrame);

        String start = getIntent().getStringExtra(EXTRA_START);
        String locate = getIntent().getStringExtra(EXTRA_LOCATE);

        if (locate != null && !locate.isEmpty()) {
            leftPane.locatePath = locate;
            leftPane.load(FileOps.dirname(locate));
            String rightStart = (start != null && !start.isEmpty()) ? start : "/sdcard";
            rightPane.load(rightStart);
        } else {
            String leftStart = (start != null && !start.isEmpty()) ? start : "/sdcard";
            leftPane.load(leftStart);
            rightPane.load("/sdcard/Download");
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("launcher_cfg", MODE_PRIVATE);
    }

    private void loadQuickPaths() {
        String raw = prefs().getString(PREF_QUICK, null);
        quickPaths.clear();

        if (raw == null) {
            quickPaths.add(new QuickPath("Sdcard", "/sdcard"));
            quickPaths.add(new QuickPath("Download", "/sdcard/Download"));
            quickPaths.add(new QuickPath("adb", "/data/adb"));
            quickPaths.add(new QuickPath("根目录", "/"));
            saveQuickPaths();
            return;
        }

        if (raw.trim().isEmpty()) return;

        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            if (line.trim().isEmpty()) continue;
            int idx = line.indexOf('|');
            if (idx >= 0) {
                String name = line.substring(0, idx).trim();
                String path = line.substring(idx + 1).trim();
                if (!path.isEmpty()) {
                    if (name.isEmpty()) name = autoNameForPath(path);
                    quickPaths.add(new QuickPath(name, path));
                }
            } else {
                String path = line.trim();
                if (!path.isEmpty()) {
                    quickPaths.add(new QuickPath(autoNameForPath(path), path));
                }
            }
        }
    }

    private void saveQuickPaths() {
        StringBuilder sb = new StringBuilder();
        for (QuickPath qp : quickPaths) {
            String name = qp.name == null ? "" : qp.name.replace("|", "_")
                    .replace("\n", " ").replace("\r", " ");
            String path = qp.path == null ? "" : qp.path.replace("\n", " ")
                    .replace("\r", " ");
            if (path.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(name).append('|').append(path);
        }
        prefs().edit().putString(PREF_QUICK, sb.toString()).apply();
    }

    private String autoNameForPath(String path) {
        if (path == null) return "";
        String p = path.trim();
        if (p.equals("/")) return "根目录";
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        int idx = p.lastIndexOf('/');
        String base = idx >= 0 ? p.substring(idx + 1) : p;
        return base.isEmpty() ? p : base;
    }

    private void rebuildAllQuickRows() {
        rebuildQuickRow(leftPane);
        rebuildQuickRow(rightPane);
    }

    private void rebuildQuickRow(final Pane pane) {
        if (pane == null || pane.quickRow == null) return;
        pane.quickRow.removeAllViews();

        for (int i = 0; i < quickPaths.size(); i++) {
            final int index = i;
            final QuickPath qp = quickPaths.get(i);
            String label = (qp.name == null || qp.name.isEmpty())
                    ? autoNameForPath(qp.path) : qp.name;

            TextView chip = smallChip(label, false, 0, v -> pane.load(qp.path));
            chip.setOnLongClickListener(v -> {
                showQuickPathItemMenu(index);
                return true;
            });
            pane.quickRow.addView(chip);
            addSpacer(pane.quickRow, 4);
        }

        TextView addChip = smallChip("＋", true, GlassUi.ACCENT_CYAN,
                v -> showQuickPathManager(pane));
        pane.quickRow.addView(addChip);
    }

    private void showQuickPathManager(final Pane pane) {
        final ArrayList<String> labels = new ArrayList<>();
        for (int i = 0; i < quickPaths.size(); i++) {
            QuickPath qp = quickPaths.get(i);
            labels.add((i + 1) + ". " + qp.name + "  →  " + qp.path);
        }
        labels.add("＋ 添加快捷路径");
        labels.add("恢复默认快捷路径");

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("快捷路径管理");
        b.setItems(labels.toArray(new String[0]), (dialog, which) -> {
            if (which < quickPaths.size()) {
                showQuickPathItemMenu(which);
            } else if (which == quickPaths.size()) {
                showQuickPathEditDialog(-1, pane);
            } else {
                confirmRestoreDefaultQuickPaths();
            }
        });
        b.setNegativeButton("关闭", null);
        GlassUi.showDialog(b);
    }

    private void showQuickPathItemMenu(final int index) {
        if (index < 0 || index >= quickPaths.size()) return;
        final QuickPath qp = quickPaths.get(index);

        final String[] items = {
                "立即跳转到此路径",
                "编辑",
                "删除",
                "上移",
                "下移"
        };

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(qp.name + " → " + qp.path);
        b.setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    if (leftPane != null) leftPane.load(qp.path);
                    break;
                case 1:
                    showQuickPathEditDialog(index, leftPane);
                    break;
                case 2:
                    quickPaths.remove(index);
                    saveQuickPaths();
                    rebuildAllQuickRows();
                    Toast.makeText(this, "已删除快捷路径", Toast.LENGTH_SHORT).show();
                    break;
                case 3:
                    if (index > 0) {
                        QuickPath tmp = quickPaths.get(index - 1);
                        quickPaths.set(index - 1, qp);
                        quickPaths.set(index, tmp);
                        saveQuickPaths();
                        rebuildAllQuickRows();
                    }
                    break;
                case 4:
                    if (index < quickPaths.size() - 1) {
                        QuickPath tmp = quickPaths.get(index + 1);
                        quickPaths.set(index + 1, qp);
                        quickPaths.set(index, tmp);
                        saveQuickPaths();
                        rebuildAllQuickRows();
                    }
                    break;
            }
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showQuickPathEditDialog(final int editIndex, final Pane contextPane) {
        final boolean isEdit = editIndex >= 0 && editIndex < quickPaths.size();

        final EditText nameInput = GlassUi.input(this, "显示名称（可选）", false);
        final EditText pathInput = GlassUi.input(this, "绝对路径，如 /sdcard/Download", true);

        if (isEdit) {
            QuickPath qp = quickPaths.get(editIndex);
            nameInput.setText(qp.name);
            pathInput.setText(qp.path);
        } else if (contextPane != null) {
            pathInput.setText(contextPane.currentPath);
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        TextView nameLabel = new TextView(this);
        nameLabel.setText("名称");
        nameLabel.setTextColor(GlassUi.TEXT_SECONDARY);
        nameLabel.setTextSize(11);
        box.addView(nameLabel);
        box.addView(nameInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addVerticalSpace(box, 10);

        TextView pathLabel = new TextView(this);
        pathLabel.setText("路径");
        pathLabel.setTextColor(GlassUi.TEXT_SECONDARY);
        pathLabel.setTextSize(11);
        box.addView(pathLabel);
        box.addView(pathInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(isEdit ? "编辑快捷路径" : "添加快捷路径");
        b.setView(box);
        b.setPositiveButton("保存", (d, w) -> {
            String path = pathInput.getText().toString().trim();
            String name = nameInput.getText().toString().trim();

            if (path.isEmpty()) {
                Toast.makeText(this, "路径不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!path.startsWith("/")) path = "/" + path;
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            if (name.isEmpty()) name = autoNameForPath(path);
            if (name.contains("|") || name.contains("\n")) {
                Toast.makeText(this, "名称不能包含 | 或换行", Toast.LENGTH_SHORT).show();
                return;
            }

            if (isEdit) {
                QuickPath qp = quickPaths.get(editIndex);
                qp.name = name;
                qp.path = path;
            } else {
                quickPaths.add(new QuickPath(name, path));
            }
            saveQuickPaths();
            rebuildAllQuickRows();
            Toast.makeText(this, "快捷路径已保存", Toast.LENGTH_SHORT).show();
        });
        if (isEdit) {
            b.setNeutralButton("删除", (d, w) -> {
                quickPaths.remove(editIndex);
                saveQuickPaths();
                rebuildAllQuickRows();
                Toast.makeText(this, "已删除快捷路径", Toast.LENGTH_SHORT).show();
            });
        }
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void confirmRestoreDefaultQuickPaths() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("恢复默认快捷路径");
        b.setMessage("将把快捷路径恢复为：\n\nSdcard → /sdcard\nDownload → /sdcard/Download\nadb → /data/adb\n根目录 → /\n\n确定继续？");
        b.setPositiveButton("恢复", (d, w) -> {
            quickPaths.clear();
            quickPaths.add(new QuickPath("Sdcard", "/sdcard"));
            quickPaths.add(new QuickPath("Download", "/sdcard/Download"));
            quickPaths.add(new QuickPath("adb", "/data/adb"));
            quickPaths.add(new QuickPath("根目录", "/"));
            saveQuickPaths();
            rebuildAllQuickRows();
            Toast.makeText(this, "已恢复默认快捷路径", Toast.LENGTH_SHORT).show();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void initPane(final Pane pane) {
        pane.container = new LinearLayout(this);
        pane.container.setOrientation(LinearLayout.VERTICAL);
        pane.container.setPadding(dp(5), dp(5), dp(5), dp(5));
        pane.container.setBackground(GlassUi.card(this, 0x12FFFFFF, 0x2AFFFFFF, 14));

        LinearLayout pathRow = new LinearLayout(this);
        pathRow.setOrientation(LinearLayout.HORIZONTAL);
        pathRow.setGravity(Gravity.CENTER_VERTICAL);

        pathRow.addView(smallChip("↑", false, 0, v -> pane.goUp()));
        addSpacer(pathRow, 3);

        pane.pathView = GlassUi.input(this, "/sdcard", true);
        pane.pathView.setTextSize(10);
        pane.pathView.setPadding(dp(5), dp(4), dp(5), dp(4));
        pane.pathView.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        pane.pathView.setImeOptions(EditorInfo.IME_ACTION_GO);
        pane.pathView.setOnEditorActionListener((v, actionId, event) -> {
            pane.jumpFromInput();
            return true;
        });
        pathRow.addView(pane.pathView);

        addSpacer(pathRow, 3);
        pathRow.addView(smallChip("跳", true, GlassUi.ACCENT_CYAN, v -> pane.jumpFromInput()));
        addSpacer(pathRow, 3);
        pathRow.addView(smallChip("⋮", false, 0, v -> showPaneActions(pane)));

        pane.container.addView(pathRow);

        HorizontalScrollView quickHsv = new HorizontalScrollView(this);
        quickHsv.setHorizontalScrollBarEnabled(false);

        pane.quickRow = new LinearLayout(this);
        pane.quickRow.setOrientation(LinearLayout.HORIZONTAL);
        pane.quickRow.setPadding(0, dp(4), 0, dp(2));

        quickHsv.addView(pane.quickRow);
        pane.container.addView(quickHsv);

        rebuildQuickRow(pane);

        pane.listView = new ListView(this);
        pane.listView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        pane.listView.setDividerHeight(dp(4));
        pane.listView.setCacheColorHint(Color.TRANSPARENT);
        pane.listView.setBackgroundColor(Color.TRANSPARENT);
        pane.listView.setPadding(0, 0, 0, 0);
        pane.listView.setClipToPadding(false);

        pane.adapter = new RowAdapter(pane);
        pane.listView.setAdapter(pane.adapter);

        pane.listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= pane.entries.size()) return;
            Shell.Entry e = pane.entries.get(position);
            String full = FileOps.joinPath(pane.currentPath, e.name);
            if (pane.selectionMode) {
                pane.toggleSelected(full);
            } else if (e.isDir) {
                pane.load(full);
            } else if (full.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                ApkInstaller.askInstall(this, full, () -> pane.load(pane.currentPath));
            } else {
                showFileMenu(pane, full, e.name);
            }
        });

        pane.listView.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= pane.entries.size()) return true;
            Shell.Entry e = pane.entries.get(position);
            String full = FileOps.joinPath(pane.currentPath, e.name);
            if (!pane.selectionMode) pane.selectionMode = true;
            pane.toggleSelected(full);
            return true;
        });

        pane.container.addView(pane.listView,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        pane.selHsv = new HorizontalScrollView(this);
        pane.selHsv.setHorizontalScrollBarEnabled(false);
        pane.selHsv.setVisibility(View.GONE);

        pane.selBar = new LinearLayout(this);
        pane.selBar.setOrientation(LinearLayout.HORIZONTAL);
        pane.selBar.setGravity(Gravity.CENTER_VERTICAL);
        pane.selBar.setPadding(dp(4), dp(3), dp(4), dp(3));
        pane.selBar.setBackground(GlassUi.card(this, 0x33134E4E, 0x662DD4BF, 10));

        pane.selStatus = new TextView(this);
        pane.selStatus.setText("已选 0");
        pane.selStatus.setTextColor(GlassUi.ACCENT_CYAN);
        pane.selStatus.setTextSize(10);
        pane.selBar.addView(pane.selStatus);
        addSpacer(pane.selBar, 6);

        addQuickChip(pane.selBar, "分享", true, GlassUi.ACCENT_CYAN, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                ShareHelper.shareMultiple(this, new ArrayList<>(pane.selectedPaths), null);
            }
        });
        addQuickChip(pane.selBar, "复制", false, 0, v -> clipSelected(pane, false));
        addQuickChip(pane.selBar, "剪切", false, 0, v -> clipSelected(pane, true));
        addQuickChip(pane.selBar, "到另栏", true, GlassUi.ACCENT_CYAN, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                copyMoveToOther(pane, new ArrayList<>(pane.selectedPaths), false);
            }
        });
        addQuickChip(pane.selBar, "移另栏", true, GlassUi.ACCENT_AMBER, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                copyMoveToOther(pane, new ArrayList<>(pane.selectedPaths), true);
            }
        });
        addQuickChip(pane.selBar, "删除", true, GlassUi.ACCENT_RED, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                confirmDelete(new ArrayList<>(pane.selectedPaths));
            }
        });
        addQuickChip(pane.selBar, "属性", false, 0, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                showProperties(new ArrayList<>(pane.selectedPaths));
            }
        });
        addQuickChip(pane.selBar, "压缩", true, GlassUi.ACCENT_AMBER, v -> {
            if (!pane.selectedPaths.isEmpty()) {
                ArchiveOps.compressSelected(this, new ArrayList<>(pane.selectedPaths),
                        pane.currentPath, () -> {
                            pane.exitSelection();
                            reloadBoth();
                        });
            }
        });
        addQuickChip(pane.selBar, "取消", false, 0, v -> pane.exitSelection());

        pane.selHsv.addView(pane.selBar);
        pane.container.addView(pane.selHsv,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));

        pane.statusView = new TextView(this);
        pane.statusView.setTextColor(GlassUi.TEXT_SECONDARY);
        pane.statusView.setTextSize(10);
        pane.statusView.setPadding(dp(2), dp(4), dp(2), 0);
        pane.container.addView(pane.statusView);
    }

    private void showPaneActions(final Pane pane) {
        final String[] items = {
                "刷新当前栏",
                "新建文件夹",
                "新建空文件",
                "粘贴到当前栏",
                "管理快捷路径",
                "恢复默认快捷路径"
        };
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("当前栏操作");
        b.setItems(items, (dialog, which) -> {
            switch (which) {
                case 0:
                    pane.load(pane.currentPath);
                    break;
                case 1:
                    showCreateDialog(pane, true);
                    break;
                case 2:
                    showCreateDialog(pane, false);
                    break;
                case 3:
                    pasteToPane(pane);
                    break;
                case 4:
                    showQuickPathManager(pane);
                    break;
                case 5:
                    confirmRestoreDefaultQuickPaths();
                    break;
            }
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void refreshPane(final Pane pane) {
        if (pane.adapter != null) pane.adapter.notifyDataSetChanged();
        if (pane.selHsv != null) {
            pane.selHsv.setVisibility(pane.selectionMode ? View.VISIBLE : View.GONE);
        }
        if (pane.selStatus != null) {
            pane.selStatus.setText("已选 " + pane.selectedPaths.size());
        }
    }

    private int findIndex(Pane pane, String fullPath) {
        for (int i = 0; i < pane.entries.size(); i++) {
            String full = FileOps.joinPath(pane.currentPath, pane.entries.get(i).name);
            if (full.equals(fullPath)) return i;
        }
        return -1;
    }

    private void reloadBoth() {
        if (leftPane != null) {
            leftPane.locatePath = null;
            leftPane.load(leftPane.currentPath);
        }
        if (rightPane != null) {
            rightPane.locatePath = null;
            rightPane.load(rightPane.currentPath);
        }
    }

    private int dp(int v) {
        return GlassUi.dp(this, v);
    }

    private void addSpacer(LinearLayout row, int widthDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), 1));
        row.addView(v);
    }

    private void addVerticalSpace(LinearLayout col, int heightDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        col.addView(v);
    }

    private TextView smallChip(String text, boolean accent, int color, View.OnClickListener l) {
        TextView tv = GlassUi.chip(this, text, accent, color, l);
        tv.setTextSize(10);
        tv.setPadding(dp(5), dp(3), dp(5), dp(3));
        return tv;
    }

    private void addQuickChip(LinearLayout row, String text, boolean accent,
                              int color, View.OnClickListener l) {
        row.addView(smallChip(text, accent, color, l));
        addSpacer(row, 4);
    }

    private ArrayList<String> singleList(String p) {
        ArrayList<String> list = new ArrayList<>();
        list.add(p);
        return list;
    }

    private void showFileMenu(final Pane pane, final String full, final String name) {
        final String[] items = {
                "设为启动脚本并返回",
                "查看 / 编辑文本",
                "分享文件",
                "复制路径",
                "重命名",
                "复制",
                "剪切",
                "复制到另一栏",
                "移动到另一栏",
                "删除",
                "修改权限 chmod",
                "属性",
                "压缩包：查看 / 解压",
                "安装 APK（静默）",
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
                    showRenameDialog(pane, full);
                    break;
                case 5:
                    CLIP_PATHS.clear();
                    CLIP_PATHS.add(full);
                    CLIP_CUT = false;
                    Toast.makeText(this, "已复制，可用另一栏 ⋮ → 粘贴", Toast.LENGTH_SHORT).show();
                    break;
                case 6:
                    CLIP_PATHS.clear();
                    CLIP_PATHS.add(full);
                    CLIP_CUT = true;
                    Toast.makeText(this, "已剪切，可用另一栏 ⋮ → 粘贴", Toast.LENGTH_SHORT).show();
                    break;
                case 7:
                    copyMoveToOther(pane, singleList(full), false);
                    break;
                case 8:
                    copyMoveToOther(pane, singleList(full), true);
                    break;
                case 9:
                    confirmDelete(singleList(full));
                    break;
                case 10:
                    showChmodDialog(full);
                    break;
                case 11:
                    showProperties(singleList(full));
                    break;
                case 12:
                    ArchiveOps.showArchiveMenu(this, full, () -> reloadBoth());
                    break;
                case 13:
                    ApkInstaller.installSilent(this, full, () -> pane.load(pane.currentPath));
                    break;
                case 14:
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

    private void clipSelected(Pane pane, boolean cut) {
        if (pane.selectedPaths.isEmpty()) {
            Toast.makeText(this, "请先选择项目", Toast.LENGTH_SHORT).show();
            return;
        }
        CLIP_PATHS.clear();
        CLIP_PATHS.addAll(pane.selectedPaths);
        CLIP_CUT = cut;
        pane.exitSelection();
        Toast.makeText(this,
                cut ? "已剪切 " + CLIP_PATHS.size() + " 项" : "已复制 " + CLIP_PATHS.size() + " 项",
                Toast.LENGTH_SHORT).show();
    }

    private void copyMoveToOther(final Pane source, final ArrayList<String> paths,
                                 final boolean move) {
        final Pane dest = source.other();
        if (dest == null) return;
        final String destDir = dest.currentPath;

        Toast.makeText(this,
                move ? "准备移动到另一栏..." : "准备复制到另一栏...",
                Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            final ArrayList<String> conflicts = new ArrayList<>();
            final ArrayList<String> invalid = new ArrayList<>();
            final ArrayList<String[]> tasks = new ArrayList<>();

            for (String src : paths) {
                String name = FileOps.basename(src);
                String dst = FileOps.joinPath(destDir, name);

                if (src.equals(dst)) {
                    invalid.add(src + " (已在目标目录)");
                    continue;
                }
                if (move && FileOps.dirname(src).equals(destDir)) {
                    invalid.add(src + " (同一目录)");
                    continue;
                }
                if (!Shell.existsAsSystem(src)) {
                    invalid.add(src + " (不存在)");
                    continue;
                }
                if (FileOps.isSelfOrSubdir(destDir, src)) {
                    invalid.add(src + " (不能到自身或子目录)");
                    continue;
                }
                if (Shell.existsAsSystem(dst)) conflicts.add(dst);
                tasks.add(new String[]{src, dst});
            }

            runOnUiThread(() -> {
                if (tasks.isEmpty()) {
                    Toast.makeText(this,
                            "没有可操作项目\n" + FileOps.joinLines(invalid),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (!conflicts.isEmpty()) {
                    AlertDialog.Builder b = new AlertDialog.Builder(this);
                    b.setTitle("目标已存在");
                    b.setMessage("以下目标已存在：\n"
                            + FileOps.joinLines(conflicts) + "\n是否覆盖？");
                    b.setPositiveButton("覆盖", (d, w) ->
                            executeTransfer(tasks, true, move, invalid, false));
                    b.setNegativeButton("取消", null);
                    GlassUi.showDialog(b);
                } else {
                    executeTransfer(tasks, false, move, invalid, false);
                }
            });
        }, "fm-transfer-check").start();
    }

    private void pasteToPane(final Pane dest) {
        if (CLIP_PATHS.isEmpty()) {
            Toast.makeText(this, "剪贴板为空，请先复制或剪切文件", Toast.LENGTH_SHORT).show();
            return;
        }
        final ArrayList<String> srcs = new ArrayList<>(CLIP_PATHS);
        final String destDir = dest.currentPath;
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
                    invalid.add(src + " (不能粘贴到自身或子目录)");
                    continue;
                }
                if (!Shell.existsAsSystem(src)) {
                    invalid.add(src + " (源文件不存在)");
                    continue;
                }
                if (Shell.existsAsSystem(dst)) conflicts.add(dst);
                tasks.add(new String[]{src, dst});
            }

            runOnUiThread(() -> {
                if (tasks.isEmpty()) {
                    Toast.makeText(this,
                            "没有可粘贴的项目\n" + FileOps.joinLines(invalid),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (!conflicts.isEmpty()) {
                    AlertDialog.Builder b = new AlertDialog.Builder(this);
                    b.setTitle("目标已存在");
                    b.setMessage("以下目标已存在：\n"
                            + FileOps.joinLines(conflicts) + "\n是否覆盖？");
                    b.setPositiveButton("覆盖", (d, w) ->
                            executeTransfer(tasks, true, cut, invalid, cut));
                    b.setNegativeButton("取消", null);
                    GlassUi.showDialog(b);
                } else {
                    executeTransfer(tasks, false, cut, invalid, cut);
                }
            });
        }, "fm-paste-check").start();
    }

    private void executeTransfer(final ArrayList<String[]> tasks, final boolean overwrite,
                                 final boolean moveOrCut, final ArrayList<String> invalid,
                                 final boolean clearClip) {
        new Thread(() -> {
            int ok = 0;
            int fail = 0;
            for (String[] t : tasks) {
                String src = t[0];
                String dst = t[1];
                if (overwrite) FileOps.runCmd("rm -rf " + FileOps.q(dst));
                FileOps.CmdResult r;
                if (moveOrCut) {
                    r = FileOps.runCmd("mv -f " + FileOps.q(src) + " " + FileOps.q(dst));
                } else {
                    r = FileOps.runCmd("cp -a " + FileOps.q(src) + " " + FileOps.q(dst)
                            + " 2>/dev/null || cp -rf " + FileOps.q(src) + " " + FileOps.q(dst));
                }
                if (r.code == 0) ok++;
                else fail++;
            }
            if (clearClip && fail == 0) CLIP_PATHS.clear();

            final int okFinal = ok;
            final int failFinal = fail;
            runOnUiThread(() -> {
                Toast.makeText(this,
                        "完成: 成功 " + okFinal + " 项，失败 " + failFinal + " 项"
                                + (invalid == null || invalid.isEmpty()
                                ? "" : "，跳过 " + invalid.size() + " 项"),
                        Toast.LENGTH_LONG).show();
                reloadBoth();
            });
        }, "fm-transfer").start();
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
            for (String p : paths) FileOps.runCmd("rm -rf " + FileOps.q(p));
            runOnUiThread(() -> {
                Toast.makeText(this, "已删除 " + paths.size() + " 项", Toast.LENGTH_SHORT).show();
                reloadBoth();
            });
        }, "fm-delete").start());
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showRenameDialog(final Pane pane, final String full) {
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
            if (newName.isEmpty() || newName.contains("/")
                    || newName.equals(".") || newName.equals("..")) {
                Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                return;
            }
            if (newName.equals(oldName)) return;
            final String dst = FileOps.joinPath(parent, newName);

            new Thread(() -> {
                if (Shell.existsAsSystem(dst)) {
                    runOnUiThread(() -> confirmOverwriteRename(full, dst));
                } else {
                    FileOps.CmdResult r = FileOps.runCmd(
                            "mv -f " + FileOps.q(full) + " " + FileOps.q(dst));
                    runOnUiThread(() -> {
                        if (r.code != 0) {
                            Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                        }
                        reloadBoth();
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
        b.setPositiveButton("覆盖", (d, w) -> new Thread(() -> {
            FileOps.runCmd("rm -rf " + FileOps.q(dst));
            FileOps.CmdResult r = FileOps.runCmd(
                    "mv -f " + FileOps.q(src) + " " + FileOps.q(dst));
            runOnUiThread(() -> {
                if (r.code != 0) {
                    Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                }
                reloadBoth();
            });
        }, "fm-rename-over").start());
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showCreateDialog(final Pane pane, final boolean isDir) {
        final EditText input = GlassUi.input(this,
                isDir ? "文件夹名" : "文件名，如 test.sh", false);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(isDir ? "新建文件夹" : "新建文件");
        b.setView(wrapDialogView(input));
        b.setPositiveButton("创建", (d, w) -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || name.contains("/")) {
                Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                return;
            }
            final String full = FileOps.joinPath(pane.currentPath, name);
            new Thread(() -> {
                FileOps.CmdResult r;
                if (isDir) r = FileOps.runCmd("mkdir -p " + FileOps.q(full));
                else r = FileOps.runCmd("echo -n '' > " + FileOps.q(full));
                runOnUiThread(() -> {
                    Toast.makeText(this, r.code == 0 ? "已创建" : "创建失败",
                            Toast.LENGTH_SHORT).show();
                    reloadBoth();
                });
            }, "fm-create").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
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
                FileOps.CmdResult r = FileOps.runCmd(
                        "chmod " + mode + " " + FileOps.q(full));
                runOnUiThread(() -> {
                    Toast.makeText(this, r.code == 0 ? "权限已修改" : "修改失败",
                            Toast.LENGTH_SHORT).show();
                    reloadBoth();
                });
            }, "fm-chmod").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private void showProperties(final ArrayList<String> paths) {
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(paths.size(), 10);
            for (int i = 0; i < limit; i++) {
                String p = paths.get(i);
                sb.append("路径: ").append(p).append("\n");
                FileOps.CmdResult ls = FileOps.runCmd("ls -ld " + FileOps.q(p) + " 2>&1");
                sb.append(ls.text().trim()).append("\n");
                FileOps.CmdResult stat = FileOps.runCmd("stat " + FileOps.q(p) + " 2>/dev/null");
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
            FileOps.CmdResult stat = FileOps.runCmd("stat -c %s " + FileOps.q(path) + " 2>/dev/null");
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

            FileOps.CmdResult res = FileOps.runCmd("cat " + FileOps.q(path));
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
        edit.setPadding(dp(10), dp(10), dp(10), dp(10));
        edit.setBackground(GlassUi.rounded(0x1AFFFFFF, 0x38FFFFFF, dp(1), dp(14)));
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
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    @Override
    public void onBackPressed() {
        if (leftPane != null && leftPane.selectionMode) {
            leftPane.exitSelection();
            return;
        }
        if (rightPane != null && rightPane.selectionMode) {
            rightPane.exitSelection();
            return;
        }
        super.onBackPressed();
    }
}
