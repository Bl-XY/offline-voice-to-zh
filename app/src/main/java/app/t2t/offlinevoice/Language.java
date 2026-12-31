package app.t2t.offlinevoice;

import java.util.Locale;

enum Language {
    ENGLISH("英语（美国）", "en-US", "en"),
    JAPANESE("日语", "ja-JP", "ja"),
    KOREAN("韩语", "ko-KR", "ko"),
    SPANISH("西班牙语（西班牙）", "es-ES", "es"),
    FRENCH("法语（法国）", "fr-FR", "fr"),
    GERMAN("德语", "de-DE", "de"),
    RUSSIAN("俄语", "ru-RU", "ru"),
    ITALIAN("意大利语", "it-IT", "it"),
    PORTUGUESE("葡萄牙语（巴西）", "pt-BR", "pt"),
    INDONESIAN("印尼语", "id-ID", "id"),
    THAI("泰语", "th-TH", "th"),
    VIETNAMESE("越南语", "vi-VN", "vi");

    final String label;
    final String speechTag;
    final String translationTag;

    Language(String label, String speechTag, String translationTag) {
        this.label = label;
        this.speechTag = speechTag;
        this.translationTag = translationTag;
    }

    static Language at(int position) {
        Language[] languages = values();
        return position >= 0 && position < languages.length ? languages[position] : ENGLISH;
    }

    boolean acceptsSpeechTag(String reported) {
        if (reported == null) return false;
        Locale expected = Locale.forLanguageTag(speechTag);
        Locale actual = Locale.forLanguageTag(reported.replace('_', '-'));
        if (!expected.getLanguage().equals(actual.getLanguage())) return false;
        return actual.getCountry().isEmpty() || expected.getCountry().equals(actual.getCountry());
    }
}
