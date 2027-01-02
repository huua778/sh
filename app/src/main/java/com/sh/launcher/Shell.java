package com.sh.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class Shell {

    public static final String EXEC_KEY = "exec_path";
    private static String execBinPath = "su";

    private static int terminalCols = 42;
    private static int terminalRows = 40;

    public static void init(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences("launcher_cfg", Context.MODE_PRIVATE);
        String v = sp.getString(EXEC_KEY, "");
        if (v == null) v = "";
        v = v.trim();
        execBinPath = v.isEmpty() ? "su" : v;
    }

    public static String execBin() { return execBinPath; }

    public static void setTerminalSize(int cols, int rows) {
        if (cols >= 20 && cols <= 200) terminalCols = cols;
        if (rows >= 10 && rows <= 200) terminalRows = rows;
    }

    public static void saveExecBin(Context ctx, String path) {
        String v = path == null ? "" : path.trim();
        if (v.length() > 4096) throw new IllegalArgumentException("路径过长");
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < 0x20 || c == 0x7f) throw new IllegalArgumentException("路径含控制字符");
        }
        if (!v.isEmpty() && (!v.startsWith("/") || v.endsWith("/"))) {
            throw new IllegalArgumentException("请填完整绝对路径");
        }
        ctx.getApplicationContext().getSharedPreferences("launcher_cfg", Context.MODE_PRIVATE)
                .edit().putString(EXEC_KEY, v).apply();
        execBinPath = v.isEmpty() ? "su" : v;
    }

    public interface Sink {
        default void onLine(String line) {}
        default void onOutput(String text) {}
        void onExit(int code);
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    public static boolean existsAsSystem(String path) {
        try {
            Process p = new ProcessBuilder(execBinPath, "-c",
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

    public static boolean isElfAsSystem(String path) {
        try {
            Process p = new ProcessBuilder(execBinPath, "-c", "head -c 4 " + quote(path))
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

    public static List<Entry> listDir(String path) {
        List<Entry> result = new ArrayList<>();
        try {
            ProcessBuilder pb = new ProcessBuilder(execBinPath, "-c", "ls -1ap " + quote(path));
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

    public static boolean writeFileAsSystem(String path, String content) {
        try {
            String b64 = Base64.encodeToString(
                    content.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            String dir = path.substring(0, path.lastIndexOf('/'));
            String cmd = "mkdir -p " + quote(dir) + " && echo " + b64
                    + " | base64 -d > " + quote(path);
            Process p = new ProcessBuilder(execBinPath, "-c", cmd)
                    .redirectErrorStream(true).start();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static int killShProcesses() {
        try {
            Process p = new ProcessBuilder(execBinPath, "-c",
                    "pkill -9 -x sh 2>/dev/null; " +
                    "killall -9 sh 2>/dev/null; " +
                    "pkill -9 -f '/system/bin/sh' 2>/dev/null; " +
                    "true")
                    .redirectErrorStream(true).start();
            p.waitFor();
            return 0;
        } catch (Exception e) {
            return -1;
        }
    }

    public static void runAsSystem(String path, Sink sink) {
        new Thread(() -> {
            int exit = -1;
            try {
                String q = quote(path);
                String cmdStr = isElfAsSystem(path) ? (q + " 2>&1") : ("sh " + q + " 2>&1");
                List<String> cmd = new ArrayList<>();
                cmd.add(execBinPath);
                cmd.add("-c");
                cmd.add(cmdStr);
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();
                SmartOutputDecoder decoder = new SmartOutputDecoder();
                InputStream raw = p.getInputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = raw.read(buf)) != -1) {
                    String text = decoder.decode(buf, n);
                    if (sink != null && text.length() > 0) sink.onLine(text);
                }
                exit = p.waitFor();
            } catch (Exception e) {
                if (sink != null) sink.onLine("ERROR: " + e.getMessage());
            } finally {
                if (sink != null) sink.onExit(exit);
            }
        }, "shell-run").start();
    }

    private static boolean hasScriptCommand() {
        try {
            Process p = new ProcessBuilder(execBinPath, "-c",
                    "command -v script >/dev/null 2>&1 || " +
                    "[ -x /data/adb/magisk/busybox ] || " +
                    "[ -x /data/adb/ksu/bin/busybox ] || " +
                    "[ -x /data/adb/ap/bin/busybox ]")
                    .redirectErrorStream(true).start();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static class Session {
        private Process process;
        private BufferedWriter stdin;
        private volatile boolean alive;
        private boolean usingPty;

        public boolean isAlive() { return alive; }
        public boolean isUsingPty() { return usingPty; }

        public void sendLine(String line) {
            if (!alive || stdin == null) return;
            try {
                stdin.write(line);
                stdin.write("\n");
                stdin.flush();
            } catch (IOException ignored) {}
        }

        public void sendKey(String key) {
            if (!alive || stdin == null) return;
            try {
                stdin.write(key);
                stdin.flush();
            } catch (IOException ignored) {}
        }

        public void close() {
            alive = false;
            try {
                if (stdin != null) {
                    stdin.write("\u0003");
                    stdin.write("\nexit\n");
                    stdin.flush();
                    stdin.close();
                }
            } catch (Exception ignored) {}
            if (process != null) {
                try { process.destroy(); } catch (Exception ignored) {}
            }
        }
    }

    public static Session startInteractive(String cmdStr, Sink sink) {
        Session session = new Session();
        boolean usePty = hasScriptCommand();
        session.usingPty = usePty;

        new Thread(() -> {
            int exit = -1;
            try {
                String env = "export TERM=xterm-256color LINES=" + terminalRows
                        + " COLUMNS=" + terminalCols + "; "
                        + "stty cols " + terminalCols + " rows " + terminalRows + " 2>/dev/null; ";

                String inner = env + cmdStr;
                String escaped = inner.replace("'", "'\\''");

                String runCmd;
                if (usePty) {
                    runCmd = "if command -v script >/dev/null 2>&1; then "
                            + "  if script -q -f -c 'true' /dev/null >/dev/null 2>&1; then "
                            + "    exec script -q -f -c '" + escaped + "' /dev/null; "
                            + "  else "
                            + "    exec script -q -c '" + escaped + "' /dev/null; "
                            + "  fi; "
                            + "elif [ -x /data/adb/magisk/busybox ]; then "
                            + "  exec /data/adb/magisk/busybox script -q -f -c '" + escaped + "' /dev/null; "
                            + "elif [ -x /data/adb/ksu/bin/busybox ]; then "
                            + "  exec /data/adb/ksu/bin/busybox script -q -f -c '" + escaped + "' /dev/null; "
                            + "elif [ -x /data/adb/ap/bin/busybox ]; then "
                            + "  exec /data/adb/ap/bin/busybox script -q -f -c '" + escaped + "' /dev/null; "
                            + "else "
                            + "  exec sh -c '" + escaped + "'; "
                            + "fi";
                } else {
                    runCmd = env + cmdStr;
                }

                List<String> cmd = new ArrayList<>();
                cmd.add(execBinPath);
                cmd.add("-c");
                cmd.add(runCmd);

                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();
                session.process = p;
                session.stdin = new BufferedWriter(
                        new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
                session.alive = true;

                SmartOutputDecoder decoder = new SmartOutputDecoder();
                InputStream raw = p.getInputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = raw.read(buf)) != -1) {
                    String chunk = decoder.decode(buf, n);
                    if (sink != null && chunk.length() > 0) sink.onOutput(chunk);
                }
                exit = p.waitFor();
            } catch (Exception e) {
                if (sink != null) sink.onOutput("\nERROR: " + e.getMessage() + "\n");
            } finally {
                session.alive = false;
                if (sink != null) sink.onExit(exit);
            }
        }, "shell-pty").start();
        return session;
    }

    public static class Entry {
        public final String name;
        public final boolean isDir;
        public Entry(String name, boolean isDir) {
            this.name = name;
            this.isDir = isDir;
        }
    }

    static class SmartOutputDecoder {
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
        private boolean useGb18030 = false;

        String decode(byte[] data, int len) {
            if (len <= 0) return "";
            pending.write(data, 0, len);
            byte[] bytes = pending.toByteArray();
            pending.reset();

            StringBuilder sb = new StringBuilder();
            int pos = 0;

            while (pos < bytes.length) {
                Charset cs = useGb18030
                        ? Charset.forName("GB18030")
                        : StandardCharsets.UTF_8;

                CodingErrorAction action = useGb18030
                        ? CodingErrorAction.REPLACE
                        : CodingErrorAction.REPORT;

                CharsetDecoder dec = cs.newDecoder()
                        .onMalformedInput(action)
                        .onUnmappableCharacter(action);

                ByteBuffer in = ByteBuffer.wrap(bytes, pos, bytes.length - pos);
                CharBuffer out = CharBuffer.allocate(bytes.length - pos + 16);

                CoderResult cr = dec.decode(in, out, false);

                if (cr.isMalformed() || cr.isUnmappable()) {
                    if (!useGb18030) {
                        useGb18030 = true;
                        sb.setLength(0);
                        pos = 0;
                        continue;
                    }
                }

                out.flip();
                sb.append(out);

                int consumed = in.position();
                if (consumed == 0) break;
                pos += consumed;
            }

            if (pos < bytes.length) {
                pending.write(bytes, pos, bytes.length - pos);
            }
            return sb.toString();
        }
    }
}
