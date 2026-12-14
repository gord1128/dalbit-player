#include <jni.h>
#include <android/log.h>
#include <mpv/client.h>
extern "C" {
#include <libavcodec/jni.h>
}

#include <atomic>
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <cstdint>
#include <deque>
#include <mutex>
#include <string>
#include <thread>
#include <time.h>

namespace {
#ifndef NDEBUG
void log_render_passes();
#endif
std::mutex mpv_mutex;
mpv_handle* mpv = nullptr;
jobject attached_surface = nullptr;
jobject application_context = nullptr;
std::atomic<bool> event_loop_running = false;
std::thread event_thread;
bool resume_after_surface_attach = false;
std::string surface_size;
std::string watch_later_directory;
// Holds fonts.conf and fonts/ (sub-fonts-dir default ~~/fonts) for libass.
std::string config_directory;
// Codes are shared with PlaybackStatus.kt, independently of enum ordinals.
enum PlaybackStatus { EMPTY = 0, LOADING = 1, PLAYING = 2, PAUSED = 3, ENDED = 4, FAILED = 5 };
std::mutex state_mutex;
int playback_phase = EMPTY;
int64_t expected_entry_id = -1;
int64_t active_entry_id = -1;
// Observed properties for the buffering UI; the event thread writes them and
// timeline polls read them without touching the mpv core.
std::atomic<double> demuxer_cache_time{-1.0};
std::atomic<bool> paused_for_cache{false};
std::atomic<bool> seeking{false};
// In-app debug log: mpv messages kept in memory only, never written to logcat in release builds.
// The flag survives engine recreation; Kotlin redacts URLs before the text leaves the app.
std::atomic<bool> debug_log_enabled{false};
std::mutex debug_log_mutex;
std::deque<std::string> debug_log_lines;
constexpr size_t kDebugLogMaxLines = 1000;
#ifndef NDEBUG
// Samples drop counters every few timeline polls; reset per file.
unsigned stats_poll_count = 0;
#endif

#ifndef NDEBUG
uint64_t boot_time_ns() {
    timespec now{};
    if (clock_gettime(CLOCK_BOOTTIME, &now) != 0) return 0;
    return static_cast<uint64_t>(now.tv_sec) * 1000000000ULL +
        static_cast<uint64_t>(now.tv_nsec);
}
#endif

void log_startup_probe(const char* event) {
#ifndef NDEBUG
    __android_log_print(ANDROID_LOG_INFO, "DalbitMpv", "probe boot-ns=%llu event=%s",
        static_cast<unsigned long long>(boot_time_ns()), event);
#else
    (void)event;
#endif
}

void append_debug_log(const char* prefix, const char* level, const char* text) {
    if (!debug_log_enabled) return;
    std::string line = std::string("[") + (prefix ? prefix : "") + "] " + (level ? level : "") + ": " + (text ? text : "");
    while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) line.pop_back();
    std::lock_guard<std::mutex> lock(debug_log_mutex);
    debug_log_lines.push_back(std::move(line));
    if (debug_log_lines.size() > kDebugLogMaxLines) debug_log_lines.pop_front();
}

/** Release builds ask mpv for messages only while the in-app log is on. */
void request_log_level(mpv_handle* handle) {
#ifndef NDEBUG
    mpv_request_log_messages(handle, "v");
#else
    mpv_request_log_messages(handle, debug_log_enabled ? "info" : "no");
#endif
}

void reset_buffer_state() {
    demuxer_cache_time = -1.0;
    paused_for_cache = false;
    seeking = false;
}

// A missing value or a format mismatch means "unknown" and clears the state.
void record_property_change(const mpv_event_property* property) {
    if (property == nullptr || property->name == nullptr) return;
    if (std::strcmp(property->name, "demuxer-cache-time") == 0) {
        const auto* value = property->format == MPV_FORMAT_DOUBLE
            ? static_cast<const double*>(property->data) : nullptr;
        demuxer_cache_time = value != nullptr && std::isfinite(*value) ? *value : -1.0;
    } else if (std::strcmp(property->name, "paused-for-cache") == 0) {
        const auto* value = property->format == MPV_FORMAT_FLAG
            ? static_cast<const int*>(property->data) : nullptr;
        paused_for_cache = value != nullptr && *value != 0;
    } else if (std::strcmp(property->name, "seeking") == 0) {
        const auto* value = property->format == MPV_FORMAT_FLAG
            ? static_cast<const int*>(property->data) : nullptr;
        seeking = value != nullptr && *value != 0;
    }
}

void record_event(const mpv_event* event) {
    std::lock_guard<std::mutex> lock(state_mutex);
    switch (event->event_id) {
        case MPV_EVENT_START_FILE:
            active_entry_id = static_cast<mpv_event_start_file*>(event->data)->playlist_entry_id;
            // A new file starts with no cache state; the old file's observed
            // values must not describe it.
            if (active_entry_id == expected_entry_id && expected_entry_id >= 0)
                reset_buffer_state();
            break;
        case MPV_EVENT_FILE_LOADED:
            if (active_entry_id == expected_entry_id && expected_entry_id >= 0)
                playback_phase = PLAYING;
            break;
        case MPV_EVENT_END_FILE: {
            const auto* end = static_cast<mpv_event_end_file*>(event->data);
            if (end->playlist_entry_id == expected_entry_id && expected_entry_id >= 0) {
                // A replaced file also ends with STOP, but its entry ID no longer
                // matches the newly loaded one, so only an explicit stop of the
                // current entry reaches EMPTY here.
                playback_phase = end->reason == MPV_END_FILE_REASON_EOF ? ENDED
                    : end->reason == MPV_END_FILE_REASON_STOP ? EMPTY
                    : FAILED;
                reset_buffer_state();
            }
            break;
        }
        case MPV_EVENT_QUEUE_OVERFLOW:
            playback_phase = FAILED;
            break;
        case MPV_EVENT_PROPERTY_CHANGE:
            // Property changes queued for a previous file arrive before its
            // successor's START_FILE; ignore them so they cannot leak into it.
            if (active_entry_id == expected_entry_id && expected_entry_id >= 0)
                record_property_change(static_cast<const mpv_event_property*>(event->data));
            break;
        default:
            break;
    }
}

bool initialized() {
    return mpv != nullptr;
}

void log_event(const mpv_event* event) {
    switch (event->event_id) {
        case MPV_EVENT_START_FILE:
            log_startup_probe("event=start-file");
            break;
        case MPV_EVENT_FILE_LOADED:
            log_startup_probe("event=file-loaded");
#ifndef NDEBUG
            __android_log_print(ANDROID_LOG_INFO, "DalbitMpv", "event=file-loaded");
#endif
            break;
        case MPV_EVENT_PLAYBACK_RESTART:
            log_startup_probe("event=playback-restart");
            break;
        case MPV_EVENT_VIDEO_RECONFIG:
            log_startup_probe("event=video-reconfig");
            break;
        case MPV_EVENT_AUDIO_RECONFIG:
            log_startup_probe("event=audio-reconfig");
            break;
        case MPV_EVENT_END_FILE: {
            log_startup_probe("event=end-file");
            const auto* end = static_cast<mpv_event_end_file*>(event->data);
            if (end->reason == MPV_END_FILE_REASON_ERROR)
                append_debug_log("dalbit", "error", (std::string("end-file: ") + mpv_error_string(end->error)).c_str());
#ifndef NDEBUG
            __android_log_print(ANDROID_LOG_INFO, "DalbitMpv", "event=end-file reason=%d error=%d", end->reason, end->error);
#endif
            break;
        }
        case MPV_EVENT_LOG_MESSAGE: {
            const auto* message = static_cast<mpv_event_log_message*>(event->data);
            append_debug_log(message->prefix, message->level, message->text);
#ifndef NDEBUG
            if (message->text && std::strstr(message->text, "underrun"))
                log_startup_probe("event=audio-underrun");
            __android_log_print(ANDROID_LOG_INFO, "DalbitMpv", "%s: %s", message->prefix, message->text);
#endif
            break;
        }
        default:
            break;
    }
}

void start_event_loop(mpv_handle* handle) {
    event_loop_running = true;
    event_thread = std::thread([handle] {
        while (event_loop_running) {
            const mpv_event* event = mpv_wait_event(handle, 0.1);
            if (event->event_id != MPV_EVENT_NONE) {
                record_event(event);
                log_event(event);
            }
        }
    });
}

void stop_event_loop() {
    event_loop_running = false;
    if (event_thread.joinable()) event_thread.join();
}

void destroy(JNIEnv* env) {
    stop_event_loop();
    // The renderer may still use wid until its worker thread has terminated.
    if (mpv != nullptr) {
        mpv_terminate_destroy(mpv);
        mpv = nullptr;
    }
    if (attached_surface != nullptr) {
        env->DeleteGlobalRef(attached_surface);
        attached_surface = nullptr;
    }
    // FFmpeg retains this reference process-wide. Keep one Application (not
    // Activity) reference alive across engine recreation, just like the VM.
    resume_after_surface_attach = false;
    surface_size.clear();
    std::lock_guard<std::mutex> state_lock(state_mutex);
    playback_phase = EMPTY;
    expected_entry_id = -1;
    active_entry_id = -1;
    reset_buffer_state();
#ifndef NDEBUG
    stats_poll_count = 0;
#endif
}

bool detach_surface(JNIEnv* env) {
    if (attached_surface == nullptr) return true;
    log_startup_probe("surface-detach-begin");
    if (initialized()) {
        int paused = 1;
        mpv_get_property(mpv, "pause", MPV_FORMAT_FLAG, &paused);
        resume_after_surface_attach = paused == 0;
        paused = 1;
        int64_t wid = 0;
        // Synchronous setters run on the mpv core. UPDATE_VO tears down and
        // joins the old renderer before the Surface global reference is freed.
        if (mpv_set_property(mpv, "pause", MPV_FORMAT_FLAG, &paused) < 0 ||
            mpv_set_property_string(mpv, "vo", "null") < 0 ||
            mpv_set_property(mpv, "wid", MPV_FORMAT_INT64, &wid) < 0) {
            // Do not leave native code holding a disappearing Android Surface.
            destroy(env);
            return false;
        }
    }
    env->DeleteGlobalRef(attached_surface);
    attached_surface = nullptr;
    surface_size.clear();
    log_startup_probe("surface-detach-done");
    return true;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeConfigure(
    JNIEnv* env, jobject, jobject context, jstring watch_later_path, jstring config_path) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (context == nullptr || watch_later_path == nullptr || config_path == nullptr) return JNI_FALSE;
    if (application_context != nullptr)
        return env->IsSameObject(application_context, context);
    const char* path = env->GetStringUTFChars(watch_later_path, nullptr);
    if (path == nullptr) return JNI_FALSE;
    std::string path_value(path);
    env->ReleaseStringUTFChars(watch_later_path, path);
    const char* config = env->GetStringUTFChars(config_path, nullptr);
    if (config == nullptr) return JNI_FALSE;
    std::string config_value(config);
    env->ReleaseStringUTFChars(config_path, config);
    if (path_value.empty() || config_value.empty()) return JNI_FALSE;
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || vm == nullptr) return JNI_FALSE;
    if (av_jni_set_java_vm(vm, nullptr) < 0) return JNI_FALSE;
    application_context = env->NewGlobalRef(context);
    if (application_context == nullptr) return JNI_FALSE;
    if (av_jni_set_android_app_ctx(application_context, nullptr) < 0) {
        env->DeleteGlobalRef(application_context);
        application_context = nullptr;
        return JNI_FALSE;
    }
    watch_later_directory = path_value;
    config_directory = config_value;
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeInitialize(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (initialized()) return JNI_TRUE;

    log_startup_probe("mpv-create-begin");
    mpv = mpv_create();
    if (mpv == nullptr) return JNI_FALSE;
    if (attached_surface == nullptr) {
        mpv_terminate_destroy(mpv);
        mpv = nullptr;
        return JNI_FALSE;
    }
    mpv_set_option_string(mpv, "vo", "gpu-next");
    mpv_set_option_string(mpv, "hwdec", "mediacodec-copy");
    mpv_set_option_string(mpv, "keep-open", "yes");
    // mpv defaults volume-max to 130; the UI amplifies up to 200.
    mpv_set_option_string(mpv, "volume-max", "200");
    if (watch_later_directory.empty() || config_directory.empty() ||
        // libmpv defaults to config=no, which hides ~~/fonts.conf and ~~/fonts from libass.
        mpv_set_option_string(mpv, "config", "yes") < 0 ||
        mpv_set_option_string(mpv, "config-dir", config_directory.c_str()) < 0 ||
        // The app decides when to write watch-later data, so mpv must not save on quit.
        mpv_set_option_string(mpv, "save-position-on-quit", "no") < 0 ||
        mpv_set_option_string(mpv, "resume-playback", "yes") < 0 ||
        mpv_set_option_string(mpv, "watch-later-directory", watch_later_directory.c_str()) < 0 ||
        mpv_set_option_string(mpv, "watch-later-options", "start,aid,volume,audio-delay") < 0) {
        destroy(env);
        return JNI_FALSE;
    }
    mpv_set_option_string(mpv, "audio-buffer", "0.2");
    // The mpv instance is reused across files; track choices and per-file values must not leak into a file that has no watch-later data.
    mpv_set_option_string(mpv, "reset-on-next-file",
        "sid,secondary-sid,aid,volume,audio-delay,video-zoom,video-pan-x,video-pan-y");
    // Text subtitles sit low; HomeScreen lifts every subtitle above the controls with sub-pos.
    mpv_set_option_string(mpv, "sub-margin-y", "20");
    // A secondary ASS track shows as plain text at the top instead of drawing over the primary.
    mpv_set_option_string(mpv, "secondary-sub-ass-override", "strip");
    if (!surface_size.empty() &&
        mpv_set_option_string(mpv, "android-surface-size", surface_size.c_str()) < 0) {
        destroy(env);
        return JNI_FALSE;
    }
    // Release builds keep quiet unless the user turns on the in-app log: messages can carry stream URLs with tokens.
    request_log_level(mpv);
    if (attached_surface != nullptr) {
        int64_t wid = reinterpret_cast<intptr_t>(attached_surface);
        if (mpv_set_option(mpv, "wid", MPV_FORMAT_INT64, &wid) < 0) {
            destroy(env);
            return JNI_FALSE;
        }
    }
    log_startup_probe("mpv-initialize-begin");
    if (mpv_initialize(mpv) < 0) {
        destroy(env);
        return JNI_FALSE;
    }
    // Buffering state for the UI; the event thread stores it so timeline polls
    // never ask the core for these three properties.
    mpv_observe_property(mpv, 1, "paused-for-cache", MPV_FORMAT_FLAG);
    mpv_observe_property(mpv, 2, "seeking", MPV_FORMAT_FLAG);
    mpv_observe_property(mpv, 3, "demuxer-cache-time", MPV_FORMAT_DOUBLE);
    mpv_request_event(mpv, MPV_EVENT_PLAYBACK_RESTART, 1);
    mpv_request_event(mpv, MPV_EVENT_VIDEO_RECONFIG, 1);
    mpv_request_event(mpv, MPV_EVENT_AUDIO_RECONFIG, 1);
    start_event_loop(mpv);
    log_startup_probe("mpv-initialize-ready");
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeLoad(JNIEnv* env, jobject, jstring uri) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || attached_surface == nullptr || uri == nullptr) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(uri, nullptr);
    if (value == nullptr) return JNI_FALSE;
    const char* command[] = {"loadfile", value, nullptr};
    // Hold only the state lock across command acceptance. The event consumer
    // never takes mpv_mutex or calls the core while holding state_mutex.
    // Queued events cannot publish readiness before we know this request's ID.
    std::lock_guard<std::mutex> state_lock(state_mutex);
    log_startup_probe("loadfile-submit");
    // The previous file's cache state must not describe the new one.
    reset_buffer_state();
#ifndef NDEBUG
    stats_poll_count = 0;
#endif
    mpv_node response{};
    const int result = mpv_command_ret(mpv, command, &response);
    expected_entry_id = -1;
    if (result >= 0 && response.format == MPV_FORMAT_NODE_MAP) {
        for (int i = 0; i < response.u.list->num; ++i) {
            if (std::strcmp(response.u.list->keys[i], "playlist_entry_id") == 0 &&
                response.u.list->values[i].format == MPV_FORMAT_INT64) {
                expected_entry_id = response.u.list->values[i].u.int64;
                break;
            }
        }
    }
    mpv_free_node_contents(&response);
    playback_phase = result >= 0 && expected_entry_id >= 0 ? LOADING : FAILED;
    if (playback_phase == LOADING) log_startup_probe("loadfile-accepted");
    env->ReleaseStringUTFChars(uri, value);
    return playback_phase == LOADING ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeStop(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    const char* command[] = {"stop", nullptr};
    // Clear the file state before the command, as destroy() does, so the
    // asynchronous END_FILE(reason=stop) and queued property changes no longer
    // describe a loaded file. Like nativeLoad, hold state_mutex across command
    // acceptance so no event can publish state between the reset and the stop.
    std::lock_guard<std::mutex> state_lock(state_mutex);
    resume_after_surface_attach = false;
    playback_phase = EMPTY;
    expected_entry_id = -1;
    active_entry_id = -1;
    reset_buffer_state();
#ifndef NDEBUG
    stats_poll_count = 0;
#endif
    return mpv_command(mpv, command) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativePlaybackStatus(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    int phase;
    {
        std::lock_guard<std::mutex> state_lock(state_mutex);
        phase = playback_phase;
    }
    if (!initialized() || phase != PLAYING) return phase;
    int eof = 0;
    if (mpv_get_property(mpv, "eof-reached", MPV_FORMAT_FLAG, &eof) >= 0 && eof)
        return ENDED;
    int paused = 1;
    if (mpv_get_property(mpv, "pause", MPV_FORMAT_FLAG, &paused) < 0) return FAILED;
    return paused ? PAUSED : PLAYING;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSaveWatchLater(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    const char* command[] = {"write-watch-later-config", nullptr};
    return mpv_command(mpv, command) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeDeleteWatchLater(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    const char* command[] = {"delete-watch-later-config", nullptr};
    return mpv_command(mpv, command) >= 0 ? JNI_TRUE : JNI_FALSE;
}

// Writes the current video frame (without subtitles or OSD) to `path` as PNG. Synchronous: returns
// once mpv has written the file or failed. Uncompressed 8-bit PNG keeps the call short, since the
// caller blocks on it right before the file is unloaded; Kotlin shrinks and re-encodes it later.
extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeScreenshot(JNIEnv* env, jobject, jstring path) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    // Without a surface vo is null and mpv can only fail ("Taking screenshot failed").
    if (!initialized() || path == nullptr || attached_surface == nullptr) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(path, nullptr);
    if (value == nullptr) return JNI_FALSE;
    mpv_set_property_string(mpv, "screenshot-format", "png");
    mpv_set_property_string(mpv, "screenshot-png-compression", "0");
    mpv_set_property_string(mpv, "screenshot-high-bit-depth", "no");
    const char* command[] = {"screenshot-to-file", value, "video", nullptr};
    const bool written = mpv_command(mpv, command) >= 0;
    env->ReleaseStringUTFChars(path, value);
    return written ? JNI_TRUE : JNI_FALSE;
}

// Writes the rendered window (shaders applied at output resolution, optionally with subtitles) to
// `path` as PNG. `window` keeps the OSD/subtitles, `scaled` is the upscaled video alone; the plain
// `video` mode above captures the source frame, where output-resolution shaders never run.
extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeScreenshotWindow(
    JNIEnv* env, jobject, jstring path, jboolean include_subtitles) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || path == nullptr) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(path, nullptr);
    if (value == nullptr) return JNI_FALSE;
    mpv_set_property_string(mpv, "screenshot-format", "png");
    mpv_set_property_string(mpv, "screenshot-png-compression", "0");
    mpv_set_property_string(mpv, "screenshot-high-bit-depth", "no");
    const char* command[] = {
        "screenshot-to-file", value, include_subtitles == JNI_TRUE ? "window" : "scaled", nullptr};
    const bool written = mpv_command(mpv, command) >= 0;
    env->ReleaseStringUTFChars(path, value);
    return written ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSetPaused(JNIEnv*, jobject, jboolean paused) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    if (attached_surface == nullptr) {
        resume_after_surface_attach = paused != JNI_TRUE;
        return JNI_TRUE;
    }
    int flag = paused == JNI_TRUE ? 1 : 0;
    return mpv_set_property(mpv, "pause", MPV_FORMAT_FLAG, &flag) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeTimeline(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    // Unknown duration is distinct from a zero-length media file. The trailing
    // three values come from observed properties, never from the core.
    jdouble values[] = {0.0, -1.0, 0.0, -1.0, 0.0, 0.0};
    int phase;
    {
        std::lock_guard<std::mutex> state_lock(state_mutex);
        phase = playback_phase;
    }
    if (initialized() && (phase == PLAYING || phase == ENDED)) {
        double position = 0.0;
        double duration = -1.0;
        int seekable = 0;
        if (mpv_get_property(mpv, "time-pos", MPV_FORMAT_DOUBLE, &position) >= 0 &&
            std::isfinite(position)) values[0] = std::max(0.0, position);
        if (mpv_get_property(mpv, "duration", MPV_FORMAT_DOUBLE, &duration) >= 0 &&
            std::isfinite(duration) && duration > 0.0) values[1] = duration;
        if (mpv_get_property(mpv, "seekable", MPV_FORMAT_FLAG, &seekable) >= 0)
            values[2] = seekable ? 1.0 : 0.0;
#ifndef NDEBUG
        // Sample drop counters every five timeline polls in the first 3s of media time.
        // Keep full render-pass dumps on the slower cadence to limit debug logging.
        // An unavailable counter stays -1 and must not be reported as zero.
        const unsigned sample = ++stats_poll_count;
        const bool startup_sample = values[0] < 3.0 && sample % 5 == 0;
        const bool regular_sample = values[0] >= 3.0 && sample % 40 == 0;
        if (startup_sample || regular_sample) {
            int64_t decoder_drops = -1;
            int64_t vo_drops = -1;
            mpv_get_property(mpv, "decoder-frame-drop-count", MPV_FORMAT_INT64, &decoder_drops);
            mpv_get_property(mpv, "frame-drop-count", MPV_FORMAT_INT64, &vo_drops);
            __android_log_print(ANDROID_LOG_INFO, "DalbitMpv",
                "stats position=%.3f decoder-drops=%lld vo-drops=%lld boot-ns=%llu", values[0],
                static_cast<long long>(decoder_drops), static_cast<long long>(vo_drops),
                static_cast<unsigned long long>(boot_time_ns()));
            if (regular_sample) log_render_passes();
        }
#endif
        values[3] = demuxer_cache_time;
        values[4] = paused_for_cache ? 1.0 : 0.0;
        values[5] = seeking ? 1.0 : 0.0;
    }
    jdoubleArray result = env->NewDoubleArray(6);
    if (result != nullptr) env->SetDoubleArrayRegion(result, 0, 6, values);
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSeekTo(JNIEnv*, jobject, jdouble seconds) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || attached_surface == nullptr || !std::isfinite(seconds)) return JNI_FALSE;
    {
        std::lock_guard<std::mutex> state_lock(state_mutex);
        if (playback_phase != PLAYING) return JNI_FALSE;
    }
    int seekable = 0;
    if (mpv_get_property(mpv, "seekable", MPV_FORMAT_FLAG, &seekable) < 0 || !seekable)
        return JNI_FALSE;
    double duration = 0.0;
    double target = std::max(0.0, static_cast<double>(seconds));
    if (mpv_get_property(mpv, "duration", MPV_FORMAT_DOUBLE, &duration) >= 0 &&
        std::isfinite(duration) && duration > 0.0) target = std::min(target, duration);
    // A typed node avoids locale-dependent decimal parsing. Seeking preserves
    // pause intent; replay explicitly unpauses from the Kotlin controller.
    mpv_node args[3]{};
    args[0].format = MPV_FORMAT_STRING;
    args[0].u.string = const_cast<char*>("seek");
    args[1].format = MPV_FORMAT_DOUBLE;
    args[1].u.double_ = target;
    args[2].format = MPV_FORMAT_STRING;
    args[2].u.string = const_cast<char*>("absolute+exact");
    mpv_node_list list{};
    list.num = 3;
    list.values = args;
    mpv_node command{};
    command.format = MPV_FORMAT_NODE_ARRAY;
    command.u.list = &list;
    mpv_node result{};
    const int status = mpv_command_node(mpv, &command, &result);
    mpv_free_node_contents(&result);
    return status >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeAttachSurface(JNIEnv* env, jobject, jobject surface) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (surface == nullptr) return JNI_FALSE;
    if (attached_surface != nullptr && env->IsSameObject(attached_surface, surface))
        return JNI_TRUE;
    if (!detach_surface(env)) return JNI_FALSE;
    attached_surface = env->NewGlobalRef(surface);
    if (attached_surface == nullptr) return JNI_FALSE;
    if (initialized()) {
        int64_t wid = reinterpret_cast<intptr_t>(attached_surface);
        int paused = resume_after_surface_attach ? 0 : 1;
        if (mpv_set_property(mpv, "wid", MPV_FORMAT_INT64, &wid) < 0 ||
            mpv_set_property_string(mpv, "vo", "") < 0 ||
            mpv_set_property(mpv, "pause", MPV_FORMAT_FLAG, &paused) < 0) {
            destroy(env);
            return JNI_FALSE;
        }
        resume_after_surface_attach = false;
    }
    log_startup_probe("surface-attached");
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeDetachSurface(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    detach_surface(env);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeResizeSurface(JNIEnv*, jobject, jint width, jint height) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (attached_surface == nullptr || width <= 0 || height <= 0) return JNI_FALSE;
    const auto size = std::to_string(width) + "x" + std::to_string(height);
    const bool changed = surface_size != size;
    if (initialized() && mpv_set_property_string(mpv, "android-surface-size", size.c_str()) < 0)
        return JNI_FALSE;
    surface_size = size;
    if (changed) log_startup_probe("surface-sized");
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeDestroy(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    destroy(env);
}

namespace {
// All helpers run while mpv_mutex is held. Node storage belongs to libmpv.
struct OwnedNode {
    mpv_node value{};
    ~OwnedNode() { mpv_free_node_contents(&value); }
};
const mpv_node* member(const mpv_node& node, const char* key) {
    if (node.format != MPV_FORMAT_NODE_MAP || !node.u.list ||
        !node.u.list->keys || !node.u.list->values) return nullptr;
    for (int i = 0; i < node.u.list->num; ++i)
        if (node.u.list->keys[i] && std::strcmp(node.u.list->keys[i], key) == 0)
            return &node.u.list->values[i];
    return nullptr;
}
const char* string_member(const mpv_node& node, const char* key) {
    const auto* value = member(node, key);
    return value && value->format == MPV_FORMAT_STRING && value->u.string ? value->u.string : "";
}
bool flag_member(const mpv_node& node, const char* key) {
    const auto* value = member(node, key);
    return value && value->format == MPV_FORMAT_FLAG && value->u.flag;
}
int64_t int_member(const mpv_node& node, const char* key) {
    const auto* value = member(node, key);
    return value && value->format == MPV_FORMAT_INT64 ? value->u.int64 : 0;
}
std::string json_string(const char* value) {
    std::string result = "\"";
    constexpr char hex[] = "0123456789abcdef";
    for (const unsigned char* p = reinterpret_cast<const unsigned char*>(value); *p; ++p) {
        if (*p == '"' || *p == '\\') { result += '\\'; result += static_cast<char>(*p); }
        else if (*p < 0x20) { result += "\\u00"; result += hex[*p >> 4]; result += hex[*p & 15]; }
        else result += static_cast<char>(*p);
    }
    return result + '"';
}
#ifndef NDEBUG
void log_render_passes() {
    OwnedNode passes;
    if (mpv_get_property(mpv, "vo-passes", MPV_FORMAT_NODE, &passes.value) < 0) return;
    const auto* fresh = member(passes.value, "fresh");
    if (!fresh || fresh->format != MPV_FORMAT_NODE_ARRAY || !fresh->u.list) return;
    for (int i = 0; i < fresh->u.list->num; ++i) {
        const auto& pass = fresh->u.list->values[i];
        const auto* avg = member(pass, "avg");
        const auto* peak = member(pass, "peak");
        __android_log_print(ANDROID_LOG_INFO, "DalbitMpv", "render-pass desc=%s avg-ns=%lld peak-ns=%lld",
            string_member(pass, "desc"),
            static_cast<long long>(avg && avg->format == MPV_FORMAT_INT64 ? avg->u.int64 : -1),
            static_cast<long long>(peak && peak->format == MPV_FORMAT_INT64 ? peak->u.int64 : -1));
    }
}
#endif
bool has_track(const std::string& type, int64_t id) {
    OwnedNode tracks;
    if (mpv_get_property(mpv, "track-list", MPV_FORMAT_NODE, &tracks.value) < 0 ||
        tracks.value.format != MPV_FORMAT_NODE_ARRAY || !tracks.value.u.list ||
        !tracks.value.u.list->values) return false;
    for (int i = 0; i < tracks.value.u.list->num; ++i) {
        const auto& track = tracks.value.u.list->values[i];
        const auto* track_id = member(track, "id");
        if (track_id && track_id->format == MPV_FORMAT_INT64 && track_id->u.int64 == id &&
            type == string_member(track, "type")) return true;
    }
    return false;
}
bool external_track(const std::string& type, int64_t id) {
    OwnedNode tracks;
    if (mpv_get_property(mpv, "track-list", MPV_FORMAT_NODE, &tracks.value) < 0 ||
        tracks.value.format != MPV_FORMAT_NODE_ARRAY || !tracks.value.u.list ||
        !tracks.value.u.list->values) return false;
    for (int i = 0; i < tracks.value.u.list->num; ++i) {
        const auto& track = tracks.value.u.list->values[i];
        const auto* track_id = member(track, "id");
        if (track_id && track_id->format == MPV_FORMAT_INT64 && track_id->u.int64 == id &&
            type == string_member(track, "type")) return flag_member(track, "external");
    }
    return false;
}
bool allowed_option(const std::string& name, const std::string& value) {
    if (name == "mute" || name == "keepaspect" || name == "deband") return value == "yes" || value == "no";
    if (name == "loop-file") return value == "inf" || value == "no";
    // Copy-back keeps frames in mpv's pipeline so shaders still apply; "no" is FFmpeg software decoding.
    if (name == "hwdec") return value == "mediacodec-copy" || value == "no";
    if (name == "audio-spdif") return value.empty() || value == "ac3,eac3,dts,dts-hd,truehd";
    // Preferred audio or subtitle language list such as "jpn,ja" or empty for the file's default.
    if (name == "alang" || name == "slang") {
        if (value.size() > 32) return false;
        return std::all_of(value.begin(), value.end(), [](char c) { return (c >= 'a' && c <= 'z') || c == ','; });
    }
    if (name == "glsl-shaders" || name == "video-aspect-override") return true;
    // Luma upscaler: mpv's default and its higher-quality built-ins, compared against shader upscalers.
    if (name == "scale")
        return value == "lanczos" || value == "spline36" || value == "ewa_lanczos" || value == "ewa_lanczossharp";
    if (name == "sub-ass-override")
        return value == "yes" || value == "no" || value == "force" || value == "scale" || value == "strip";
    // Encoding aliases remain provisional until Korean SMI device verification.
    if (name == "sub-codepage")
        return value == "auto" || value == "utf-8" || value == "UTF-8" ||
            value == "cp949" || value == "CP949" || value == "euc-kr" || value == "EUC-KR";
    double minimum, maximum;
    if (name == "speed") { minimum = 0.25; maximum = 4; }
    else if (name == "volume") { minimum = 0; maximum = 200; }
    else if (name == "panscan") { minimum = 0; maximum = 1; }
    else if (name == "sub-scale") { minimum = 0.25; maximum = 4; }
    else if (name == "sub-pos") { minimum = 0; maximum = 100; }
    else if (name == "sub-delay") { minimum = -600; maximum = 600; }
    else if (name == "audio-delay") { minimum = -10; maximum = 10; }
    else if (name == "audio-buffer") { minimum = 0.05; maximum = 2.0; }
    // Pinch zoom: log2 scale 0..2 (1x..4x); pan in video-size units.
    else if (name == "video-zoom") { minimum = 0; maximum = 2; }
    else if (name == "video-pan-x" || name == "video-pan-y") { minimum = -1; maximum = 1; }
    else return false;
    // Decimal ASCII only, independent of the process locale; mpv parses the same syntax.
    if (value.empty() || value.size() > 32) return false;
    size_t i = (value[0] == '-' || value[0] == '+') ? 1 : 0;
    bool digit = false, dot = false;
    double number = 0, fraction = 0.1;
    for (; i < value.size(); ++i) {
        const char c = value[i];
        if (c == '.' && !dot) { dot = true; continue; }
        if (c < '0' || c > '9') return false;
        digit = true;
        if (dot) { number += (c - '0') * fraction; fraction *= 0.1; }
        else number = number * 10 + (c - '0');
    }
    if (value[0] == '-') number = -number;
    return digit && std::isfinite(number) && number >= minimum && number <= maximum;
}
// Read-only properties the UI may query; anything else stays unavailable to Kotlin.
bool allowed_property(const std::string& name) {
    return name == "speed" || name == "volume" || name == "audio-delay" ||
        name == "hwdec-current" || name == "video-format" || name == "width" ||
        name == "height" || name == "container-fps" || name == "estimated-vf-fps" ||
        name == "video-params/pixelformat" || name == "demuxer-cache-duration" ||
        // OSD size and margins describe the visible video area after aspect fitting.
        name == "osd-dimensions/w" || name == "osd-dimensions/h" ||
        name == "osd-dimensions/ml" || name == "osd-dimensions/mr" ||
        name == "osd-dimensions/mt" || name == "osd-dimensions/mb" ||
        // Playback statistics overlay and passthrough state.
        name == "frame-drop-count" || name == "decoder-frame-drop-count" ||
        name == "video-bitrate" || name == "audio-bitrate" || name == "cache-speed" ||
        name == "display-fps" || name == "audio-codec-name" ||
        name == "audio-params/samplerate" || name == "audio-params/channel-count" ||
        name == "audio-out-params/format" || name == "current-ao" || name == "avsync";
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeTracks(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return nullptr;
    OwnedNode tracks;
    if (mpv_get_property(mpv, "track-list", MPV_FORMAT_NODE, &tracks.value) < 0 ||
        tracks.value.format != MPV_FORMAT_NODE_ARRAY || !tracks.value.u.list ||
        !tracks.value.u.list->values) return nullptr;
    std::string json = "[";
    bool first = true;
    for (int i = 0; i < tracks.value.u.list->num; ++i) {
        const auto& track = tracks.value.u.list->values[i];
        const auto* id = member(track, "id");
        const std::string type = string_member(track, "type");
        if (!id || id->format != MPV_FORMAT_INT64 || id->u.int64 < 0 ||
            (type != "audio" && type != "sub")) continue;
        if (!first) json += ',';
        first = false;
        json += "{\"id\":" + std::to_string(id->u.int64) + ",\"type\":" + json_string(type.c_str()) +
            ",\"title\":" + json_string(string_member(track, "title")) +
            ",\"language\":" + json_string(string_member(track, "lang")) +
            ",\"codec\":" + json_string(string_member(track, "codec")) +
            ",\"channels\":" + std::to_string(int_member(track, "demux-channel-count")) +
            ",\"selected\":" + (flag_member(track, "selected") ? "true" : "false") +
            // main-selection is 1 for the secondary subtitle and absent when not selected.
            ",\"secondary\":" + (int_member(track, "main-selection") == 1 ? "true" : "false") +
            ",\"default\":" + (flag_member(track, "default") ? "true" : "false") +
            ",\"forced\":" + (flag_member(track, "forced") ? "true" : "false") +
            ",\"external\":" + (flag_member(track, "external") ? "true" : "false") +
            ",\"externalFilename\":" + json_string(string_member(track, "external-filename")) + "}";
    }
    json += ']';
    // ByteArray uses real UTF-8; NewStringUTF would corrupt supplementary Unicode.
    if (json.size() > static_cast<size_t>(INT32_MAX)) return nullptr;
    auto result = env->NewByteArray(static_cast<jsize>(json.size()));
    if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(json.size()),
        reinterpret_cast<const jbyte*>(json.data()));
    return result;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeChapters(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return nullptr;
    OwnedNode chapters;
    if (mpv_get_property(mpv, "chapter-list", MPV_FORMAT_NODE, &chapters.value) < 0 ||
        chapters.value.format != MPV_FORMAT_NODE_ARRAY || !chapters.value.u.list ||
        !chapters.value.u.list->values) return nullptr;
    std::string json = "[";
    bool first = true;
    for (int i = 0; i < chapters.value.u.list->num; ++i) {
        const auto& chapter = chapters.value.u.list->values[i];
        const auto* time = member(chapter, "time");
        if (!time || time->format != MPV_FORMAT_DOUBLE || !std::isfinite(time->u.double_))
            continue;
        if (!first) json += ',';
        first = false;
        char seconds[32];
        // Fixed three decimals keep the JSON locale-independent.
        std::snprintf(seconds, sizeof(seconds), "%.3f", time->u.double_);
        json += "{\"title\":" + json_string(string_member(chapter, "title")) +
            ",\"time\":" + seconds + "}";
    }
    json += ']';
    // ByteArray uses real UTF-8; NewStringUTF would corrupt supplementary Unicode.
    if (json.size() > static_cast<size_t>(INT32_MAX)) return nullptr;
    auto result = env->NewByteArray(static_cast<jsize>(json.size()));
    if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(json.size()),
        reinterpret_cast<const jbyte*>(json.data()));
    return result;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeGetProperty(JNIEnv* env, jobject, jstring name) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || name == nullptr) return nullptr;
    const char* value = env->GetStringUTFChars(name, nullptr);
    if (value == nullptr) return nullptr;
    const std::string property(value);
    env->ReleaseStringUTFChars(name, value);
    if (!allowed_property(property)) return nullptr;
    char* text = mpv_get_property_string(mpv, property.c_str());
    if (text == nullptr) return nullptr;
    const size_t length = std::strlen(text);
    jbyteArray result = nullptr;
    // ByteArray uses real UTF-8; NewStringUTF would corrupt supplementary Unicode.
    if (length <= static_cast<size_t>(INT32_MAX)) {
        result = env->NewByteArray(static_cast<jsize>(length));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(length),
            reinterpret_cast<const jbyte*>(text));
    }
    mpv_free(text);
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeAddSubtitle(JNIEnv* env, jobject, jstring uri, jboolean select) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || !uri) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(uri, nullptr);
    if (!value) return JNI_FALSE;
    if (!*value) { env->ReleaseStringUTFChars(uri, value); return JNI_FALSE; }
    char* previous = mpv_get_property_string(mpv, "sid");
    // Reparse on each import so a changed sub-codepage takes effect. Older tracks stay available.
    // "auto" adds the track without changing the current selection.
    const char* command[] = {"sub-add", value, select ? "select" : "auto", nullptr};
    const int status = mpv_command(mpv, command);
    env->ReleaseStringUTFChars(uri, value);
    if (status < 0 && previous) mpv_set_property_string(mpv, "sid", previous);
    mpv_free(previous);
    return status >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeReloadSubtitle(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || id < 0 || !external_track("sub", id)) return JNI_FALSE;
    const std::string track_id = std::to_string(id);
    // Re-reads the rewritten cache file; mpv replaces the track (new id) and keeps it selected.
    const char* command[] = {"sub-reload", track_id.c_str(), nullptr};
    return mpv_command(mpv, command) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSelectTrack(JNIEnv* env, jobject, jstring kind, jlong id) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || !kind) return JNI_FALSE;
    const char* value = env->GetStringUTFChars(kind, nullptr);
    if (!value) return JNI_FALSE;
    const std::string type(value);
    env->ReleaseStringUTFChars(kind, value);
    if (type != "sub" && type != "audio") return JNI_FALSE;
    if (id == -1 && type == "sub")
        return mpv_set_property_string(mpv, "sid", "no") >= 0 ? JNI_TRUE : JNI_FALSE;
    if (id < 0 || !has_track(type, id)) return JNI_FALSE;
    int64_t selected = id;
    return mpv_set_property(mpv, type == "sub" ? "sid" : "aid", MPV_FORMAT_INT64, &selected) >= 0
        ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSetOption(JNIEnv* env, jobject, jstring key, jstring setting) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized() || !key || !setting) return JNI_FALSE;
    const char* key_value = env->GetStringUTFChars(key, nullptr);
    if (!key_value) return JNI_FALSE;
    const std::string name(key_value);
    env->ReleaseStringUTFChars(key, key_value);
    const char* setting_value = env->GetStringUTFChars(setting, nullptr);
    if (!setting_value) return JNI_FALSE;
    const std::string value(setting_value);
    env->ReleaseStringUTFChars(setting, setting_value);
    if (!allowed_option(name, value)) return JNI_FALSE;
    return mpv_set_property_string(mpv, name.c_str(), value.c_str()) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSelectSecondarySubtitle(JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    if (!initialized()) return JNI_FALSE;
    if (id == -1) return mpv_set_property_string(mpv, "secondary-sid", "no") >= 0 ? JNI_TRUE : JNI_FALSE;
    if (id < 0 || !has_track("sub", id)) return JNI_FALSE;
    int64_t selected = id;
    return mpv_set_property(mpv, "secondary-sid", MPV_FORMAT_INT64, &selected) >= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeSetDebugLog(JNIEnv*, jobject, jboolean enabled) {
    std::lock_guard<std::mutex> lock(mpv_mutex);
    debug_log_enabled = enabled == JNI_TRUE;
    if (!debug_log_enabled) {
        std::lock_guard<std::mutex> log_lock(debug_log_mutex);
        debug_log_lines.clear();
    }
    if (initialized()) request_log_level(mpv);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_dalbit_player_playback_NativeMpv_nativeDebugLog(JNIEnv* env, jobject) {
    std::string text;
    {
        std::lock_guard<std::mutex> lock(debug_log_mutex);
        for (const auto& line : debug_log_lines) {
            text += line;
            text += '\n';
        }
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(text.size()));
    if (result != nullptr)
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte*>(text.data()));
    return result;
}
