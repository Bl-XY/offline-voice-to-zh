#pragma once

#include <atomic>
#include <string>

struct whisper_context;

// PCM is normalized 16 kHz mono. The caller owns and serializes access to the context.
std::string transcribe(whisper_context *model, const float *pcm, int samples,
                       const char *language, int threads, std::atomic_bool &cancelled);
