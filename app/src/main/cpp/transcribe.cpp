#include "transcribe.h"

#include <stdexcept>
#include <whisper.h>

std::string transcribe(whisper_context *model, const float *pcm, int samples,
                       const char *language, int threads, std::atomic_bool &cancelled) {
    if (cancelled.load()) return {};
    if (whisper_lang_id(language) < 0) throw std::invalid_argument("Unsupported recognition language");
    auto parameters = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    parameters.language = language;
    parameters.n_threads = threads;
    parameters.translate = false;
    parameters.no_context = true;
    parameters.no_timestamps = true;
    parameters.print_progress = false;
    parameters.print_realtime = false;
    parameters.print_timestamps = false;
    parameters.print_special = false;
    parameters.suppress_blank = true;
    parameters.suppress_nst = true;
    parameters.abort_callback = [](void *flag) { return static_cast<std::atomic_bool *>(flag)->load(); };
    parameters.abort_callback_user_data = &cancelled;
    const int result = whisper_full(model, parameters, pcm, samples);
    if (cancelled.load()) return {};
    if (result != 0) throw std::runtime_error("Offline inference failed");
    std::string text;
    for (int i = 0; i < whisper_full_n_segments(model); ++i) {
        text += whisper_full_get_segment_text(model, i);
    }
    return text;
}
