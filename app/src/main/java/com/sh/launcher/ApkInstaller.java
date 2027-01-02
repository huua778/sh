package com.sh.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;

final class ApkInstaller {

    private ApkInstaller() {}

    static void askInstall(final Activity activity, final String path, final Runnable onDone) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity);
        b.setTitle("安装 APK");
        b.setMessage(FileOps.basename(path) + "\n\n请选择安装方式：");
        b.setItems(new String[]{
                "静默安装 (pm install)",
                "系统安装器打开"
        }, (dialog, which) -> {
            if (which == 0) installSilent(activity, path, onDone);
            else installWithSystem(activity, path);
        });
        b.setNegativeButton("取消", null);
        GlassUi.showDialog(b);
    }

    static void installSilent(final Activity activity, final String path, final Runnable onDone) {
        Toast.makeText(activity, "正在静默安装 APK...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String q = FileOps.q(path);
            String tmp = "/data/local/tmp/.glass_install.apk";
            String cmd = "cp " + q + " " + tmp
                    + " && chmod 644 " + tmp
                    + " && (pm install -r -d --user 0 " + tmp
                    + " 2>&1 || cmd package install -r -d " + tmp + " 2>&1)"
                    + "; RC=$?; rm -f " + tmp + "; exit $RC";
            FileOps.CmdResult res = FileOps.runCmd(cmd);
            final String out = res.text().trim();
            final boolean ok = res.code == 0 || out.contains("Success");

            activity.runOnUiThread(() -> {
                AlertDialog.Builder b = new AlertDialog.Builder(activity);
                b.setTitle(ok ? "安装成功" : "安装失败");
                b.setMessage(out.isEmpty() ? ("返回码: " + res.code) : out);
                b.setPositiveButton("知道了", null);
                GlassUi.showDialog(b);
                if (ok && onDone != null) onDone.run();
            });
        }, "apk-silent-install").start();
    }

    static void installWithSystem(final Activity activity, final String path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, "请先允许本应用安装未知应用", Toast.LENGTH_LONG).show();
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(i);
            return;
        }

        Toast.makeText(activity, "准备调起系统安装器...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            File shareDir = new File(activity.getCacheDir(), "share");
            if (!shareDir.exists()) shareDir.mkdirs();
            String safeName = FileOps.basename(path);
            if (safeName == null || safeName.isEmpty()) safeName = "app.apk";
            safeName = safeName.replace('/', '_').replace('\\', '_');

            final File shared = new File(shareDir, safeName);
            int uid = Process.myUid();
            String cmd = "mkdir -p " + FileOps.q(shareDir.getAbsolutePath())
                    + " && cp " + FileOps.q(path) + " " + FileOps.q(shared.getAbsolutePath())
                    + " && chmod 644 " + FileOps.q(shared.getAbsolutePath())
                    + " && chown " + uid + ":" + uid + " " + FileOps.q(shared.getAbsolutePath());
            FileOps.CmdResult copyRes = FileOps.runCmd(cmd);

            activity.runOnUiThread(() -> {
                if (copyRes.code != 0 || !shared.exists()) {
                    Toast.makeText(activity,
                            "准备安装文件失败: " + copyRes.text().trim(),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    Uri uri = FileProvider.getUriForFile(activity,
                            activity.getPackageName() + ".fileprovider", shared);
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(uri, "application/vnd.android.package-archive");
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity,
                            "无法打开系统安装器: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            });
        }, "apk-sys-install").start();
    }
}
