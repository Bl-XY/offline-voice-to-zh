package app.t2t.offlinevoice;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

// Single short, mono PCM clip. Never writes a recording to storage.
final class VoicePlayer {
    private static final int RATE = AudioSamples.MODEL_RATE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private short[] samples;
    private AudioTrack track;
    private int position;
    private boolean playing;
    private int startFrame;
    private long started;

    VoicePlayer(Runnable changed) { this.changed = changed; }

    void replace(short[] clip) {
        clear();
        samples = clip;
    }

    boolean available() { return samples != null; }
    boolean isPlaying() { return playing; }
    int lengthMs() { return samples == null ? 0 : samples.length * 1000 / RATE; }
    int positionMs() { return position * 1000 / RATE; }

    void clear() {
        pause();
        if (samples != null) Arrays.fill(samples, (short) 0);
        samples = null;
        position = 0;
    }

    JSONObject state() throws JSONException {
        if (samples == null) return null;
        return new JSONObject().put("duration", lengthMs()).put("position", positionMs()).put("playing", playing);
    }

    void control(String action, int millis) {
        if (samples == null) return;
        boolean resume = playing;
        pause();
        switch (action) {
            case "play" -> resume = !resume;
            case "replay" -> { position = 0; resume = true; }
            case "stop" -> { position = 0; resume = false; }
            case "seek" -> position = (int) Math.min(samples.length, Math.max(0, millis) * (long) RATE / 1000);
        }
        if (resume) start();
        changed.run();
    }

    private void start() {
        if (position >= samples.length) position = 0;
        int count = samples.length - position;
        try {
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(RATE).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(count * 2).build();
            if (track.write(samples, position, count) != count) throw new IllegalStateException("PCM write failed");
            startFrame = position;
            track.play();
            playing = true;
            started = SystemClock.uptimeMillis();
            handler.postDelayed(this::tick, 100);
        } catch (RuntimeException e) {
            pause();
            throw e;
        }
    }

    private void tick() {
        if (!playing) return;
        position = Math.min(samples.length, startFrame + track.getPlaybackHeadPosition());
        if (position >= samples.length || SystemClock.uptimeMillis() - started > (samples.length - startFrame) / 16 + 750) {
            pause();
            position = samples.length;
        } else handler.postDelayed(this::tick, 120);
        changed.run();
    }

    void pause() {
        handler.removeCallbacksAndMessages(null);
        playing = false;
        if (track != null) {
            track.release();
            track = null;
        }
    }
}
