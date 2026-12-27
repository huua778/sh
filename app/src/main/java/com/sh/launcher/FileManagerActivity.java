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
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FileManagerActivity extends Activity {

    public static final String EXTRA_START = "start_path";

    private static final ArrayList<String> CLIP_PATHS = new ArrayList<>();
    private static boolean CLIP_CUT = false;

    private String currentPath = "/sdcard";
    private final List<Shell.Entry> entries = new ArrayList<>();
    private final List<String> display = new ArrayList<>();
    private final Set<String> selectedPaths = new HashSet<>();
    private boolean selectionMode = false;

    private EditText pathView;
    private ListView listView;
    private TextView statusView;
    private TextView selStatus;
    private Button multiBtn;
    private Button pasteBtn;
    private ArrayAdapter<String> adapter;

    static class SuResult {
        int code;
        byte[] data;

        String text() {
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(8, 12, 8, 8);

        // 路径栏
        LinearLayout pathRow = new LinearLayout(this);
        pathRow.setOrientation(LinearLayout.HORIZONTAL);

        pathView = new EditText(this);
        pathView.setSingleLine(true);
        pathView.setTextColor(Color.WHITE);
        pathView.setHintTextColor(Color.GRAY);
        pathView.setHint("/sdcard");
        pathView.setBackgroundColor(Color.rgb(20, 20, 20));
        pathView.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        pathRow.addView(pathView);

        Button go = new Button(this);
        go.setText("跳转");
        go.setOnClickListener(v -> {
            String p = pathView.getText().toString().trim();
            if (p.isEmpty()) return;
            if (!p.startsWith("/")) p = "/" + p;
            load(p);
        });
        pathRow.addView(go);
        root.addView(pathRow);

        // 快捷路径
        HorizontalScrollView quickHsv = new HorizontalScrollView(this);
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);

        String[] quickPaths = {"/", "/sdcard", "/data/adb", "/data/local/tmp", "/system", "/vendor"};
        for (final String qp : quickPaths) {
            Button b = new Button(this);
            b.setText(qp);
            b.setTextSize(11);
            b.setOnClickListener(v -> load(qp));
            quickRow.addView(b);
        }
        quickHsv.addView(quickRow);
        root.addView(quickHsv);

        // 常规操作栏
        HorizontalScrollView actHsv = new HorizontalScrollView(this);
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);

        Button up = new Button(this);
        up.setText("上一级");
        up.setOnClickListener(v -> goUp());
        actRow.addView(up);

        Button refresh = new Button(this);
        refresh.setText("刷新");
        refresh.setOnClickListener(v -> load(currentPath));
        actRow.addView(refresh);

        multiBtn = new Button(this);
        multiBtn.setText("多选");
        multiBtn.setOnClickListener(v -> toggleSelectionMode());
        actRow.addView(multiBtn);

        Button all = new Button(this);
        all.setText("全选");
        all.setOnClickListener(v -> selectAll());
        actRow.addView(all);

        Button create = new Button(this);
        create.setText("新建");
        create.setOnClickListener(v -> showNewDialog());
        actRow.addView(create);

        pasteBtn = new Button(this);
        pasteBtn.setText("粘贴");
        pasteBtn.setOnClickListener(v -> pasteClipboard());
        actRow.addView(pasteBtn);

        actHsv.addView(actRow);
        root.addView(actHsv);

        // 选择操作栏
        HorizontalScrollView selHsv = new HorizontalScrollView(this);
        LinearLayout selRow = new LinearLayout(this);
        selRow.setOrientation(LinearLayout.HORIZONTAL);

        selStatus = new TextView(this);
        selStatus.setTextColor(Color.YELLOW);
        selStatus.setTextSize(12);
        selStatus.setPadding(12, 0, 12, 0);
        selRow.addView(selStatus);

        Button copy = new Button(this);
        copy.setText("复制");
        copy.setOnClickListener(v -> clipSelected(false));
        selRow.addView(copy);

        Button cut = new Button(this);
        cut.setText("剪切");
        cut.setOnClickListener(v -> clipSelected(true));
        selRow.addView(cut);

        Button del = new Button(this);
        del.setText("删除");
        del.setOnClickListener(v -> deleteSelected());
        selRow.addView(del);

        Button rename = new Button(this);
        rename.setText("重命名");
        rename.setOnClickListener(v -> renameSelected());
        selRow.addView(rename);

        Button prop = new Button(this);
        prop.setText("属性");
        prop.setOnClickListener(v -> showPropertiesSelected());
        selRow.addView(prop);

        Button cancel = new Button(this);
        cancel.setText("取消");
        cancel.setOnClickListener(v -> exitSelectionMode(true));
        selRow.addView(cancel);

        selHsv.addView(selRow);
        root.addView(selHsv);

        // 文件列表
        listView = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, display);
        listView.setAdapter(adapter);
        listView.setBackgroundColor(Color.BLACK);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            Shell.Entry e = entries.get(position);
            String full = joinPath(currentPath, e.name);
            if (selectionMode) {
                toggleSelected(full);
            } else if (e.isDir) {
                load(full);
            } else {
                showFileMenu(full, e.name);
            }
        });

        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Shell.Entry e = entries.get(position);
            String full = joinPath(currentPath, e.name);
            selectionMode = true;
            toggleSelected(full);
            return true;
        });

        root.addView(listView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        statusView = new TextView(this);
        statusView.setTextColor(Color.GRAY);
        statusView.setTextSize(11);
        root.addView(statusView);

        setContentView(root);

        String start = getIntent().getStringExtra(EXTRA_START);
        if (start == null || start.isEmpty()) start = "/sdcard";
        load(start);
    }

    // ==================== 目录加载与显示 ====================

    private void load(final String path) {
        currentPath = path;
        pathView.setText(path);
        selectionMode = false;
        selectedPaths.clear();
        statusView.setText("加载中...");

        new Thread(() -> {
            final List<Shell.Entry> list = Shell.listDir(path);
            runOnUiThread(() -> {
                entries.clear();
                entries.addAll(list);
                refreshDisplay();
                statusView.setText("当前: " + currentPath + " | 共 " + entries.size() + " 项");
            });
        }, "fm-load").start();
    }

    private void refreshDisplay() {
        display.clear();
        for (Shell.Entry e : entries) {
            String full = joinPath(currentPath, e.name);
            String mark = "";
            if (selectionMode) {
                mark = selectedPaths.contains(full) ? "[✓] " : "[ ] ";
            }
            display.add(mark + (e.isDir ? "📁 " : "📄 ") + e.name);
        }
        adapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        selStatus.setText("已选 " + selectedPaths.size() + " 项");
        multiBtn.setText(selectionMode ? "退出多选" : "多选");
        if (CLIP_PATHS.isEmpty()) {
            pasteBtn.setText("粘贴(空)");
        } else {
            pasteBtn.setText(CLIP_CUT ? "粘贴(剪切)" : "粘贴(复制)");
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
        if (!selectionMode) selectionMode = true;
        selectedPaths.clear();
        for (Shell.Entry e : entries) {
            selectedPaths.add(joinPath(currentPath, e.name));
        }
        refreshDisplay();
    }

    private void goUp() {
        if (currentPath == null || currentPath.equals("/")) return;
        load(dirname(currentPath));
    }

    // ==================== 文件菜单 ====================

    private void showFileMenu(final String full, String name) {
        final String[] items = {
                "查看 / 编辑文本",
                "复制路径",
                "设为启动脚本并返回",
                "重命名",
                "复制",
                "剪切 / 移动",
                "删除",
                "修改权限 chmod",
                "属性"
        };
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            showTextEditor(full);
                            break;
                        case 1:
                            copyPathToClipboard(full);
                            break;
                        case 2:
                            returnScript(full);
                            break;
                        case 3:
                            showRenameDialog(full);
                            break;
                        case 4:
                            CLIP_PATHS.clear();
                            CLIP_PATHS.add(full);
                            CLIP_CUT = false;
                            updateSelectionUi();
                            Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
                            break;
                        case 5:
                            CLIP_PATHS.clear();
                            CLIP_PATHS.add(full);
                            CLIP_CUT = true;
                            updateSelectionUi();
                            Toast.makeText(this, "已剪切，去目标目录点粘贴", Toast.LENGTH_SHORT).show();
                            break;
                        case 6: {
                            ArrayList<String> one = new ArrayList<>();
                            one.add(full);
                            confirmDelete(one);
                            break;
                        }
                        case 7:
                            showChmodDialog(full);
                            break;
                        case 8: {
                            ArrayList<String> one = new ArrayList<>();
                            one.add(full);
                            showProperties(one);
                            break;
                        }
                    }
                })
                .show();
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
        data.putExtra(FileBrowserActivity.RESULT_PATH, full);
        setResult(RESULT_OK, data);
        finish();
    }

    // ==================== 选择操作 ====================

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
        for (int i = 0; i < limit; i++) {
            sb.append(paths.get(i)).append("\n");
        }
        if (paths.size() > limit) sb.append("...\n");
        sb.append("\n目录会递归删除，不可恢复，确定继续？");

        new AlertDialog.Builder(this)
                .setTitle("删除确认")
                .setMessage(sb.toString())
                .setPositiveButton("删除", (d, w) -> {
                    new Thread(() -> {
                        for (String p : paths) {
                            runSu("rm -rf " + q(p));
                        }
                        runOnUiThread(() -> {
                            exitSelectionMode(false);
                            Toast.makeText(this, "已删除 " + paths.size() + " 项", Toast.LENGTH_SHORT).show();
                            load(currentPath);
                        });
                    }, "fm-delete").start();
                })
                .setNegativeButton("取消", null)
                .show();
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
        final String parent = dirname(full);
        final String oldName = basename(full);

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(oldName);
        input.setSelection(input.getText().length());

        LinearLayout box = wrapDialogView(input);

        new AlertDialog.Builder(this)
                .setTitle("重命名")
                .setView(box)
                .setPositiveButton("确定", (d, w) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty() || newName.contains("/") || newName.equals(".") || newName.equals("..")) {
                        Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (newName.equals(oldName)) return;
                    final String dst = joinPath(parent, newName);

                    new Thread(() -> {
                        boolean exists = Shell.existsAsRoot(dst);
                        if (exists) {
                            runOnUiThread(() -> confirmOverwriteRename(full, dst));
                        } else {
                            SuResult r = runSu("mv -f " + q(full) + " " + q(dst));
                            runOnUiThread(() -> {
                                if (r.code != 0) Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                                exitSelectionMode(false);
                                load(parent);
                            });
                        }
                    }, "fm-rename-check").start();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmOverwriteRename(final String src, final String dst) {
        new AlertDialog.Builder(this)
                .setTitle("目标已存在")
                .setMessage(dst + "\n\n是否覆盖？")
                .setPositiveButton("覆盖", (d, w) -> {
                    final String parent = dirname(src);
                    new Thread(() -> {
                        runSu("rm -rf " + q(dst));
                        SuResult r = runSu("mv -f " + q(src) + " " + q(dst));
                        runOnUiThread(() -> {
                            if (r.code != 0) Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                            exitSelectionMode(false);
                            load(parent);
                        });
                    }, "fm-rename-over").start();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== 新建 ====================

    private void showNewDialog() {
        String[] items = {"新建文件夹", "新建空文件"};
        new AlertDialog.Builder(this)
                .setTitle("新建")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) showCreateDialog(true);
                    else showCreateDialog(false);
                })
                .show();
    }

    private void showCreateDialog(final boolean isDir) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(isDir ? "文件夹名" : "文件名，如 test.sh");

        LinearLayout box = wrapDialogView(input);

        new AlertDialog.Builder(this)
                .setTitle(isDir ? "新建文件夹" : "新建文件")
                .setView(box)
                .setPositiveButton("创建", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.contains("/")) {
                        Toast.makeText(this, "名称无效", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String full = joinPath(currentPath, name);
                    new Thread(() -> {
                        SuResult r;
                        if (isDir) {
                            r = runSu("mkdir -p " + q(full));
                        } else {
                            r = runSu("echo -n '' > " + q(full));
                        }
                        runOnUiThread(() -> {
                            if (r.code != 0) {
                                Toast.makeText(this, "创建失败", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(this, "已创建", Toast.LENGTH_SHORT).show();
                            }
                            load(currentPath);
                        });
                    }, "fm-create").start();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== 粘贴 ====================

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
                String name = basename(src);
                String dst = joinPath(destDir, name);

                if (src.equals(dst)) {
                    invalid.add(src + " (目标与源相同)");
                    continue;
                }
                if (destDir.equals(src) || destDir.startsWith(src.endsWith("/") ? src : src + "/")) {
                    invalid.add(src + " (不能粘贴到自身或其子目录)");
                    continue;
                }
                if (!Shell.existsAsRoot(src)) {
                    invalid.add(src + " (源文件不存在)");
                    continue;
                }
                if (Shell.existsAsRoot(dst)) {
                    conflicts.add(dst);
                }
                tasks.add(new String[]{src, dst});
            }

            runOnUiThread(() -> {
                if (tasks.isEmpty()) {
                    Toast.makeText(this, "没有可粘贴的项目\n" + joinLines(invalid), Toast.LENGTH_LONG).show();
                    return;
                }
                if (!conflicts.isEmpty()) {
                    new AlertDialog.Builder(this)
                            .setTitle("目标已存在")
                            .setMessage("以下目标已存在：\n" + joinLines(conflicts) + "\n是否覆盖？")
                            .setPositiveButton("覆盖", (d, w) ->
                                    executePaste(tasks, true, cut, invalid))
                            .setNegativeButton("取消", null)
                            .show();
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
                if (overwrite) {
                    runSu("rm -rf " + q(dst));
                }
                SuResult r;
                if (cut) {
                    r = runSu("mv -f " + q(src) + " " + q(dst));
                } else {
                    r = runSu("cp -a " + q(src) + " " + q(dst)
                            + " 2>/dev/null || cp -rf " + q(src) + " " + q(dst));
                }
                if (r.code == 0) ok++;
                else fail++;
            }
            if (cut && fail == 0) {
                CLIP_PATHS.clear();
            } else if (cut && ok > 0) {
                // 部分成功，简单保留剪贴板提示用户手动处理
            }
            final int okFinal = ok;
            final int failFinal = fail;
            runOnUiThread(() -> {
                updateSelectionUi();
                Toast.makeText(this,
                        "完成: 成功 " + okFinal + " 项, 失败 " + failFinal + " 项"
                                + (invalid.isEmpty() ? "" : ", 跳过 " + invalid.size() + " 项"),
                        Toast.LENGTH_LONG).show();
                exitSelectionMode(false);
                load(currentPath);
            });
        }, "fm-paste").start();
    }

    // ==================== 权限与属性 ====================

    private void showChmodDialog(final String full) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("例如 755 / 644 / 777");

        LinearLayout box = wrapDialogView(input);

        new AlertDialog.Builder(this)
                .setTitle("修改权限 chmod")
                .setMessage(full)
                .setView(box)
                .setPositiveButton("应用", (d, w) -> {
                    String mode = input.getText().toString().trim();
                    if (!mode.matches("[0-7]{3,4}")) {
                        Toast.makeText(this, "权限格式应为 3~4 位八进制数字", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new Thread(() -> {
                        SuResult r = runSu("chmod " + mode + " " + q(full));
                        runOnUiThread(() -> {
                            Toast.makeText(this, r.code == 0 ? "权限已修改" : "修改失败",
                                    Toast.LENGTH_SHORT).show();
                            load(currentPath);
                        });
                    }, "fm-chmod").start();
                })
                .setNegativeButton("取消", null)
                .show();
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
                SuResult ls = runSu("ls -ld " + q(p) + " 2>&1");
                sb.append(ls.text().trim()).append("\n");
                SuResult stat = runSu("stat " + q(p) + " 2>/dev/null");
                if (stat.code == 0 && stat.text().trim().length() > 0) {
                    sb.append(stat.text().trim()).append("\n");
                }
                sb.append("----------------\n");
            }
            if (paths.size() > limit) {
                sb.append("... 仅显示前 ").append(limit).append(" 项\n");
            }
            final String msg = sb.toString();
            runOnUiThread(() -> new AlertDialog.Builder(this)
                    .setTitle("属性")
                    .setMessage(msg)
                    .setPositiveButton("关闭", null)
                    .show());
        }, "fm-prop").start();
    }

    // ==================== 文本查看/编辑 ====================

    private void showTextEditor(final String path) {
        Toast.makeText(this, "读取中...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            long size = -1;
            SuResult stat = runSuBytes("stat -c %s " + q(path) + " 2>/dev/null");
            if (stat.code == 0) {
                try {
                    size = Long.parseLong(stat.text().trim());
                } catch (Exception ignored) {
                }
            }
            if (size > 1024L * 1024L) {
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("文件过大")
                        .setMessage("该文件大小约 " + size + " 字节，超过 1MB，不适合在手机上直接文本编辑。")
                        .setPositiveButton("知道了", null)
                        .show());
                return;
            }

            SuResult res = runSuBytes("cat " + q(path));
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
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("二进制文件")
                        .setMessage("该文件包含二进制内容（读取到 " + len + " 字节），无法作为文本编辑。")
                        .setPositiveButton("知道了", null)
                        .show());
                return;
            }

            final String content = new String(res.data, StandardCharsets.UTF_8);
            runOnUiThread(() -> showEditorDialog(path, content));
        }, "fm-read").start();
    }

    private void showEditorDialog(final String path, String content) {
        final EditText edit = new EditText(this);
        edit.setTypeface(Typeface.MONOSPACE);
        edit.setTextSize(13);
        edit.setTextColor(Color.WHITE);
        edit.setBackgroundColor(Color.rgb(20, 20, 20));
        edit.setHorizontallyScrolling(true);
        edit.setVerticalScrollBarEnabled(true);
        edit.setMovementMethod(new ScrollingMovementMethod());
        edit.setText(content);
        edit.setMinLines(12);
        edit.setMaxLines(20);

        LinearLayout box = wrapDialogView(edit);
        box.setPadding(24, 12, 24, 12);

        new AlertDialog.Builder(this)
                .setTitle("编辑: " + basename(path))
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    final String newContent = edit.getText().toString();
                    new Thread(() -> {
                        boolean ok = writeTextAsRoot(path, newContent);
                        runOnUiThread(() -> Toast.makeText(this,
                                ok ? "已保存" : "保存失败", Toast.LENGTH_SHORT).show());
                    }, "fm-save").start();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private boolean writeTextAsRoot(String path, String content) {
        String b64 = Base64.encodeToString(
                content.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        String cmd = "echo " + b64 + " | base64 -d > " + q(path);
        SuResult r = runSu(cmd);
        return r.code == 0;
    }

    // ==================== root 执行辅助 ====================

    private SuResult runSu(String cmd) {
        return runSuBytes(cmd);
    }

    private SuResult runSuBytes(String cmd) {
        SuResult r = new SuResult();
        try {
            Process p = new ProcessBuilder(Shell.su(), "-c", cmd)
                    .redirectErrorStream(true)
                    .start();

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            int max = 2 * 1024 * 1024;
            while ((n = p.getInputStream().read(buf)) != -1) {
                if (bos.size() + n > max) {
                    bos.write(buf, 0, Math.max(0, max - bos.size()));
                    try { p.destroy(); } catch (Exception ignored) {}
                    r.code = -2;
                    r.data = bos.toByteArray();
                    return r;
                }
                bos.write(buf, 0, n);
            }
            r.code = p.waitFor();
            r.data = bos.toByteArray();
        } catch (Exception e) {
            r.code = -1;
            r.data = ("ERROR: " + e.getMessage()).getBytes(StandardCharsets.UTF_8);
        }
        return r;
    }

    // ==================== 路径与对话框工具 ====================

    private LinearLayout wrapDialogView(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(36, 16, 36, 16);
        box.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private static String joinPath(String dir, String name) {
        if (dir == null || dir.isEmpty()) dir = "/";
        if (dir.equals("/")) return "/" + name;
        if (dir.endsWith("/")) return dir + name;
        return dir + "/" + name;
    }

    private static String basename(String p) {
        if (p == null || p.isEmpty() || p.equals("/")) return p;
        String s = p;
        while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int idx = s.lastIndexOf('/');
        return idx >= 0 ? s.substring(idx + 1) : s;
    }

    private static String dirname(String p) {
        if (p == null || p.isEmpty() || p.equals("/")) return "/";
        String s = p;
        while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int idx = s.lastIndexOf('/');
        if (idx <= 0) return "/";
        return s.substring(0, idx);
    }

    private static String joinLines(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) sb.append(s).append("\n");
        return sb.toString();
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
