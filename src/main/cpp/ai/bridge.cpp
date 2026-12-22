#include <jni.h>
#include <memory>
#include <cstring>
#include <fstream>
#include <cstdint>
#include <llama.h>
#include <ggml.h>
#include <atomic>
#include <mutex>
#include <limits>

// One backend per inference process. Cancellation never waits on the worker lock.
namespace {
std::mutex lifecycle;
using Model = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using Context = std::unique_ptr<llama_context, decltype(&llama_free)>;
Model model(nullptr, llama_model_free);
Context context(nullptr, llama_free);
void unloadModel() {
    context.reset();
    model.reset();
}
jlong serial = 0, active = 0;
std::atomic<jlong> running{0};
constexpr jlong invalid = -1, conflict = -2, failed = -3, cancelled = -4;
}
#define JNI_METHOD(name) Java_dev_ascii_engine_ai_inference_NativeBridge_##name
extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(open)(JNIEnv*, jclass) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (active || serial == std::numeric_limits<jlong>::max()) return conflict;
        llama_backend_init();
        active = ++serial;
        return active;
    } catch (...) { return failed; }
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(close)(JNIEnv*, jclass, jlong id) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (id <= 0 || id > serial) return invalid;
        if (id != active) return 0;
        running.store(0);
        active = 0;
        unloadModel();
        llama_backend_free();
        return 0;
    } catch (...) { return failed; }
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(cancel)(JNIEnv*, jclass, jlong request) noexcept {
    if (request > 0) running.compare_exchange_strong(request, 0);
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(begin)(JNIEnv*, jclass, jlong id, jlong request) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (!id || id != active || request <= 0) return invalid;
        jlong empty = 0;
        return running.compare_exchange_strong(empty, request) ? 0 : conflict;
    } catch (...) { return failed; }
}

// Verify actual ggml CPU conversions over exactly representable integers.
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(check)(JNIEnv*, jclass, jlong id, jlong request, jint passes) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (!id || id != active || request <= 0 || passes < 1 || passes > 16384) return invalid;
        for (int pass = 0; pass < passes; ++pass) {
            if (running.load() != request) return cancelled;
            for (int i = -1024; i <= 1024; ++i) {
                if (ggml_fp16_to_fp32(ggml_fp32_to_fp16(float(i))) != float(i)) return failed;
            }
        }
        return running.load() == request ? 0 : cancelled;
    } catch (...) { return failed; }
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(unload)(JNIEnv*, jclass, jlong id) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (!id || id != active) return invalid;
        unloadModel();
        return 0;
    } catch (...) { return failed; }
}

static jint readModel(JNIEnv* env, jlong id, jlong request,
                                                    jstring path, jlong budget, jlongArray info, bool onlyProbe) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if (!id || id != active || request <= 0 || !path || !info || env->GetArrayLength(info)<6) return invalid;
        if (model) return conflict;
        if (running.load()!=request) return cancelled;
        char file[4096] = {};
        if (env->GetStringUTFLength(path) >= sizeof(file)) return invalid;
        env->GetStringUTFRegion(path,0,env->GetStringLength(path),file);
        if (env->ExceptionCheck()) return failed;
        std::ifstream input(file,std::ios::binary|std::ios::ate);
        const int64_t bytes = input.tellg();
        constexpr int64_t mib = 1048576;
        if (bytes < 24 || bytes > 32LL*1024*mib) return failed;
        input.seekg(0);
        uint32_t header[2]{};
        if (!input.read(reinterpret_cast<char*>(header),8) || header[0]!=0x46554747 ||
            header[1]<2 || header[1]>3) return failed;
        if (budget < bytes+512*mib) return -5;
        auto params = llama_model_default_params();
        params.n_gpu_layers = 0;
        const bool mmapSupported = llama_supports_mmap();
        // llama-model.cpp forbids mapped host buffers during no_alloc probing.
        params.load_mode = LLAMA_LOAD_MODE_NONE;
        params.no_alloc = true;
        params.progress_callback_user_data = &request;
        params.progress_callback = [](float,void* arg) {
            return running.load()==*static_cast<jlong*>(arg);
        };
        Model probe(llama_model_load_from_file(file,params),llama_model_free);
        if (running.load()!=request) return cancelled;
        if (!probe) return -6;
        char arch[64]{};
        int len = llama_model_meta_val_str(probe.get(),"general.architecture",arch,sizeof(arch));
        int layers = llama_model_n_layer(probe.get()), emb = llama_model_n_embd(probe.get());
        int train = llama_model_n_ctx_train(probe.get());
        if (len<=0 || len>=int(sizeof(arch)) || layers<1 || layers>256 || emb<1 || emb>32768 ||
            train<1 || llama_model_size(probe.get())>uint64_t(bytes)) return -6;
        int tokens = train<2048 ? train : 2048;
        // Full-width FP16 K+V allowance plus recurrent/compute and allocator slack.
        int64_t needed = bytes + bytes/8 + 512*mib + 4LL*layers*emb*tokens;
        jlong values[6] = {needed, layers, emb, tokens, mmapSupported, train};
        env->SetLongArrayRegion(info,0,6,values);
        if (env->ExceptionCheck()) return failed;
        probe.reset();
        if (onlyProbe) return running.load()==request ? 0 : cancelled;
        if (needed>budget) return -5;
        if (running.load()!=request) return cancelled;
        params.no_alloc = false;
        params.load_mode = mmapSupported ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
        params.check_tensors = true;
        Model next(llama_model_load_from_file(file,params),llama_model_free);
        if (running.load()!=request) return cancelled;
        if (!next) return failed;
        auto cfg = llama_context_default_params();
        cfg.n_ctx=tokens;
        cfg.n_threads=cfg.n_threads_batch=2;
        cfg.n_batch=cfg.n_ubatch=tokens<128 ? tokens : 128;
        Context ctx(llama_init_from_model(next.get(),cfg),llama_free);
        if (running.load()!=request) return cancelled;
        if (!ctx) return failed;
        model=std::move(next);
        context=std::move(ctx);
        return 0;
    } catch (const std::bad_alloc&) { return -5; }
      catch (...) { return failed; }
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(load)(JNIEnv* env, jclass, jlong id, jlong request,
        jstring path, jlong budget, jlongArray info) noexcept {
    return readModel(env,id,request,path,budget,info,false);
}
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(probe)(JNIEnv* env, jclass, jlong id, jlong request,
        jstring path) noexcept {
    auto info = env->NewLongArray(6);
    return info ? readModel(env,id,request,path,INT64_MAX,info,true) : failed;
}
