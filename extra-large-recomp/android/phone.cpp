// One Android :game process owns a single guest session, including all warm boots.
#include "runtime.h"
#include "platform.h"
#include "gx/render.h"
#include "gx/render_gl.h"
#include "gx/gl.h"
#include "hw/pad.h"
#include "book-prompts.h"
#include <EGL/egl.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <unistd.h>
#include <algorithm>
#include <atomic>
#include <condition_variable>
#include <mutex>
#include <string>
#include <utility>

bool audio_open();
void audio_render(int16_t* out, int frames);
#ifdef GCN_XFB_OVERLAY
extern bool shrek_book_active();
#endif

namespace {
std::mutex lifecycle;
std::condition_variable changed;
ANativeWindow* window;
ANativeWindow* attached;
bool paused, stopping;
std::atomic<bool> suspended{true};
PadState pad{true};
book::Device prompts = book::Device::original;

// MainActivity's one-based list. GamePad resolves Auto before sending the pad state.
book::Device prompt_device(jint choice) {
    switch (choice) {
        case 3: return book::Device::xbox;
        case 4: return book::Device::playstation;
        case 5: return book::Device::switch_pad;
        case 6: return book::Device::keyboard;
        default: return book::Device::original;
    }
}

void update_state() {
    suspended = paused || !window || stopping;
    changed.notify_all();
}

const char* guest_pause() {
    if (suspended.load(std::memory_order_relaxed)) {
        std::unique_lock lock(lifecycle);
        changed.wait(lock, [] { return stopping || !suspended; });
        if (stopping && host_current()) {
            lock.unlock();
            plat_thread_exit();
        }
    }
    return nullptr;
}
}

void phone_audio_render(int16_t* out, int frames) {
    if (suspended.load(std::memory_order_relaxed)) std::fill_n(out, 2 * frames, int16_t{});
    else audio_render(out, frames);
}

extern "C" JNIEXPORT void JNICALL
Java_dev_ch1ppy_extra_GameActivity_nativePause(JNIEnv*, jclass, jboolean pause) {
    std::lock_guard lock(lifecycle);
    paused = pause;
    if (paused) pad = PadState{true};
    update_state();
}

extern "C" JNIEXPORT void JNICALL
Java_dev_ch1ppy_extra_GameActivity_nativeStop(JNIEnv*, jclass) {
    std::lock_guard lock(lifecycle);
    stopping = true;
    update_state();
}

extern "C" JNIEXPORT void JNICALL
Java_dev_ch1ppy_extra_GameActivity_nativePad(JNIEnv*, jclass, jint buttons, jint x, jint y,
                                           jint cx, jint cy, jint l, jint r, jint choice) {
    std::lock_guard lock(lifecycle);
    prompts = prompt_device(choice);
    pad = {true, uint16_t(buttons), uint8_t(x), uint8_t(y), uint8_t(cx), uint8_t(cy),
           uint8_t(l), uint8_t(r)};
}

extern "C" JNIEXPORT void JNICALL
Java_dev_ch1ppy_extra_GameActivity_nativeSurface(JNIEnv* env, jclass, jobject surface) {
    auto* next = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
    std::unique_lock lock(lifecycle);
    auto* old = std::exchange(window, next);
    update_state();
    // SurfaceHolder needs the renderer to finish using the old surface before returning.
    if (old && old != next) changed.wait(lock, [old] { return attached != old; });
    if (old) ANativeWindow_release(old);
}

namespace {
void* gl_proc(const char* name) {
    static void* lib = dlopen("libGLESv3.so", RTLD_NOW | RTLD_LOCAL);
    if (lib) {
        if (auto* p = dlsym(lib, name)) return p;
    }
    return reinterpret_cast<void*>(eglGetProcAddress(name));
}

std::string path_from_java(JNIEnv* env, jstring value) {
    if (!value || env->ExceptionCheck()) return {};
    const char* text = env->GetStringUTFChars(value, nullptr);
    if (!text) return {};
    std::string path(text);
    env->ReleaseStringUTFChars(value, text);
    return path;
}

// Keep the context and its GX objects across Android surface recreation.
struct Screen {
    EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    EGLConfig config{};
    EGLContext context = EGL_NO_CONTEXT;
    EGLSurface surface = EGL_NO_SURFACE;

    bool init() {
        const EGLint attrs[] = {EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
        const EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, GCN_GL_MAJOR, EGL_NONE};
        EGLint count = 0;
        if (display == EGL_NO_DISPLAY || !eglInitialize(display, nullptr, nullptr) ||
            !eglChooseConfig(display, attrs, &config, 1, &count) || !count) return false;
        context = eglCreateContext(display, config, EGL_NO_CONTEXT, version);
        return context != EGL_NO_CONTEXT;
    }

    void detach() {
        if (surface != EGL_NO_SURFACE) {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
            eglDestroySurface(display, surface);
            surface = EGL_NO_SURFACE;
        }
        attached = nullptr;
        changed.notify_all();
    }

    ~Screen() {
        {
            std::lock_guard lock(lifecycle);
            stopping = true;
            update_state();
            detach();
        }
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
        if (display != EGL_NO_DISPLAY) eglTerminate(display);
    }
};

const char* run(JNIEnv* env, jobject activity, const std::string& iso, const std::string& saves, int scale, bool widescreen) {
#ifdef GCN_XFB_OVERLAY
    jmethodID bookChanged = env->GetMethodID(env->GetObjectClass(activity), "bookChanged", "(Z)V");
    if (!bookChanged) return nullptr;
    bool book = false;
#endif
    Screen screen;
    if (!screen.init()) return "Unable to initialize OpenGL ES on this device.";
    bool started = false;
    auto activePrompts = book::Device::original;
    const char* error = nullptr;
    for (;;) {
        std::unique_lock lock(lifecycle);
        changed.wait(lock, [] { return stopping || !suspended || (attached && attached != window); });
        if (stopping) break;
        if (attached != window) {
            screen.detach();
            if (suspended) continue;
            attached = window;
            screen.surface = eglCreateWindowSurface(screen.display, screen.config, attached, nullptr);
            if (screen.surface == EGL_NO_SURFACE ||
                !eglMakeCurrent(screen.display, screen.surface, screen.surface, screen.context)) {
                error = "Unable to bind the Android game surface.";
                break;
            }
        }
        const PadState input = pad;
        const auto inputPrompts = prompts;
        lock.unlock();
        if (!started) {
            if (gl_load_with(gl_proc) < GCN_GL_VERSION_MIN)
                return "This device does not support the required OpenGL ES version.";
            __android_log_print(ANDROID_LOG_INFO, "shrek", "%s, %s", glGetString(GL_VERSION), glGetString(GL_RENDERER));
            mem_init();
            timing_init();
            g_save_dir = saves.c_str();
            gx::render_set_shader_cache((saves + "/shaders.bin").c_str());
            gx::GraphicsOptions graphics;
            if (widescreen) graphics.aspect = {16, 9};
            gx::render_init(scale, graphics);
            if (!audio_open()) __android_log_write(ANDROID_LOG_WARN, "shrek", "AAudio unavailable");
            debug_set_guest_check(guest_pause);
            threads_start_boot(boot_load(iso.c_str()));
            started = true;
        }
        const auto request = boot_reload_if_requested();
        if (request == BootRequest::CardManager) { error = "manage-card"; break; }
        if (request == BootRequest::Exit) break;
        if (request == BootRequest::Failure) { error = "The game exited with an error."; break; }
        if (request == BootRequest::Stage) continue;
        if (inputPrompts != activePrompts) {
            activePrompts = inputPrompts;
            if (inputPrompts == book::Device::keyboard)
                book::set_input(inputPrompts, "X", "Z", "Return", "C", "S", "D", "Q", "W");
            else book::set_input(inputPrompts);
        }
        pad_set_state(0, input);
        gx::render_set_window_size(ANativeWindow_getWidth(attached), ANativeWindow_getHeight(attached));
        auto batch = gx::take_batch(4);
        bool present = batch ? gx::render_execute(*batch) : gx::render_present_direct_xfb();
#ifdef GCN_XFB_OVERLAY
        // A skip can leave the book directly for GX. Notify the UI only on transitions.
        if (bool active = shrek_book_active(); active != book) {
            book = active;
            env->CallVoidMethod(activity, bookChanged, static_cast<jboolean>(book));
            if (env->ExceptionCheck()) break;
        }
#endif
        if (present && !eglSwapBuffers(screen.display, screen.surface)) {
            lock.lock();
            if (attached != window || suspended) continue;
            error = "The graphics context was lost. Please reopen the game.";
            break;
        }
    }
    if (started) threads_request_quit();
    return error;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_dev_ch1ppy_extra_GameActivity_nativeRun(JNIEnv* env, jobject activity, jstring image, jstring saveDir,
                                           jint scale, jstring hdDir, jboolean widescreen) {
    const auto iso = path_from_java(env, image);
    static const auto saves = path_from_java(env, saveDir);
    const auto hd = path_from_java(env, hdDir);
    if (env->ExceptionCheck()) return nullptr;
    if (!plat_readable(iso.c_str())) return env->NewStringUTF("Cannot read the selected game image.");
    if (saves.empty()) return env->NewStringUTF("Missing save folder.");
    plat_make_dirs(saves);
    if (access(saves.c_str(), W_OK | X_OK) != 0) return env->NewStringUTF("Cannot write to save folder.");
    if (!hd.empty() && setenv("GCN_HD_DIR", hd.c_str(), 1) != 0)
        return env->NewStringUTF("Cannot set HD texture folder.");
    const char* error = run(env, activity, iso, saves, std::clamp<int>(scale, 1, 3), widescreen == JNI_TRUE);
    return error ? env->NewStringUTF(error) : nullptr;
}
