#include <jni.h>
#include <android/log.h>
#include <mpv/client.h>

#include <mutex>

namespace {
std::mutex mpv_mutex;
mpv_handle* mpv = nullptr;
jobject attached_surface = nullptr;

bool initialized() {
    return mpv != nullptr;
}

void destroy(JNIEnv* env) {
    if (attached_surface != nullptr) {
        env->DeleteGlobalRef(attached_surface);
        attached_surface = nullptr;
    }
    if (mpv != nullptr) {
        mpv_terminate_destroy(mpv);
        mpv = nullptr;
    }
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_vela_player_playback_NativeMpv_nativeInitialize(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (initialized()) return JNI_TRUE;

    mpv = mpv_create();
    if (mpv == nullptr) return JNI_FALSE;
    mpv_set_option_string(mpv, "vo", "mediacodec_embed");
    mpv_set_option_string(mpv, "hwdec", "auto-safe");
    mpv_set_option_string(mpv, "keep-open", "yes");
    if (attached_surface != nullptr) {
        int64_t wid = reinterpret_cast<intptr_t>(attached_surface);
        if (mpv_set_option(mpv, "wid", MPV_FORMAT_INT64, &wid) < 0) {
            destroy(env);
            return JNI_FALSE;
        }
    }
    if (mpv_initialize(mpv) < 0) {
        destroy(env);
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_vela_player_playback_NativeMpv_nativeLoad(JNIEnv* env, jobject, jstring uri) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || uri == nullptr) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(uri, nullptr);
    if (value == nullptr) return JNI_FALSE;
    const char* command[] = {"loadfile", value, nullptr};
    const int result = mpv_command(mpv, command);
    env->ReleaseStringUTFChars(uri, value);
    return result >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_vela_player_playback_NativeMpv_nativeSetPaused(JNIEnv*, jobject, jboolean paused) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    int flag = paused == JNI_TRUE ? 1 : 0;
    return mpv_set_property(mpv, "pause", MPV_FORMAT_FLAG, &flag) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_vela_player_playback_NativeMpv_nativeAttachSurface(JNIEnv* env, jobject, jobject surface) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (initialized() || surface == nullptr) return JNI_FALSE;
    if (attached_surface != nullptr) env->DeleteGlobalRef(attached_surface);
    attached_surface = env->NewGlobalRef(surface);
    return attached_surface != nullptr ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_vela_player_playback_NativeMpv_nativeDetachSurface(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (initialized()) return;
    if (attached_surface != nullptr) {
        env->DeleteGlobalRef(attached_surface);
        attached_surface = nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_app_vela_player_playback_NativeMpv_nativeDestroy(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    destroy(env);
}
