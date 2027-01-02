package com.sh.launcher;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class FileOps {

    static class CmdResult {
        int code;
        byte[] data;

        String text() {
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private FileOps() {}

    static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    static String joinPath(String dir, String name) {
        if (dir == null || dir.isEmpty()) dir = "/";
        if (dir.equals("/")) return "/" + name;
        if (dir.endsWith("/")) return dir + name;
        return dir + "/" + name;
    }

    static String basename(String p) {
        if (p == null || p.isEmpty() || p.equals("/")) return p;
        String s = p;
        while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int idx = s.lastIndexOf('/');
        return idx >= 0 ? s.substring(idx + 1) : s;
    }

    static String dirname(String p) {
        if (p == null || p.isEmpty() || p.equals("/")) return "/";
        String s = p;
        while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int idx = s.lastIndexOf('/');
        if (idx <= 0) return "/";
        return s.substring(0, idx);
    }

    static boolean isSelfOrSubdir(String destDir, String src) {
        if (destDir == null || src == null) return false;
        String d = destDir.endsWith("/") ? destDir : destDir + "/";
        String s = src.endsWith("/") ? src : src + "/";
        return destDir.equals(src) || d.startsWith(s);
    }

    static CmdResult runCmd(String cmd) {
        CmdResult r = new CmdResult();
        try {
            Process p = new ProcessBuilder(Shell.execBin(), "-c", cmd)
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

    static boolean writeText(String path, String content) {
        String b64 = android.util.Base64.encodeToString(
                content.getBytes(StandardCharsets.UTF_8),
                android.util.Base64.NO_WRAP);
        CmdResult r = runCmd("echo " + b64 + " | base64 -d > " + q(path));
        return r.code == 0;
    }

    static String joinLines(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) sb.append(s).append("\n");
        return sb.toString();
    }
}
