package me.spreadzhao.wechatrec;

/** Level the recorded microphone in 20 ms PCM blocks, without changing the call route. */
final class MicrophoneLevel {
    private static final double MAX_GAIN = 10.0;
    private double gain = MAX_GAIN;

    void apply(short[] mic, int frames) {
        if (frames == 0) return;
        int peak = 1;
        for (int i = 0; i < frames; i++) peak = Math.max(peak, Math.abs((int) mic[i]));

        // Reduce gain quickly for a loud syllable and recover over about two seconds.
        double target = Math.max(1.0, Math.min(MAX_GAIN, 16000.0 / peak));
        double end = target < gain ? target : gain + (target - gain) * 0.01;
        // Look at the complete block before applying the ramp so transients cannot clip.
        double start = Math.min(gain, Math.max(1.0, 30000.0 / peak));
        double step = (end - start) / frames;
        for (int i = 0; i < frames; i++) {
            mic[i] = (short) Math.round(mic[i] * (start + step * (i + 1)));
        }
        gain = end;
    }
}
