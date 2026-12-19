#include <jni.h>
#include <algorithm>
#include <memory>
#include <string>
#include <stdexcept>
#include <thread>
#include <vector>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

namespace {
constexpr int capacity = 1280;
constexpr int batch_size = 128;
const int threads = std::clamp(static_cast<int>(std::thread::hardware_concurrency()), 2, 4);

void no_log(ggml_log_level, const char *, void *) {}
void require(bool ok) { if (!ok) throw std::runtime_error("inference"); }
struct Interrupted {};

template<class T, void (*Free)(T*)>
using Owned = std::unique_ptr<T, decltype(Free)>;

std::string bytes(JNIEnv *env, jbyteArray a) {
    const jsize n = env->GetArrayLength(a);
    std::string out(n, 0);
    env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(out.data()));
    require(!env->ExceptionCheck());
    return out;
}

// Invoked only under NativeLlm.class's monitor. Cache weights, never patient
// prompts, transformer KV buffers or recurrent state between requests.
struct Engine {
    std::string path;
    Owned<llama_model, llama_model_free> model{nullptr, llama_model_free};
    Engine() {
        llama_log_set(no_log, nullptr);
        mtmd_helper_log_set(no_log, nullptr);
        llama_backend_init();
    }
    llama_model * load(const std::string &file) {
        if (model && path == file) return model.get();
        model.reset();
        auto p = llama_model_default_params();
        p.n_gpu_layers = 0;
        p.load_mode = LLAMA_LOAD_MODE_MMAP;
        p.use_extra_bufts = false;
        model.reset(llama_model_load_from_file(file.c_str(), p));
        require(bool(model));
        path = file;
        return model.get();
    }
};

Engine &engine() { static Engine instance; return instance; }

class Request {
    JNIEnv *env;
    jclass owner;
    jmethodID interrupted;
    llama_model *model;
    const llama_vocab *vocab;
    Owned<llama_context, llama_free> ctx{nullptr, llama_free};
    Owned<llama_batch_ext, llama_batch_ext_free> batch{nullptr, llama_batch_ext_free};
    llama_pos position = 0;
    int limit;

    void check() {
        if (env->CallStaticBooleanMethod(owner, interrupted)) throw Interrupted{};
    }

    void fit(size_t count) {
        if (!count || count > size_t(capacity - limit)) throw std::invalid_argument("context");
    }

    // Explicit positions also cover the first generated token after an M-RoPE image.
    void feed(const llama_token *tokens, int count) {
        for (int i = 0; i < count;) {
            check();
            llama_batch_ext_clear(batch.get());
            const int end = std::min(count, i + batch_size);
            while (i < end) {
                const int index = llama_batch_ext_add_token(batch.get(), 0, tokens[i++]);
                require(index >= 0);
                require(llama_batch_ext_set_pos(batch.get(), index, &position));
                ++position;
                if (i == count) require(llama_batch_ext_set_output_logits(batch.get(), index, true));
            }
            require(!llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()));
        }
    }

public:
    Request(JNIEnv *e, jclass k, const std::string &file, int max_tokens):
            env(e), owner(k), interrupted(env->GetStaticMethodID(owner,"interrupted","()Z")), limit(max_tokens) {
        require(interrupted != nullptr && limit > 0 && limit <= 256);
        check();
        model = engine().load(file);
        vocab = llama_model_get_vocab(model);
        require(vocab != nullptr);
        auto p = llama_context_default_params();
        p.n_ctx = capacity;
        p.n_batch = p.n_ubatch = batch_size;
        p.n_seq_max = p.n_outputs_max = 1;
        p.n_threads = p.n_threads_batch = threads;
        p.no_perf = true;
        ctx.reset(llama_init_from_model(model, p));
        require(bool(ctx));
        batch.reset(llama_batch_ext_init(ctx.get()));
        require(bool(batch));
    }

    void text(const std::string &prompt) {
        std::vector<llama_token> tokens(capacity);
        const int n = llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(),
                                     tokens.size(), false, true);
        if (n <= 0) throw std::invalid_argument("context");
        fit(n);
        feed(tokens.data(), n);
    }

    void image(const std::string &prompt, const std::string &file,
               const std::string &rgb, int w, int h) {
        require(w >= 32 && h >= 32 && w <= 512 && h <= 512 && size_t(w*h*3) == rgb.size());
        check();
        auto params = mtmd_context_params_default();
        params.use_gpu = params.warmup = params.print_timings = false;
        params.n_threads = threads;
        params.image_min_tokens = 32;
        params.image_max_tokens = 128;
        Owned<mtmd_context, mtmd_free> vision(mtmd_init_from_file(file.c_str(), model, params),mtmd_free);
        require(vision && mtmd_support_vision(vision.get()));
        Owned<mtmd_bitmap, mtmd_bitmap_free> pixels(mtmd_bitmap_init(w,h,
                reinterpret_cast<const unsigned char*>(rgb.data())), mtmd_bitmap_free);
        Owned<mtmd_input_chunks, mtmd_input_chunks_free> chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
        require(pixels && chunks);
        const mtmd_bitmap *source = pixels.get();
        const mtmd_input_text input{prompt.c_str(),prompt.size(),false,true};
        require(!mtmd_tokenize(vision.get(), chunks.get(), &input, &source, 1));
        fit(mtmd_helper_get_n_tokens(chunks.get()));
        check();
        require(!mtmd_helper_eval_chunks(vision.get(),ctx.get(),chunks.get(),0,0,
                                         batch_size,true,&position));
        // Release projector and all pixel buffers before autoregressive generation.
    }

    std::string reply() {
        std::string output;
        std::vector<char> piece(256);
        const int n = llama_vocab_n_tokens(vocab);
        require(n > 0);
        for (int i = 0; i < limit; ++i) {
            check();
            const float *logits = llama_get_logits_ith(ctx.get(), -1);
            require(logits != nullptr);
            llama_token id = std::max_element(logits, logits+n) - logits;
            if (llama_vocab_is_eog(vocab,id)) break;
            int size = llama_token_to_piece(vocab,id,piece.data(),piece.size(),0,true);
            if (size < 0 && size >= -65536) {
                piece.resize(-size);
                size = llama_token_to_piece(vocab,id,piece.data(),piece.size(),0,true);
            }
            require(size >= 0);
            output.append(piece.data(),size);
            if (i+1 < limit) feed(&id,1);
        }
        // Byte-level BPE may end in the middle of a UTF-8 code point on the token limit.
        if (!output.empty()) {
            size_t start = output.size()-1;
            while (start && (output[start]&0xc0)==0x80) --start;
            const unsigned char c = output[start];
            const size_t width = c >= 0xf0 ? 4 : c >= 0xe0 ? 3 : c >= 0xc0 ? 2 : 1;
            if (start + width > output.size()) output.resize(start);
        }
        return output;
    }
};

void fail(JNIEnv *env, const char *type, const char *msg) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass(type), msg);
}
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_cn_dermai_app_NativeLlm_infer(
        JNIEnv *env, jclass owner, jbyteArray model, jbyteArray projector, jbyteArray prompt,
        jbyteArray pixels, jint width, jint height, jint limit) {
    try {
        Request request(env,owner,bytes(env,model),limit);
        if (projector) request.image(bytes(env,prompt),bytes(env,projector),bytes(env,pixels),width,height);
        else request.text(bytes(env,prompt));
        std::string reply = request.reply();
        jbyteArray result = env->NewByteArray(reply.size());
        if (result) env->SetByteArrayRegion(result,0,reply.size(),reinterpret_cast<const jbyte*>(reply.data()));
        return result;
    } catch (const Interrupted &) {
        fail(env,"java/lang/InterruptedException","Cancelled");
    } catch (const std::invalid_argument &) {
        fail(env,"java/lang/IllegalArgumentException","Prompt exceeds model context");
    } catch (...) {
        fail(env,"java/io/IOException","Local inference unavailable");
    }
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL Java_cn_dermai_app_NativeLlm_release(JNIEnv *, jclass) {
    engine().model.reset();
}
