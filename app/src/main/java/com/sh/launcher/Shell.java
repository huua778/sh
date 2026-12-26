package com.sh.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class Shell {

    public static final String SU_KEY = "su_path";
    private static String suPath = "su";

    public static void init(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences("launcher_root", Context.MODE_PRIVATE);
        String v = sp.getString(SU_KEY, "");
        if (v == null) v = "";
        v = v.trim();
        suPath = v.isEmpty() ? "su" : v;
    }

    public static String su() { return suPath; }

    public static void saveSu(Context ctx, String path) {
        String v = path == null ? "" : path.trim();
        if (v.length() > 4096) throw new IllegalArgumentException("路径过长");
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < 0x20 || c == 0x7f) throw new IllegalArgumentException("路径含控制字符");
        }
        if (!v.isEmpty() && (!v.startsWith("/") || v.endsWith("/"))) {
            throw new IllegalArgumentException("请填 su 的完整绝对路径");
        }
        ctx.getApplicationContext().getSharedPreferences("launcher_root", Context.MODE_PRIVATE)
                .edit().putString(SU_KEY, v).apply();
        suPath = v.isEmpty() ? "su" : v;
    }

    public interface Sink {
        void onLine(String line);
        void onExit(int code);
    }

    /** 单引号转义 */
    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** 用 su 检查路径是否存在 */
    public static boolean existsAsRoot(String path) {
        try {
            Process p = new ProcessBuilder(suPath, "-c",
                    "test -e " + quote(path) + " && echo YES || echo NO")
                    .redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            String line = r.readLine();
            p.waitFor();
            return "YES".equals(line);
        } catch (Exception e) {
            return false;
        }
    }

    /** 用 su 读文件前 4 字节判断是否 ELF */
    public static boolean isElfAsRoot(String path) {
        try {
            Process p = new ProcessBuilder(suPath, "-c", "head -c 4 " + quote(path))
                    .redirectErrorStream(false).start();
            byte[] b = new byte[4];
            int n = p.getInputStream().read(b);
            p.waitFor();
            if (n < 4) return false;
            return b[0] == 0x7f && b[1] == 'E' && b[2] == 'L' && b[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    /** 用 su 列出目录，返回条目列表（目录优先，再按名字排序） */
    public static List<Entry> listDir(String path) {
        List<Entry> result = new ArrayList<>();
        try {
            ProcessBuilder pb = new ProcessBuilder(suPath, "-c",
                    "ls -1ap " + quote(path));
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    boolean isDir = line.endsWith("/");
                    String name = isDir ? line.substring(0, line.length() - 1) : line;
                    if (name.equals(".") || name.equals("..")) continue;
                    result.add(new Entry(name, isDir));
                }
            }
            p.waitFor();
        } catch (Exception ignored) {}
        result.sort((a, b) -> {
            if (a.isDir != b.isDir) return a.isDir ? -1 : 1;
            return a.name.compareToIgnoreCase(b.name);
        });
        return result;
    }

    /** 用 su 执行文件：ELF 直接执行，其它用 sh 执行，输出经 Sink 回传 */
    public static void runAsRoot(String path, Sink sink) {
        new Thread(() -> {
            int exit = -1;
            try {
                String q = quote(path);
                String cmdStr = isElfAsRoot(path)
                        ? (q + " 2>&1")
                        : ("sh " + q + " 2>&1");

                List<String> cmd = new ArrayList<>();
                cmd.add(suPath);
                cmd.add("-c");
                cmd.add(cmdStr);

                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();

                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (sink != null) sink.onLine(line);
                    }
                }
                exit = p.waitFor();
            } catch (Exception e) {
                if (sink != null) sink.onLine("ERROR: " + e.getMessage());
            } finally {
                if (sink != null) sink.onExit(exit);
            }
        }, "shell-run").start();
    }

    public static class Entry {
        public final String name;
        public final boolean isDir;
        public Entry(String name, boolean isDir) {
            this.name = name;
            this.isDir = isDir;
        }
    }
}
