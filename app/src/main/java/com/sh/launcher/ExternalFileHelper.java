package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

final class ExternalFileHelper {

    private ExternalFileHelper() {}

    static String resolvePath(Activity activity, Intent intent) {
        if (activity == null || intent == null) return null;
        String action = intent.getAction();
        Uri uri = null;

        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        } else if (Intent.ACTION_SEND.equals(action)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        } else if ("android.intent.action.SEND_MULTIPLE".equals(action)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        }

        if (uri == null) return null;

        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath();
        }

        if ("content".equalsIgnoreCase(uri.getScheme())) {
            return copyContentUri(activity, uri);
        }

        return null;
    }

    private static String copyContentUri(Activity activity, Uri uri) {
        InputStream in = null;
        FileOutputStream out = null;
        try {
            String displayName = queryDisplayName(activity, uri);
            if (displayName == null || displayName.isEmpty()) {
                displayName = uri.getLastPathSegment();
            }
            if (displayName == null || displayName.isEmpty()) {
                displayName = "incoming_file";
            }

            displayName = sanitizeName(displayName);

            File baseDir = new File(activity.getFilesDir(), "incoming");
            if (!baseDir.exists()) baseDir.mkdirs();

            File dst = uniqueFile(baseDir, displayName);

            in = activity.getContentResolver().openInputStream(uri);
            if (in == null) {
                Toast.makeText(activity, "无法读取外部文件流", Toast.LENGTH_SHORT).show();
                return null;
            }
            out = new FileOutputStream(dst);

            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();

            return dst.getAbsolutePath();
        } catch (Exception e) {
            Toast.makeText(activity,
                    "接收外部文件失败: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }
    }

    private static String queryDisplayName(Activity activity, Uri uri) {
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(
                    uri,
                    new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return cursor.getString(idx);
            }
        } catch (Exception ignored) {
        } finally {
            try { if (cursor != null) cursor.close(); } catch (Exception ignored) {}
        }
        return null;
    }

    private static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;

        int dot = name.lastIndexOf('.');
        String prefix = dot > 0 ? name.substring(0, dot) : name;
        String suffix = dot > 0 ? name.substring(dot) : "";

        int i = 2;
        while (true) {
            File candidate = new File(dir, prefix + "_" + i + suffix);
            if (!candidate.exists()) return candidate;
            i++;
        }
    }

    private static String sanitizeName(String name) {
        String s = name.replace('/', '_').replace('\\', '_').trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) {
            return "incoming_file";
        }
        if (s.length() > 120) {
            s = s.substring(s.length() - 120);
        }
        return s;
    }
}
