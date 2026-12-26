package com.sh.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 1001;

    private EditText pathInput;
    private TextView outputView;
    private ScrollView scrollView;
    private final StringBuilder output = new StringBuilder();

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (RunService.ACTION_LINE.equals(action)) {
                appendLine(intent.getStringExtra(RunService.EXTRA_LINE));
            } else if (RunService.ACTION_EXIT.equals(action)) {
                int code = intent.getIntExtra(RunService.EXTRA_EXIT, -1);
                appendLine("[进程结束，返回码: " + code + "]");
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        TextView title = new TextView(this);
        title.setText("脚本启动器");
        title.setTextSize(20);
        root.addView(title);

        pathInput = new EditText(this);
        pathInput.setHint("/data/local/tmp/xxx.sh");
        pathInput.setSingleLine(true);
        root.addView(pathInput);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button pick = new Button(this);
        pick.setText("浏览文件");
        pick.setOnClickListener(v -> openBrowser());
        btnRow.addView(pick);

        Button run = new Button(this);
        run.setText("运行");
        run.setOnClickListener(v -> runScript());
        btnRow.addView(run);

        Button clear = new Button(this);
        clear.setText("清空");
        clear.setOnClickListener(v -> {
            output.setLength(0);
            outputView.setText("");
        });
        btnRow.addView(clear);

        root.addView(btnRow);

        scrollView = new ScrollView(this);
        outputView = new TextView(this);
        outputView.setTypeface(Typeface.MONOSPACE);
        outputView.setTextSize(12);
        outputView.setMovementMethod(new ScrollingMovementMethod());
        scrollView.addView(outputView);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        requestPermissionsIfNeeded();
    }

    private void requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                }
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 100);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
        }
    }

    private void openBrowser() {
        Intent i = new Intent(this, FileBrowserActivity.class);
        i.putExtra(FileBrowserActivity.EXTRA_START, "/");
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null) {
            String path = data.getStringExtra(FileBrowserActivity.RESULT_PATH);
            if (path != null) pathInput.setText(path);
        }
    }

    private void runScript() {
        String path = pathInput.getText().toString().trim();
        if (path.isEmpty()) {
            Toast.makeText(this, "请先选择或输入脚本路径", Toast.LENGTH_SHORT).show();
            return;
        }
        if (output.length() > 0) output.append("\n");
        appendLine("> 执行: " + path);

        Intent i = new Intent(this, RunService.class);
        i.putExtra(RunService.EXTRA_PATH, path);
        ContextCompat.startForegroundService(this, i);
    }

    private void appendLine(String line) {
        if (line == null) return;
        output.append(line).append("\n");
        outputView.setText(output.toString());
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter();
        f.addAction(RunService.ACTION_LINE);
        f.addAction(RunService.ACTION_EXIT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, f);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        unregisterReceiver(receiver);
    }
}
