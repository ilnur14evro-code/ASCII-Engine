#include <jni.h>
#include <llama.h>
#include <ggml.h>
#include <atomic>
#include <mutex>
#include <limits>

// One backend per inference process. Cancellation never waits on the worker lock.
namespace {
std::mutex lifecycle;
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
