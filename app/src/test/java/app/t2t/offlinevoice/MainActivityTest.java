package app.t2t.offlinevoice;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebMessage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslatorOptions;
import org.json.JSONObject;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowNetworkInfo;
import org.robolectric.shadows.ShadowSpeechRecognizer;
import org.robolectric.shadows.ShadowTextToSpeech;
import org.robolectric.shadows.ShadowWebSettings;
import org.robolectric.shadows.ShadowWebView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.t2t.offlinevoice.LocalTranslation.Direction;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityTest {
    private ActivityController<? extends TestActivity> controller;
    private TestActivity activity;

    @Before public void offlineEnvironment() {
        var app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        shadowOf(app.getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(null);
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 1);
    }

    @Test public void displaysOriginalBeforeTranslationAndKeepsLanguageAfterSelectionChanges() {
        launch();
        activity.fake.ready = true;
        var voice = speak();
        Intent request = voice.getLastRecognizerIntent();
        assertNotNull(request);
        assertEquals("en-US", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
        voice.triggerOnPartialResults(results("Good"));
        idle();
        assertEquals("Good", text(R.id.original));

        voice.triggerOnResults(results("Good morning"));
        idle();
        assertEquals("Good morning", text(R.id.original));
        assertEquals(activity.getString(R.string.translating), text(R.id.status));
        assertEquals("Good morning", activity.fake.lastText);
        assertEquals(Direction.TO_CHINESE, activity.fake.lastDirection);
        assertEquals(0, activity.fake.downloads);

        activity.fake.result.setResult("早上好");
        idle();
        assertEquals("早上好", text(R.id.chinese));
        assertEquals(activity.getString(R.string.done), text(R.id.status));
        ((Spinner) activity.findViewById(R.id.language)).setSelection(Language.JAPANESE.ordinal());
        idle();
        assertEquals("Good morning", text(R.id.original));
        assertEquals("早上好", text(R.id.chinese));
    }

    @Test public void missingTranslationModelKeepsOriginalAndDoesNotDownloadInAirplaneMode() {
        launch();
        var voice = speak();
        voice.triggerOnResults(results("Where is the station?"));
        idle();
        assertEquals("Where is the station?", text(R.id.original));
        assertEquals(activity.getString(R.string.translation_waiting), text(R.id.chinese));
        assertNull(activity.fake.lastText);
        activity.findViewById(R.id.prepare_translation).performClick();
        assertEquals(activity.getString(R.string.need_connection), text(R.id.model_notice));
        assertEquals(0, activity.fake.downloads);
        assertEquals(1, Settings.Global.getInt(activity.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0));

        activity.fake.ready = true;
        activity.findViewById(R.id.translate).performClick();
        idle();
        assertEquals("Where is the station?", activity.fake.lastText);
        activity.fake.result.setResult("车站在哪里？");
        idle();
        assertEquals("车站在哪里？", text(R.id.chinese));
    }

    @Test public void backgroundingCancelsMicAndIgnoresLateRecognitionCallbacks() {
        launch();
        var voice = speak();
        voice.triggerOnPartialResults(results("Draft"));
        idle();
        assertEquals("Draft", text(R.id.original));
        controller.pause().stop();
        idle();
        assertTrue(voice.isDestroyed());
        voice.triggerOnResults(results("Late result"));
        idle();
        assertEquals(activity.getString(R.string.original_empty), text(R.id.original));
        assertEquals(View.GONE, activity.findViewById(R.id.cancel_voice).getVisibility());
    }

    @Test public void disablesCaptureWhenOnDeviceServiceIsMissing() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        launch();
        assertFalse(activity.findViewById(R.id.speak).isEnabled());
        assertTrue(text(R.id.speech_state).contains(activity.getString(R.string.no_service)));
        assertEquals(View.GONE, activity.findViewById(R.id.prepare_speech).getVisibility());
    }

    @Test public void usesBundledSpeechWithoutSystemServiceOrNetwork() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        launch(BundledActivity.class);
        BundledActivity bundled = (BundledActivity) activity;
        activity.fake.ready = true;
        ((Spinner) activity.findViewById(R.id.language)).setSelection(Language.JAPANESE.ordinal());
        idle();
        assertTrue(activity.findViewById(R.id.speak).isEnabled());
        assertTrue(text(R.id.speech_state).contains(activity.getString(R.string.bundled_ready)));
        assertEquals(View.GONE, activity.findViewById(R.id.prepare_speech).getVisibility());

        activity.findViewById(R.id.speak).performClick();
        assertEquals(Language.JAPANESE, bundled.recognizer.language);
        assertEquals(activity.getString(R.string.bundled_listening), text(R.id.status));
        activity.findViewById(R.id.speak).performClick();
        assertTrue(bundled.recognizer.stopped);
        bundled.recognizer.listener.result("おはようございます。");
        idle();
        assertEquals("おはようございます。", text(R.id.original));
        assertEquals("おはようございます。", activity.fake.lastText);
        assertEquals(0, activity.fake.downloads);
        activity.fake.result.setResult("早上好。");
        idle();
        assertEquals("早上好。", text(R.id.chinese));
    }

    @Test @Config(sdk = {23, 24, 25, 26, 27, 28, 29, 30}, qualifiers = "w320dp-h568dp-port-mdpi")
    public void olderAndroidUsesOnlyBundledSpeechAndTranslatesBothWaysOffline() {
        launch(BundledActivity.class);
        BundledActivity bundled = (BundledActivity) activity;
        assertTrue(text(R.id.speech_state).contains(activity.getString(R.string.bundled_ready)));
        assertEquals(View.GONE, activity.findViewById(R.id.switch_speech).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.prepare_speech).getVisibility());
        activity.fake.ready = true;
        select(Language.JAPANESE);
        assertTrue(activity.findViewById(R.id.speak).isEnabled());
        activity.findViewById(R.id.speak).performClick();
        assertEquals(Language.JAPANESE, bundled.recognizer.language);
        activity.findViewById(R.id.speak).performClick();
        assertTrue(bundled.recognizer.stopped);
        bundled.recognizer.listener.result("こんにちは");
        idle();
        assertEquals(Direction.TO_CHINESE, activity.fake.lastDirection);
        assertEquals("こんにちは", text(R.id.original));
        activity.fake.result.setResult("你好");
        idle();
        assertEquals("你好", text(R.id.chinese));
        toggle();
        editor().requestFocus();
        editor().setText("　早上好　");
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        assertEquals(Direction.FROM_CHINESE, activity.fake.lastDirection);
        assertEquals(Language.JAPANESE, activity.fake.lastLanguage);
        assertEquals("早上好", activity.fake.lastText);
        activity.fake.result.setResult("おはよう");
        idle();
        assertBetween(R.id.chinese_input, R.id.foreign);
        assertEquals("おはよう", text(R.id.foreign));
        activity.findViewById(R.id.copy_output).performClick();
        ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
        assertEquals("おはよう", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        toggle();
        assertEquals("你好", text(R.id.chinese));
        assertEquals(0, activity.fake.downloads);
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
    }

    @Test public void glassRequiresAModernWebView() {
        assertFalse(GlassUi.supported(null));
        assertFalse(GlassUi.supported("Android 6.0; Chrome/44.0.2403.119 Mobile"));
        assertFalse(GlassUi.supported("Chrome/92.0"));
        assertTrue(GlassUi.supported("Android 6.0; wv) Version/4.0 Chrome/106.0.0.0 Mobile"));
    }

    @Implements(WebView.class)
    public static class LoadingWebView extends ShadowWebView {
        WebView.VisualStateCallback firstFrame;
        @Implementation protected void postVisualStateCallback(long id, WebView.VisualStateCallback callback) {
            firstFrame = callback;
        }
    }

    @Test @Config(shadows = LoadingWebView.class)
    public void startupKeepsNativeFallbackHiddenUntilWebViewFails() {
        ShadowWebSettings.setDefaultUserAgent("Chrome/106.0");
        launch();
        ViewGroup content = activity.findViewById(android.R.id.content);
        View fallback = content.getChildAt(0);
        WebView web = (WebView) content.getChildAt(1);
        assertEquals(View.GONE, fallback.getVisibility());
        assertEquals(View.INVISIBLE, web.getVisibility());
        LoadingWebView loading = (LoadingWebView) shadowOf(web);
        loading.getWebViewClient().onPageFinished(web, GlassUi.PAGE);
        var page = loading.getCreatedPorts().get(0)[1];
        page.postMessage(new WebMessage("{\"action\":\"ready\"}"));
        idle();
        assertEquals(View.INVISIBLE, web.getVisibility());
        loading.firstFrame.onComplete(0);
        assertEquals(View.VISIBLE, web.getVisibility());
        assertEquals(View.GONE, fallback.getVisibility());
        page.postMessage(new WebMessage("{\"action\":\"fallback\"}"));
        idle();
        assertEquals(View.VISIBLE, fallback.getVisibility());
        assertNull(web.getParent());
    }

    @Test public void stalledWebViewRestoresNativeControls() {
        ShadowWebSettings.setDefaultUserAgent("Chrome/106.0");
        launch();
        assertFalse(activity.findViewById(R.id.speak).isShown());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8));
        assertTrue(activity.findViewById(R.id.speak).isShown());
    }

    @Test @Config(sdk = {23, 34})
    public void uiActionsRoundTripAcrossBothDirectionsAndDiscardAudioOnBackground() throws Exception {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        launch(BundledActivity.class);
        var bundled = (BundledActivity) activity;
        var empty = new JSONObject();
        activity.fake.ready = true;
        activity.action("language", new JSONObject().put("value", Language.JAPANESE.ordinal()));
        activity.action("speak", empty);
        assertTrue(activity.glassState().getBoolean("recording"));
        activity.action("swap", empty);
        assertFalse(activity.glassState().getBoolean("text"));
        activity.action("speak", empty);
        short[] recording = new short[32_000];
        recording[0] = 100;
        bundled.recognizer.listener.result("こんにちは", recording);
        idle();
        activity.fake.result.setResult("你好");
        idle();
        assertEquals("你好", activity.glassState().getString("result"));
        assertEquals(2000, activity.glassState().getJSONObject("audio").getInt("duration"));
        assertEquals(View.VISIBLE,activity.findViewById(R.id.playback).getVisibility());
        activity.action("seek", new JSONObject().put("value", 850));
        assertEquals(850, activity.glassState().getJSONObject("audio").getInt("position"));
        activity.action("swap", empty);
        assertTrue(activity.glassState().getBoolean("text"));
        activity.action("input", new JSONObject().put("value", new JSONObject().put("draft", "早安").put("revision", 4)));
        activity.fake.result = new TaskCompletionSource<>();
        activity.action("translate", empty);
        idle();
        assertEquals("早安", activity.fake.lastText);
        assertEquals(Direction.FROM_CHINESE, activity.fake.lastDirection);
        activity.fake.result.setResult("おはよう");
        idle();
        assertEquals("おはよう", activity.glassState().getString("result"));
        assertEquals(4, activity.glassState().getInt("revision"));
        activity.action("swap",empty);
        assertEquals("你好", activity.glassState().getString("result"));
        controller.pause();
        assertFalse(activity.glassState().has("audio"));
        assertEquals(0, recording[0]);
        assertEquals(View.GONE,activity.findViewById(R.id.playback).getVisibility());
    }

    @Test @Config(sdk = 23)
    public void disablingPlaybackClearsTheClipAndThemePersistsOnLegacyAndroid() throws Exception {
        launch(BundledActivity.class);
        var empty = new JSONObject();
        activity.action("speak", empty);
        ((BundledActivity)activity).recognizer.listener.result("Test", new short[16000]);
        idle();
        assertTrue(activity.glassState().has("audio"));
        activity.action("keep", new JSONObject().put("value", false));
        assertFalse(activity.glassState().has("audio"));
        activity.action("theme", new JSONObject().put("value", "dark"));
        controller.recreate();
        activity = controller.get();
        idle();
        assertEquals("dark", activity.glassState().getString("theme"));
        assertFalse(activity.glassState().getBoolean("keep"));
        activity.action("speak", empty);
        ((BundledActivity)activity).recognizer.listener.result("Again", new short[16000]);
        idle();
        assertFalse(activity.glassState().has("audio"));
        assertEquals("Again", activity.glassState().getString("source"));
    }

    @Test public void cancelsBundledInputWhenLeavingThePage() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        launch(BundledActivity.class);
        BundledActivity bundled = (BundledActivity) activity;
        activity.findViewById(R.id.speak).performClick();
        controller.pause().stop();
        assertTrue(bundled.recognizer.cancelled);
    }

    @Test public void systemModelErrorSwitchesToBundledForTheNextAttempt() {
        launch(BundledActivity.class);
        BundledActivity bundled = (BundledActivity) activity;
        ShadowSpeechRecognizer voice = speak();
        voice.triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE);
        idle();
        assertEquals(activity.getString(R.string.bundled_switched), text(R.id.status));
        assertNull(bundled.recognizer.language);
        activity.findViewById(R.id.speak).performClick();
        assertEquals(Language.ENGLISH, bundled.recognizer.language);
        assertTrue(voice.isDestroyed());
        assertEquals(voice, shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()));
    }

    @Test public void newCaptureKeepsPreviousResultSeparateAndCancellationRestoresIt() {
        launch();
        activity.fake.ready = true;
        speak().triggerOnResults(results("Hello"));
        idle();
        activity.fake.result.setResult("你好");
        idle();
        speak().triggerOnPartialResults(results("A new utterance"));
        idle();
        assertEquals("A new utterance", text(R.id.original));
        assertEquals(activity.getString(R.string.translation_empty), text(R.id.chinese));
        activity.findViewById(R.id.cancel_voice).performClick();
        idle();
        assertEquals("Hello", text(R.id.original));
        assertEquals("你好", text(R.id.chinese));
    }

    @Test public void translationTimeoutPreservesOriginalAndIgnoresLateResult() {
        launch();
        activity.fake.ready = true;
        speak().triggerOnResults(results("May I help?"));
        idle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertEquals("May I help?", text(R.id.original));
        assertEquals(activity.getString(R.string.translation_timeout), text(R.id.status));
        activity.fake.result.setResult("需要帮忙吗？");
        idle();
        assertEquals(activity.getString(R.string.translation_timeout), text(R.id.chinese));
    }

    @Test public void originalSurvivesRecreationWhileUnfinishedTranslationDoesNot() {
        launch();
        activity.fake.ready = true;
        speak().triggerOnResults(results("One moment, please"));
        idle();
        controller.recreate();
        activity = controller.get();
        idle();
        assertEquals("One moment, please", text(R.id.original));
        assertEquals(activity.getString(R.string.translation_retry), text(R.id.chinese));
        assertTrue(activity.findViewById(R.id.speak).isEnabled());
    }

    @Test @Config(sdk = 31, shadows = Android12SpeechAvailability.class)
    public void android12CanOfferListeningWithoutModelStatusApi() {
        launch();
        assertTrue(text(R.id.speech_state).contains(activity.getString(R.string.cannot_check_speech)));
        assertEquals(activity.getString(R.string.speech_settings_help), text(R.id.prepare_speech));
        assertTrue(activity.findViewById(R.id.speak).isEnabled());
    }

    @Test public void reportsMissingSpeechModelWithoutFallingBackToNetworkRecognition() {
        launch();
        ShadowSpeechRecognizer voice = speak();
        voice.triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE);
        idle();
        assertEquals(activity.getString(R.string.speech_unavailable), text(R.id.status));
        assertTrue(voice.isDestroyed());
        assertEquals(voice, shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()));
    }

    @Test public void bothDirectionsBuildCorrectMlKitOptionsForEveryLanguage() {
        for (Language language : Language.values()) {
            String tag = language.translationTag;
            assertTrue(tag, TranslateLanguage.getAllLanguages().contains(tag));
            assertEquals(new TranslatorOptions.Builder().setSourceLanguage(tag).setTargetLanguage("zh").build(),
                    Direction.TO_CHINESE.options(language));
            assertEquals(new TranslatorOptions.Builder().setSourceLanguage("zh").setTargetLanguage(tag).build(),
                    Direction.FROM_CHINESE.options(language));
        }
    }

    @Test public void directionButtonSitsBetweenSourceAndOutputInBothModes() {
        launch();
        assertBetween(R.id.original, R.id.chinese);
        toggle();
        assertBetween(R.id.chinese_input, R.id.foreign);
        assertEquals(activity.getString(R.string.switch_to_voice), text(R.id.switch_direction));
        toggle();
        assertEquals(activity.getString(R.string.switch_to_text), text(R.id.switch_direction));
        assertEquals(View.VISIBLE, activity.findViewById(R.id.speak).getVisibility());
        assertEquals(View.GONE, editor().getVisibility());
    }

    @Test public void translatesChineseOfflineWithoutMicrophoneOrSpeechServiceAndCopiesEitherText() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.RECORD_AUDIO);
        launch();
        activity.fake.ready = true;
        toggle();
        assertEquals(View.GONE, activity.findViewById(R.id.speak).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.speech_state).getVisibility());
        assertEquals(activity.getString(R.string.text_prompt), text(R.id.status));
        assertFalse(activity.findViewById(R.id.translate_text).isEnabled());
        editor().setText("  \n　");
        assertFalse(activity.findViewById(R.id.translate_text).isEnabled());
        select(Language.JAPANESE);
        editor().setText("请问，\n车站在哪里？");
        translateText();
        assertEquals(Direction.FROM_CHINESE, activity.fake.lastDirection);
        assertEquals(Language.JAPANESE, activity.fake.lastLanguage);
        assertEquals("请问，\n车站在哪里？", activity.fake.lastText);
        assertEquals(0, activity.fake.downloads);
        assertNull(shadowOf(activity).getLastRequestedPermission());
        activity.fake.result.setResult("すみません、駅はどこですか？");
        idle();
        assertEquals("すみません、駅はどこですか？", text(R.id.foreign));
        ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
        activity.findViewById(R.id.copy_original).performClick();
        assertEquals(text(R.id.chinese_input), clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        activity.findViewById(R.id.copy_output).performClick();
        assertEquals(text(R.id.foreign), clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        select(Language.GERMAN);
        assertEquals("请问，\n车站在哪里？", text(R.id.chinese_input));
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        assertEquals(View.GONE, activity.findViewById(R.id.copy_output).getVisibility());
    }

    @Test public void voiceAndTextRemainSeparateAcrossSwitchRecreationAndClear() {
        launch();
        activity.fake.ready = true;
        speak().triggerOnResults(results("Thank you"));
        idle();
        activity.fake.result.setResult("谢谢");
        idle();
        toggle();
        assertEquals("", text(R.id.chinese_input));
        editor().setText("不客气");
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        activity.fake.result.setResult("You're welcome");
        idle();
        controller.recreate();
        activity = controller.get();
        idle();
        assertEquals(View.VISIBLE, editor().getVisibility());
        assertEquals("不客气", text(R.id.chinese_input));
        assertEquals("You're welcome", text(R.id.foreign));
        toggle();
        assertEquals("Thank you", text(R.id.original));
        assertEquals("谢谢", text(R.id.chinese));
        toggle();
        assertEquals("不客气", text(R.id.chinese_input));
        assertEquals("You're welcome", text(R.id.foreign));
        activity.findViewById(R.id.clear).performClick();
        assertEquals("", text(R.id.chinese_input));
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        toggle();
        assertEquals("谢谢", text(R.id.chinese));
    }

    @Test public void editingChangingTargetOrSwitchingRejectsLateResults() {
        launch();
        activity.fake.ready = true;
        toggle();
        editor().setText("第一句");
        translateText();
        editor().setText("第二句");
        activity.fake.result.setResult("first");
        idle();
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        select(Language.SPANISH);
        activity.fake.result.setResult("second");
        idle();
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        assertEquals(Language.SPANISH, activity.fake.lastLanguage);
        toggle();
        activity.fake.result.setResult("segunda");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertEquals(activity.getString(R.string.translation_empty), text(R.id.chinese));
        toggle();
        assertEquals("第二句", text(R.id.chinese_input));
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
    }

    @Test public void missingModelPreservesDraftOfflineAndConfirmedDownloadRetriesInRightDirection() {
        launch();
        toggle();
        select(Language.FRENCH);
        editor().setText("你好");
        translateText();
        assertEquals(activity.getString(R.string.translation_waiting), text(R.id.foreign));
        activity.findViewById(R.id.prepare_translation).performClick();
        assertEquals(activity.getString(R.string.need_connection), text(R.id.model_notice));
        assertEquals("你好", text(R.id.chinese_input));
        assertEquals(0, activity.fake.downloads);
        assertNull(activity.fake.lastText);

        shadowOf(activity.getSystemService(ConnectivityManager.class)).setActiveNetworkInfo(
                ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,
                        ConnectivityManager.TYPE_WIFI, 0, true, true));
        activity.findViewById(R.id.prepare_translation).performClick();
        AlertDialog confirm = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(confirm);
        assertEquals(0, activity.fake.downloads);
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(1, activity.fake.downloads);
        assertEquals(Direction.FROM_CHINESE, activity.fake.downloadDirection);
        assertEquals(Language.FRENCH, activity.fake.downloadLanguage);
        assertEquals("你好", activity.fake.lastText);
        activity.fake.result.setResult("Bonjour");
        idle();
        assertEquals("Bonjour", text(R.id.foreign));
    }

    @Test @Config(sdk = 31, qualifiers = "w320dp-h568dp-port-mdpi", shadows = Android12SpeechAvailability.class)
    public void android12NarrowScreenCanSwitchAndRetryAfterTextTimeout() {
        launch();
        activity.fake.ready = true;
        toggle();
        select(Language.SPANISH);
        editor().setText("下一班车几点出发？");
        idle();
        assertBetween(R.id.chinese_input, R.id.foreign);
        TextView button = activity.findViewById(R.id.switch_direction);
        assertEquals(1, button.getLineCount());
        assertTrue(button.getHeight() >= 48);
        translateText();
        assertFalse(activity.findViewById(R.id.translate_text).isEnabled());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertEquals(activity.getString(R.string.translation_timeout), text(R.id.foreign));
        assertEquals("下一班车几点出发？", text(R.id.chinese_input));
        TaskCompletionSource<String> previous = activity.fake.result;
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        activity.fake.result.setResult("¿A qué hora sale el próximo autobús?");
        previous.setResult("迟到的结果");
        idle();
        assertEquals("¿A qué hora sale el próximo autobús?", text(R.id.foreign));
        editor().append("谢谢。");
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        assertEquals(View.GONE, activity.findViewById(R.id.copy_output).getVisibility());
    }

    @Test public void switchingWhileVoiceTranslationRunsAllowsRetryWithoutOverwritingTheChineseDraft() {
        launch();
        activity.fake.ready = true;
        speak().triggerOnResults(results("Good evening"));
        idle();
        toggle();
        editor().setText("晚上好，欢迎光临");
        activity.fake.result.setResult("晚上好");
        idle();
        assertEquals(activity.getString(R.string.foreign_empty), text(R.id.foreign));
        toggle();
        assertEquals("Good evening", text(R.id.original));
        assertEquals(activity.getString(R.string.translation_retry), text(R.id.chinese));
        activity.fake.result = new TaskCompletionSource<>();
        activity.findViewById(R.id.translate).performClick();
        idle();
        assertEquals(Direction.TO_CHINESE, activity.fake.lastDirection);
        activity.fake.result.setResult("晚上好");
        idle();
        assertEquals("晚上好", text(R.id.chinese));
        activity.findViewById(R.id.clear).performClick();
        toggle();
        assertEquals("晚上好，欢迎光临", text(R.id.chinese_input));
    }

    @Test public void cannotSwitchMidRecordingOrMidRecognition() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        launch(BundledActivity.class);
        View button = activity.findViewById(R.id.switch_direction);
        activity.findViewById(R.id.speak).performClick();
        assertFalse(button.isEnabled());
        activity.findViewById(R.id.speak).performClick();
        assertFalse(button.isEnabled());
        activity.findViewById(R.id.cancel_voice).performClick();
        assertTrue(button.isEnabled());
        toggle();
        assertEquals(View.VISIBLE, editor().getVisibility());
    }

    private static Voice voice(String tag, boolean network, String... features) {
        return new Voice(tag, Locale.forLanguageTag(tag), Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL,
                network, Set.of(features));
    }

    @Test public void onlyInstalledOfflineVoicesMatchAndTheSelectedRegionWins() {
        for (Language language : Language.values()) {
            Locale locale = Locale.forLanguageTag(language.speechTag);
            Voice exact = voice(language.speechTag, false);
            Voice network = voice(language.speechTag, true);
            Voice missing = voice(language.speechTag, false, TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
            Voice other = voice("zh-CN", false);
            assertNull(TranslationReader.offlineVoice(Set.of(network, missing, other), locale));
            assertSame(exact, TranslationReader.offlineVoice(Set.of(exact, network, missing, other), locale));
        }
        Voice uk = voice("en-GB", false), us = voice("en-US", false);
        assertSame(us, TranslationReader.offlineVoice(Set.of(uk, us), Locale.US));
        assertSame(uk, TranslationReader.offlineVoice(Set.of(uk), Locale.US));
    }

    private void translated(String result) {
        launch();
        assertEquals(View.GONE, activity.findViewById(R.id.read_translation).getVisibility());
        toggle();
        select(Language.JAPANESE);
        activity.fake.ready = true;
        editor().setText("早上好。");
        translateText();
        assertEquals(View.GONE, activity.findViewById(R.id.read_translation).getVisibility());
        activity.fake.result.setResult(result);
        idle();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.read_translation).getVisibility());
    }

    private ShadowTextToSpeech startReading() {
        activity.action("readTranslation", new JSONObject());
        assertEquals(activity.getString(R.string.stop_reading), text(R.id.read_translation));
        return shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());
    }

    @Test @Config(sdk = {23, 34})
    public void readsOnlyTheCurrentTranslationThenReleasesTheSystemEngine() throws Exception {
        translated("おはよう。");
        ShadowTextToSpeech.addVoice(voice("en-US", false));
        ShadowTextToSpeech.addVoice(voice("ja-JP", false));
        var reader = startReading();
        assertTrue(activity.glassState().getBoolean("reading"));
        reader.getOnInitListener().onInit(TextToSpeech.SUCCESS);
        idle();
        assertEquals(Locale.JAPAN, reader.getCurrentVoice().getLocale());
        assertEquals("おはよう。", reader.getLastSpokenText());
        assertTrue(reader.isShutdown());
        assertFalse(activity.glassState().getBoolean("reading"));
        assertEquals(activity.getString(R.string.read_translation), text(R.id.read_translation));
        assertEquals("", activity.glassState().getString("readerNotice"));
    }

    @Test public void missingOfflineVoiceDoesNotLoseOrSpeakTheTranslation() throws Exception {
        translated("おはよう。");
        ShadowTextToSpeech.addVoice(voice("ja-JP", true));
        var reader = startReading();
        reader.getOnInitListener().onInit(TextToSpeech.SUCCESS);
        idle();
        assertNull(reader.getLastSpokenText());
        assertTrue(reader.isShutdown());
        assertTrue(activity.glassState().getString("readerNotice").contains("日语离线语音包"));
        activity.action("copyOutput", new JSONObject());
        var clip = activity.getSystemService(ClipboardManager.class).getPrimaryClip();
        assertEquals("おはよう。", clip.getItemAt(0).getText().toString());
        var retry = startReading();
        assertEquals("", activity.glassState().getString("readerNotice"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertTrue(retry.isShutdown());
        assertEquals(activity.getString(R.string.reader_unavailable), activity.glassState().getString("readerNotice"));
    }

    @Test public void stopOrEditDiscardsPendingSpeechIncludingLateCallbacks() throws Exception {
        translated("おはよう。");
        ShadowTextToSpeech.addVoice(voice("ja-JP", false));
        var first = startReading();
        activity.findViewById(R.id.read_translation).performClick();
        assertTrue(first.isShutdown());
        var second = startReading();
        first.getOnInitListener().onInit(TextToSpeech.SUCCESS);
        idle();
        assertNull(first.getLastSpokenText());
        assertTrue(activity.glassState().getBoolean("reading"));
        activity.action("stopReading", new JSONObject());
        assertTrue(second.isShutdown());
        var editing = startReading();
        editor().append("！");
        assertTrue(editing.isShutdown());
        assertFalse(activity.glassState().getBoolean("reading"));
        assertEquals(View.GONE, activity.findViewById(R.id.read_translation).getVisibility());
    }

    @Test public void directionBackgroundAndLanguageChangesStopPendingSpeech() {
        translated("おはよう。");
        var direction = startReading();
        toggle();
        assertTrue(direction.isShutdown());
        assertEquals(View.GONE, activity.findViewById(R.id.read_translation).getVisibility());
        toggle();
        var pause = startReading();
        controller.pause();
        assertTrue(pause.isShutdown());
        controller.resume();
        var changing = startReading();
        select(Language.FRENCH);
        assertTrue(changing.isShutdown());
        assertEquals(View.GONE, activity.findViewById(R.id.read_translation).getVisibility());
    }

    @Implements(TextToSpeech.class)
    public static class PlayingReader extends ShadowTextToSpeech {
        String utterance;
        @Implementation @Override protected int speak(CharSequence text, int queue, Bundle params, String id) {
            utterance = id;
            getUtteranceProgressListener().onStart(id);
            return TextToSpeech.SUCCESS;
        }
    }

    private PlayingReader playing() {
        var player = (PlayingReader) startReading();
        player.getOnInitListener().onInit(TextToSpeech.SUCCESS);
        idle();
        assertNotNull(player.utterance);
        assertFalse(player.isShutdown());
        return player;
    }

    @Test @Config(shadows = PlayingReader.class)
    public void activeReadingStopsOnTapRetranslationAndClearAndHandlesEngineErrors() throws Exception {
        translated("おはよう。");
        ShadowTextToSpeech.addVoice(voice("ja-JP", false));
        var first = playing();
        activity.action("stopReading", new JSONObject());
        assertTrue(first.isShutdown());
        var second = playing();
        first.getUtteranceProgressListener().onDone(first.utterance);
        idle();
        assertTrue(activity.glassState().getBoolean("reading"));
        second.getUtteranceProgressListener().onError(second.utterance, TextToSpeech.ERROR_OUTPUT);
        idle();
        assertTrue(second.isShutdown());
        assertEquals(activity.getString(R.string.reader_failed), activity.glassState().getString("readerNotice"));
        var retry = playing();
        activity.fake.result = new TaskCompletionSource<>();
        translateText();
        assertTrue(retry.isShutdown());
        activity.fake.result.setResult("おはようございます。");
        idle();
        var last = playing();
        activity.action("clear", new JSONObject());
        assertTrue(last.isShutdown());
        assertEquals("", activity.glassState().getString("result"));
        assertFalse(activity.glassState().getBoolean("reading"));
    }

    @Test public void readsLongResultsInOrderWithoutSplittingSupplementaryCharacters() {
        int limit = TextToSpeech.getMaxSpeechInputLength();
        String result = "あ".repeat(limit - 1) + "😀おはよう。";
        translated(result);
        ShadowTextToSpeech.addVoice(voice("ja-JP", false));
        var reader = startReading();
        reader.getOnInitListener().onInit(TextToSpeech.SUCCESS);
        idle();
        assertEquals(2, reader.getSpokenTextList().size());
        assertEquals("😀おはよう。", reader.getLastSpokenText());
        assertEquals(result, String.join("", reader.getSpokenTextList()));
        assertTrue(reader.isShutdown());
    }

    private void assertBetween(int sourceId, int outputId) {
        View source = activity.findViewById(sourceId);
        View button = activity.findViewById(R.id.switch_direction);
        View output = activity.findViewById(outputId);
        int[] start = new int[2], middle = new int[2], end = new int[2];
        source.getLocationInWindow(start);
        button.getLocationInWindow(middle);
        output.getLocationInWindow(end);
        assertTrue(source.isShown() && button.isShown() && output.isShown());
        assertTrue(start[1] + source.getHeight() < middle[1]);
        assertTrue(middle[1] + button.getHeight() < end[1]);
    }

    private EditText editor() { return activity.findViewById(R.id.chinese_input); }

    private void toggle() {
        activity.findViewById(R.id.switch_direction).performClick();
        idle();
    }

    private void select(Language language) {
        ((Spinner) activity.findViewById(R.id.language)).setSelection(language.ordinal());
        idle();
    }

    private void translateText() {
        View button = activity.findViewById(R.id.translate_text);
        assertTrue(button.isEnabled());
        button.performClick();
        idle();
    }

    @Implements(SpeechRecognizer.class)
    public static class Android12SpeechAvailability extends ShadowSpeechRecognizer {
        @Implementation
        protected static boolean isOnDeviceRecognitionAvailable(android.content.Context context) { return true; }
    }

    private void launch() {
        launch(TestActivity.class);
    }

    private <T extends TestActivity> void launch(Class<T> activityClass) {
        controller = Robolectric.buildActivity(activityClass).setup();
        activity = controller.get();
        idle();
    }

    private ShadowSpeechRecognizer speak() {
        activity.findViewById(R.id.speak).performClick();
        idle();
        return shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
    }

    private String text(int id) {
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Bundle results(String text) {
        Bundle result = new Bundle();
        result.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(List.of(text)));
        return result;
    }

    public static class TestActivity extends MainActivity {
        final FakeTranslation fake = new FakeTranslation();
        @Override LocalTranslation createTranslation() { return fake; }
        @Override SpeechInput createBundledSpeech() { return new FakeSpeech(false); }
    }

    public static class BundledActivity extends TestActivity {
        final FakeSpeech recognizer = new FakeSpeech(true);
        @Override SpeechInput createBundledSpeech() { return recognizer; }
    }

    private static final class FakeSpeech implements SpeechInput {
        final boolean available;
        Language language;
        Listener listener;
        boolean stopped;
        boolean cancelled;

        FakeSpeech(boolean available) { this.available = available; }
        @Override public boolean available() { return available; }
        @Override public void start(Language language, Listener listener) {
            this.language = language;
            this.listener = listener;
        }
        @Override public void stop(Listener listener) { stopped = true; }
        @Override public void cancel() { cancelled = true; }
        @Override public void close() {}
    }

    private static final class FakeTranslation extends LocalTranslation {
        TaskCompletionSource<String> result = new TaskCompletionSource<>();
        boolean ready;
        String lastText;
        int downloads;

        @Override Task<Boolean> isReady(Language language) { return Tasks.forResult(ready); }
        Language lastLanguage;
        Direction lastDirection;
        Direction downloadDirection;
        Language downloadLanguage;

        @Override Task<Void> download(Language language, Direction direction) {
            downloads++;
            ready = true;
            downloadLanguage = language;
            downloadDirection = direction;
            return Tasks.forResult(null);
        }
        @Override Task<String> translate(Language language, Direction direction, String text) {
            lastLanguage = language;
            lastDirection = direction;
            lastText = text;
            return result.getTask();
        }
    }
}
