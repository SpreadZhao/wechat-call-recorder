package me.spreadzhao.wechatrec;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** A seekable stereo PCM file. Publish the MediaStore row only after the header is final. */
final class CallFile {
    static final int RATE = 16000;
    static final String FOLDER = "Recordings/WeChat/";
    private final ContentResolver resolver;
    private final Uri uri;
    private final FileChannel channel;
    private final ByteBuffer samples = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private long frames;

    CallFile(Context context) throws IOException {
        resolver = context.getContentResolver();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.Audio.Media.DISPLAY_NAME, "WeChat-" + stamp + ".wav");
        values.put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav");
        values.put(MediaStore.Audio.Media.RELATIVE_PATH, FOLDER);
        values.put(MediaStore.Audio.Media.IS_PENDING, 1);
        uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("无法创建录音文件");
        try {
            ParcelFileDescriptor fd = resolver.openFileDescriptor(uri, "rw");
            if (fd == null) throw new IOException("无法打开录音文件");
            channel = new ParcelFileDescriptor.AutoCloseOutputStream(fd).getChannel();
            try { header(); } catch (IOException e) { channel.close(); throw e; }
        } catch (IOException | RuntimeException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
    }

    void append(short[] near, short[] far, int count) throws IOException {
        if ((frames + count) * 4 > 0xffffffffL - 36) throw new IOException("WAV 文件达到大小限制");
        samples.clear();
        for (int i = 0; i < count; ++i) samples.putShort(near[i]).putShort(far[i]);
        samples.flip();
        while (samples.hasRemaining()) channel.write(samples);
        frames += count;
    }

    private void header() throws IOException {
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(0x46464952).putInt((int) (36 + frames * 4)).putInt(0x45564157);
        h.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 2);
        h.putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16);
        h.putInt(0x61746164).putInt((int) (frames * 4)).flip();
        channel.position(0);
        while (h.hasRemaining()) channel.write(h);
    }

    Uri finish() throws IOException {
        try {
            try { header(); channel.truncate(44 + frames * 4); channel.force(true); }
            finally { channel.close(); }
            if (frames > 0) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Audio.Media.IS_PENDING, 0);
                if (resolver.update(uri, values, null, null) != 1) throw new IOException("发布录音失败");
                return uri;
            }
        } catch (IOException | RuntimeException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        resolver.delete(uri, null, null);
        return null;
    }
}
