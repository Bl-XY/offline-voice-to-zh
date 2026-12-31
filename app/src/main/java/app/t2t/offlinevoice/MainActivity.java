package app.t2t.offlinevoice;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.SeekBar;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.EnumSet;

import app.t2t.offlinevoice.LocalTranslation.Direction;

public class MainActivity extends Activity implements GlassUi.Host {
    private static final int MICROPHONE = 10;
    private enum Phase { IDLE, LISTENING, PROCESSING, TRANSLATING }
    private enum TranslationModel { CHECKING, READY, MISSING, UNKNOWN }

    private VoiceUi ui;
    private GlassUi glass;
    private final VoicePlayer player = new VoicePlayer(this::audioChanged);
    private TranslationReader reader;
    private boolean keepAudio;
    private String theme;
    private int revision;
    private int statusMessage;
    private boolean syncQueued;
    private boolean seeking;
    private OnDeviceSpeech speech;
    private SpeechInput bundledSpeech;
    private SpeechInput activeSpeech;
    private boolean preferBundled;
    private final EnumSet<Language> failedSystemLanguages = EnumSet.noneOf(Language.class);
    private LocalTranslation translation;
    private Direction direction = Direction.TO_CHINESE;
    private Language language;
    private Language resultLanguage;
    private Phase phase = Phase.IDLE;
    private OnDeviceSpeech.Model speechModel = OnDeviceSpeech.Model.UNKNOWN;
    private TranslationModel translationModel = TranslationModel.CHECKING;
    private boolean speechChecking;
    private Language speechDownload;
    private Language translationDownload;
    private int modelCheck;
    private int operation;
    private boolean destroyed;
    private boolean visible;
    private boolean startAfterPermission;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String original = "";
    private String chinese = "";
    private String foreign = "";
    private int foreignPlaceholder = R.string.foreign_empty;
    private String partial = "";
    private int translationPlaceholder = R.string.translation_empty;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        speech = new OnDeviceSpeech(this);
        bundledSpeech = createBundledSpeech();
        preferBundled = getPreferences(MODE_PRIVATE).getBoolean("preferBundled", false);
        keepAudio = getPreferences(MODE_PRIVATE).getBoolean("keepAudio", true);
        theme = getPreferences(MODE_PRIVATE).getString("theme", "auto");
        translation = createTranslation();
        ui = new VoiceUi(this, isDark());
        setContentView(ui.root);
        updateSystemBars(isDark());
        ui.appearance.setOnClickListener(v -> {
            String[] modes = {"auto", "light", "dark"};
            new AlertDialog.Builder(ui.root.getContext()).setTitle(R.string.appearance)
                    .setSingleChoiceItems(R.array.themes, java.util.Arrays.asList(modes).indexOf(theme), (dialog, which) -> {
                        dialog.dismiss();
                        if (theme.equals(modes[which])) return;
                        getPreferences(MODE_PRIVATE).edit().putString("theme", modes[which]).apply();
                        recreate();
                    }).show();
        });
        int initial = state == null ? getPreferences(MODE_PRIVATE).getInt("language", 0) : state.getInt("language");
        language = Language.at(initial);
        if (state != null) {
            if (state.getBoolean("textMode")) direction = Direction.FROM_CHINESE;
            ui.chineseInput.setText(state.getString("draft", ""));
            ui.chineseInput.setSelection(ui.chineseInput.length());
            foreign = state.getString("foreign", "");
            original = state.getString("original", "");
            chinese = state.getString("chinese", "");
            if (!original.isEmpty()) {
                resultLanguage = Language.at(state.getInt("resultLanguage"));
                if (chinese.isEmpty()) translationPlaceholder = R.string.translation_retry;
            }
        }
        ui.showDirection(textMode(), language);
        showPrompt();
        ui.language.setSelection(language.ordinal());
        ui.language.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (position == ui.language.getSelectedItemPosition()) selectLanguage(position);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        ui.refresh.setOnClickListener(v -> refreshModels());
        ui.modelLink.setOnClickListener(v -> {
            hideKeyboard();
            ui.root.smoothScrollTo(0, ui.modelCard.getTop());
        });
        ui.prepareSpeech.setOnClickListener(v -> prepareSpeech());
        ui.switchSpeech.setOnClickListener(v -> switchSpeech());
        ui.prepareTranslation.setOnClickListener(v -> confirmTranslationDownload());
        ui.speak.setOnClickListener(v -> {
            if (phase == Phase.LISTENING) {
                voiceListener.processing();
                if (activeSpeech != null) activeSpeech.stop(voiceListener);
            } else if (phase == Phase.IDLE) {
                requestVoice();
            }
        });
        ui.cancel.setOnClickListener(v -> cancelVoice(true));
        ui.translate.setOnClickListener(v -> translateResult());
        ui.switchDirection.setOnClickListener(v -> switchDirection());
        ui.chineseInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (!textMode()) return;
                // Keep the editor and the rest of the page stable during IME composition.
                if (phase == Phase.IDLE && foreignPlaceholder == R.string.foreign_empty && foreign.isEmpty()) {
                    renderInputActions();
                    return;
                }
                resetForeignResult();
                showPrompt();
                render();
            }
        });
        ui.translateText.setOnClickListener(v -> {
            hideKeyboard();
            translateResult();
        });
        ui.copyOriginal.setOnClickListener(v -> copy(textMode() ? R.string.chinese_input : R.string.original, input()));
        ui.copyOutput.setOnClickListener(v -> copy(textMode() ? R.string.foreign_output : R.string.chinese, output()));
        ui.readTranslation.setOnClickListener(v -> toggleReading());
        ui.clear.setOnClickListener(v -> {
            if (textMode()) {
                ui.chineseInput.setText("");
                return;
            }
            player.clear();
            original = "";
            chinese = "";
            resultLanguage = null;
            translationPlaceholder = R.string.translation_empty;
            status(R.string.tap_mic);
            render();
        });
        ui.keepAudio.setChecked(keepAudio);
        ui.keepAudio.setOnCheckedChangeListener((v, checked) -> setKeepAudio(checked));
        ui.playback.setOnClickListener(v -> controlAudio("play", 0));
        ui.progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && !seeking) controlAudio("seek", value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                seeking = false;
                controlAudio("seek", bar.getProgress());
            }
        });
        glass = GlassUi.attach(this, ui.root, this);
        render();
    }

    private void selectLanguage(int position) {
        Language selected = Language.at(position);
        if (language == selected || (phase != Phase.IDLE && !textMode())) return;
        resetForeignResult();
        language = selected;
        ui.language.setSelection(selected.ordinal());
        ui.showDirection(textMode(), language);
        modelNotice(0);
        getPreferences(MODE_PRIVATE).edit().putInt("language", selected.ordinal()).apply();
        showPrompt();
        refreshModels();
    }

    private boolean textMode() {
        return direction == Direction.FROM_CHINESE;
    }

    private String input() {
        return textMode() ? ui.chineseInput.getText().toString() : original;
    }

    private String output() {
        return textMode() ? foreign : chinese;
    }

    private void showPrompt() {
        if (!textMode()) status(R.string.tap_mic);
        else if (!foreign.isEmpty()) status(R.string.text_done);
        else status(foreignPlaceholder == R.string.foreign_empty ? R.string.text_prompt : foreignPlaceholder);
    }

    private void hideKeyboard() {
        if (!textMode()) return;
        ui.chineseInput.clearFocus();
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            getWindow().getInsetsController().hide(WindowInsets.Type.ime());
        } else {
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(ui.chineseInput.getWindowToken(), 0);
        }
    }

    private void switchDirection() {
        if (isRecording()) return;
        stopReading();
        player.pause();
        hideKeyboard();
        abandonTranslation();
        startAfterPermission = false;
        direction = textMode() ? Direction.TO_CHINESE : Direction.FROM_CHINESE;
        ui.showDirection(textMode(), language);
        modelNotice(0);
        showPrompt();
        refreshModels();
    }

    private void resetForeignResult() {
        stopReading();
        abandonTranslation();
        foreign = "";
        foreignPlaceholder = R.string.foreign_empty;
    }

    private void abandonTranslation() {
        if (phase != Phase.TRANSLATING) return;
        // ML Kit may finish after an edit or a switch. Only the current request may update the UI.
        operation++;
        main.removeCallbacksAndMessages(translation);
        phase = Phase.IDLE;
        if (textMode()) foreignPlaceholder = R.string.foreign_empty;
        else translationPlaceholder = R.string.translation_retry;
    }

    LocalTranslation createTranslation() {
        return new LocalTranslation();
    }

    SpeechInput createBundledSpeech() {
        return new BundledSpeech(this);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        refreshModels();
        startWhenFocused();
    }

    @Override protected void onStop() {
        startAfterPermission = false;
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) startWhenFocused();
    }

    @Override protected void onPause() {
        visible = false;
        stopReading();
        player.clear();
        renderPlayback();
        syncGlass();
        cancelVoice(false);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("language", language.ordinal());
        state.putBoolean("textMode", textMode());
        // Bound the saved-state parcel even if a very large document was pasted.
        if (ui.chineseInput.length() <= 65_536) {
            state.putString("draft", ui.chineseInput.getText().toString());
            if (foreign.length() <= 65_536) state.putString("foreign", foreign);
        }
        state.putString("original", original);
        state.putString("chinese", chinese);
        if (resultLanguage != null) state.putInt("resultLanguage", resultLanguage.ordinal());
    }

    @Override protected void onDestroy() {
        destroyed = true;
        stopReading();
        if (glass != null) glass.close();
        player.clear();
        main.removeCallbacksAndMessages(null);
        speech.close();
        bundledSpeech.close();
        super.onDestroy();
    }

    private void refreshModels() {
        int check = ++modelCheck;
        Language selected = language;
        speechChecking = !textMode();
        speechModel = OnDeviceSpeech.Model.UNKNOWN;
        translationModel = TranslationModel.CHECKING;
        render();
        if (!textMode()) speech.check(selected, model -> {
            if (destroyed || check != modelCheck) return;
            speechChecking = false;
            speechModel = model;
            if (model == OnDeviceSpeech.Model.NO_SERVICE && phase == Phase.IDLE) {
                if (!bundledSpeech.available()) status(R.string.no_service);
                else if (original.isEmpty()) status(R.string.bundled_ready_to_record);
            }
            render();
        });
        translation.isReady(selected).addOnCompleteListener(task -> {
            if (destroyed || check != modelCheck) return;
            translationModel = !task.isSuccessful() ? TranslationModel.UNKNOWN
                    : Boolean.TRUE.equals(task.getResult()) ? TranslationModel.READY : TranslationModel.MISSING;
            render();
        });
    }

    private void prepareSpeech() {
        if (speechDownload != null) return;
        if (Build.VERSION.SDK_INT < 33) {
            new AlertDialog.Builder(this).setTitle(R.string.speech_settings_help)
                    .setMessage(R.string.speech_download_legacy)
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        if (!connected()) {
            modelNotice(R.string.need_connection);
            return;
        }
        Language selected = language;
        speechDownload = selected;
        modelNotice(R.string.downloading);
        render();
        speech.prepare(selected, code -> {
            if (destroyed) return;
            if (code >= 0) {
                if (!textMode() && language == selected) modelNotice(R.string.speech_download_progress, code);
                return;
            }
            speechDownload = null;
            if (!textMode() && language == selected) {
                modelNotice(code == OnDeviceSpeech.DOWNLOAD_READY ? R.string.ready
                        : code == OnDeviceSpeech.DOWNLOAD_REQUESTED ? R.string.speech_download_requested
                        : R.string.speech_download_failure);
            }
            refreshModels();
        });
    }

    private void confirmTranslationDownload() {
        if (translationDownload != null) return;
        if (!connected()) {
            modelNotice(R.string.need_connection);
            return;
        }
        Language selected = language;
        new AlertDialog.Builder(this).setTitle(R.string.prepare_title)
                .setMessage(getString(R.string.prepare_confirm, selected.label))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.download, (dialog, which) -> prepareTranslation(selected))
                .show();
    }

    private void prepareTranslation(Language selected) {
        translationDownload = selected;
        modelNotice(R.string.downloading);
        render();
        Direction requested = direction;
        translation.download(selected, requested).addOnCompleteListener(task -> {
            if (destroyed) return;
            translationDownload = null;
            if (language == selected) {
                modelNotice(task.isSuccessful() ? R.string.ready : R.string.translation_download_failure);
            }
            refreshModels();
            if (!task.isSuccessful() || !visible || phase != Phase.IDLE || direction != requested) return;
            boolean pending = textMode() ? selected == language && foreignPlaceholder == R.string.translation_waiting
                    : selected == resultLanguage && !original.isEmpty() && chinese.isEmpty();
            if (pending) translateResult();
        });
    }

    private boolean connected() {
        ConnectivityManager connectivity = getSystemService(ConnectivityManager.class);
        return connectivity != null && connectivity.getActiveNetwork() != null;
    }

    private boolean usesBundledSpeech() {
        return bundledSpeech.available() && (preferBundled || failedSystemLanguages.contains(language)
                || !speech.available() || switch (speechModel) {
                    case NO_SERVICE, AVAILABLE, PENDING, UNLISTED -> true;
                    case READY, UNKNOWN -> false;
                });
    }

    private void switchSpeech() {
        if (!usesBundledSpeech()) {
            preferBundled = true;
        } else {
            preferBundled = false;
            failedSystemLanguages.remove(language);
        }
        getPreferences(MODE_PRIVATE).edit().putBoolean("preferBundled", preferBundled).apply();
        status(usesBundledSpeech() ? R.string.bundled_ready_to_record : R.string.tap_mic);
        render();
    }

    private void requestVoice() {
        if (textMode()) return;
        if (!usesBundledSpeech() && !speech.available()) {
            speechModel = OnDeviceSpeech.Model.NO_SERVICE;
            status(R.string.no_service);
            render();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MICROPHONE);
            return;
        }
        startVoice();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != MICROPHONE || textMode()) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            startAfterPermission = true;
            startWhenFocused();
        } else {
            status(R.string.mic_denied);
        }
    }

    private void startWhenFocused() {
        if (startAfterPermission && visible && hasWindowFocus() && phase == Phase.IDLE) {
            startAfterPermission = false;
            requestVoice();
        }
    }

    private void startVoice() {
        player.pause();
        partial = "";
        activeSpeech = usesBundledSpeech() ? bundledSpeech : speech;
        phase = Phase.LISTENING;
        status(activeSpeech == bundledSpeech ? R.string.bundled_listening : R.string.listening);
        render();
        activeSpeech.start(language, voiceListener);
    }

    private final OnDeviceSpeech.Listener voiceListener = new OnDeviceSpeech.Listener() {
        @Override public void partial(String text) {
            if (isRecording()) {
                partial = text;
                ui.originalText(partial, true);
                syncGlass();
            }
        }
        @Override public void processing() {
            if (phase != Phase.LISTENING) return;
            phase = Phase.PROCESSING;
            status(R.string.processing);
            renderControls();
        }
        @Override public void result(String text) { result(text, null); }
        @Override public void result(String text, short[] audio) {
            if (!isRecording()) return;
            player.replace(keepAudio ? audio : null);
            activeSpeech = null;
            resultLanguage = language;
            original = text;
            chinese = "";
            translationPlaceholder = R.string.translation_empty;
            phase = Phase.IDLE;
            translateResult();
        }
        @Override public void error(int code) {
            boolean wasSystem = activeSpeech == speech;
            activeSpeech = null;
            phase = Phase.IDLE;
            if (wasSystem && bundledSpeech.available() && switch (code) {
                case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                        SpeechRecognizer.ERROR_CLIENT -> true;
                default -> false;
            }) {
                failedSystemLanguages.add(language);
                status(R.string.bundled_switched);
                render();
                return;
            }
            switch (code) {
                case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> status(R.string.no_speech);
                case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> status(R.string.speech_not_supported);
                case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> status(R.string.speech_unavailable);
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_AUDIO -> status(R.string.mic_blocked);
                case SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> status(R.string.speech_network);
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> status(R.string.speech_busy);
                case BundledSpeech.ERROR_MODEL -> status(R.string.bundled_model_error);
                case BundledSpeech.ERROR_INFERENCE -> status(R.string.bundled_inference_error);
                case BundledSpeech.ERROR_INFERENCE_TIMEOUT -> status(R.string.bundled_timeout);
                default -> status(R.string.speech_error, code);
            }
            render();
        }
    };

    private void cancelVoice(boolean explicit) {
        if (phase != Phase.LISTENING && phase != Phase.PROCESSING) return;
        if (activeSpeech != null) activeSpeech.cancel();
        activeSpeech = null;
        phase = Phase.IDLE;
        status(explicit ? R.string.cancelled : R.string.tap_mic);
        render();
    }

    private void translateResult() {
        Language selected = textMode() ? language : resultLanguage;
        String text = input().strip();
        if (phase != Phase.IDLE || selected == null || text.isEmpty()) return;
        stopReading();
        int current = ++operation;
        if (textMode()) foreign = "";
        phase = Phase.TRANSLATING;
        status(textMode() ? R.string.text_translating : R.string.translating);
        render();
        Runnable timeout = () -> {
            if (current != operation) return;
            operation++;
            translationFinished(R.string.translation_timeout);
        };
        main.postAtTime(timeout, translation, SystemClock.uptimeMillis() + 30_000);
        translation.isReady(selected).addOnCompleteListener(check -> {
            if (destroyed || current != operation) return;
            if (!check.isSuccessful() || !Boolean.TRUE.equals(check.getResult())) {
                main.removeCallbacks(timeout);
                translationFinished(check.isSuccessful() ? R.string.translation_waiting : R.string.translation_failure);
                return;
            }
            translation.translate(selected, direction, text).addOnCompleteListener(result -> {
                if (destroyed || current != operation) return;
                main.removeCallbacks(timeout);
                if (!result.isSuccessful() || result.getResult() == null || result.getResult().isBlank()) {
                    translationFinished(R.string.translation_failure);
                    return;
                }
                if (textMode()) foreign = result.getResult();
                else chinese = result.getResult();
                translationFinished(textMode() ? R.string.text_done : R.string.done);
            });
        });
    }

    private void translationFinished(int message) {
        phase = Phase.IDLE;
        if (textMode()) foreignPlaceholder = message;
        else translationPlaceholder = message;
        status(message);
        render();
        if (textMode() && visible) ui.revealOutput();
    }

    private void copy(int label, String text) {
        if (text.isEmpty()) return;
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip = ClipData.newPlainText(getString(label), text);
        if (Build.VERSION.SDK_INT >= 33) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    private void status(int message, Object... args) {
        statusMessage = message;
        ui.status.setText(args.length == 0 ? getString(message) : getString(message, args));
        syncGlass();
    }

    private void modelNotice(int message, Object... args) {
        ui.visible(ui.modelNotice, message != 0);
        ui.modelNotice.setText(message == 0 ? "" : getString(message, args));
        syncGlass();
    }

    private void render() {
        boolean recording = isRecording();
        if (!recording) partial = "";
        if (!textMode()) ui.originalText(recording ? partial : original, recording);
        int placeholder = textMode() ? foreignPlaceholder : translationPlaceholder;
        if (recording) placeholder = R.string.translation_empty;
        if (phase == Phase.TRANSLATING) placeholder = R.string.text_translating;
        ui.outputText(recording ? "" : output(), placeholder);
        Language shown = recording ? language : resultLanguage;
        ui.visible(ui.resultLanguage, !textMode() && shown != null);
        if (!textMode() && shown != null) ui.resultLanguage.setText(getString(R.string.result_language, shown.label));
        ui.visible(ui.attribution, !recording && !output().isEmpty());
        renderModelStatus();
        renderControls();
    }

    private void renderModelStatus() {
        int speechText = speechDownload == language ? R.string.downloading : speechChecking ? R.string.checking : switch (speechModel) {
            case NO_SERVICE -> R.string.no_service;
            case UNKNOWN -> R.string.cannot_check_speech;
            case READY -> R.string.ready;
            case AVAILABLE -> R.string.needs_download;
            case PENDING -> R.string.pending_download;
            case UNLISTED -> R.string.language_not_listed;
        };
        int translationText = translationDownload == language ? R.string.downloading : switch (translationModel) {
            case CHECKING -> R.string.checking;
            case READY -> R.string.ready;
            case MISSING -> R.string.needs_download;
            case UNKNOWN -> R.string.cannot_check_translation;
        };
        boolean usingBundled = !textMode() && usesBundledSpeech();
        boolean speechReady = textMode() || usingBundled || speechText == R.string.ready;
        if (!textMode()) {
            int selectedSpeech = usingBundled ? R.string.bundled_ready : speechText;
            ui.speechState.setText(getString(R.string.speech_format, getString(selectedSpeech)));
        }
        ui.translationState.setText(getString(R.string.translation_format, getString(translationText)));
        boolean needsDownload = (!speechReady && speechText == R.string.needs_download)
                || translationText == R.string.needs_download;
        ui.modelLink.setText(speechReady && translationText == R.string.ready ? R.string.models_ready
                : needsDownload ? R.string.models_prepare : R.string.models_details);
    }

    private void renderInputActions() {
        syncGlass();
        boolean text = textMode();
        boolean hasInput = !input().isBlank();
        ui.visible(ui.copyOriginal, !isRecording() && hasInput);
        ui.visible(ui.translate, !text && phase == Phase.IDLE && hasInput && chinese.isEmpty());
        ui.translateText.setEnabled(text && phase == Phase.IDLE && hasInput);
        ui.visible(ui.clear, text ? ui.chineseInput.length() > 0 : phase == Phase.IDLE && hasInput);
    }

    private void renderControls() {
        boolean idle = phase == Phase.IDLE;
        boolean recording = isRecording();
        boolean text = textMode();
        ui.language.setEnabled(idle || text);
        ui.appearance.setEnabled(idle);
        ui.visible(ui.keepAudio, !text);
        ui.keepAudio.setEnabled(!recording);
        renderPlayback();
        ui.switchDirection.setEnabled(!recording);
        ui.speak.setEnabled(phase == Phase.LISTENING
                || (!text && idle && (usesBundledSpeech() || speech.available())));
        ui.speak.setText(switch (phase) {
            case LISTENING -> R.string.stop;
            case PROCESSING -> R.string.processing;
            case TRANSLATING -> R.string.translating;
            case IDLE -> R.string.start;
        });
        ui.speak.setContentDescription(idle && !ui.speak.isEnabled() ? getString(R.string.no_service) : null);
        ui.visible(ui.cancel, recording);
        renderInputActions();
        ui.visible(ui.copyOutput, !recording && !output().isEmpty());
        ui.visible(ui.readTranslation, text && idle && !foreign.isEmpty());
        ui.visible(ui.readerNotice, ui.readerNotice.length() > 0);
        ui.translateText.setText(text && !idle ? R.string.text_translating : R.string.translate_text);
        ui.refresh.setEnabled(idle);
        boolean canSwitch = !text && bundledSpeech.available() && speech.available() && !speechChecking
                && (speechModel == OnDeviceSpeech.Model.READY || speechModel == OnDeviceSpeech.Model.UNKNOWN);
        ui.visible(ui.switchSpeech, canSwitch);
        ui.switchSpeech.setEnabled(idle);
        if (canSwitch) ui.switchSpeech.setText(usesBundledSpeech() ? R.string.use_system_speech : R.string.use_bundled_speech);
        ui.visible(ui.prepareSpeech, !text && !speechChecking && speechModel != OnDeviceSpeech.Model.NO_SERVICE
                && speechModel != OnDeviceSpeech.Model.READY && speechModel != OnDeviceSpeech.Model.PENDING);
        if (Build.VERSION.SDK_INT < 33) ui.prepareSpeech.setText(R.string.speech_settings_help);
        ui.prepareSpeech.setEnabled(idle && speechDownload == null);
        ui.visible(ui.prepareTranslation, translationModel != TranslationModel.READY);
        ui.prepareTranslation.setEnabled(idle && translationDownload == null && translationModel != TranslationModel.CHECKING);
    }

    @Override public void onBackPressed() {
        if (glass == null || !glass.back(super::onBackPressed)) super.onBackPressed();
    }

    @Override public void fallback() {
        glass = null;
        stopReading();
        player.clear();
        updateSystemBars(isDark());
        render();
    }

    private boolean isDark() {
        return theme.equals("dark") || (theme.equals("auto") && systemDark());
    }

    private boolean systemDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void updateSystemBars(boolean dark) {
        int background = dark ? 0xff0b142e : 0xffe5f7ff;
        getWindow().setBackgroundDrawable(new ColorDrawable(background));
        getWindow().setStatusBarColor(background);
        if (Build.VERSION.SDK_INT >= 27) getWindow().setNavigationBarColor(dark ? 0xff151f71 : 0xffcaecff);
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : mask, mask);
        } else {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 27) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : flags);
        }
    }

    private void activate(View control) {
        if (control.getVisibility() == View.VISIBLE && control.isEnabled()) control.performClick();
    }

    @Override public void action(String action, JSONObject data) {
        if (destroyed) return;
        if (action.equals("init") || action.equals("ready")) {
            if (action.equals("ready")) updateSystemBars(isDark());
            syncGlass();
            return;
        }
        if (!visible) return;
        switch (action) {
            case "input" -> {
                JSONObject input = data.optJSONObject("value");
                if (!textMode() || input == null) return;
                revision = input.optInt("revision", revision);
                ui.chineseInput.setText(input.optString("draft"));
            }
            case "language" -> {
                int index = data.optInt("value", -1);
                if (index >= 0 && index < Language.values().length) selectLanguage(index);
            }
            case "theme" -> {
                String mode = data.optString("value");
                if (!mode.equals("auto") && !mode.equals("light") && !mode.equals("dark")) return;
                theme = mode;
                getPreferences(MODE_PRIVATE).edit().putString("theme", mode).apply();
                updateSystemBars(isDark());
                return; // The page already applied this theme. No translation state changed.
            }
            case "keep" -> {
                if (isRecording()) return;
                ui.keepAudio.setChecked(data.optBoolean("value"));
            }
            case "play", "stop", "replay", "seek" -> {
                controlAudio(action, data.optInt("value"));
            }
            case "speak" -> activate(ui.speak);
            case "cancel" -> activate(ui.cancel);
            case "swap" -> activate(ui.switchDirection);
            case "translate" -> activate(ui.translateText);
            case "retry" -> activate(ui.translate);
            case "clear" -> activate(ui.clear);
            case "copyInput" -> activate(ui.copyOriginal);
            case "copyOutput" -> activate(ui.copyOutput);
            case "readTranslation" -> activate(ui.readTranslation);
            case "stopReading" -> stopReading();
            case "prepare" -> activate(ui.prepareTranslation);
            case "prepareSpeech" -> activate(ui.prepareSpeech);
            case "switchSpeech" -> activate(ui.switchSpeech);
            case "refresh" -> activate(ui.refresh);
            default -> { return; }
        }
        syncGlass();
    }

    private void toggleReading() {
        if (reader != null) {
            stopReading();
            return;
        }
        if (!visible || !textMode() || phase != Phase.IDLE || foreign.isEmpty()) return;
        hideKeyboard();
        reader = new TranslationReader();
        setReaderState(0);
        reader.start(this, language, foreign, error -> {
            reader = null;
            if (!destroyed) setReaderState(error);
        });
    }

    private void stopReading() {
        if (reader != null) reader.stop();
        else if (ui.readerNotice.length() > 0) setReaderState(0);
    }

    private void setReaderState(int error) {
        ui.readTranslation.setText(reader == null ? R.string.read_translation : R.string.stop_reading);
        ui.readerNotice.setText(error == 0 ? "" : getString(error, language.label));
        ui.visible(ui.readerNotice, error != 0);
        syncGlass();
    }

    private void setKeepAudio(boolean keep) {
        keepAudio = keep;
        getPreferences(MODE_PRIVATE).edit().putBoolean("keepAudio", keepAudio).apply();
        if (!keepAudio) player.clear();
        renderPlayback();
    }

    private void controlAudio(String action, int position) {
        if (textMode() || isRecording() || !visible) return;
        try { player.control(action, position); }
        catch (RuntimeException failure) {
            audioChanged();
            Toast.makeText(this, R.string.playback_error, Toast.LENGTH_SHORT).show();
        }
    }

    private void renderPlayback() {
        boolean available = player.available() && !textMode() && !isRecording();
        ui.visible(ui.playback, available);
        ui.visible(ui.progress, available);
        if (!available) return;
        ui.playback.setText(player.isPlaying() ? R.string.pause : R.string.play);
        ui.progress.setMax(player.lengthMs());
        if (!seeking) ui.progress.setProgress(player.positionMs());
    }

    private void audioChanged() {
        renderPlayback();
        if (glass == null || destroyed) return;
        try { glass.send(new JSONObject().put("audioOnly", true).put("audio", player.state())); }
        catch (JSONException invalid) { player.clear(); }
    }

    private void syncGlass() {
        if (glass == null || destroyed || syncQueued) return;
        syncQueued = true;
        // Coalesce synchronous updates and deliver a consistent snapshot after renderControls().
        main.post(() -> {
            syncQueued = false;
            if (glass == null || destroyed) return;
            try { glass.send(glassState()); }
            catch (JSONException invalid) { glass.close(); ui.root.setVisibility(View.VISIBLE); fallback(); }
        });
    }

    JSONObject glassState() throws JSONException {
        JSONArray labels = new JSONArray();
        for (Language choice : Language.values()) labels.put(choice.label);
        boolean alert = statusMessage != R.string.tap_mic && statusMessage != R.string.bundled_ready_to_record
                && statusMessage != R.string.text_prompt && statusMessage != R.string.done && statusMessage != R.string.text_done;
        return new JSONObject().put("version", BuildConfig.VERSION_NAME)
                .put("theme", theme).put("systemDark", systemDark()).put("keep", keepAudio)
                .put("audio", player.state()).put("labels", labels).put("index", language.ordinal())
                .put("reading", reader != null).put("readerNotice", ui.readerNotice.getText().toString())
                .put("text", textMode()).put("revision", revision).put("draft", ui.chineseInput.getText().toString())
                .put("source", isRecording() ? partial : original).put("result", isRecording() ? "" : output())
                .put("resultLabel", resultLanguage == null || isRecording() ? "" : resultLanguage.label)
                .put("phase", phase.name()).put("recording", isRecording()).put("busy", phase != Phase.IDLE)
                .put("status", ui.status.getText().toString()).put("alert", alert)
                .put("placeholder", ui.output.getText().toString()).put("canSelect", ui.language.isEnabled())
                .put("speak", ui.speak.getText().toString()).put("canSpeak", ui.speak.isEnabled())
                .put("inputCopy", ui.copyOriginal.getVisibility() == View.VISIBLE)
                .put("clear", ui.clear.getVisibility() == View.VISIBLE).put("retry", ui.translate.getVisibility() == View.VISIBLE)
                .put("speech", ui.speechState.getText().toString()).put("translation", ui.translationState.getText().toString())
                .put("modelLink", ui.modelLink.getText().toString()).put("notice", ui.modelNotice.getText().toString())
                .put("ready", translationModel == TranslationModel.READY)
                .put("prepare", ui.prepareTranslation.getVisibility() == View.VISIBLE)
                .put("prepareEnabled", ui.prepareTranslation.isEnabled()).put("speechEnabled", ui.prepareSpeech.isEnabled())
                .put("prepareSpeech", ui.prepareSpeech.getVisibility() == View.VISIBLE ? ui.prepareSpeech.getText().toString() : "")
                .put("switchSpeech", ui.switchSpeech.getVisibility() == View.VISIBLE ? ui.switchSpeech.getText().toString() : "");
    }

    private boolean isRecording() {
        return phase == Phase.LISTENING || phase == Phase.PROCESSING;
    }
}
