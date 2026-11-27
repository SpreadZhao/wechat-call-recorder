package me.spreadzhao.wechatrec;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;

/** System SDK audio policy for this platform-installed package. */
final class RemoteAudio implements AutoCloseable {
    private final AudioManager manager;
    private final Class<?> policyClass;
    private final Object policy;
    final AudioRecord record;

    static String packageName(AudioRecordingConfiguration config) throws ReflectiveOperationException {
        return (String) AudioRecordingConfiguration.class.getMethod("getClientPackageName").invoke(config);
    }

    RemoteAudio(Context context, int uid) throws ReflectiveOperationException {
        manager = context.getSystemService(AudioManager.class);
        String prefix = "android.media.audiopolicy.";
        Class<?> rule = Class.forName(prefix + "AudioMixingRule");
        Class<?> ruleBuilder = Class.forName(prefix + "AudioMixingRule$Builder");
        Object rules = ruleBuilder.getConstructor().newInstance();
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build();
        java.lang.reflect.Method add = ruleBuilder.getMethod("addMixRule", int.class, Object.class);
        add.invoke(rules, rule.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null), attributes);
        add.invoke(rules, rule.getField("RULE_MATCH_UID").getInt(null), uid);

        Class<?> mix = Class.forName(prefix + "AudioMix");
        Class<?> mixBuilder = Class.forName(prefix + "AudioMix$Builder");
        Object builder = mixBuilder.getConstructor(rule).newInstance(ruleBuilder.getMethod("build").invoke(rules));
        int flags = mix.getField("ROUTE_FLAG_RENDER").getInt(null) | mix.getField("ROUTE_FLAG_LOOP_BACK").getInt(null);
        mixBuilder.getMethod("setRouteFlags", int.class).invoke(builder, flags);
        AudioFormat output = new AudioFormat.Builder().setSampleRate(CallFile.RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
        mixBuilder.getMethod("setFormat", AudioFormat.class).invoke(builder, output);
        Object remoteMix = mixBuilder.getMethod("build").invoke(builder);
        policyClass = Class.forName(prefix + "AudioPolicy");
        Class<?> policyBuilder = Class.forName(prefix + "AudioPolicy$Builder");
        Object policies = policyBuilder.getConstructor(Context.class).newInstance(context);
        policyBuilder.getMethod("addMix", mix).invoke(policies, remoteMix);
        policy = policyBuilder.getMethod("build").invoke(policies);
        int result = (Integer) AudioManager.class.getMethod("registerAudioPolicy", policyClass).invoke(manager, policy);
        if (result != 0) throw new IllegalStateException("无法注册微信通话音频策略 (" + result + ")");
        try {
            record = (AudioRecord) policyClass.getMethod("createAudioRecordSink", mix).invoke(policy, remoteMix);
            if (record == null) throw new IllegalStateException("无法创建对方声音的音轨");
        } catch (ReflectiveOperationException | RuntimeException e) {
            unregister();
            throw e;
        }
    }

    private void unregister() {
        try {
            AudioManager.class.getMethod("unregisterAudioPolicy", policyClass).invoke(manager, policy);
        } catch (ReflectiveOperationException e) {
            android.util.Log.e("WeChatRecorder", "Unregister audio policy", e);
        }
    }

    @Override public void close() {
        try { record.release(); } finally { unregister(); }
    }
}
