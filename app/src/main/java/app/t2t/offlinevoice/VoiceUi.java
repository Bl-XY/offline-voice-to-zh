package app.t2t.offlinevoice;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

final class VoiceUi {
    private static final int WHITE = 0xffffffff;
    private final int INK, MUTED, ACCENT, PALE, BORDER, SURFACE;

    final ScrollView root;
    private final TextView subtitle;
    private final TextView languageTitle;
    private final TextView originalTitle;
    private final TextView outputTitle;
    private final TextView modelCaption;
    private final TextView privacyHint;
    final Spinner language;
    final TextView speechState;
    final TextView translationState;
    final TextView modelNotice;
    final TextView status;
    final TextView original;
    final EditText chineseInput;
    final Button translateText;
    final Button switchDirection;
    final TextView output;
    final Button refresh;
    final Button appearance;
    final Button prepareSpeech;
    final Button switchSpeech;
    final Button prepareTranslation;
    final Button speak;
    final Button cancel;
    final Button copyOriginal;
    final Button copyOutput;
    final Button readTranslation;
    final TextView readerNotice;
    final Button translate;
    final Button clear;
    final Button playback;
    final SeekBar progress;
    final Switch keepAudio;
    final Button modelLink;
    final TextView resultLanguage;
    final ImageView attribution;
    final LinearLayout modelCard;

    private final Context context;

    VoiceUi(Context context, boolean dark) {
        if (dark) context = new ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar);
        this.context = context;
        INK = dark ? WHITE : 0xff17171c;
        MUTED = dark ? 0xffbdbdc7 : 0xff60606d;
        ACCENT = dark ? 0xff6cbaff : 0xff0062ce;
        PALE = dark ? 0xff172e48 : 0xffe5f2ff;
        BORDER = dark ? 0xff353538 : 0xffe5e5ea;
        SURFACE = dark ? 0xff1c1c1e : WHITE;
        root = new ScrollView(context);
        root.setFillViewport(true);
        root.setBackgroundColor(dark ? 0xff000000 : 0xfff2f2f7);
        root.setClipToPadding(false);
        // Earlier versions use the system's default fitting and adjustResize.
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }

        LinearLayout page = column();
        page.setPadding(dp(20), dp(16), dp(20), dp(24));
        root.addView(page, new ScrollView.LayoutParams(-1, -2));
        TextView badge = label(R.string.on_device, 12, ACCENT, true);
        badge.setPadding(dp(12), dp(5), dp(12), dp(5));
        badge.setBackground(shape(PALE, 99, PALE));
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        bar.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
        appearance = button(R.string.appearance, false);
        appearance.setId(R.id.appearance);
        bar.addView(appearance, new LinearLayout.LayoutParams(-2, -2));
        add(page, bar, 0);
        subtitle = label(R.string.subtitle, 15, MUTED, false);
        add(page, subtitle, 2);

        LinearLayout languageCard = card();
        add(page, languageCard, 22);
        languageTitle = label(R.string.language_title, 16, INK, true);
        add(languageCard, languageTitle, 0);
        language = new Spinner(context, Spinner.MODE_DROPDOWN);
        language.setId(R.id.language);
        language.setSaveEnabled(false);
        language.setMinimumHeight(dp(48));
        Language[] choices = Language.values();
        String[] names = new String[choices.length];
        for (int i = 0; i < choices.length; i++) names[i] = choices[i].label;
        ArrayAdapter<String> languages = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, names);
        languages.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        language.setAdapter(languages);
        add(languageCard, language, 2);

        modelLink = button(R.string.models_details, false);
        add(languageCard, modelLink, 6);

        status = label(R.string.tap_mic, 14, MUTED, false);
        status.setId(R.id.status);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(page, status, 18);
        speak = button(R.string.start, true);
        speak.setId(R.id.speak);
        add(page, speak, 8);
        cancel = button(R.string.cancel_voice, false);
        cancel.setId(R.id.cancel_voice);
        add(page, cancel, 6);

        LinearLayout originalCard = card();
        add(page, originalCard, 16);
        copyOriginal = textButton(R.string.copy);
        copyOriginal.setId(R.id.copy_original);
        originalTitle = header(originalCard, R.string.original, copyOriginal);
        resultLanguage = label(0, 12, MUTED, false);
        add(originalCard, resultLanguage, 0);
        original = label(R.string.original_empty, 19, MUTED, false);
        original.setId(R.id.original);
        original.setTextIsSelectable(true);
        original.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        add(originalCard, original, 2);
        chineseInput = new EditText(context);
        chineseInput.setId(R.id.chinese_input);
        chineseInput.setSaveEnabled(false);
        chineseInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        int imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (Build.VERSION.SDK_INT >= 26) {
            chineseInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        }
        chineseInput.setImeOptions(imeOptions);
        chineseInput.setHint(R.string.input_hint);
        chineseInput.setTextSize(19);
        chineseInput.setTextColor(INK);
        chineseInput.setHintTextColor(MUTED);
        chineseInput.setGravity(Gravity.TOP | Gravity.START);
        chineseInput.setMinLines(2);
        chineseInput.setMaxLines(6);
        chineseInput.setVerticalScrollBarEnabled(true);
        add(originalCard, chineseInput, 2);
        translateText = button(R.string.translate_text, true);
        translateText.setId(R.id.translate_text);
        add(originalCard, translateText, 10);

        switchDirection = button(R.string.switch_to_text, false);
        switchDirection.setId(R.id.switch_direction);
        switchDirection.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_swap, 0, 0, 0);
        switchDirection.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
        switchDirection.setCompoundDrawablePadding(dp(8));
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-2, -2);
        switchParams.gravity = Gravity.CENTER_HORIZONTAL;
        switchParams.topMargin = dp(10);
        page.addView(switchDirection, switchParams);

        LinearLayout translationCard = card();
        add(page, translationCard, 10);
        copyOutput = textButton(R.string.copy);
        copyOutput.setId(R.id.copy_output);
        outputTitle = header(translationCard, R.string.chinese, copyOutput);
        output = label(R.string.translation_empty, 20, MUTED, false);
        output.setTextIsSelectable(true);
        output.setSaveEnabled(false);
        add(translationCard, output, 2);
        readTranslation = button(R.string.read_translation, false);
        readTranslation.setId(R.id.read_translation);
        add(translationCard, readTranslation, 10);
        readerNotice = label(0, 14, MUTED, false);
        readerNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(translationCard, readerNotice, 5);
        translate = button(R.string.translate_again, false);
        translate.setId(R.id.translate);
        add(translationCard, translate, 12);
        attribution = new ImageView(context);
        attribution.setImageResource(R.drawable.google_translate_attribution);
        attribution.setBackground(shape(WHITE, 4, WHITE));
        attribution.setContentDescription(context.getString(R.string.translation_attribution));
        LinearLayout.LayoutParams attributionParams = new LinearLayout.LayoutParams(-2, -2);
        attributionParams.topMargin = dp(10);
        translationCard.addView(attribution, attributionParams);

        playback = button(R.string.play, false);
        playback.setId(R.id.playback);
        add(page, playback, 12);
        progress = new SeekBar(context);
        progress.setId(R.id.playback_position);
        progress.setContentDescription(context.getString(R.string.playback_position));
        progress.setMinimumHeight(dp(44));
        add(page, progress, 0);

        clear = textButton(R.string.clear);
        clear.setId(R.id.clear);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(-2, -2);
        clearParams.gravity = Gravity.END;
        page.addView(clear, clearParams);

        modelCard = card();
        add(page, modelCard, 14);
        refresh = textButton(R.string.check_models);
        header(modelCard, R.string.models_title, refresh);
        modelCaption = label(R.string.model_caption, 13, MUTED, false);
        add(modelCard, modelCaption, 0);
        speechState = label(0, 14, INK, false);
        speechState.setId(R.id.speech_state);
        translationState = label(0, 14, INK, false);
        translationState.setId(R.id.translation_state);
        add(modelCard, speechState, 12);
        switchSpeech = button(R.string.use_bundled_speech, false);
        switchSpeech.setId(R.id.switch_speech);
        add(modelCard, switchSpeech, 5);
        prepareSpeech = button(R.string.prepare_speech, false);
        prepareSpeech.setId(R.id.prepare_speech);
        add(modelCard, prepareSpeech, 5);
        add(modelCard, translationState, 11);
        prepareTranslation = button(R.string.prepare_translation, false);
        prepareTranslation.setId(R.id.prepare_translation);
        add(modelCard, prepareTranslation, 5);
        modelNotice = label(0, 13, MUTED, false);
        modelNotice.setId(R.id.model_notice);
        modelNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        modelNotice.setVisibility(View.GONE);
        add(modelCard, modelNotice, 10);
        keepAudio = new Switch(context);
        keepAudio.setId(R.id.keep_audio);
        keepAudio.setText(R.string.keep_audio);
        keepAudio.setTextColor(INK);
        keepAudio.setMinHeight(dp(48));
        add(modelCard, keepAudio, 10);
        privacyHint = label(R.string.privacy_hint, 13, MUTED, false);
        add(page, privacyHint, 14);
    }

    void showDirection(boolean text, Language selected) {
        subtitle.setText(text ? R.string.text_subtitle : R.string.subtitle);
        languageTitle.setText(text ? R.string.target_title : R.string.language_title);
        language.setContentDescription(context.getString(text ? R.string.target_accessibility : R.string.language_accessibility));
        visible(speak, !text);
        originalTitle.setText(text ? R.string.chinese_input : R.string.original);
        originalTitle.setMinHeight(text ? dp(48) : 0);
        originalTitle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        originalTitle.setLabelFor(text ? R.id.chinese_input : R.id.original);
        visible(original, !text);
        visible(chineseInput, text);
        visible(translateText, text);
        switchDirection.setText(text ? R.string.switch_to_voice : R.string.switch_to_text);
        output.setId(text ? R.id.foreign : R.id.chinese);
        outputTitle.setText(text ? context.getString(R.string.foreign_title, selected.label) : context.getString(R.string.chinese));
        copyOriginal.setContentDescription(context.getString(text ? R.string.copy_input : R.string.copy_original));
        copyOutput.setContentDescription(context.getString(text ? R.string.copy_foreign : R.string.copy_chinese));
        visible(speechState, !text);
        modelCaption.setText(text ? R.string.text_model_caption : R.string.model_caption);
        privacyHint.setText(text ? R.string.text_privacy_hint : R.string.privacy_hint);
    }

    void originalText(String text, boolean partial) {
        original.setText(text.isEmpty() ? context.getString(partial ? R.string.original_listening : R.string.original_empty) : text);
        original.setTextColor(text.isEmpty() || partial ? MUTED : INK);
    }

    void outputText(String text, int emptyMessage) {
        output.setText(text.isEmpty() ? context.getString(emptyMessage) : text);
        output.setTextColor(text.isEmpty() ? MUTED : INK);
    }

    void revealOutput() {
        output.post(() -> {
            if (output.getId() != R.id.foreign) return;
            int height = Math.min(output.getHeight(), dp(120));
            output.requestRectangleOnScreen(new Rect(0, -dp(48), output.getWidth(), height + dp(12)), false);
        });
    }

    void visible(View view, boolean show) {
        view.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(context);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private LinearLayout card() {
        LinearLayout result = column();
        result.setPadding(dp(16), dp(12), dp(16), dp(16));
        result.setBackground(shape(SURFACE, 22, BORDER));
        return result;
    }

    private TextView header(LinearLayout parent, int title, Button action) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = label(title, 16, INK, true);
        if (Build.VERSION.SDK_INT >= 28) titleView.setAccessibilityHeading(true);
        row.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(action, new LinearLayout.LayoutParams(-2, -2));
        add(parent, row, 0);
        return titleView;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private TextView label(int string, int size, int color, boolean bold) {
        TextView text = new TextView(context);
        if (string != 0) text.setText(string);
        text.setTextColor(color);
        text.setTextSize(size);
        text.setLineSpacing(dp(2), 1);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private Button textButton(int title) {
        Button result = button(title, false);
        result.setBackground(new RippleDrawable(ColorStateList.valueOf(PALE), null, shape(SURFACE, 99, SURFACE)));
        return result;
    }

    private Button button(int title, boolean primary) {
        Button result = new Button(context);
        result.setText(title);
        result.setAllCaps(false);
        result.setLetterSpacing(0);
        result.setTextSize(primary ? 18 : 14);
        result.setMinHeight(dp(primary ? 56 : 48));
        result.setMinimumWidth(dp(48));
        result.setPadding(dp(12), dp(8), dp(12), dp(8));
        result.setElevation(0);
        result.setStateListAnimator(null);
        result.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{primary ? 0xffc6dfff : MUTED, primary ? WHITE : ACCENT}));
        int color = primary ? 0xff0069dd : PALE;
        result.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x33ffffff : 0x22007aff),
                shape(color, 99, color), null));
        return result;
    }

    private GradientDrawable shape(int fill, int radius, int stroke) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        if (fill != stroke) result.setStroke(dp(1), stroke);
        return result;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
