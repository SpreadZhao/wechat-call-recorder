package me.spreadzhao.wechatrec;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioRecordingConfiguration;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;
import java.util.List;

public final class RecorderApp extends Application {
    static final String WECHAT = "com.tencent.mm";
    static final String LIVE = "recording", RESULT = "results";
    private final Handler main = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private NotificationManager notices;
    private SharedPreferences settings;
    private boolean watching, inCall;
    private int wechatUid = -1;
    private Capture capture;
    private final Runnable endCall = () -> {
        inCall = false;
        if (capture != null) capture.finishCall();
    };
    private final AudioManager.OnModeChangedListener modeChanged = mode -> refresh();
    private final AudioManager.AudioRecordingCallback recordingChanged = new AudioManager.AudioRecordingCallback() {
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> list) { refresh(); }
    };
    private final AudioManager.AudioPlaybackCallback playbackChanged = new AudioManager.AudioPlaybackCallback() {
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> list) { refresh(); }
    };
    @Override public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        notices = getSystemService(NotificationManager.class);
        notices.createNotificationChannel(new NotificationChannel(LIVE, "正在录音", NotificationManager.IMPORTANCE_HIGH));
        notices.createNotificationChannel(new NotificationChannel(RESULT, "保存结果", NotificationManager.IMPORTANCE_DEFAULT));
        afterUnlock();
    }
    void afterUnlock() {
        if (!getSystemService(UserManager.class).isUserUnlocked()) return;
        settings = getSharedPreferences("recorder", Context.MODE_PRIVATE);
        if (settings.getBoolean("enabled", false)) watch();
    }
    boolean enabled() { return settings != null && settings.getBoolean("enabled", false); }
    String lastResult() { return settings.getString("last", "尚无录音"); }
    String missing() {
        for (String permission : new String[]{"android.permission.MODIFY_AUDIO_ROUTING",
                "android.permission.CAPTURE_VOICE_COMMUNICATION_OUTPUT", "android.permission.CAPTURE_AUDIO_OUTPUT",
                Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return permission;
        }
        if (!notices.areNotificationsEnabled() || notices.getNotificationChannel(LIVE).getImportance() == NotificationManager.IMPORTANCE_NONE)
            return "请开启“正在录音”通知";
        return null;
    }
    void setEnabled(boolean enabled) {
        settings.edit().putBoolean("enabled", enabled).apply();
        if (enabled) watch();
        else {
            if (watching) {
                audio.removeOnModeChangedListener(modeChanged);
                audio.unregisterAudioRecordingCallback(recordingChanged);
                audio.unregisterAudioPlaybackCallback(playbackChanged);
            }
            watching = false;
            main.removeCallbacks(endCall);
            endCall.run();
        }
    }
    private void watch() {
        if (watching || missing() != null) return;
        watching = true;
        audio.addOnModeChangedListener(getMainExecutor(), modeChanged);
        audio.registerAudioRecordingCallback(recordingChanged, main);
        audio.registerAudioPlaybackCallback(playbackChanged, main);
        refresh();
    }
    private boolean matches() throws ReflectiveOperationException, PackageManager.NameNotFoundException {
        if (audio.getMode() != AudioManager.MODE_IN_COMMUNICATION) return false;
        wechatUid = getPackageManager().getApplicationInfo(WECHAT, 0).uid;
        boolean ownsMic = false;
        for (AudioRecordingConfiguration r : audio.getActiveRecordingConfigurations()) {
            if (WECHAT.equals(RemoteAudio.packageName(r))) { ownsMic = true; break; }
        }
        if (!ownsMic) return false;
        for (AudioPlaybackConfiguration p : audio.getActivePlaybackConfigurations()) {
            int uid = (Integer) AudioPlaybackConfiguration.class.getMethod("getClientUid").invoke(p);
            if (uid == wechatUid && p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_VOICE_COMMUNICATION
                    && (Boolean) AudioPlaybackConfiguration.class.getMethod("isActive").invoke(p)) return true;
        }
        return false;
    }
    private void refresh() {
        if (!watching) return;
        boolean matches;
        try { matches = matches(); }
        catch (PackageManager.NameNotFoundException e) { matches = false; }
        catch (ReflectiveOperationException | RuntimeException e) {
            setEnabled(false);
            report(null, "无法识别微信通话：" + e);
            return;
        }
        if (!matches) {
            if (inCall && !main.hasCallbacks(endCall)) main.postDelayed(endCall, 600);
            return;
        }
        main.removeCallbacks(endCall);
        if (inCall || capture != null) return;
        inCall = true;
        if (missing() != null) { report(null, "请检查录音或通知权限"); return; }
        Notification n = new Notification.Builder(this, LIVE)
                .setSmallIcon(R.drawable.recording).setContentTitle("微信通话录音中")
                .setContentText("挂断后保存到 Recordings/WeChat")
                .setUsesChronometer(true).setWhen(System.currentTimeMillis()).setOngoing(true)
                .setContentIntent(openApp()).build();
        notices.notify(1, n);
        capture = new Capture(this, wechatUid, (session, uri, detail) -> main.post(() -> {
            if (capture == session) {
                capture = null;
                notices.cancel(1);
                report(uri, detail);
                if (!inCall) refresh();
            }
        }));
        capture.start();
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, Home.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private void report(Uri uri, String detail) {
        String title = uri == null ? "微信录音失败" : detail == null ? "微信录音已保存" : "微信录音需要检查";
        String text = detail == null ? CallFile.FOLDER : detail;
        settings.edit().putString("last", title + " · " + text).apply();
        PendingIntent action = openApp();
        if (uri != null) {
            Intent play = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/wav")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            action = PendingIntent.getActivity(this, 1, play, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        notices.notify(2, new Notification.Builder(this, RESULT).setSmallIcon(R.drawable.recording)
                .setContentTitle(title).setContentText(text).setContentIntent(action).setAutoCancel(true).build());
    }
}
