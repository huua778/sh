package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ExternalFileHelper {

    private ExternalFileHelper() {}

    static String resolvePath(Activity activity, Intent intent) {
        if (activity == null || intent == null) return null;

        Uri uri = extractUri(intent);
        if (uri == null) return null;

        String scheme = uri.getScheme();

        if ("file".equalsIgnoreCase(scheme)) {
            String p = uri.getPath();
            if (p != null && Shell.existsAsRoot(p)) return p;
        }

        if ("content".equalsIgnoreCase(scheme)) {
            // 1) 尝试从 URI 直接解析真实路径
            String real = tryResolveContentUri(activity, uri);
            if (real != null && !real.isEmpty() && Shell.existsAsRoot(real)) {
                return real;
            }

            // 2) 尝试 MediaStore DATA
            String dataPath = queryDataColumn(activity, uri);
            if (dataPath != null && !dataPath.isEmpty() && Shell.existsAsRoot(dataPath)) {
                return dataPath;
            }

            // 3) 用文件名在常见目录和 root find 搜索
            String name = queryDisplayName(activity, uri);
            if (name == null || name.isEmpty()) {
                name = uri.getLastPathSegment();
            }
            if (name != null && !name.isEmpty()) {
                name = sanitizeName(name);
                String quick = findInCommonDirs(name);
                if (quick != null) return quick;

                String found = findFileByRoot(name);
                if (found != null && !found.isEmpty()) {
                    return found;
                }
            }

            // 4) 兜底复制到私有目录
            return copyContentUri(activity, uri);
        }

        return null;
    }

    private static Uri extractUri(Intent intent) {
        String action = intent.getAction();
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        }
        if (uri == null) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        }
        if (uri == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
            uri = intent.getClipData().getItemAt(0).getUri();
        }
        return uri;
    }

    private static String tryResolveContentUri(Activity activity, Uri uri) {
        String authority = uri.getAuthority();
        String rawPath = uri.getPath();
        if (rawPath == null) rawPath = "";
        String decoded = Uri.decode(rawPath);

        // ExternalStorageProvider：/document/primary%3ADownload%2Ffoo.sh
        if ("com.android.externalstorage.documents".equals(authority)) {
            String key = "/document/";
            int idx = decoded.indexOf(key);
            if (idx < 0) {
                key = "/tree/";
                idx = decoded.indexOf(key);
            }
            if (idx >= 0) {
                String docPart = decoded.substring(idx + key.length());
                int slash = docPart.indexOf('/');
                String docId = slash >= 0 ? docPart.substring(0, slash) : docPart;
                String rel = slash >= 0 ? docPart.substring(slash + 1) : "";
                int colon = docId.indexOf(':');
                if (colon > 0) {
                    String vol = docId.substring(0, colon);
                    String sub = docId.substring(colon + 1);
                    String combined = sub;
                    if (!rel.isEmpty()) {
                        combined = combined.isEmpty() ? rel : combined + "/" + rel;
                    }
                    String base;
                    if ("primary".equalsIgnoreCase(vol)) {
                        base = "/storage/emulated/0/";
                    } else if ("home".equalsIgnoreCase(vol)) {
                        base = "/storage/emulated/0/Documents/";
                    } else {
                        base = "/storage/" + vol + "/";
                    }
                    String candidate = base + combined;
                    if (Shell.existsAsRoot(candidate)) return candidate;
                }
            }
        }

        // 通用 FileProvider 路径
        String lower = decoded.toLowerCase(Locale.ROOT);
        String[] markers = {
                "/external/",
                "/external_storage/primary/",
                "/primary/"
        };
        for (String marker : markers) {
            int idx = lower.indexOf(marker);
            if (idx >= 0) {
                String rest = decoded.substring(idx + marker.length());
                String candidate = "/storage/emulated/0/" + rest;
                if (Shell.existsAsRoot(candidate)) return candidate;
                candidate = "/sdcard/" + rest;
                if (Shell.existsAsRoot(candidate)) return candidate;
            }
        }

        // 已经是绝对路径
        if (decoded.startsWith("/sdcard/") || decoded.startsWith("/storage/")
                || decoded.startsWith("/data/")) {
            if (Shell.existsAsRoot(decoded)) return decoded;
        }

        // 从 path 提取 Android/data、Download、Tencent 等片段
        int idx = decoded.indexOf("/Android/data/");
        if (idx >= 0) {
            String candidate = "/sdcard" + decoded.substring(idx);
            if (Shell.existsAsRoot(candidate)) return candidate;
        }
        idx = decoded.indexOf("/Download/");
        if (idx >= 0) {
            String rest = decoded.substring(idx + "/Download/".length());
            String candidate = "/sdcard/Download/" + rest;
            if (Shell.existsAsRoot(candidate)) return candidate;
        }
        idx = decoded.indexOf("/Tencent/");
        if (idx >= 0) {
            String rest = decoded.substring(idx + "/Tencent/".length());
            String candidate = "/sdcard/Tencent/" + rest;
            if (Shell.existsAsRoot(candidate)) return candidate;
        }

        // 最后一段作为文件名尝试常见目录
        String name = uri.getLastPathSegment();
        if (name != null) {
            name = Uri.decode(name);
            int slash = name.lastIndexOf('/');
            if (slash >= 0) name = name.substring(slash + 1);
            if (!name.isEmpty() && !name.contains(":")) {
                name = sanitizeName(name);
                return findInCommonDirs(name);
            }
        }

        return null;
    }

    private static String queryDataColumn(Activity activity, Uri uri) {
        Cursor c = null;
        try {
            c = activity.getContentResolver().query(
                    uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(MediaStore.MediaColumns.DATA);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        } finally {
            try { if (c != null) c.close(); } catch (Exception ignored) {}
        }
        return null;
    }

    private static String findInCommonDirs(String name) {
        List<String> dirs = new ArrayList<>();
        dirs.add("/sdcard/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv/");
        dirs.add("/sdcard/Android/data/com.tencent.mobileqq/files/");
        dirs.add("/sdcard/Tencent/QQfile_recv/");
        dirs.add("/sdcard/tencent/QQfile_recv/");
        dirs.add("/sdcard/Download/WeiXin/");
        dirs.add("/sdcard/Android/data/com.tencent.mm/MicroMsg/Download/");
        dirs.add("/sdcard/Android/data/com.tencent.mm/files/");
        dirs.add("/sdcard/Download/");
        dirs.add("/storage/emulated/0/Download/");
        dirs.add("/sdcard/");
        for (String dir : dirs) {
            String candidate = dir + name;
            if (Shell.existsAsRoot(candidate)) return candidate;
        }
        return null;
    }

    private static String findFileByRoot(String name) {
        String escaped = name.replace("'", "'\\''");

        String[] searchDirs = {
                "/sdcard/Download",
                "/sdcard/Android/data",
                "/sdcard/Tencent",
                "/sdcard/tencent",
                "/sdcard/WeiXin",
                "/sdcard/Documents",
                "/storage/emulated/0/Download",
                "/storage/emulated/0/Android/data"
        };
        StringBuilder sb = new StringBuilder();
        for (String d : searchDirs) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(FileOps.q(d));
        }

        String cmd = "find " + sb + " -type f -name '" + escaped + "' 2>/dev/null | head -n 1";
        FileOps.SuResult res = FileOps.runSu(cmd);
        String out = res.text().trim();
        if (!out.isEmpty()) {
            String first = out.split("\\r?\\n")[0].trim();
            if (Shell.existsAsRoot(first)) return first;
        }

        // 还找不到时扩大到 /sdcard
        cmd = "find /sdcard -type f -name '" + escaped + "' 2>/dev/null | head -n 1";
        res = FileOps.runSu(cmd);
        out = res.text().trim();
        if (!out.isEmpty()) {
            String first = out.split("\\r?\\n")[0].trim();
            if (Shell.existsAsRoot(first)) return first;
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
            if (in == null) return null;

            out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            return dst.getAbsolutePath();
        } catch (Exception e) {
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
                    uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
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
        if (s.isEmpty() || s.equals(".") || s.equals("..")) return "incoming_file";
        if (s.length() > 120) s = s.substring(s.length() - 120);
        return s;
    }
}
