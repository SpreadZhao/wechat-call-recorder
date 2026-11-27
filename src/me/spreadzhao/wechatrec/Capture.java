package me.spreadzhao.wechatrec;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

final class Capture extends Thread {
    interface Listener { void done(Capture session, Uri uri, String detail); }
    private final Context context;
    private final int uid;
    private final Listener listener;
    private volatile boolean running = true;

    Capture(Context context, int uid, Listener listener) {
        super("WeChat call audio");
        this.context = context;
        this.uid = uid;
        this.listener = listener;
    }
    void finishCall() { running = false; }

    @Override public void run() {
        Uri uri = null;
        String error = null;
        CallFile file = null;
        int nearPeak = 0, farPeak = 0;
        try (RemoteAudio remote = new RemoteAudio(context, uid)) {
            AudioFormat format = new AudioFormat.Builder().setSampleRate(CallFile.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            AudioRecord mic = new AudioRecord.Builder().setAudioFormat(format)
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setPrivacySensitive(false).setBufferSizeInBytes(CallFile.RATE).build();
            try {
                remote.record.startRecording();
                mic.startRecording();
                if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING ||
                        remote.record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                    throw new IllegalStateException("录音输入没有启动");
                file = new CallFile(context);
                short[] near = new short[320], far = new short[320];
                MicrophoneLevel micLevel = new MicrophoneLevel();
                int n = 0, f = 0;
                long lastWrite = SystemClock.elapsedRealtime();
                while (running) {
                    n = fill(mic, near, n);
                    f = fill(remote.record, far, f);
                    if (n == near.length && f == far.length) {
                        for (int i = 0; i < n; i++) {
                            nearPeak = Math.max(nearPeak, Math.abs((int) near[i]));
                            farPeak = Math.max(farPeak, Math.abs((int) far[i]));
                        }
                        micLevel.apply(near, n);
                        file.append(near, far, n);
                        lastWrite = SystemClock.elapsedRealtime();
                        n = f = 0;
                    } else {
                        if (SystemClock.elapsedRealtime() - lastWrite > 4000)
                            throw new IllegalStateException("超过 4 秒没有收到完整双声道数据");
                        SystemClock.sleep(5);
                    }
                }
            } finally { mic.release(); }
        } catch (Exception e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            error = cause.toString();
            Log.e("WeChatRecorder", "Capture failed", e);
        } finally {
            if (file != null) {
                try { uri = file.finish(); } catch (Exception e) { error = e.toString(); }
            }
        }
        Log.i("WeChatRecorder", "Capture ended: nearPeak=" + nearPeak + " farPeak=" + farPeak + " saved=" + (uri != null));
        if (error == null && (nearPeak == 0 || farPeak == 0))
            error = nearPeak == 0 && farPeak == 0 ? "双方音轨均为静音" : nearPeak == 0 ? "本机音轨为静音" : "对方音轨为静音";
        listener.done(this, uri, error);
    }

    private static int fill(AudioRecord record, short[] buf, int used) {
        if (used == buf.length) return used;
        int n = record.read(buf, used, buf.length - used, AudioRecord.READ_NON_BLOCKING);
        if (n < 0) throw new IllegalStateException("读取通话音频失败 (" + n + ")");
        return used + n;
    }
}
