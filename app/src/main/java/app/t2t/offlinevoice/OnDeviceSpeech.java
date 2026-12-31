package app.t2t.offlinevoice;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.ModelDownloadListener;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;

final class OnDeviceSpeech implements SpeechInput {
    enum Model { NO_SERVICE, UNKNOWN, READY, AVAILABLE, PENDING, UNLISTED }
    interface ModelCallback { void accept(Model model); }
    interface DownloadCallback { void accept(int code); }

    static final int DOWNLOAD_REQUESTED = -1;
    static final int DOWNLOAD_READY = -2;
    static final int DOWNLOAD_FAILED = -3;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Request probe;
    private Request download;
    private Request voice;

    OnDeviceSpeech(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override public boolean available() {
        // Older Android versions cannot guarantee that the platform recognizer stays offline.
        return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
    }

    private Intent intent(Language language) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechTag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
    }

    void check(Language language, ModelCallback callback) {
        if (probe != null) probe.close(false);
        probe = null;
        if (!available()) {
            callback.accept(Model.NO_SERVICE);
            return;
        }
        if (Build.VERSION.SDK_INT < 33) {
            callback.accept(Model.UNKNOWN);
            return;
        }
        final Request request;
        try {
            request = new Request();
        } catch (RuntimeException e) {
            callback.accept(Model.UNKNOWN);
            return;
        }
        probe = request;
        request.arm(6_000, () -> finishCheck(request, Model.UNKNOWN, callback));
        try {
            request.recognizer.checkRecognitionSupport(intent(language), context.getMainExecutor(),
                    new RecognitionSupportCallback() {
                        @Override public void onSupportResult(RecognitionSupport support) {
                            finishCheck(request, modelStatus(language, support.getInstalledOnDeviceLanguages(),
                                    support.getPendingOnDeviceLanguages(), support.getSupportedOnDeviceLanguages()), callback);
                        }
                        @Override public void onError(int error) {
                            Model value = error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ? Model.AVAILABLE
                                    : error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ? Model.UNLISTED : Model.UNKNOWN;
                            finishCheck(request, value, callback);
                        }
                    });
        } catch (RuntimeException e) {
            finishCheck(request, Model.UNKNOWN, callback);
        }
    }

    static Model modelStatus(Language language, List<String> installed, List<String> pending, List<String> supported) {
        for (String tag : installed) if (language.acceptsSpeechTag(tag)) return Model.READY;
        for (String tag : pending) if (language.acceptsSpeechTag(tag)) return Model.PENDING;
        for (String tag : supported) if (language.acceptsSpeechTag(tag)) return Model.AVAILABLE;
        return Model.UNLISTED;
    }

    private void finishCheck(Request request, Model value, ModelCallback callback) {
        if (probe != request) return;
        probe = null;
        request.close(false);
        callback.accept(value);
    }

    void prepare(Language language, DownloadCallback callback) {
        if (!available() || Build.VERSION.SDK_INT < 33) {
            callback.accept(DOWNLOAD_FAILED);
            return;
        }
        if (download != null) download.close(false);
        download = null;
        final Request request;
        try {
            request = new Request();
        } catch (RuntimeException e) {
            callback.accept(DOWNLOAD_FAILED);
            return;
        }
        download = request;
        request.arm(90_000, () -> finishDownload(request, DOWNLOAD_REQUESTED, callback));
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                request.recognizer.triggerModelDownload(intent(language), context.getMainExecutor(),
                        new ModelDownloadListener() {
                            @Override public void onProgress(int percent) {
                                if (download != request) return;
                                request.arm(90_000, () -> finishDownload(request, DOWNLOAD_REQUESTED, callback));
                                callback.accept(Math.max(0, Math.min(100, percent)));
                            }
                            @Override public void onSuccess() {
                                finishDownload(request, DOWNLOAD_READY, callback);
                            }
                            @Override public void onScheduled() {
                                finishDownload(request, DOWNLOAD_REQUESTED, callback);
                            }
                            @Override public void onError(int error) {
                                finishDownload(request, DOWNLOAD_FAILED, callback);
                            }
                        });
            } else {
                request.recognizer.triggerModelDownload(intent(language));
                // This API has no callback. Leave the connection alive long enough to submit the request.
                request.arm(6_000, () -> finishDownload(request, DOWNLOAD_REQUESTED, callback));
            }
        } catch (RuntimeException e) {
            finishDownload(request, DOWNLOAD_FAILED, callback);
        }
    }

    private void finishDownload(Request request, int code, DownloadCallback callback) {
        if (download != request) return;
        download = null;
        request.close(false);
        callback.accept(code);
    }

    @Override public void start(Language language, Listener listener) {
        cancel();
        if (!available()) {
            listener.error(SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        final Request request;
        try {
            request = new Request();
        } catch (RuntimeException e) {
            listener.error(SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        voice = request;
        request.arm(40_000, () -> failVoice(request, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, listener));
        try {
            request.recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    if (voice == request) {
                        armFinalResult(request, listener);
                        listener.processing();
                    }
                }
                @Override public void onError(int error) {
                    failVoice(request, error, listener);
                }
                @Override public void onResults(Bundle results) {
                    if (voice != request) return;
                    String text = bestText(results);
                    if (text.isEmpty()) {
                        failVoice(request, SpeechRecognizer.ERROR_NO_MATCH, listener);
                        return;
                    }
                    voice = null;
                    request.close(false);
                    listener.result(text);
                }
                @Override public void onPartialResults(Bundle results) {
                    String text = bestText(results);
                    if (voice == request && !text.isEmpty()) listener.partial(text);
                }
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            request.recognizer.startListening(intent(language));
        } catch (SecurityException e) {
            failVoice(request, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, listener);
        } catch (RuntimeException e) {
            failVoice(request, SpeechRecognizer.ERROR_CLIENT, listener);
        }
    }

    @Override public void stop(Listener listener) {
        Request request = voice;
        if (request == null) return;
        armFinalResult(request, listener);
        try {
            request.recognizer.stopListening();
        } catch (RuntimeException e) {
            failVoice(request, SpeechRecognizer.ERROR_CLIENT, listener);
        }
    }

    private void armFinalResult(Request request, Listener listener) {
        request.arm(12_000, () -> failVoice(request, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, listener));
    }

    private void failVoice(Request request, int code, Listener listener) {
        if (voice != request) return;
        voice = null;
        request.close(true);
        listener.error(code);
    }

    @Override public void cancel() {
        Request request = voice;
        voice = null;
        if (request != null) request.close(true);
    }

    private static String bestText(Bundle results) {
        ArrayList<String> values = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (values != null) for (String value : values) {
            if (value != null && !value.isBlank()) return value.strip();
        }
        return "";
    }

    @Override public void close() {
        cancel();
        if (probe != null) probe.close(false);
        if (download != null) download.close(false);
        probe = null;
        download = null;
    }

    private final class Request {
        final SpeechRecognizer recognizer;
        Runnable timeout;

        Request() {
            if (Build.VERSION.SDK_INT < 31) throw new UnsupportedOperationException("No on-device recognizer");
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        }

        void arm(long millis, Runnable action) {
            if (timeout != null) handler.removeCallbacks(timeout);
            timeout = action;
            handler.postDelayed(timeout, millis);
        }

        void close(boolean cancel) {
            if (timeout != null) handler.removeCallbacks(timeout);
            try {
                if (cancel) recognizer.cancel();
            } catch (RuntimeException ignored) {
                // A system service can disappear during cancellation. Still release the recognizer.
            }
            try {
                recognizer.destroy();
            } catch (RuntimeException ignored) {
                // The request no longer owns callbacks after its service has disconnected.
            }
        }
    }
}
