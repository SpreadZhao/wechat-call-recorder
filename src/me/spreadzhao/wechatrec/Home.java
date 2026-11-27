package me.spreadzhao.wechatrec;

import android.Manifest;
import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Home extends Activity {
    private RecorderApp app;
    private TextView state;
    private Button toggle;
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        app = (RecorderApp) getApplication();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad, pad, pad);
        state = new TextView(this);
        state.setTextSize(18);
        form.addView(state);
        toggle = new Button(this);
        toggle.setOnClickListener(view -> {
            if (app.enabled()) { app.setEnabled(false); update(); return; }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
            } else enable();
        });
        form.addView(toggle);
        setContentView(form);
    }
    private void enable() {
        if (app.missing() == null) app.setEnabled(true);
        update();
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        super.onRequestPermissionsResult(code, p, g);
        if (code == 1) enable();
    }
    @Override public void onResume() { super.onResume(); update(); }
    private void update() {
        String missing = app.missing();
        state.setText((app.enabled() ? "自动录音已开启" : "自动录音已关闭") + "\n\n"
                + "微信语音和视频通话的音频将保存到 " + CallFile.FOLDER + "\n\n"
                + (missing == null ? app.lastResult() : "需要权限：" + missing));
        toggle.setText(app.enabled() ? "关闭自动录音" : "启用自动录音");
    }
}
