package com.sh.launcher;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Process;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class ShareHelper {

    private ShareHelper() {}

    static void shareSingle(final Activity activity, final String path, final Runnable onDone) {
        if (path == null || path.trim().isEmpty()) {
            Toast.makeText(activity, "路径为空", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(activity, "准备分享...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            if (!Shell.existsAsRoot(path)) {
                activity.runOnUiThread(() ->
                        Toast.makeText(activity, "文件不存在: " + path, Toast.LENGTH_LONG).show());
                return;
            }

            FileOps.SuResult dirCheck = FileOps.runSu("test -d " + FileOps.q(path));
            boolean isDir = dirCheck.code == 0;

            if (isDir) {
                packAndShare(activity, singleList(path), FileOps.basename(path), onDone);
                return;
            }

            File shareDir = new File(activity.getCacheDir(), "share");
            if (!shareDir.exists()) shareDir.mkdirs();

            String baseName = sanitizeName(FileOps.basename(path));
            if (baseName.isEmpty()) baseName = "shared_file";

            File dst = new File(shareDir, baseName);
            int uid = Process.myUid();

            String cmd = "mkdir -p " + FileOps.q(shareDir.getAbsolutePath())
                    + " && rm -f " + FileOps.q(dst.getAbsolutePath())
                    + " && cp -f " + FileOps.q(path) + " " + FileOps.q(dst.getAbsolutePath())
                    + " && chmod 644 " + FileOps.q(dst.getAbsolutePath())
                    + " && chown " + uid + ":" + uid + " " + FileOps.q(dst.getAbsolutePath());

            FileOps.SuResult res = FileOps.runSu(cmd);
            if (res.code != 0 || !dst.exists()) {
                final String err = res.text().trim();
                activity.runOnUiThread(() -> Toast.makeText(activity,
                        "准备分享失败: " + (err.isEmpty() ? ("code " + res.code) : err),
                        Toast.LENGTH_LONG).show());
                return;
            }

            String mime = guessMime(baseName);
            launchChooser(activity, dst, mime, onDone);
        }, "share-single").start();
    }

    static void shareMultiple(final Activity activity, final ArrayList<String> paths,
                              final Runnable onDone) {
        if (paths == null || paths.isEmpty()) {
            Toast.makeText(activity, "未选择文件", Toast.LENGTH_SHORT).show();
            return;
        }
        if (paths.size() == 1) {
            shareSingle(activity, paths.get(0), onDone);
            return;
        }

        Toast.makeText(activity, "正在打包 " + paths.size() + " 项用于分享...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            ArrayList<String> valid = new ArrayList<>();
            for (String p : paths) {
                if (p != null && !p.trim().isEmpty() && Shell.existsAsRoot(p)) {
                    valid.add(p);
                }
            }
            if (valid.isEmpty()) {
                activity.runOnUiThread(() ->
                        Toast.makeText(activity, "没有可分享的有效文件", Toast.LENGTH_SHORT).show());
                return;
            }
            if (valid.size() == 1) {
                shareSingle(activity, valid.get(0), onDone);
                return;
            }

            packAndShare(activity, valid, "shared", onDone);
        }, "share-multi-check").start();
    }

    private static ArrayList<String> singleList(String p) {
        ArrayList<String> list = new ArrayList<>();
        list.add(p);
        return list;
    }

    private static void packAndShare(final Activity activity, final ArrayList<String> paths,
                                     String baseNameRaw, final Runnable onDone) {
        final File shareDir = new File(activity.getCacheDir(), "share");
        if (!shareDir.exists()) shareDir.mkdirs();

        final String baseName = sanitizeName(baseNameRaw);
        final long ts = System.currentTimeMillis();
        final File stageDir = new File(shareDir, "stage_" + ts);
        final int uid = Process.myUid();

        // 判断系统是否支持 zip
        FileOps.SuResult zipCheck = FileOps.runSu(
                "command -v zip >/dev/null 2>&1 || busybox --list 2>/dev/null | grep -qx zip");
        final boolean useZip = zipCheck.code == 0;
        final String ext = useZip ? ".zip" : ".tar.gz";
        final String archiveName = (baseName.isEmpty() ? "shared" : baseName)
                + (paths.size() > 1 ? "_" + ts : "") + ext;
        final File outFile = new File(shareDir, archiveName);

        StringBuilder cmd = new StringBuilder();
        cmd.append("rm -rf ").append(FileOps.q(stageDir.getAbsolutePath()))
                .append(" ").append(FileOps.q(outFile.getAbsolutePath())).append("; ");
        cmd.append("mkdir -p ").append(FileOps.q(stageDir.getAbsolutePath())).append(" || exit 2; ");

        Set<String> usedNames = new HashSet<>();
        for (String src : paths) {
            String rawName = sanitizeName(FileOps.basename(src));
            if (rawName.isEmpty()) rawName = "item";
            String targetName = uniqueName(rawName, usedNames);
            String dstPath = FileOps.joinPath(stageDir.getAbsolutePath(), targetName);
            cmd.append("cp -a ").append(FileOps.q(src)).append(" ")
                    .append(FileOps.q(dstPath)).append(" || exit 3; ");
        }

        if (useZip) {
            cmd.append("(cd ").append(FileOps.q(stageDir.getAbsolutePath()))
                    .append(" && (command -v zip >/dev/null 2>&1 && zip -r ")
                    .append(FileOps.q(outFile.getAbsolutePath()))
                    .append(" . || busybox zip -r ")
                    .append(FileOps.q(outFile.getAbsolutePath()))
                    .append(" .)) || exit 4; ");
        } else {
            cmd.append("(cd ").append(FileOps.q(stageDir.getAbsolutePath()))
                    .append(" && tar -czf ")
                    .append(FileOps.q(outFile.getAbsolutePath()))
                    .append(" .) || exit 4; ");
        }

        cmd.append("rm -rf ").append(FileOps.q(stageDir.getAbsolutePath())).append("; ");
        cmd.append("chmod 644 ").append(FileOps.q(outFile.getAbsolutePath())).append("; ");
        cmd.append("chown ").append(uid).append(":").append(uid)
                .append(" ").append(FileOps.q(outFile.getAbsolutePath())).append("; ");

        FileOps.SuResult res = FileOps.runSu(cmd.toString());
        if (res.code != 0 || !outFile.exists()) {
            final String err = res.text().trim();
            activity.runOnUiThread(() -> Toast.makeText(activity,
                    "打包分享失败: " + (err.isEmpty() ? ("code " + res.code) : err),
                    Toast.LENGTH_LONG).show());
            return;
        }

        String mime = useZip ? "application/zip" : "application/gzip";
        launchChooser(activity, outFile, mime, onDone);
    }

    private static void launchChooser(final Activity activity, final File file,
                                      final String mime, final Runnable onDone) {
        activity.runOnUiThread(() -> {
            try {
                Uri uri = FileProvider.getUriForFile(
                        activity,
                        activity.getPackageName() + ".fileprovider",
                        file);

                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType(mime);
                intent.putExtra(Intent.EXTRA_STREAM, uri);
                intent.setClipData(ClipData.newRawUri("file", uri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                Intent chooser = Intent.createChooser(intent, "分享文件");
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                activity.startActivity(chooser);
                if (onDone != null) onDone.run();
            } catch (Exception e) {
                Toast.makeText(activity,
                        "无法调起分享: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private static String uniqueName(String name, Set<String> used) {
        if (!used.contains(name)) {
            used.add(name);
            return name;
        }
        int dot = name.lastIndexOf('.');
        String prefix = dot > 0 ? name.substring(0, dot) : name;
        String suffix = dot > 0 ? name.substring(dot) : "";
        int i = 2;
        while (true) {
            String candidate = prefix + "_" + i + suffix;
            if (!used.contains(candidate)) {
                used.add(candidate);
                return candidate;
            }
            i++;
        }
    }

    private static String sanitizeName(String name) {
        if (name == null) return "";
        String s = name.replace('/', '_').replace('\\', '_').trim();
        if (s.equals(".") || s.equals("..")) return "";
        return s;
    }

    private static String guessMime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".txt") || n.endsWith(".log") || n.endsWith(".md")
                || n.endsWith(".sh") || n.endsWith(".json") || n.endsWith(".xml")
                || n.endsWith(".conf") || n.endsWith(".ini")) {
            return "text/plain";
        }
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".gz") || n.endsWith(".tgz")) return "application/gzip";
        if (n.endsWith(".rar")) return "application/x-rar-compressed";
        if (n.endsWith(".7z")) return "application/x-7z-compressed";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".ogg") || n.endsWith(".opus")) return "audio/ogg";
        return "*/*";
    }
}
