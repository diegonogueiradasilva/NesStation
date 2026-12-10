// SPDX-License-Identifier: MIT
// Generic libretro frontend for the v8 ALTERNATIVE cores (Nestopia, bsnes,
// Gambatte, VBA-Next, PicoDrive, Mednafen PCE Fast, SwanStation, DOSBox-SVN,
// MAME 2003-Plus). Derived from psx_loader.cpp (PCSX-ReARMed frontend) —
// the same proven dlopen() pattern, generalized so ONE .so (libaltcore.so)
// can drive ANY prebuilt libretro core .so passed in via setCoreLibPath().
//
// The alt-core .so is dlopen()'d at runtime and the retro_* symbols are
// resolved via dlsym(). unload() dlclose()s the core library, so the next
// loadFromFile() can dlopen a DIFFERENT core .so in the same process —
// this is what lets the user switch cores per game without restarting.
//
// Video resolution is dynamic and capped at 1024x768 (covers every alt
// core: DOSBox-SVN SVGA 1024x768, MAME 2003-Plus, SwanStation up to
// 1024x512, Mednafen PCE Fast up to 1024x512). The frame buffer uses a
// std::vector that resizes to the largest seen resolution; filter buffers
// are static .bss (committed on demand only, per the PSX loader note).
//
// Audio: the core's own sample rate is passed through (resampler converts
// to Android's rate when needed).
//
// Input: standard 12-button libretro gamepad (RETRO_DEVICE_JOYPAD) on
// ports 0-3, plus analog stick axes on port 0 (RETRO_DEVICE_ANALOG).
// Cores that do not support analog simply ignore the axis values.
//
// Core options: NONE are hardcoded here. Each alternative core runs on
// its own upstream defaults; AltCoreEngine (Kotlin) applies per-core
// options from CoreRegistry via setCoreOption() before/after load.
//
// Cheats: shared RAM-patch mechanism (coreshared::cheatApplyRegions over
// RETRO_MEMORY_SYSTEM_RAM / SAVE_RAM) — same as every other core.
// Save states: retro_serialize / retro_unserialize — same as every core.
// Save RAM (.srm): RETRO_MEMORY_SAVE_RAM persisted to disk — same as
// every other core.
//
// All retro_* calls happen on a single emulation thread (see AltCoreEngine
// in Kotlin), so no extra internal locking is needed around the core
// itself. The frame and audio buffers are mutex-guarded because the UI /
// AudioTrack threads read them concurrently.

#include "altcore_loader.h"
#include "shared/core_shared.h"

#include <libretro.h>
#include <android/log.h>
#include <android/native_window.h>

#include <dlfcn.h>
#include <atomic>
#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <map>
#include <mutex>
#include <string>
#include <vector>

#define TAG "altcore-rom"
#undef LOGI
#undef LOGW
#undef LOGE
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace altcore::rom {

// ---------------------------------------------------------------------------
// Maximum video resolution supported by ANY alternative core.
//   1024x768 covers DOSBox-SVN SVGA (1024x768), MAME 2003-Plus,
//   SwanStation (up to 1024x512), Mednafen PCE Fast (up to 1024x512)
//   and every smaller 2D core (NES/SNES/GB/GBA/MD <= 512x478).
//   静态缓冲在 .bss，仅按需提交物理页，无实存开销。
// ---------------------------------------------------------------------------
static constexpr int kMaxW = 1024;
static constexpr int kMaxH = 768;

static constexpr int TARGET_SAMPLE_RATE = coreshared::TARGET_SAMPLE_RATE;

// ---------------------------------------------------------------------------
// libretro function pointer types
// ---------------------------------------------------------------------------
typedef void   (*retro_init_t)(void);
typedef void   (*retro_deinit_t)(void);
typedef unsigned (*retro_api_version_t)(void);
typedef void   (*retro_get_system_info_t)(struct retro_system_info* info);
typedef void   (*retro_get_system_av_info_t)(struct retro_system_av_info* info);
typedef void   (*retro_set_controller_port_device_t)(unsigned port, unsigned device);
typedef void   (*retro_reset_t)(void);
typedef void   (*retro_run_t)(void);
typedef size_t (*retro_serialize_size_t)(void);
typedef bool   (*retro_serialize_t)(void* data, size_t size);
typedef bool   (*retro_unserialize_t)(const void* data, size_t size);
typedef void*  (*retro_get_memory_data_t)(unsigned id);
typedef size_t (*retro_get_memory_size_t)(unsigned id);
typedef bool   (*retro_load_game_t)(const struct retro_game_info* game);
typedef void   (*retro_unload_game_t)(void);
typedef void   (*retro_set_environment_t)(retro_environment_t);
typedef void   (*retro_set_video_refresh_t)(retro_video_refresh_t);
typedef void   (*retro_set_audio_sample_t)(retro_audio_sample_t);
typedef void   (*retro_set_audio_sample_batch_t)(retro_audio_sample_batch_t);
typedef void   (*retro_set_input_poll_t)(retro_input_poll_t);
typedef void   (*retro_set_input_state_t)(retro_input_state_t);

// ---------------------------------------------------------------------------
// State — dlopen handle and resolved symbols
// ---------------------------------------------------------------------------
static void* s_coreLib = nullptr;

static retro_init_t                      s_retro_init = nullptr;
static retro_deinit_t                    s_retro_deinit = nullptr;
static retro_api_version_t               s_retro_api_version = nullptr;
static retro_get_system_info_t           s_retro_get_system_info = nullptr;
static retro_get_system_av_info_t        s_retro_get_system_av_info = nullptr;
static retro_set_controller_port_device_t s_retro_set_controller_port_device = nullptr;
static retro_reset_t                     s_retro_reset = nullptr;
static retro_run_t                       s_retro_run = nullptr;
static retro_serialize_size_t            s_retro_serialize_size = nullptr;
static retro_serialize_t                 s_retro_serialize = nullptr;
static retro_unserialize_t               s_retro_unserialize = nullptr;
static retro_get_memory_data_t           s_retro_get_memory_data = nullptr;
static retro_get_memory_size_t           s_retro_get_memory_size = nullptr;
static retro_load_game_t                 s_retro_load_game = nullptr;
static retro_unload_game_t               s_retro_unload_game = nullptr;
static retro_set_environment_t           s_retro_set_environment = nullptr;
static retro_set_video_refresh_t         s_retro_set_video_refresh = nullptr;
static retro_set_audio_sample_t          s_retro_set_audio_sample = nullptr;
static retro_set_audio_sample_batch_t    s_retro_set_audio_sample_batch = nullptr;
static retro_set_input_poll_t            s_retro_set_input_poll = nullptr;
static retro_set_input_state_t           s_retro_set_input_state = nullptr;

static bool s_loaded = false;
static bool s_gameLoaded = false;
static int  s_sampleRate = 0;
static double s_refreshRate = 60.0;
static int  s_region = 0;
static std::string s_systemDir;
static std::string s_saveDir;
static std::string s_saveName;
static std::string s_lastRomPath;
static std::string s_coreMessage;
static std::string s_coreError;
static std::string s_coreLibPath;

// Persistent copy of the currently-loaded ROM path.
// The core may read retro_game_info.path asynchronously (e.g. for
// save-state naming), so the pointer must outlive the JNI
// GetStringUTFChars / ReleaseStringUTFChars cycle. We store the path here
// and pass s_lastRomPath.c_str() as gameInfo.path instead of the transient
// cpath pointer from JNI.
static std::string s_romPath;

// Dynamic frame buffer (ARGB, 0xAARRGGBB).
static std::mutex s_frameMtx;
static std::vector<uint32_t> s_frame;
static unsigned s_frameW = 0;
static unsigned s_frameH = 0;
static std::atomic<bool> s_newFrame{false};

static unsigned s_videoW = 320;
static unsigned s_videoH = 240;
// Core-reported display aspect ratio (av_info.geometry.aspect_ratio);
// 0.0f = core did not report one (fallback 4:3 in videoAspectRatio).
static float s_aspectRatio = 0.0f;
static unsigned s_pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;

// FPS HUD：核心真实提交帧计数。cb_video 收到非空 data（核心真的渲染了
// 新帧）时 +1；UI 每秒 pollPresentedFrames() 读走并清零。区别于前端
// 模拟循环的步进计数：游戏内部掉帧（如 30fps 游戏）时 o núcleo
// 会对重复帧传 null data，这里不计入 —— 得到的是“游戏真实输出帧率”，
// 而不是被帧率限制器凑出来的 60。
static std::atomic<int> s_presentedFrames{0};

// Gamepad bits (port 0..3, RETRO_DEVICE_JOYPAD).
static std::atomic<uint16_t> s_pad1{0};
static std::atomic<uint16_t> s_pad2{0};
static std::atomic<uint16_t> s_pad3{0};
static std::atomic<uint16_t> s_pad4{0};

// Keyboard state — pressed RETROK_* codes (max ~320 keys).
// Ported from dos_loader.cpp: DOSBox-SVN needs a full IBM PC keyboard,
// which the gamepad-only PSX frontend never had. Two delivery paths:
//   (a) this array, polled by the core via cb_input_state
//       (RETRO_DEVICE_KEYBOARD);
//   (b) s_keyboardCallback below, invoked on every key event — DOSBox
//       reads keys through the callback, so (a) alone leaves keys "dead".
static constexpr int kKeyArraySize = 512;
static std::atomic<bool> s_keysDown[kKeyArraySize]{};

// Keyboard event callback — registered by the core via
// RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK (see cb_environment).
static retro_keyboard_event_t s_keyboardCallback = nullptr;
// ★★ Analog stick axes (port 0: LX/LY/RX/RY, int16) — virtual stick /
//   实体手柄轴 / 按键映射的摇杆方向三路输入都汇到这里，cb_input_state
//   的 RETRO_DEVICE_ANALOG 分支按需读取（旧版恒报 0 = 摇杆从未生效）。
static std::atomic<int16_t> s_ana1x{0};
static std::atomic<int16_t> s_ana1y{0};
static std::atomic<int16_t> s_ana1rx{0};
static std::atomic<int16_t> s_ana1ry{0};

static std::atomic<int>  s_videoFilter{0};
static std::atomic<bool> s_highQualityScaling{false};
static std::atomic<bool> s_fastForward{false};
static std::atomic<int>  s_ffFrameSkip{0};
static std::atomic<int>  s_ffMaxSkip{6};

// ★ 分辨率倍数（前端整数放大）：1..4。仅在“快速缩放”路径生效（高质量
//   缩放路径本身已按窗口尺寸逐像素放大，叠加整数倍无意义还白耗 CPU）。
//   与 XBR/HQX 像素滤镜互斥（滤镜路径自带 2x/4x 放大）。缓冲按需增长，
//   只在模拟线程（cb_video）访问，无需加锁。
static std::atomic<int>  s_resScale{1};
static std::vector<uint32_t> s_resScaleBuf;
// 整数倍放大后的尺寸安全上限（超过屏分辨率已无意义，纯浪费带宽）。
static constexpr int kScaleMaxOutW = 2560;
static constexpr int kScaleMaxOutH = 1600;

// 2x / 4x upscale buffers for XBR / HQ2X / HQ4X filters.
static uint32_t s_xbrBuffer2x[kMaxW * kMaxH * 2 * 2];
static uint32_t s_xbrBuffer4x[kMaxW * kMaxH * 4 * 4];
static uint32_t s_xbrMidBuffer[kMaxW * kMaxH * 2 * 2];

static coreshared::AudioRingBuffer s_audio;
static coreshared::AudioResampler s_resampler;

static ANativeWindow* s_window = nullptr;
static std::mutex s_windowMtx;
// ★ v24: "快速缩放"（hqScaling=false）路径下最后一次为窗口设置的 buffer
//   geometry 尺寸。增强分辨率激活/切换视频模式时核心输出尺寸会变
//   （如 320x240 → 640x480），cb_video 检测到变化后持窗锁重设 geometry，
//   否则窗口 buffer 仍是旧尺寸，2x 增强画面无法呈现。
static unsigned s_geomW = 0;
static unsigned s_geomH = 0;

static std::mutex s_optMtx;
static std::map<std::string, std::string> s_options;
static std::atomic<bool> s_optionsChanged{false};

// Controller-port device switching requested from the UI thread.
// retro_set_controller_port_device() touches core internals, so instead of
// calling it directly off the emulation thread we park the request in an
// atomic and apply it at the top of the next stepFrame() — same thread
// that calls retro_run(). Layout: bits [3..0] = device id for ports 0..3,
// 0xFF = no pending request.
static std::atomic<uint32_t> s_pendingPortDevices{0xFFu << 24};

// v8 alt cores: NO hardcoded core options. Each alternative core runs on
// its own upstream defaults; AltCoreEngine applies per-core options from
// CoreRegistry via setCoreOption() (see AltCoreNative.kt / CoreRegistry.kt).
// Kept as an empty hook so the loadFromFile() call site stays symmetric
// with the other loaders.
static void initDefaultOptions() { /* intentionally empty */ }

// ---------------------------------------------------------------------------
// dlopen the core .so and resolve all retro_* symbols.
// ---------------------------------------------------------------------------
static bool loadCoreLib() {
    if (s_coreLib) return true;

    // Generic alt-core loader: the core .so path is mandatory and comes
    // from Kotlin (AltCoreNative.setCoreLibPath, resolved from the app's
    // nativeLibraryDir + the AltCoreSpec.libFileName). There is no
    // bare-name fallback — a generic loader has no single default core.
    if (s_coreLibPath.empty()) {
        s_coreError = "altcore: no core library path set "
                      "(AltCoreNative must call setCoreLibPath first)";
        LOGE("%s", s_coreError.c_str());
        return false;
    }

    s_coreLib = dlopen(s_coreLibPath.c_str(), RTLD_NOW);
    if (!s_coreLib) {
        const char* lastDlError = dlerror();
        s_coreError = "dlopen(" + s_coreLibPath + ") failed: ";
        s_coreError += (lastDlError ? lastDlError : "(unknown)");
        LOGE("%s", s_coreError.c_str());
        return false;
    }

    LOGI("dlopen(%s) OK", s_coreLibPath.c_str());

    #define RESOLVE(name) \
        s_##name = reinterpret_cast<name##_t>(dlsym(s_coreLib, #name)); \
        if (!s_##name) { \
            const char* _dlerr = dlerror(); \
            s_coreError = "dlsym(" #name ") failed: "; \
            s_coreError += (_dlerr ? _dlerr : "(unknown)"); \
            LOGE("%s", s_coreError.c_str()); \
            dlclose(s_coreLib); s_coreLib = nullptr; \
            return false; \
        }

    RESOLVE(retro_init);
    RESOLVE(retro_deinit);
    RESOLVE(retro_api_version);
    RESOLVE(retro_get_system_info);
    RESOLVE(retro_get_system_av_info);
    RESOLVE(retro_set_controller_port_device);
    RESOLVE(retro_reset);
    RESOLVE(retro_run);
    RESOLVE(retro_serialize_size);
    RESOLVE(retro_serialize);
    RESOLVE(retro_unserialize);
    RESOLVE(retro_load_game);
    RESOLVE(retro_unload_game);
    RESOLVE(retro_set_environment);
    RESOLVE(retro_set_video_refresh);
    RESOLVE(retro_set_audio_sample);
    RESOLVE(retro_set_audio_sample_batch);
    RESOLVE(retro_set_input_poll);
    RESOLVE(retro_set_input_state);

    // Optional — cores expose these for save-RAM (.srm) persistence
    // via RETRO_MEMORY_SAVE_RAM.
    s_retro_get_memory_data = reinterpret_cast<retro_get_memory_data_t>(
        dlsym(s_coreLib, "retro_get_memory_data"));
    s_retro_get_memory_size = reinterpret_cast<retro_get_memory_size_t>(
        dlsym(s_coreLib, "retro_get_memory_size"));

    #undef RESOLVE

    LOGI("All retro_* symbols resolved");
    return true;
}

// ---------------------------------------------------------------------------
// libretro callbacks
// ---------------------------------------------------------------------------
static void libretroLog(retro_log_level level, const char* fmt, ...) {
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case RETRO_LOG_ERROR: prio = ANDROID_LOG_ERROR; break;
        case RETRO_LOG_WARN:  prio = ANDROID_LOG_WARN;  break;
        case RETRO_LOG_DEBUG: prio = ANDROID_LOG_DEBUG; break;
        default: break;
    }
    va_list ap;
    va_start(ap, fmt);
    __android_log_vprint(prio, "altcore", fmt, ap);
    va_end(ap);
}

static bool cb_environment(unsigned cmd, void* data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            if (data) *static_cast<bool*>(data) = true;
            return true;

        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
            if (data) {
                s_pixelFormat = *static_cast<const unsigned*>(data);
                LOGI("Pixel format set: %u (0=0RGB1555, 1=XRGB8888, 2=RGB565)",
                     s_pixelFormat);
            }
            return true;

        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            if (data) {
                auto* log = static_cast<retro_log_callback*>(data);
                log->log = libretroLog;
            }
            return true;

        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_systemDir.c_str();
            LOGI("GET_SYSTEM_DIRECTORY -> %s", s_systemDir.c_str());
            return !s_systemDir.empty();

        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_saveDir.c_str();
            return !s_saveDir.empty();

        case RETRO_ENVIRONMENT_GET_CONTENT_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_systemDir.c_str();
            return !s_systemDir.empty();

        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
#ifdef RETRO_ENVIRONMENT_SET_CONTENT_INFO_OVERRIDE
        case RETRO_ENVIRONMENT_SET_CONTENT_INFO_OVERRIDE:
#endif
        case RETRO_ENVIRONMENT_SET_VARIABLES:
            return true;

        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:
            if (data) *static_cast<unsigned*>(data) = 1;
            return true;

        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL:
            return true;

        case RETRO_ENVIRONMENT_SET_GEOMETRY:
            return true;

        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
            if (data) {
                auto* av2 = static_cast<retro_system_av_info*>(data);
                if (av2->timing.sample_rate > 8000) {
                    s_sampleRate = (int)av2->timing.sample_rate;
                    // Default audio — passthrough, no TV-mode resampling.
                    s_resampler.init(s_sampleRate, s_sampleRate);
                }
                if (av2->timing.fps > 10.0) {
                    s_refreshRate = av2->timing.fps;
                }
                LOGI("SET_SYSTEM_AV_INFO: %d Hz, %.4f fps", s_sampleRate, s_refreshRate);
            }
            return true;

        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
            if (data) *static_cast<int*>(data) = 3;
            return true;

        case RETRO_ENVIRONMENT_SET_MESSAGE: {
            if (data) {
                auto* msg = static_cast<const retro_message*>(data);
                if (msg && msg->msg) {
                    s_coreMessage = msg->msg;
                    LOGI("Core message: %s", msg->msg);
                }
            }
            return true;
        }

        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            if (!data) return false;
            auto* var = static_cast<retro_variable*>(data);
            if (!var->key) return false;
            std::lock_guard<std::mutex> lk(s_optMtx);
            auto it = s_options.find(var->key);
            if (it != s_options.end()) {
                var->value = it->second.c_str();
                return true;
            }
            return false;
        }

        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            if (data) {
                *static_cast<bool*>(data) = s_optionsChanged.exchange(false,
                    std::memory_order_acq_rel);
            }
            return true;

        case RETRO_ENVIRONMENT_GET_VFS_INTERFACE:
            return false;

        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            return false;

        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS:
            return false;

        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
            return true;

        case RETRO_ENVIRONMENT_GET_LANGUAGE:
            if (data) *static_cast<unsigned*>(data) = RETRO_LANGUAGE_ENGLISH;
            return true;

        case RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK: {
            // v8 (ported from dos_loader.cpp): the core registers a keyboard
            // callback so it receives key-down / key-up events. We store it
            // and invoke it from keyboardDown() / keyboardUp(). Without
            // this, DOSBox-SVN never sees key events — making all keys
            // appear "dead" even though s_keysDown[] is updated.
            if (data) {
                auto* cb = static_cast<const retro_keyboard_callback*>(data);
                s_keyboardCallback = cb ? cb->callback : nullptr;
                LOGI("Keyboard callback registered: %p", s_keyboardCallback);
            }
            return true;
        }

        default:
            return false;
    }
}

static void cb_video(const void* data, unsigned width, unsigned height, size_t pitch) {
    if (!data) return;

    // FPS HUD：真实提交帧计数（仅核心渲染出新帧时才计）
    s_presentedFrames.fetch_add(1, std::memory_order_relaxed);

    s_videoW = width;
    s_videoH = height;

    {
        std::lock_guard<std::mutex> lk(s_frameMtx);

        const size_t need = (size_t)width * height;
        if (s_frameW != width || s_frameH != height || s_frame.size() < need) {
            s_frame.resize(need);
            s_frameW = width;
            s_frameH = height;
        }

        if (s_pixelFormat == RETRO_PIXEL_FORMAT_XRGB8888) {
            // NEON bulk conversion (16 px/iter, see core_shared.h) — the old
            // scalar per-pixel loop cost several ms/frame on big frames.
            coreshared::convertXrgbRowsToArgb(
                s_frame.data(),
                static_cast<const uint32_t*>(data),
                pitch / sizeof(uint32_t), width,
                width, height);
        } else if (s_pixelFormat == RETRO_PIXEL_FORMAT_RGB565) {
            const uint16_t* src = static_cast<const uint16_t*>(data);
            const size_t stride = pitch / sizeof(uint16_t);
            for (unsigned y = 0; y < height; ++y) {
                const uint16_t* srow = src + y * stride;
                uint32_t* drow = s_frame.data() + (size_t)y * width;
                for (unsigned x = 0; x < width; ++x) {
                    uint16_t px = srow[x];
                    uint32_t r5 = (px >> 11) & 0x1F;
                    uint32_t g6 = (px >> 5)  & 0x3F;
                    uint32_t b5 = px & 0x1F;
                    uint32_t r = (r5 << 3) | (r5 >> 2);
                    uint32_t g = (g6 << 2) | (g6 >> 4);
                    uint32_t b = (b5 << 3) | (b5 >> 2);
                    drow[x] = 0xFF000000u | (r << 16) | (g << 8) | b;
                }
            }
        } else {
            const uint16_t* src = static_cast<const uint16_t*>(data);
            const size_t stride = pitch / sizeof(uint16_t);
            for (unsigned y = 0; y < height; ++y) {
                const uint16_t* srow = src + y * stride;
                uint32_t* drow = s_frame.data() + (size_t)y * width;
                for (unsigned x = 0; x < width; ++x) {
                    uint16_t px = srow[x];
                    uint32_t r5 = (px >> 10) & 0x1F;
                    uint32_t g5 = (px >> 5)  & 0x1F;
                    uint32_t b5 = px & 0x1F;
                    uint32_t r = (r5 << 3) | (r5 >> 2);
                    uint32_t g = (g5 << 3) | (g5 >> 2);
                    uint32_t b = (b5 << 3) | (b5 >> 2);
                    drow[x] = 0xFF000000u | (r << 16) | (g << 8) | b;
                }
            }
        }
        s_newFrame.store(true, std::memory_order_release);
    }

    // Fast-forward frame skip — same pattern as fbneo_loader.
    if (s_fastForward.load(std::memory_order_relaxed)) {
        int skip = s_ffMaxSkip.load(std::memory_order_relaxed);
        if (skip > 0 && s_ffFrameSkip.fetch_add(1, std::memory_order_relaxed) % skip != 0)
            return;
    } else {
        s_ffFrameSkip.store(0, std::memory_order_relaxed);
    }

    // ★ v24: 帧尺寸变化时同步窗口 buffer geometry（快速缩放路径）。
    //   NEON 2x 增强激活 / 游戏切换视频模式时核心输出尺寸会变（上游
    //   gpu_neon 增强按 2x 输出，上限 1024x512）；buffer geometry 只在挂载
    //   Surface 时设过一次的话，新旧尺寸失配 → 增强帧被裁/被拒 →
    //   “高清分辨率开了没反应”。持窗锁重设（与 setHighQualityScaling
    //   同一锁纪律）；高质量缩放路径 buffer 恒为窗口尺寸（0,0），无需跟随。
    //   ★ 分辨率倍数激活时本预同步跳过：blit 尺寸是放大后的尺寸，由下方
    //     blitToSurface 持同一窗锁设置（此处先设原生尺寸再被覆盖纯属浪费）。
    const int resScaleReq = s_resScale.load(std::memory_order_relaxed);
    const int filterEarly = s_videoFilter.load(std::memory_order_relaxed);
    // XBR/HQX 像素滤镜自带 2x/4x 放大（filter 4/5/6/7/8/9/10），与分辨率
    // 倍数互斥；高质量缩放路径已按窗口尺寸逐像素放大，同样跳过。
    const bool pixelUpscaleFilter =
        (filterEarly >= 4 && filterEarly <= 10);
    int resScaleEff = 0;
    if (resScaleReq > 1 && !pixelUpscaleFilter &&
        !s_highQualityScaling.load(std::memory_order_relaxed)) {
        // 按帧尺寸收敛倍数：上限 2560x1600（再高无显示收益）。
        resScaleEff = resScaleReq;
        while (resScaleEff > 1 &&
               ((int)width * resScaleEff > kScaleMaxOutW ||
                (int)height * resScaleEff > kScaleMaxOutH)) {
            resScaleEff--;
        }
    }
    if (!s_highQualityScaling.load(std::memory_order_relaxed) && resScaleEff <= 1) {
        std::lock_guard<std::mutex> lk(s_windowMtx);
        if (s_window && (s_geomW != width || s_geomH != height)) {
            ANativeWindow_setBuffersGeometry(
                s_window, (int)width, (int)height, WINDOW_FORMAT_RGBA_8888);
            s_geomW = width;
            s_geomH = height;
        }
    }

    // ★ 分辨率倍数（前端整数放大）：把核心输出按 N 倍最近邻放大后整帧上屏。
    //   窗口 buffer 变为 N× 原生尺寸，系统合成器只需 ≤1.5x 的轻微缩放即可
    //   铺满屏幕 —— 像素边缘保持锐利（对比直接把 320x240 buffer 交给合成器
    //   做 ~4.5x 双线性的“糊成一片”）。nearest 无融合计算，CPU 开销极低
    //   （行级 memcpy × N）；对 2D/CG/FMV/高分辨率模式全部立即生效 ——
    //   这正是上游 NEON 2x 增强（仅 3D、仅 ≤512x256、需重进游戏）做不到的。
    if (resScaleEff > 1) {
        const size_t outW = (size_t)width * resScaleEff;
        const size_t outH = (size_t)height * resScaleEff;
        if (s_resScaleBuf.size() < outW * outH) {
            s_resScaleBuf.resize(outW * outH);
        }
        const uint32_t* src = s_frame.data();
        uint32_t* dst = s_resScaleBuf.data();
        for (unsigned y = 0; y < height; ++y) {
            const uint32_t* srow = src + (size_t)y * width;
            // 源行 y 展开到输出行 y*N：行内逐像素 × N 展开，再整行复制
            // N-1 次 —— 行内重复展开 + 行间 memcpy，两级都缓存友好。
            uint32_t* drow = dst + (size_t)y * resScaleEff * outW;
            for (unsigned x = 0; x < width; ++x) {
                const uint32_t px = srow[x];
                uint32_t* d = drow + (size_t)x * resScaleEff;
                for (int k = 0; k < resScaleEff; ++k) d[k] = px;
            }
            for (int rep = 1; rep < resScaleEff; ++rep) {
                std::memcpy(dst + ((size_t)y * resScaleEff + (size_t)rep) * outW,
                            drow, outW * sizeof(uint32_t));
            }
        }
        coreshared::blitToSurface(s_window, s_windowMtx,
                      s_resScaleBuf.data(),
                      (unsigned)outW, (unsigned)outH, outW,
                      false);
        return;
    }

    const int filter = filterEarly;
    coreshared::applyFilterAndBlit(
        s_window, s_windowMtx,
        s_frame.data(), width, height, width,
        filter,
        s_xbrBuffer2x, s_xbrBuffer4x, s_xbrMidBuffer,
        (unsigned)kMaxW, (unsigned)kMaxH,
        s_highQualityScaling.load(std::memory_order_relaxed));
}

static void cb_audio_sample(int16_t left, int16_t right) {
    int16_t pair[2] = {left, right};
    s_audio.push(pair, 2);
}

static size_t cb_audio_batch(const int16_t* data, size_t frames) {
    s_audio.push(data, frames * 2);
    return frames;
}

static void cb_input_poll() { /* state is read on demand */ }

static int16_t cb_input_state(unsigned port, unsigned device,
                              unsigned index, unsigned id) {
    // RETRO_DEVICE_KEYBOARD (ported from dos_loader.cpp): full keyboard
    // state for DOSBox-SVN. Any core may query it; non-DOS cores ignore it.
    if (device == RETRO_DEVICE_KEYBOARD) {
        if (id < kKeyArraySize) {
            return s_keysDown[id].load(std::memory_order_relaxed) ? 1 : 0;
        }
        return 0;
    }
    // RETRO_DEVICE_ANALOG: report stick axes from the analog holders
    // (fed by virtual stick / hardware axes / key-mapped directions).
    // Games probe the analog device type — real axis values now
    // enable analog-only features AND actual analog control.
    if (device == RETRO_DEVICE_ANALOG) {
        if (id <= 3 && port == 0) {
            // id: 0=LX 1=LY 2=RX 3=RY（index 0 = 左杆，1 = 右杆 —— 两者都读
            // (same holder: cores that answer both query styles)
            switch (id) {
                case 0: return s_ana1x.load(std::memory_order_relaxed);
                case 1: return s_ana1y.load(std::memory_order_relaxed);
                case 2: return s_ana1rx.load(std::memory_order_relaxed);
                case 3: return s_ana1ry.load(std::memory_order_relaxed);
            }
            return 0;
        }
        if (id <= 3) return 0;          // 其余端口无轴（保持中性）
        // Fall through for joypad-style ids (start/select/etc.) so Start+Select
        // analog-mode combos still work.
        device = RETRO_DEVICE_JOYPAD;
    }
    if (device != RETRO_DEVICE_JOYPAD) return 0;
    // PS1 supports up to 4 players via standard ports (8 with dual Multitap).
    const uint16_t bits = (port == 0) ? s_pad1.load(std::memory_order_relaxed)
                         : (port == 1) ? s_pad2.load(std::memory_order_relaxed)
                         : (port == 2) ? s_pad3.load(std::memory_order_relaxed)
                         : (port == 3) ? s_pad4.load(std::memory_order_relaxed)
                                       : 0;
    if (id >= 16) return 0;
    return (bits >> id) & 1;
}

// ---------------------------------------------------------------------------
// Apply any controller-port device switch queued by setPortDevice() before
// running the next frame. Executed on the emulation thread only.
// ---------------------------------------------------------------------------
static void applyPendingPortDevicesLockedStep() {
    uint32_t pending = s_pendingPortDevices.load(std::memory_order_acq_rel);
    if ((pending >> 24) == 0xFF || !s_retro_set_controller_port_device) return;
    for (int port = 0; port < 4; ++port) {
        unsigned dev = (pending >> (port * 8)) & 0xFFu;
        if (dev == 0xFF) dev = RETRO_DEVICE_JOYPAD;
        s_retro_set_controller_port_device((unsigned)port, dev);
        LOGI("Controller port %d -> device %u", port, dev);
    }
    s_pendingPortDevices.store(0xFFu << 24, std::memory_order_release);
}

// ---------------------------------------------------------------------------
// File-extension helpers for loadFromFile.
// Returns lowercased extension (without the dot) of `path`, or "" if none.
// ---------------------------------------------------------------------------
static std::string getExtensionLower(const std::string& path) {
    size_t dot = path.find_last_of('.');
    if (dot == std::string::npos) return "";
    std::string ext = path.substr(dot + 1);
    std::transform(ext.begin(), ext.end(), ext.begin(),
                   [](unsigned char c){ return (char)std::tolower(c); });
    return ext;
}

// Returns true if `ext` is a format the core must open by path (it
// parses the file itself). For these formats we DO NOT pre-load the file
// into memory — that would break multi-track .bin/.cue pairs, .chd/.pbp
// compressed images, and .zip ROM sets (MAME 2003-Plus opens the zip
// itself to pick the right ROM files inside).
static bool isPathOnlyFormat(const std::string& ext) {
    return ext == "cue" || ext == "bin" || ext == "chd" ||
           ext == "pbp" || ext == "m3u" || ext == "ecm" ||
           ext == "img" || ext == "iso" || ext == "mdf" ||
           ext == "ccd" || ext == "zip";
}

// ---------------------------------------------------------------------------
// Public API
// ---------------------------------------------------------------------------
std::string loadFromFile(const std::string& path, int& regionOut) {
    regionOut = 0;

    if (!loadCoreLib()) {
        return s_coreError.empty()
            ? "Failed to load alternative core library"
            : s_coreError;
    }

    if (!s_loaded) {
        s_retro_set_environment(cb_environment);
        s_retro_set_video_refresh(cb_video);
        s_retro_set_audio_sample(cb_audio_sample);
        s_retro_set_audio_sample_batch(cb_audio_batch);
        s_retro_set_input_poll(cb_input_poll);
        s_retro_set_input_state(cb_input_state);

        s_retro_init();
        s_loaded = true;
        LOGI("Alt core initialized: %s (API version %u)",
             s_coreLibPath.c_str(), s_retro_api_version());
    }

    if (s_gameLoaded) {
        // Persist save RAM (.srm) BEFORE unloading the previous game.
        if (!s_lastRomPath.empty() && s_retro_get_memory_data && s_retro_get_memory_size) {
            void* nvram = s_retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
            size_t nvramSize = s_retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
            coreshared::saveSramToDisk(nvram, nvramSize, s_saveDir, s_lastRomPath, s_saveName);
        }
        s_retro_unload_game();
        s_gameLoaded = false;
    }

    s_audio.reset();
    s_resampler.reset();

    const std::string ext = getExtensionLower(path);
    const bool pathOnly = isPathOnlyFormat(ext);

    // Store path in a static variable so gameInfo.path points to stable
    // memory that outlives the JNI GetStringUTFChars / ReleaseStringUTFChars
    // cycle. Cores may read gameInfo.path asynchronously (e.g. for
    // save-state naming), and using the transient cpath pointer caused a
    // strlen-on-null crash when the JNI string was released first.
    s_romPath = path;

    retro_game_info gameInfo{};
    gameInfo.path = s_romPath.c_str();
    gameInfo.data = nullptr;
    gameInfo.size = 0;
    gameInfo.meta = nullptr;

    // For path-only formats (.cue/.bin/.chd/.pbp/.m3u/.ecm/.img/.iso/
    // .mdf/.ccd/.zip), pass the path directly — the core opens the file
    // itself so it can parse the TOC, locate multi-track .bin files
    // referenced by the .cue, decompress .chd/.pbp streams, or pick ROMs
    // inside a .zip set. Pre-loading such a file into memory would break
    // this. No memory-based fallback for path-only formats.
    bool ok = s_retro_load_game(&gameInfo);

    // For other formats, fall back to loading the file into memory and
    // passing data + size to the core. This is the standard libretro
    // behavior for ROMs that the core reads from memory.
    if (!ok && !pathOnly) {
        FILE* fp = fopen(path.c_str(), "rb");
        if (fp) {
            fseek(fp, 0, SEEK_END);
            long sz = ftell(fp);
            fseek(fp, 0, SEEK_SET);
            if (sz > 0 && sz < 32 * 1024 * 1024) {  // 32 MB cap for in-memory ROMs
                std::vector<uint8_t> buf(sz);
                size_t rd = fread(buf.data(), 1, sz, fp);
                fclose(fp);
                if (rd == (size_t)sz) {
                    gameInfo.data = buf.data();
                    gameInfo.size = sz;
                    ok = s_retro_load_game(&gameInfo);
                }
            } else {
                fclose(fp);
            }
        }
    }

    if (!ok) {
        s_coreError = "retro_load_game() failed for: " + path;
        if (!s_coreMessage.empty()) {
            s_coreError += " (";
            s_coreError += s_coreMessage;
            s_coreError += ")";
            s_coreMessage.clear();
        }
        // Generic hint for the user (shown via lastError()): the most
        // common causes are a missing BIOS/system file for this core, an
        // incomplete ROM (e.g. a .bin without its .cue, or a MAME zip from a
        // different ROM set version), or an unsupported file format.
        s_coreError += "\n\nPossíveis causas: arquivo de BIOS/sistema "
                        "ausente, ROM incompleta (ex.: .bin sem o .cue, ou "
                        "um .zip de outro conjunto de ROMs), ou formato "
                        "não suportado por este núcleo.";
        LOGE("%s", s_coreError.c_str());
        return s_coreError;
    }

    s_gameLoaded = true;
    s_lastRomPath = path;

    // Load save RAM (.srm) from disk into the core's SAVE_RAM region.
    if (s_retro_get_memory_data && s_retro_get_memory_size) {
        void* nvram = s_retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
        size_t nvramSize = s_retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
        coreshared::loadSramFromDisk(nvram, nvramSize, s_saveDir, path, s_saveName);
    }

    // Set up 4 controller ports with standard JOYPAD device.
    // Controller types (digital vs analog) are set via
    // RETRO_ENVIRONMENT_SET_CONTROLLER_PORT_DEVICE, not core options.
    // We default to RETRO_DEVICE_JOYPAD (digital pad) on all 4 ports;
    // AltCoreEngine switches a port to RETRO_DEVICE_ANALOG when the
    // game/profile requests analog sticks.
    if (s_retro_set_controller_port_device) {
        s_retro_set_controller_port_device(0, RETRO_DEVICE_JOYPAD);
        s_retro_set_controller_port_device(1, RETRO_DEVICE_JOYPAD);
        s_retro_set_controller_port_device(2, RETRO_DEVICE_JOYPAD);
        s_retro_set_controller_port_device(3, RETRO_DEVICE_JOYPAD);
    }

    retro_system_av_info av{};
    s_retro_get_system_av_info(&av);
    s_sampleRate = (int)av.timing.sample_rate;
    s_refreshRate = (av.timing.fps > 10.0) ? av.timing.fps : 60.0;
    s_region = (av.timing.fps < 55.0) ? 1 : 0;
    regionOut = s_region;
    s_videoW = av.geometry.base_width;
    s_videoH = av.geometry.base_height;
    s_aspectRatio = av.geometry.aspect_ratio;

    {
        std::lock_guard<std::mutex> lk(s_frameMtx);
        s_frameW = av.geometry.base_width;
        s_frameH = av.geometry.base_height;
        if (s_frameW == 0) s_frameW = 320;
        if (s_frameH == 0) s_frameH = 240;
        s_frame.assign((size_t)s_frameW * s_frameH, 0xFF000000u);
    }

    s_audio.reset();
    s_newFrame.store(false);

    if (s_sampleRate > 0) {
        // Default audio output — pure passthrough (src == dst), no TV-mode
        // 48kHz forced resampling. AudioTrack opens at the core's own rate.
        s_resampler.init(s_sampleRate, s_sampleRate);
        LOGI("Audio passthrough: %d Hz (ratio=%.6f, active=%d)",
             s_sampleRate, s_resampler.ratio, s_resampler.active ? 1 : 0);
    }

    LOGI("Alt-core ROM loaded: %s  rate=%d  fps=%.2f  region=%d  geom=%ux%u  max=%ux%u",
         path.c_str(), s_sampleRate, av.timing.fps, s_region,
         av.geometry.base_width, av.geometry.base_height,
         av.geometry.max_width, av.geometry.max_height);
    return "";
}


void cheatRamRegions(void** sysRam, size_t* sysSize,
                     void** saveRam, size_t* saveSize) {
    if (sysRam) *sysRam = nullptr;
    if (sysSize) *sysSize = 0;
    if (saveRam) *saveRam = nullptr;
    if (saveSize) *saveSize = 0;
    if (!s_loaded) return;
    if (sysRam) *sysRam = s_retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM);
    if (sysSize) *sysSize = s_retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM);
    if (saveRam) *saveRam = s_retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (saveSize) *saveSize = s_retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
}

void unload() {
    if (s_loaded) {
        if (s_gameLoaded) {
            // Persist memory card (MCD) BEFORE unloading.
            if (!s_lastRomPath.empty() && s_retro_get_memory_data && s_retro_get_memory_size) {
                void* nvram = s_retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
                size_t nvramSize = s_retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
                coreshared::saveSramToDisk(nvram, nvramSize, s_saveDir, s_lastRomPath, s_saveName);
            }
            s_retro_unload_game();
            s_gameLoaded = false;
        }
        s_retro_deinit();
        s_loaded = false;
    }
    s_sampleRate = 0;
    s_refreshRate = 60.0;
    s_region = 0;
    s_audio.reset();
    s_resampler.reset();
    s_newFrame.store(false);
    s_presentedFrames.store(0, std::memory_order_relaxed);
    s_pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;
    {
        std::lock_guard<std::mutex> lk(s_frameMtx);
        s_frame.clear();
        s_frameW = 0;
        s_frameH = 0;
    }
    // ★ 分辨率倍数缓冲释放（最多 ~16MB，退出游戏时回收；倍数设置本身
    //   跨游戏保留 —— 用户偏好的清晰度档位不因换游戏被重置）。
    s_resScaleBuf.clear();
    s_resScaleBuf.shrink_to_fit();
    s_videoW = 320;
    s_videoH = 240;
    s_lastRomPath.clear();
    s_saveName.clear();
    s_pad1.store(0, std::memory_order_relaxed);
    s_pad2.store(0, std::memory_order_relaxed);
    s_pad3.store(0, std::memory_order_relaxed);
    s_pad4.store(0, std::memory_order_relaxed);

    // ★ 与 fbneo_loader 同款"关闭后再打开闪退"预防性修复：dlclose 核心
    // 库，下次 loadFromFile 重新 dlopen —— 核心静态状态完全归零。
    // libretro 核心在 RetroArch 中同样按内容关闭 → dlclose 的生命周期
    // 运行，重新打开时 dynarec/内存池静态全部重建。
    // v8: este dlclose é o que permite trocar de núcleo alternativo sem
    // reiniciar o app — o próximo loadFromFile() abre outra .so.
    if (s_coreLib) {
        LOGI("dlclose(%s) — full core state reset", s_coreLibPath.c_str());
        dlclose(s_coreLib);
        s_coreLib = nullptr;
    }
}

void resetEmulation(bool /*hard*/) {
    if (s_loaded && s_gameLoaded) s_retro_reset();
}

void stepFrame() {
    if (!s_loaded || !s_gameLoaded) return;
    applyPendingPortDevicesLockedStep();
    s_retro_run();
}

// 读取并清零自上次轮询以来核心真实提交的帧数（FPS HUD 用）。
int pollPresentedFrames() {
    return s_presentedFrames.exchange(0, std::memory_order_acq_rel);
}

void setPortDevice(int port, int device) {
    if (port < 0 || port > 3) return;
    uint32_t next = s_pendingPortDevices.load(std::memory_order_relaxed);
    next = (next & ~(0xFFu << (port * 8))) |
           ((uint32_t)(device & 0xFF) << (port * 8));
    next &= 0x00FFFFFFu;                    // clear "no pending" flag byte
    s_pendingPortDevices.store(next, std::memory_order_acq_rel);
}

double videoRefreshRate() { return s_refreshRate; }

bool copyFramebufferARGB(uint32_t* out, int w, int h) {
    if (!out) return false;
    if (!s_loaded || !s_gameLoaded || s_frame.empty()) {
        std::memset(out, 0, (size_t)w * h * sizeof(uint32_t));
        return false;
    }
    std::lock_guard<std::mutex> lk(s_frameMtx);
    const int cw = (w < (int)s_frameW) ? w : (int)s_frameW;
    const int ch = (h < (int)s_frameH) ? h : (int)s_frameH;
    for (int y = 0; y < ch; ++y) {
        std::memcpy(out + (size_t)y * w,
                    s_frame.data() + (size_t)y * s_frameW,
                    (size_t)cw * sizeof(uint32_t));
    }
    return s_newFrame.exchange(false, std::memory_order_acq_rel);
}

int readAudio(int16_t* out, int maxFrames) {
    if (!s_loaded || !s_gameLoaded) return 0;
    return s_resampler.readResampled(s_audio, out, maxFrames);
}

int audioSampleRate() { return s_sampleRate; }
int audioTargetSampleRate() { return s_sampleRate; }  // default audio == core rate

void setControllerInput(int port, uint16_t bits) {
    if (port == 0)      s_pad1.store(bits, std::memory_order_relaxed);
    else if (port == 1) s_pad2.store(bits, std::memory_order_relaxed);
    else if (port == 2) s_pad3.store(bits, std::memory_order_relaxed);
    else if (port == 3) s_pad4.store(bits, std::memory_order_relaxed);
}

// ★★ Analog stick axes (port 0; other ports ignored — local 1P)
void setControllerAnalog(int port, int lx, int ly, int rx, int ry) {
    if (port != 0) return;
    s_ana1x.store((int16_t)lx,  std::memory_order_relaxed);
    s_ana1y.store((int16_t)ly,  std::memory_order_relaxed);
    s_ana1rx.store((int16_t)rx, std::memory_order_relaxed);
    s_ana1ry.store((int16_t)ry, std::memory_order_relaxed);
}

// v8 keyboard injection (ported from dos_loader.cpp keyboardDown/Up).
// Updates the pressed-keys array AND forwards the event to the core's
// keyboard callback. `keyCode` is a libretro RETROK_* code.
void keyboardDown(int keyCode, int /*modifiers*/) {
    if (keyCode >= 0 && keyCode < kKeyArraySize) {
        s_keysDown[keyCode].store(true, std::memory_order_relaxed);
    }
    if (s_keyboardCallback) {
        s_keyboardCallback(true, (unsigned)keyCode, 0, (uint16_t)0);
    }
}

void keyboardUp(int keyCode, int /*modifiers*/) {
    if (keyCode >= 0 && keyCode < kKeyArraySize) {
        s_keysDown[keyCode].store(false, std::memory_order_relaxed);
    }
    if (s_keyboardCallback) {
        s_keyboardCallback(false, (unsigned)keyCode, 0, (uint16_t)0);
    }
}

void setPaths(const std::string& systemDir, const std::string& saveDir) {
    s_systemDir = systemDir;
    s_saveDir = saveDir;
}

void setSaveName(const std::string& name) {
    s_saveName = name;
    LOGI("Alt-core save name set: '%s'", name.c_str());
}

void setCoreLibPath(const std::string& path) {
    s_coreLibPath = path;
    LOGI("Core lib path set: %s", s_coreLibPath.c_str());
}

void applyRegion(int /*region*/) { /* region is auto-detected at load */ }
void applySampleRate(int /*hz*/) { /* fixed by the core */ }
void applySpeed(float multiplier) {
    s_fastForward.store(multiplier > 1.0f, std::memory_order_relaxed);
    s_ffMaxSkip.store((int)multiplier, std::memory_order_relaxed);
    s_ffFrameSkip.store(0, std::memory_order_relaxed);
}

void saveStateToPath(int /*slot*/, const std::string& path) {
    if (!s_loaded || !s_gameLoaded || !s_retro_serialize) return;
    size_t sz = s_retro_serialize_size();
    if (sz == 0) return;
    std::vector<uint8_t> buf(sz);
    if (!s_retro_serialize(buf.data(), sz)) { LOGE("retro_serialize failed"); return; }
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) { LOGE("Cannot open save state for write: %s", path.c_str()); return; }
    std::fwrite(buf.data(), 1, sz, f);
    std::fclose(f);
}

bool loadStateFromPath(int /*slot*/, const std::string& path) {
    if (!s_loaded || !s_gameLoaded || !s_retro_unserialize) return false;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (sz <= 0) { std::fclose(f); return false; }
    std::vector<uint8_t> buf((size_t)sz);
    size_t rd = std::fread(buf.data(), 1, (size_t)sz, f);
    std::fclose(f);
    if (rd != (size_t)sz) return false;
    if (!s_retro_unserialize(buf.data(), sz)) { LOGE("retro_unserialize failed"); return false; }
    return true;
}

void setSurface(void* nativeWindow) {
    coreshared::setSurface(s_window, s_windowMtx, nativeWindow);
    if (nativeWindow) {
        if (s_highQualityScaling.load(std::memory_order_relaxed)) {
            ANativeWindow_setBuffersGeometry(s_window, 0, 0, WINDOW_FORMAT_RGBA_8888);
            s_geomW = 0;
            s_geomH = 0;
        } else {
            // ★ v24: 挂载时即按当前视频尺寸设置 geometry 并记录 ——
            //   后续帧尺寸变化由 cb_video 同步（见上文）。
            ANativeWindow_setBuffersGeometry(
                s_window, (int)s_videoW, (int)s_videoH, WINDOW_FORMAT_RGBA_8888);
            s_geomW = s_videoW;
            s_geomH = s_videoH;
        }
        LOGI("Surface attached (pixelFormat=%u, surface=RGBA_8888, hqScaling=%d, geom=%ux%u)",
             s_pixelFormat, s_highQualityScaling.load() ? 1 : 0, s_videoW, s_videoH);
    } else {
        s_geomW = 0;
        s_geomH = 0;
        LOGI("Surface detached");
    }
}

void setHighQualityScaling(bool enabled) {
    s_highQualityScaling.store(enabled, std::memory_order_relaxed);
    std::lock_guard<std::mutex> lk(s_windowMtx);
    if (s_window) {
        if (enabled) {
            ANativeWindow_setBuffersGeometry(s_window, 0, 0, WINDOW_FORMAT_RGBA_8888);
            s_geomW = 0;
            s_geomH = 0;
        } else {
            ANativeWindow_setBuffersGeometry(s_window, s_videoW, s_videoH, WINDOW_FORMAT_RGBA_8888);
            s_geomW = s_videoW;
            s_geomH = s_videoH;
        }
    }
    LOGI("High-quality scaling: %s", enabled ? "ON" : "OFF");
}

void setCoreOption(const std::string& key, const std::string& value) {
    {
        std::lock_guard<std::mutex> lk(s_optMtx);
        s_options[key] = value;
    }
    s_optionsChanged.store(true, std::memory_order_release);
    LOGI("Core option set: %s = %s", key.c_str(), value.c_str());
}

int videoWidth()  { return (int)s_videoW; }
int videoHeight() { return (int)s_videoH; }

void videoAspectRatio(int& num, int& den) {
    // Prefer the core's own reported aspect ratio (e.g. 4:3 for most 2D
    // cores, 16:9 for some DOSBox modes); fall back to 4:3 when the core
    // reports none. Returned as a x1000 fraction to avoid a GCD helper.
    if (s_aspectRatio > 0.1f) {
        num = (int)(s_aspectRatio * 1000.0f + 0.5f);
        den = 1000;
    } else {
        num = 4;
        den = 3;
    }
}

void setVideoFilter(int filter) {
    s_videoFilter.store(filter, std::memory_order_relaxed);
    LOGI("Video filter set: %d", filter);
}

// ★ 分辨率倍数（前端整数放大）：UI 线程可随时调用（原子写），下一帧
//   cb_video 即按新倍数呈现 —— 无需重进游戏，对 2D/CG/FMV 全部生效。
void setResolutionScale(int scale) {
    int s = scale;
    if (s < 1) s = 1;
    if (s > 4) s = 4;
    s_resScale.store(s, std::memory_order_relaxed);
    LOGI("Resolution scale set: %dx", s);
}

bool isCoreLoaded() {
    return s_coreLib != nullptr;
}

} // namespace altcore::rom
