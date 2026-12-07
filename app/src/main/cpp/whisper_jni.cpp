// JNI bridge between Kotlin (com.bruce.ennatkal.stt.WhisperNative) and whisper.cpp.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cstring>
#include <string>
#include "whisper.h"

#define TAG "EnNatkalWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

static std::atomic<bool> g_abort(false);

struct ProgressCtx {
    JNIEnv *env;
    jobject listener;
    jmethodID method;
};

static void on_progress(struct whisper_context *, struct whisper_state *, int progress, void *user) {
    auto *p = static_cast<ProgressCtx *>(user);
    if (p && p->listener && p->method) {
        p->env->CallVoidMethod(p->listener, p->method, (jint) progress);
        if (p->env->ExceptionCheck()) p->env->ExceptionClear();
    }
}

static bool should_abort(void *) {
    return g_abort.load();
}

static whisper_context *ctx_of(jlong ptr) { return reinterpret_cast<whisper_context *>(ptr); }

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeInit(JNIEnv *env, jclass, jstring jpath) {
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(jpath, path);
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeFree(JNIEnv *, jclass, jlong ptr) {
    if (ptr != 0) whisper_free(ctx_of(ptr));
}

JNIEXPORT void JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeAbort(JNIEnv *, jclass) {
    g_abort.store(true);
}

JNIEXPORT jstring JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeSystemInfo(JNIEnv *env, jclass) {
    return env->NewStringUTF(whisper_print_system_info());
}

/** Returns 0 on success, non-zero on failure, -999 if aborted. */
JNIEXPORT jint JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeTranscribe(
        JNIEnv *env, jclass, jlong ptr, jfloatArray jsamples, jstring jlang,
        jstring jprompt, jint threads, jobject listener) {
    whisper_context *ctx = ctx_of(ptr);
    if (!ctx) return -1;
    g_abort.store(false);

    const char *lang = env->GetStringUTFChars(jlang, nullptr);
    const char *prompt = jprompt ? env->GetStringUTFChars(jprompt, nullptr) : nullptr;

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = false;
    params.language = lang;           // "en", "ta" or "auto"
    params.detect_language = false;
    params.n_threads = threads;
    params.no_context = true;
    params.suppress_blank = true;
    if (prompt && std::strlen(prompt) > 0) params.initial_prompt = prompt;

    ProgressCtx pctx{env, listener, nullptr};
    if (listener) {
        jclass cls = env->GetObjectClass(listener);
        pctx.method = env->GetMethodID(cls, "onProgress", "(I)V");
        env->DeleteLocalRef(cls);
    }
    params.progress_callback = on_progress;
    params.progress_callback_user_data = &pctx;
    params.abort_callback = should_abort;
    params.abort_callback_user_data = nullptr;

    jsize n = env->GetArrayLength(jsamples);
    jfloat *samples = env->GetFloatArrayElements(jsamples, nullptr);
    int rc = whisper_full(ctx, params, samples, n);
    env->ReleaseFloatArrayElements(jsamples, samples, JNI_ABORT);

    env->ReleaseStringUTFChars(jlang, lang);
    if (prompt) env->ReleaseStringUTFChars(jprompt, prompt);

    if (g_abort.load()) return -999;
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeSegmentCount(JNIEnv *, jclass, jlong ptr) {
    return whisper_full_n_segments(ctx_of(ptr));
}

/** Raw UTF-8 bytes: a segment may end mid-character, so Kotlin decodes leniently. */
JNIEXPORT jbyteArray JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeSegmentText(JNIEnv *env, jclass, jlong ptr, jint i) {
    const char *text = whisper_full_get_segment_text(ctx_of(ptr), i);
    jsize len = text ? (jsize) std::strlen(text) : 0;
    jbyteArray out = env->NewByteArray(len);
    if (len > 0) env->SetByteArrayRegion(out, 0, len, reinterpret_cast<const jbyte *>(text));
    return out;
}

/** Start/end in milliseconds. */
JNIEXPORT jlong JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeSegmentT0(JNIEnv *, jclass, jlong ptr, jint i) {
    return (jlong) whisper_full_get_segment_t0(ctx_of(ptr), i) * 10;
}

JNIEXPORT jlong JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeSegmentT1(JNIEnv *, jclass, jlong ptr, jint i) {
    return (jlong) whisper_full_get_segment_t1(ctx_of(ptr), i) * 10;
}

JNIEXPORT jstring JNICALL
Java_com_bruce_ennatkal_stt_WhisperNative_nativeDetectedLanguage(JNIEnv *env, jclass, jlong ptr) {
    int id = whisper_full_lang_id(ctx_of(ptr));
    const char *s = id >= 0 ? whisper_lang_str(id) : "";
    return env->NewStringUTF(s ? s : "");
}

}  // extern "C"
