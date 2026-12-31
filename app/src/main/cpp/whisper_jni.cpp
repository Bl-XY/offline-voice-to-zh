#include "transcribe.h"

#include <android/asset_manager_jni.h>
#include <jni.h>
#include <algorithm>
#include <exception>
#include <memory>
#include <new>
#include <vector>
#include <whisper.h>

namespace {
void fail(JNIEnv *env, const char *message) {
    if (env->ExceptionCheck()) return;
    auto error = env->FindClass("java/lang/IllegalStateException");
    if (error) env->ThrowNew(error, message);
}

size_t readAsset(void *context, void *destination, size_t bytes) {
    auto *asset = static_cast<AAsset *>(context);
    auto *output = static_cast<char *>(destination);
    size_t total = 0;
    while (total < bytes) {
        int count = AAsset_read(asset, output + total, std::min<size_t>(bytes - total, 1 << 20));
        if (count <= 0) break;
        total += static_cast<size_t>(count);
    }
    return total;
}

bool endOfAsset(void *context) {
    return AAsset_getRemainingLength64(static_cast<AAsset *>(context)) == 0;
}

void noLog(ggml_log_level, const char *, void *) {}
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_initModel(JNIEnv *env, jclass, jobject assets) {
    auto *manager = AAssetManager_fromJava(env, assets);
    if (!manager) return 0;
    std::unique_ptr<AAsset, decltype(&AAsset_close)> asset(
        AAssetManager_open(manager, "ggml-base-q5_1.bin", AASSET_MODE_STREAMING), AAsset_close);
    if (!asset || AAsset_getLength64(asset.get()) != 59707625) return 0;
    try {
        whisper_log_set(noLog, nullptr);
        whisper_model_loader loader{ asset.get(), readAsset, endOfAsset, [](void *) {} };
        auto parameters = whisper_context_default_params();
        parameters.use_gpu = false;
        auto *model = whisper_init_with_params(&loader, parameters);
        if (model && !whisper_is_multilingual(model)) {
            whisper_free(model);
            return 0;
        }
        return reinterpret_cast<jlong>(model);
    } catch (const std::exception &e) {
        fail(env, e.what());
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_freeModel(JNIEnv *, jclass, jlong model) {
    if (model) whisper_free(reinterpret_cast<whisper_context *>(model));
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_createCancellation(JNIEnv *, jclass) {
    return reinterpret_cast<jlong>(new (std::nothrow) std::atomic_bool(false));
}

extern "C" JNIEXPORT void JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_requestCancellation(JNIEnv *, jclass, jlong cancellation) {
    if (cancellation) reinterpret_cast<std::atomic_bool *>(cancellation)->store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_freeCancellation(JNIEnv *, jclass, jlong cancellation) {
    delete reinterpret_cast<std::atomic_bool *>(cancellation);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_t2t_offlinevoice_BundledSpeech_recognize(JNIEnv *env, jclass, jlong model,
        jshortArray audio, jint count, jstring language, jint threads, jlong cancellation) {
    if (!model || !audio || !language || !cancellation || count <= 0
        || count > 30 * WHISPER_SAMPLE_RATE || count > env->GetArrayLength(audio)) {
        fail(env, "Invalid audio request");
        return nullptr;
    }
    try {
        std::vector<float> samples(count);
        jshort block[4096];
        for (int i = 0; i < count; i += 4096) {
            const int length = std::min(4096, count - i);
            env->GetShortArrayRegion(audio, i, length, block);
            if (env->ExceptionCheck()) return nullptr;
            for (int j = 0; j < length; ++j) samples[i + j] = block[j] / 32768.0f;
        }
        // Whisper language IDs are two or three ASCII letters.
        char code[8]{};
        const auto len = env->GetStringLength(language);
        if (len < 2 || len > 3) {
            fail(env, "Invalid language code");
            return nullptr;
        }
        jchar letters[3]{};
        env->GetStringRegion(language, 0, len, letters);
        if (env->ExceptionCheck()) return nullptr;
        for (int i = 0; i < len; ++i) {
            if (letters[i] < 'a' || letters[i] > 'z') {
                fail(env, "Invalid language code");
                return nullptr;
            }
            code[i] = static_cast<char>(letters[i]);
        }
        auto text = transcribe(reinterpret_cast<whisper_context *>(model), samples.data(), count,
                               code, std::clamp<int>(threads, 1, 4),
                               *reinterpret_cast<std::atomic_bool *>(cancellation));
        // JNI NewStringUTF expects modified UTF-8. Return standard UTF-8 as bytes instead.
        auto bytes = env->NewByteArray(static_cast<jsize>(text.size()));
        if (bytes && !text.empty()) {
            env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()),
                                    reinterpret_cast<const jbyte *>(text.data()));
        }
        return bytes;
    } catch (const std::exception &e) {
        fail(env, e.what());
        return nullptr;
    }
}
