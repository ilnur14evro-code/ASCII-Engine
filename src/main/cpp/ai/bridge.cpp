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
jint options[10]={0,40,90,5,100,2048,512,2,128,0};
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
        int tokens = std::min(train,int(options[5]));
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
        cfg.n_threads=cfg.n_threads_batch=options[7];
        cfg.n_batch=cfg.n_ubatch=std::min(tokens,int(options[8]));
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

#include <vector>
#include <string>
extern "C" JNIEXPORT jint JNICALL JNI_METHOD(generate)(JNIEnv* e,jclass,jlong id,jlong req,
        jbyteArray input,jint limit,jobject sink,jstring grammar) noexcept {
    try {
        std::lock_guard lock(lifecycle);
        if(!id||id!=active||!model||!context||!input||!sink||limit<1||limit>2048)return invalid;
        auto live=[&]{return req>0&&running.load()==req;};
        if(!live())return cancelled;
        int n=e->GetArrayLength(input);
        if(n<1||n>32768)return invalid;
        std::string user(n,' ');
        e->GetByteArrayRegion(input,0,n,reinterpret_cast<jbyte*>(user.data()));
        if(e->ExceptionCheck()||user.find('\0')!=std::string::npos||user.find("<|")!=std::string::npos)return invalid;
        auto m=model.get();auto ctx=context.get();
        auto vocab=llama_model_get_vocab(m);
        const char* tmpl=llama_model_chat_template(m,nullptr);
        char arch[64]={};
        llama_model_meta_val_str(m,"general.architecture",arch,sizeof arch);
        std::string prompt;
        if(std::strncmp(arch,"qwen35",6)==0){
            prompt="<|im_start|>user\n"+user+"<|im_end|>\n<|im_start|>assistant\n"+(options[9]&&!grammar?"<think>\n":"<think>\n\n</think>\n\n");
        }else if(tmpl){
            llama_chat_message msg{"user",user.c_str()};
            std::vector<char> buf(131072);
            int k=llama_chat_apply_template(tmpl,&msg,1,true,buf.data(),buf.size());
            if(k<=0||k>int(buf.size()))return -6;
            prompt.assign(buf.data(),k);
        }else prompt=user;
        std::vector<llama_token> ids(llama_n_ctx(ctx));
        int size=llama_tokenize(vocab,prompt.data(),prompt.size(),ids.data(),ids.size(),true,true);
        if(size<=0||size>=int(ids.size()))return -23;
        limit=std::min(int(limit),int(ids.size())-size);
        auto cb=e->GetMethodID(e->GetObjectClass(sink),"piece","([B)V");
        if(!cb)return failed;
        llama_memory_clear(llama_get_memory(ctx),true);
        for(int pos=0;pos<size;){
            if(!live())return cancelled;
            int k=std::min(int(llama_n_batch(ctx)),size-pos);
            if(llama_decode(ctx,llama_batch_get_one(ids.data()+pos,k)))return failed;
            pos+=k;
        }
        std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
        if(!sampler)return failed;
        auto add=[&](llama_sampler* stage){
            if(!stage)return false;
            llama_sampler_chain_add(sampler.get(),stage);return true;
        };
        if(grammar){
            if(e->GetStringUTFLength(grammar)>8192)return invalid;
            const char* raw=e->GetStringUTFChars(grammar,nullptr);
            if(!raw)return failed;
            auto stage=llama_sampler_init_grammar(vocab,raw,"root");
            e->ReleaseStringUTFChars(grammar,raw);
            if(!add(stage))return failed;
        }
        if(options[4]!=100&&!add(llama_sampler_init_penalties(llama_vocab_n_tokens(vocab),64,options[4]/100.f,0.f,0.f)))return failed;
        if(options[0]==0){
            if(!add(llama_sampler_init_greedy()))return failed;
        }else{
            if(options[1]&&!add(llama_sampler_init_top_k(options[1])))return failed;
            if(!add(llama_sampler_init_top_p(options[2]/100.f,1))||
               !add(llama_sampler_init_min_p(options[3]/100.f,1))||
               !add(llama_sampler_init_temp(options[0]/100.f))||
               !add(llama_sampler_init_dist(LLAMA_DEFAULT_SEED)))return failed;
        }
        std::vector<char> buf(65536);
        for(int j=0;j<limit;j++){
            if(!live())return cancelled;
            auto token=llama_sampler_sample(sampler.get(),ctx,-1);
            if(llama_vocab_is_eog(vocab,token))return 1;
            int k=llama_token_to_piece(vocab,token,buf.data(),buf.size(),0,false);
            if(k<0)return failed;
            auto bytes=e->NewByteArray(k);
            if(!bytes)return failed;
            e->SetByteArrayRegion(bytes,0,k,reinterpret_cast<jbyte*>(buf.data()));
            if(e->ExceptionCheck())return failed;
            e->CallVoidMethod(sink,cb,bytes);
            if(e->ExceptionCheck())return failed;
            e->DeleteLocalRef(bytes);
            if(!live())return cancelled;
            if(j+1<limit&&llama_decode(ctx,llama_batch_get_one(&token,1)))return failed;
        }
        return 0;
    }catch(...){return failed;}
}

extern "C" JNIEXPORT jint JNICALL Java_dev_ascii_engine_ai_inference_NativeBridge_configure(JNIEnv* env,jclass,jlong id,jlong req,jintArray values){
    try{
        std::lock_guard lock(lifecycle);
        if(!id||id!=active||!req||running.load()!=req||context||!values||env->GetArrayLength(values)!=10)return -1;
        jint v[10];env->GetIntArrayRegion(values,0,10,v);
        if(env->ExceptionCheck())return -1;
        constexpr int low[]={0,0,1,0,50,512,1,1,8,0},high[]={200,200,100,100,200,2048,2047,8,256,1};
        for(int i=0;i<10;i++)if(v[i]<low[i]||v[i]>high[i])return -1;
        if(v[6]>=v[5])return -1;
        for(int i=0;i<10;i++)options[i]=v[i];
        return 0;
    }catch(...){return -3;}
}
