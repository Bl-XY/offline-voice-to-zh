package app.t2t.offlinevoice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.Locale;
import java.util.Set;

// One instance per reading. Late callbacks cannot affect the next request.
final class TranslationReader {
    interface Listener { void finished(int error); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finish(R.string.reader_unavailable);
    private TextToSpeech engine;
    private Listener listener;
    private String text;
    private int offset;

    void start(Context context, Language language, String result, Listener listener) {
        this.listener = listener;
        text = result;
        main.postDelayed(timeout, 10_000);
        try {
            // A missing engine may report failure before the constructor returns.
            engine = new TextToSpeech(context.getApplicationContext(),
                    status -> main.post(() -> initialized(status, language)));
        } catch (RuntimeException unavailable) {
            finish(R.string.reader_unavailable);
        }
    }

    private void initialized(int status, Language language) {
        if (engine == null) return;
        main.removeCallbacks(timeout);
        if (status != TextToSpeech.SUCCESS) {
            finish(R.string.reader_unavailable);
            return;
        }
        try {
            Voice voice = offlineVoice(engine.getVoices(), Locale.forLanguageTag(language.speechTag));
            if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                finish(R.string.reader_missing_voice);
                return;
            }
            engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) {
                    main.post(() -> {
                        if (engine != null && Integer.toString(offset).equals(id)) speakNext();
                    });
                }
                @Override public void onStop(String id, boolean interrupted) { main.post(() -> finish(0)); }
                @Override public void onError(String id) { main.post(() -> finish(R.string.reader_failed)); }
                @Override public void onError(String id, int code) {
                    main.post(() -> finish(code == TextToSpeech.ERROR_NOT_INSTALLED_YET
                            ? R.string.reader_missing_voice : R.string.reader_failed));
                }
            });
            speakNext();
        } catch (RuntimeException failure) {
            finish(R.string.reader_failed);
        }
    }

    static Voice offlineVoice(Set<Voice> voices, Locale target) {
        Voice best = null;
        int bestScore = -1;
        if (voices == null) return null;
        for (Voice voice : voices) {
            if (voice == null || voice.isNetworkConnectionRequired() || voice.getLocale() == null
                    || !target.getLanguage().equals(voice.getLocale().getLanguage())) continue;
            Set<String> features = voice.getFeatures();
            if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
            String country = voice.getLocale().getCountry();
            int score = target.getCountry().equals(country) ? 2 : country.isEmpty() ? 1 : 0;
            if (score > bestScore || (score == bestScore && voice.getQuality() > best.getQuality())) {
                bestScore = score;
                best = voice;
            }
        }
        return best;
    }

    private void speakNext() {
        if (offset == text.length()) {
            finish(0);
            return;
        }
        int start = offset;
        offset = Math.min(start + TextToSpeech.getMaxSpeechInputLength(), text.length());
        if (offset < text.length()) {
            // Prefer a natural break, and never split a UTF-16 surrogate pair.
            if (Character.isHighSurrogate(text.charAt(offset - 1))) offset--;
            for (int i = offset; i > start + (offset - start) / 2; i--) {
                char c = text.charAt(i - 1);
                if (Character.isWhitespace(c) || ".!?。！？".indexOf(c) >= 0) {
                    offset = i;
                    break;
                }
            }
        }
        try {
            if (engine.speak(text.substring(start, offset), TextToSpeech.QUEUE_ADD, null,
                    Integer.toString(offset)) == TextToSpeech.SUCCESS) return;
        } catch (RuntimeException unavailable) { /* The service may have disconnected. */ }
        finish(R.string.reader_failed);
    }

    void stop() { finish(0); }

    private void finish(int error) {
        if (listener == null) return;
        Listener done = listener;
        listener = null;
        text = null;
        main.removeCallbacksAndMessages(null);
        TextToSpeech speech = engine;
        engine = null;
        if (speech != null) {
            try { speech.stop(); } catch (RuntimeException ignored) {}
            try { speech.shutdown(); } catch (RuntimeException ignored) {}
        }
        done.finished(error);
    }
}
