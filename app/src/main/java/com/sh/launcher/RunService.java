package com.sh.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

public class RunService extends Service {

    public static final String ACTION_LINE = "com.sh.launcher.LINE";
    public static final String ACTION_EXIT = "com.sh.launcher.EXIT";
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_LINE = "line";
    public static final String EXTRA_EXIT = "exit";

    private static final String CHANNEL_ID = "run";
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "脚本运行", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification("脚本启动器", "正在运行…"));

        if (running.get()) {
            broadcastLine("[已有任务在运行，忽略本次请求]");
            return START_NOT_STICKY;
        }

        String path = intent != null ? intent.getStringExtra(EXTRA_PATH) : null;
        if (path == null) {
            broadcastExit(-1);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Shell.existsAsSystem(path)) {
            broadcastLine("文件不存在或不可读: " + path);
            broadcastExit(-1);
            stopSelf();
            return START_NOT_STICKY;
        }

        running.set(true);
        Shell.runAsSystem(path, new Shell.Sink() {
            @Override
            public void onLine(String line) {
                broadcastLine(line);
            }

            @Override
            public void onExit(int code) {
                running.set(false);
                broadcastExit(code);
                stopSelf();
            }
        });
        return START_NOT_STICKY;
    }

    private void broadcastLine(String line) {
        Intent i = new Intent(ACTION_LINE);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_LINE, line);
        sendBroadcast(i);
    }

    private void broadcastExit(int code) {
        Intent i = new Intent(ACTION_EXIT);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_EXIT, code);
        sendBroadcast(i);
    }

    private Notification buildNotification(String title, String text) {
        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .build();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }
}
