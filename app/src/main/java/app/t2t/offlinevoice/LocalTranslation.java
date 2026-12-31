package app.t2t.offlinevoice;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

class LocalTranslation {
    enum Direction {
        TO_CHINESE, FROM_CHINESE;

        TranslatorOptions options(Language foreign) {
            String tag = foreign.translationTag;
            return new TranslatorOptions.Builder()
                    .setSourceLanguage(this == TO_CHINESE ? tag : TranslateLanguage.CHINESE)
                    .setTargetLanguage(this == TO_CHINESE ? TranslateLanguage.CHINESE : tag)
                    .build();
        }
    }

    // Both directions use the same installed language models.
    Task<Boolean> isReady(Language language) {
        RemoteModelManager manager = RemoteModelManager.getInstance();
        Task<Boolean> chinese = manager.isModelDownloaded(model(TranslateLanguage.CHINESE));
        // English is the built-in pivot language, so no separate English model is needed.
        if (language == Language.ENGLISH) return chinese;
        Task<Boolean> foreign = manager.isModelDownloaded(model(language.translationTag));
        return Tasks.whenAll(chinese, foreign).onSuccessTask(ignored ->
                Tasks.forResult(Boolean.TRUE.equals(chinese.getResult()) && Boolean.TRUE.equals(foreign.getResult())));
    }

    Task<Void> download(Language language, Direction direction) {
        Translator translator = Translation.getClient(direction.options(language));
        return closeWhenComplete(translator, () -> translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()));
    }

    Task<String> translate(Language language, Direction direction, String text) {
        Translator translator = Translation.getClient(direction.options(language));
        return closeWhenComplete(translator, () -> translator.translate(text));
    }

    private static TranslateRemoteModel model(String tag) {
        return new TranslateRemoteModel.Builder(tag).build();
    }

    private static <T> Task<T> closeWhenComplete(Translator translator, Operation<T> operation) {
        try {
            Task<T> task = operation.start();
            task.addOnCompleteListener(done -> translator.close());
            return task;
        } catch (RuntimeException e) {
            translator.close();
            return Tasks.forException(e);
        }
    }

    private interface Operation<T> { Task<T> start(); }
}
