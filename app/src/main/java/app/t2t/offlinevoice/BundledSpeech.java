package app.t2t.offlinevoice;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.SpeechRecognizer;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class BundledSpeech implements SpeechInput {
    static final int ERROR_MODEL = 1001;
    static final int ERROR_INFERENCE = 1002;
    static final int ERROR_INFERENCE_TIMEOUT = 1003;
    private static final int[] RATES = { AudioSamples.MODEL_RATE, 48_000, 44_100 };
    private static final String MODEL_FILE = "ggml-base-q5_1.bin";

    // Serializing work also prevents two model contexts coexisting during activity recreation.
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> new Thread(r, "BundledSpeech"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AssetManager assets;
    private Boolean usable;
    private Attempt current;
    // Accessed only on WORKER.
    private long model;

    BundledSpeech(Context context) {
        assets = context.getApplicationContext().getAssets();
    }

    @Override public boolean available() {
        if (usable == null) {
            try (var file = assets.openFd(MODEL_FILE)) {
                usable = file.getLength() > 0 && Library.LOADED;
            } catch (java.io.IOException | RuntimeException e) {
                usable = false;
            }
        }
        return usable;
    }

    @Override public void start(Language language, Listener listener) {
        cancel();
        if (!available()) {
            listener.error(ERROR_MODEL);
            return;
        }
        Attempt attempt = new Attempt(language, listener);
        current = attempt;
        WORKER.execute(() -> run(attempt));
    }

    @Override public void stop(Listener listener) {
        if (current != null) current.stopped = true;
    }

    @Override public void cancel() {
        Attempt previous = current;
        current = null;
        if (previous != null) {
            main.removeCallbacks(previous.timeout);
            previous.cancel();
        }
    }

    @Override public void close() {
        cancel();
        WORKER.execute(() -> {
            if (model != 0) freeModel(model);
            model = 0;
        });
    }

    @SuppressLint("MissingPermission") // MainActivity grants permission before starting; revocation is caught below.
    private void run(Attempt attempt) {
        try {
            if (attempt.cancelled) return;
            Capture capture = record(attempt);
            if (attempt.cancelled) return;
            if (!AudioSamples.hasSignal(capture.samples, capture.length, capture.rate)) {
                complete(attempt, "", SpeechRecognizer.ERROR_NO_MATCH);
                return;
            }
            main.post(() -> {
                if (current != attempt) return;
                attempt.listener.processing();
                main.postDelayed(attempt.timeout, 90_000);
            });
            try {
                if (model == 0) model = initModel(assets);
            } catch (RuntimeException | LinkageError e) {
                complete(attempt, "", ERROR_MODEL);
                return;
            }
            if (model == 0) {
                complete(attempt, "", ERROR_MODEL);
                return;
            }
            if (attempt.cancelled) return;
            short[] input = AudioSamples.downsample(capture.samples, capture.length, capture.rate);
            long flag = attempt.allocateFlag();
            if (flag == 0) {
                if (!attempt.cancelled) complete(attempt, "", ERROR_INFERENCE);
                return;
            }
            try {
                int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
                int samples = capture.rate == AudioSamples.MODEL_RATE ? capture.length : input.length;
                byte[] raw = recognize(model, input, samples, attempt.language.translationTag, threads, flag);
                if (!attempt.cancelled) {
                    String text = new String(raw, StandardCharsets.UTF_8).strip();
                    if (!text.isEmpty()) attempt.clip = Arrays.copyOf(input, samples);
                    complete(attempt, text, SpeechRecognizer.ERROR_NO_MATCH);
                }
            } catch (RuntimeException | LinkageError e) {
                complete(attempt, "", ERROR_INFERENCE);
            } finally {
                attempt.releaseFlag();
            }
        } catch (SecurityException e) {
            complete(attempt, "", SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
        } catch (RuntimeException e) {
            complete(attempt, "", SpeechRecognizer.ERROR_AUDIO);
        }
    }

    private record Capture(short[] samples, int length, int rate) {}

    @SuppressLint("MissingPermission")
    private Capture record(Attempt attempt) {
        if (attempt.stopped || attempt.cancelled) return new Capture(new short[0], 0, AudioSamples.MODEL_RATE);
        AudioRecord recorder = openRecorder();
        int rate = recorder.getSampleRate();
        short[] samples = new short[rate * AudioSamples.MAX_SECONDS];
        int used = 0;
        try {
            if (attempt.cancelled || attempt.stopped) return new Capture(samples, 0, rate);
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("AudioRecord did not start");
            }
            long deadline = SystemClock.elapsedRealtime() + AudioSamples.MAX_SECONDS * 1_000L;
            while (!attempt.cancelled && !attempt.stopped && used < samples.length
                    && SystemClock.elapsedRealtime() < deadline) {
                int n = recorder.read(samples, used, Math.min(rate / 50, samples.length - used), AudioRecord.READ_NON_BLOCKING);
                if (n < 0) throw new IllegalStateException("Microphone read failed");
                if (n > 0) used += n;
                else SystemClock.sleep(10);
            }
            return new Capture(samples, used, rate);
        } finally {
            try {
                if (recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) recorder.stop();
            } finally {
                recorder.release();
                if (attempt.cancelled) Arrays.fill(samples, (short) 0);
            }
        }
    }

    @SuppressLint("MissingPermission")
    private static AudioRecord openRecorder() {
        for (int source : new int[] { MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC }) {
            for (int rate : RATES) {
                int minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (minimum <= 0) continue;
                try {
                    var recorder = new AudioRecord.Builder().setAudioSource(source)
                            .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                            .setBufferSizeInBytes(Math.max(minimum, rate / 5)).build();
                    if (recorder.getState() == AudioRecord.STATE_INITIALIZED) return recorder;
                    recorder.release();
                } catch (IllegalArgumentException | UnsupportedOperationException ignored) {
                    // Try another source or sampling rate if the device cannot open this combination.
                }
            }
        }
        throw new IllegalStateException("No compatible microphone format");
    }

    private void complete(Attempt attempt, String text, int error) {
        main.post(() -> {
            if (current != attempt) return;
            current = null;
            main.removeCallbacks(attempt.timeout);
            if (text.isEmpty()) attempt.listener.error(error);
            else attempt.listener.result(text, attempt.clip);
        });
    }

    private final class Attempt {
        final Language language;
        final Listener listener;
        final Runnable timeout;
        volatile boolean stopped;
        volatile boolean cancelled;
        short[] clip;
        private long flag;

        Attempt(Language language, Listener listener) {
            this.language = language;
            this.listener = listener;
            timeout = () -> {
                if (current != this) return;
                BundledSpeech.this.cancel();
                listener.error(ERROR_INFERENCE_TIMEOUT);
            };
        }

        synchronized void cancel() {
            cancelled = true;
            if (flag != 0) requestCancellation(flag);
        }

        synchronized long allocateFlag() {
            if (!cancelled) flag = createCancellation();
            return flag;
        }

        synchronized void releaseFlag() {
            freeCancellation(flag);
            flag = 0;
        }
    }

    private static final class Library {
        static final boolean LOADED = load();

        private static boolean load() {
            try {
                System.loadLibrary("offline_whisper");
                return true;
            } catch (LinkageError | SecurityException e) {
                return false;
            }
        }
    }

    private static native long initModel(AssetManager assets);
    private static native void freeModel(long model);
    private static native long createCancellation();
    private static native void requestCancellation(long cancellation);
    private static native void freeCancellation(long cancellation);
    private static native byte[] recognize(long model, short[] audio, int count, String language, int threads, long cancellation);
}
