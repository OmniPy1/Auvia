#include <algorithm>
#include <jni.h>
#include <unistd.h>
#include <cstdio>
#include <memory>
#include <string>
#include <vector>
#include "llama.h"

// Runs in an isolated service with a read-only descriptor and no app credentials.
extern "C" JNIEXPORT jint JNICALL
Java_dev_auvia_LocalRunner_generate(JNIEnv *env, jobject self, jint fd,
                                    jbyteArray input, jint limit, jint threads) {
    try {
        const auto cls = env->GetObjectClass(self);
        const auto publish = env->GetMethodID(cls, "piece", "([B)Z");
        const auto running = env->GetMethodID(cls, "running", "()Z");
        if (!publish || !running) return -1;
        static const bool initialized = [] {
            llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
            llama_backend_init();
            return true;
        }();
        (void) initialized;
        std::unique_ptr<FILE, decltype(&fclose)> file(fdopen(dup(fd), "rb"), fclose);
        if (!file) return -1;
        auto params = llama_model_default_params();
        params.n_gpu_layers = 0;
        params.check_tensors = limit == 0;
        std::unique_ptr<llama_model, decltype(&llama_model_free)> model(
            llama_model_load_from_file_ptr(file.get(), params), llama_model_free);
        if (!model || llama_model_has_encoder(model.get())) return -1;
        const auto *vocab = llama_model_get_vocab(model.get());
        if (!vocab || llama_model_n_ctx_train(model.get()) < 32) return -1;
        std::string prompt(env->GetArrayLength(input), '\0');
        env->GetByteArrayRegion(input, 0, prompt.size(), reinterpret_cast<jbyte *>(prompt.data()));
        const char *format = llama_model_chat_template(model.get(), nullptr);
        if (format && *format) {
            llama_chat_message msg{"user", prompt.c_str()};
            std::vector<char> text(prompt.size() + 8192);
            const int n = llama_chat_apply_template(format, &msg, 1, true, text.data(), text.size());
            if (n <= 0 || n > static_cast<int>(text.size())) return -3;
            prompt.assign(text.data(), n);
        }
        int size = std::min(4096, llama_model_n_ctx_train(model.get()));
        std::vector<llama_token> tokens(size);
        int count = llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(), size, true, true);
        if (count <= 0 || count > size - 16) return -2;
        auto cfg = llama_context_default_params();
        cfg.n_ctx = size;
        cfg.n_batch = 128;
        cfg.n_ubatch = 128;
        long cores = std::max(1L, sysconf(_SC_NPROCESSORS_ONLN));
        int use = threads < 1 ? 2 : std::min(static_cast<int>(threads), static_cast<int>(cores));
        if (use > 8) use = 8;
        cfg.n_threads = cfg.n_threads_batch = use;
        std::unique_ptr<llama_context, decltype(&llama_free)> ctx(
            llama_init_from_model(model.get(), cfg), llama_free);
        if (!ctx) return -1;
        for (int pos = 0; pos < count; pos += 128) {
            if (!env->CallBooleanMethod(self, running)) return -1;
            if (llama_decode(ctx.get(), llama_batch_get_one(tokens.data()+pos,
                    std::min(128, count-pos))) != 0) return -1;
        }
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
            llama_sampler_init_greedy(), llama_sampler_free);
        if (!sampler) return -1;
        for (int i = 0; i < limit && i + count < size; ++i) {
            if (!env->CallBooleanMethod(self, running)) return -1;
            auto token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
            if (llama_vocab_is_eog(vocab, token)) return 0;
            char piece[8192];
            int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
            if (n < 0) return -1;
            auto bytes = env->NewByteArray(n);
            if (!bytes) return -1;
            env->SetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(piece));
            bool keep = env->CallBooleanMethod(self, publish, bytes);
            env->DeleteLocalRef(bytes);
            if (!keep || env->ExceptionCheck()) return -1;
            if (llama_decode(ctx.get(), llama_batch_get_one(&token, 1)) != 0) return -1;
        }
        return limit == 0 ? 0 : 1;
    } catch (...) {
        return -1;
    }
}
