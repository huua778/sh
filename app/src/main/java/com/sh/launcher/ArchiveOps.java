package com.sh.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

final class ArchiveOps {

    private ArchiveOps() {}

    static boolean isArchive(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".zip") || n.endsWith(".apk") || n.endsWith(".jar")
                || n.endsWith(".tar") || n.endsWith(".tar.gz") || n.endsWith(".tgz")
                || n.endsWith(".tar.bz2") || n.endsWith(".tbz2")
                || n.endsWith(".tar.xz") || n.endsWith(".txz")
                || n.endsWith(".gz") || n.endsWith(".7z") || n.endsWith(".rar");
    }

    static void showArchiveMenu(final Activity activity, final String path,
                                final Runnable onChanged) {
        final String name = FileOps.basename(path);
        final String[] items = {
                "查看压缩包内容",
                "解压到当前目录",
                "解压到同名文件夹"
        };
        AlertDialog.Builder b = new AlertDialog.Builder(activity);
        b.setTitle("压缩包: " + name);
        b.setItems(items, (dialog, which) -> {
            if (which == 0) {
                viewArchive(activity, path, onChanged);
            } else if (which == 1) {
                extractArchive(activity, path, false, onChanged);
            } else {
                extractArchive(activity, path, true, onChanged);
            }
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    static void viewArchive(final Activity activity, final String path,
                            final Runnable onChanged) {
        Toast.makeText(activity, "读取压缩包列表...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            FileOps.SuResult res = FileOps.runSu(buildListCommand(path));
            final String text;
            if (res.code != 0 && res.text().trim().isEmpty()) {
                text = "读取失败（返回码 " + res.code + "）\n系统可能缺少对应解压命令。";
            } else if (res.text().trim().isEmpty()) {
                text = "压缩包为空，或无法识别格式。";
            } else {
                text = res.text();
            }
            activity.runOnUiThread(() -> showListingDialog(activity, path, text, onChanged));
        }, "archive-list").start();
    }

    private static void showListingDialog(final Activity activity, final String path,
                                          String content, final Runnable onChanged) {
        ScrollView sv = new ScrollView(activity);
        TextView tv = new TextView(activity);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(11);
        tv.setTextColor(GlassUi.TEXT_PRIMARY);
        tv.setTextIsSelectable(true);
        tv.setText(content);
        int pad = GlassUi.dp(activity, 12);
        tv.setPadding(pad, pad, pad, pad);
        sv.addView(tv);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(GlassUi.dp(activity, 12), GlassUi.dp(activity, 8),
                GlassUi.dp(activity, 12), GlassUi.dp(activity, 4));
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GlassUi.dp(activity, 380)));

        AlertDialog.Builder b = new AlertDialog.Builder(activity);
        b.setTitle("内容: " + FileOps.basename(path));
        b.setView(box);
        b.setPositiveButton("解压到当前目录",
                (d, w) -> extractArchive(activity, path, false, onChanged));
        b.setNeutralButton("解压到同名文件夹",
                (d, w) -> extractArchive(activity, path, true, onChanged));
        b.setNegativeButton("关闭", null);
        GlassUi.showDialog(b);
    }

    private static String buildListCommand(String path) {
        String q = FileOps.q(path);
        String lower = path.toLowerCase(Locale.ROOT);

        if (lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".jar")) {
            return "(command -v unzip >/dev/null 2>&1 && unzip -l " + q + ") "
                    + "|| busybox unzip -l " + q + " 2>&1 "
                    + "|| toybox unzip -l " + q + " 2>&1 "
                    + "|| echo '系统缺少 unzip 命令'";
        }

        if (lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz")
                || lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2")
                || lower.endsWith(".tar.xz") || lower.endsWith(".txz")) {
            return "tar -tf " + q + " 2>&1";
        }

        if (lower.endsWith(".gz")) {
            return "gzip -l " + q + " 2>&1 || ls -lh " + q + " 2>&1";
        }

        if (lower.endsWith(".7z")) {
            return "(command -v 7z >/dev/null 2>&1 && 7z l " + q + ") "
                    + "|| busybox 7z l " + q + " 2>&1 "
                    + "|| echo '系统缺少 7z 命令，无法查看此格式'";
        }

        if (lower.endsWith(".rar")) {
            return "(command -v unrar >/dev/null 2>&1 && unrar l " + q + ") "
                    + "|| (command -v 7z >/dev/null 2>&1 && 7z l " + q + ") "
                    + "|| echo '系统缺少 unrar/7z 命令，无法查看此格式'";
        }

        return "unzip -l " + q + " 2>&1 || tar -tf " + q + " 2>&1";
    }

    static void extractArchive(final Activity activity, final String path,
                               final boolean sameNameDir, final Runnable onChanged) {
        final String baseDir = FileOps.dirname(path);
        final String dest;
        if (sameNameDir) {
            dest = FileOps.joinPath(baseDir, stripArchiveExt(FileOps.basename(path)));
        } else {
            dest = baseDir;
        }

        Toast.makeText(activity, "开始解压...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            FileOps.runSu("mkdir -p " + FileOps.q(dest));
            FileOps.SuResult res = FileOps.runSu(buildExtractCommand(path, dest));
            final boolean ok = res.code == 0;
            final String out = res.text();
            final String destFinal = dest;

            activity.runOnUiThread(() -> {
                if (ok) {
                    Toast.makeText(activity, "解压完成: " + destFinal, Toast.LENGTH_LONG).show();
                    if (onChanged != null) onChanged.run();
                } else {
                    AlertDialog.Builder b = new AlertDialog.Builder(activity);
                    b.setTitle("解压失败");
                    b.setMessage("目标: " + destFinal + "\n\n" + tail(out, 1200));
                    b.setPositiveButton("知道了", null);
                    GlassUi.showDialog(b);
                }
            });
        }, "archive-extract").start();
    }

    private static String buildExtractCommand(String path, String dest) {
        String q = FileOps.q(path);
        String qd = FileOps.q(dest);
        String lower = path.toLowerCase(Locale.ROOT);

        if (lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".jar")) {
            return "(command -v unzip >/dev/null 2>&1 && unzip -o " + q + " -d " + qd + ") "
                    + "|| busybox unzip -o " + q + " -d " + qd + " 2>&1 "
                    + "|| toybox unzip -o " + q + " -d " + qd + " 2>&1 "
                    + "|| { echo '系统缺少 unzip 命令'; exit 1; }";
        }

        if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) {
            return "tar -xzf " + q + " -C " + qd + " 2>&1 || tar -xf " + q + " -C " + qd + " 2>&1";
        }
        if (lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2")) {
            return "tar -xjf " + q + " -C " + qd + " 2>&1 || tar -xf " + q + " -C " + qd + " 2>&1";
        }
        if (lower.endsWith(".tar.xz") || lower.endsWith(".txz")) {
            return "tar -xJf " + q + " -C " + qd + " 2>&1 || tar -xf " + q + " -C " + qd + " 2>&1";
        }
        if (lower.endsWith(".tar")) {
            return "tar -xf " + q + " -C " + qd + " 2>&1";
        }
        if (lower.endsWith(".gz")) {
            return "gzip -dc " + q + " > " + FileOps.q(FileOps.joinPath(dest, stripGzExt(FileOps.basename(path)))) + " 2>&1";
        }
        if (lower.endsWith(".7z")) {
            return "(command -v 7z >/dev/null 2>&1 && 7z x -y -o" + qd + " " + q + ") "
                    + "|| { echo '系统缺少 7z 命令'; exit 1; }";
        }
        if (lower.endsWith(".rar")) {
            return "(command -v unrar >/dev/null 2>&1 && unrar x -o+ " + q + " " + qd + "/) "
                    + "|| (command -v 7z >/dev/null 2>&1 && 7z x -y -o" + qd + " " + q + ") "
                    + "|| { echo '系统缺少 unrar/7z 命令'; exit 1; }";
        }
        return "unzip -o " + q + " -d " + qd + " 2>&1";
    }

    static void compressSelected(final Activity activity, final ArrayList<String> paths,
                                 final String currentDir, final Runnable onDone) {
        if (paths == null || paths.isEmpty()) return;

        final android.widget.EditText input = GlassUi.input(activity, "压缩包名，如 backup.zip", false);
        input.setText("backup.zip");
        input.setSelection(input.getText().length());

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(GlassUi.dp(activity, 20), GlassUi.dp(activity, 8),
                GlassUi.dp(activity, 20), GlassUi.dp(activity, 8));
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder b = new AlertDialog.Builder(activity);
        b.setTitle("压缩选中项 (" + paths.size() + " 项)");
        b.setMessage("默认生成 .zip；如果系统没有 zip 命令会自动改为 .tar.gz");
        b.setView(box);
        b.setPositiveButton("压缩", (d, w) -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || name.contains("/")) {
                Toast.makeText(activity, "文件名无效", Toast.LENGTH_SHORT).show();
                return;
            }
            final String archiveName = name;
            new Thread(() -> doCompress(activity, paths, currentDir, archiveName, onDone),
                    "archive-compress").start();
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    private static void doCompress(final Activity activity, ArrayList<String> paths,
                                   String currentDir, String rawName, final Runnable onDone) {
        boolean tarMode = rawName.toLowerCase(Locale.ROOT).endsWith(".tar.gz")
                || rawName.toLowerCase(Locale.ROOT).endsWith(".tgz")
                || rawName.toLowerCase(Locale.ROOT).endsWith(".tar");

        String name = rawName;
        if (!tarMode && !name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            name = name + ".zip";
        }

        StringBuilder names = new StringBuilder();
        for (String p : paths) {
            if (names.length() > 0) names.append(' ');
            names.append(FileOps.q(FileOps.basename(p)));
        }

        final String finalName = name;
        final String cmd;
        if (tarMode) {
            cmd = "cd " + FileOps.q(currentDir) + " && rm -f " + FileOps.q(finalName)
                    + " && tar -czf " + FileOps.q(finalName) + " " + names;
        } else {
            cmd = "cd " + FileOps.q(currentDir) + " && rm -f " + FileOps.q(finalName)
                    + " && if command -v zip >/dev/null 2>&1; then zip -r "
                    + FileOps.q(finalName) + " " + names
                    + "; elif busybox --list 2>/dev/null | grep -qx zip; then busybox zip -r "
                    + FileOps.q(finalName) + " " + names
                    + "; else echo NO_ZIP_TOOL; exit 3; fi";
        }

        FileOps.SuResult res = FileOps.runSu(cmd);

        if (res.code == 3 && !tarMode) {
            String fallbackName = finalName.endsWith(".zip")
                    ? finalName.substring(0, finalName.length() - 4) + ".tar.gz"
                    : finalName + ".tar.gz";
            String fallbackCmd = "cd " + FileOps.q(currentDir) + " && rm -f "
                    + FileOps.q(fallbackName) + " && tar -czf "
                    + FileOps.q(fallbackName) + " " + names;
            FileOps.SuResult res2 = FileOps.runSu(fallbackCmd);

            activity.runOnUiThread(() -> {
                if (res2.code == 0) {
                    Toast.makeText(activity,
                            "系统无 zip 命令，已改为生成: " + fallbackName,
                            Toast.LENGTH_LONG).show();
                    if (onDone != null) onDone.run();
                } else {
                    Toast.makeText(activity,
                            "压缩失败: " + tail(res2.text(), 300),
                            Toast.LENGTH_LONG).show();
                }
            });
            return;
        }

        final boolean ok = res.code == 0;
        final String out = res.text();
        activity.runOnUiThread(() -> {
            if (ok) {
                Toast.makeText(activity, "已生成: " + finalName, Toast.LENGTH_LONG).show();
                if (onDone != null) onDone.run();
            } else {
                AlertDialog.Builder b = new AlertDialog.Builder(activity);
                b.setTitle("压缩失败");
                b.setMessage(tail(out, 1200));
                b.setPositiveButton("知道了", null);
                GlassUi.showDialog(b);
            }
        });
    }

    private static String stripArchiveExt(String name) {
        String n = name;
        String lower = n.toLowerCase(Locale.ROOT);
        String[] exts = {".tar.gz", ".tar.bz2", ".tar.xz", ".tgz", ".tbz2", ".txz",
                ".zip", ".tar", ".gz", ".7z", ".rar", ".apk", ".jar"};
        for (String ext : exts) {
            if (lower.endsWith(ext)) {
                return n.substring(0, n.length() - ext.length());
            }
        }
        return n;
    }

    private static String stripGzExt(String name) {
        if (name.toLowerCase(Locale.ROOT).endsWith(".gz") && name.length() > 3) {
            return name.substring(0, name.length() - 3);
        }
        return name + ".out";
    }

    private static String tail(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(s.length() - max);
    }
}
