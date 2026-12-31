package app.t2t.offlinevoice;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class LanguageTest {
    @Test public void acceptsExactOrUnqualifiedLanguageTag() {
        assertTrue(Language.ENGLISH.acceptsSpeechTag("en-US"));
        assertTrue(Language.ENGLISH.acceptsSpeechTag("en_us"));
        assertTrue(Language.ENGLISH.acceptsSpeechTag("en"));
        assertTrue(Language.PORTUGUESE.acceptsSpeechTag("pt-Latn-BR"));
    }

    @Test public void rejectsDifferentDialectOrUnrelatedTag() {
        assertFalse(Language.PORTUGUESE.acceptsSpeechTag("pt-PT"));
        assertFalse(Language.ENGLISH.acceptsSpeechTag("en-GB"));
        assertFalse(Language.ENGLISH.acceptsSpeechTag("es-US"));
        assertFalse(Language.ENGLISH.acceptsSpeechTag(null));
        assertFalse(Language.ENGLISH.acceptsSpeechTag(""));
    }

    @Test public void mapsAllChoicesToDistinctSpeechAndTranslationTags() {
        Set<String> speechTags = new HashSet<>();
        Set<String> translationTags = new HashSet<>();
        for (Language language : Language.values()) {
            assertTrue(language.acceptsSpeechTag(language.speechTag));
            assertTrue(speechTags.add(language.speechTag));
            assertTrue(translationTags.add(language.translationTag));
            assertSame(language, Language.at(language.ordinal()));
        }
        assertSame(Language.ENGLISH, Language.at(-1));
        assertSame(Language.ENGLISH, Language.at(Language.values().length));
    }

    @Test public void modelStatusPrefersInstalledAndPendingOverDownloadable() {
        assertEquals(OnDeviceSpeech.Model.READY, OnDeviceSpeech.modelStatus(Language.JAPANESE,
                List.of("ja-JP"), List.of("ja"), List.of("ja")));
        assertEquals(OnDeviceSpeech.Model.PENDING, OnDeviceSpeech.modelStatus(Language.JAPANESE,
                List.of(), List.of("ja"), List.of("ja-JP")));
        assertEquals(OnDeviceSpeech.Model.AVAILABLE, OnDeviceSpeech.modelStatus(Language.JAPANESE,
                List.of("en-US"), List.of("ru-RU"), List.of("ja")));
        assertEquals(OnDeviceSpeech.Model.UNLISTED, OnDeviceSpeech.modelStatus(Language.ENGLISH,
                List.of("en-GB"), List.of(), List.of("es-ES")));
    }
}
