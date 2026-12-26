package com.sh.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 用 su 列目录，可浏览根目录（/、/system、/data、/sdcard ...）。
 * 点击目录进入，点击文件返回路径。
 */
public class FileBrowserActivity extends Activity {

    public static final String EXTRA_START = "start_path";
    public static final String RESULT_PATH = "result_path";

    private String currentPath;
    private EditText pathView;
    private ListView listView;
    private final List<Shell.Entry> entries = new ArrayList<>();
    private final List<String> display = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shell.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 16, 16, 16);

        // 路径输入 + 跳转
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);

        pathView = new EditText(this);
        pathView.setSingleLine(true);
        pathView.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(pathView);

        Button go = new Button(this);
        go.setText("跳转");
        go.setOnClickListener(v -> {
            String p = pathView.getText().toString().trim();
            if (!p.startsWith("/")) p = "/" + p;
            load(p);
        });
        top.addView(go);

        root.addView(top);

        // 上一级
        Button up = new Button(this);
        up.setText("上一级");
        up.setOnClickListener(v -> {
            if (currentPath == null || currentPath.equals("/")) return;
            int idx = currentPath.lastIndexOf('/');
            if (idx <= 0) load("/");
            else load(currentPath.substring(0, idx));
        });
        root.addView(up);

        // 列表
        listView = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, display);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Shell.Entry e = entries.get(position);
            String full = currentPath.equals("/")
                    ? "/" + e.name
                    : currentPath + "/" + e.name;
            if (e.isDir) {
                load(full);
            } else {
                Intent data = new Intent();
                data.putExtra(RESULT_PATH, full);
                setResult(RESULT_OK, data);
                finish();
            }
        });
        root.addView(listView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        String start = getIntent().getStringExtra(EXTRA_START);
        load(start == null || start.isEmpty() ? "/" : start);
    }

    private void load(String path) {
        currentPath = path;
        pathView.setText(path);
        listView.setEnabled(false);
        new Thread(() -> {
            List<Shell.Entry> list = Shell.listDir(path);
            runOnUiThread(() -> {
                entries.clear();
                display.clear();
                entries.addAll(list);
                for (Shell.Entry e : entries) {
                    display.add(e.isDir ? "📁 " + e.name : "    " + e.name);
                }
                adapter.notifyDataSetChanged();
                listView.setEnabled(true);
                if (list.isEmpty()) {
                    Toast.makeText(this, "目录为空或无法读取", Toast.LENGTH_SHORT).show();
                }
            });
        }, "file-browser").start();
    }
}
