// SPDX-License-Identifier: MIT
// JNI bridge for the v8 generic ALTERNATIVE cores (libaltcore.so).
//
// Thin wrapper around the libretro frontend in altcore_loader.cpp. Kotlin
// owns the emulation thread and pulls frames / audio on demand — same
// pull-model as the NES / SNES / GBA / FBNeo bridges. One bridge drives
// every alt core; the core .so is selected at runtime via
// AltCoreNative.setCoreLibPath().
//
// All alt cores use the standard 12-button libretro gamepad layout (same
// bit layout as SNES). The bridge therefore only needs setPad1/2/3/4(int)
// for input — no keyboard / mouse injection (analog stick support is
// available via RETRO_DEVICE_ANALOG + setAnalog1).
//
// Video resolution is dynamic (2D cores: 160x144 .. 512x478; DOSBox-SVN
// SVGA up to 1024x768). The frame buffer uses a std::vector that resizes
// as needed up to a hard cap of 1024x768.

#pragma once

#include <jni.h>
#include <stdint.h>
#include <string>

namespace altcore {

class Engine {
public:
    static Engine& instance();

    bool loadRom(const std::string& path);
    void unload();
    void reset(bool hard);
    void runFrame();
    void shutdown();

    // Standard libretro gamepad (port 0, RETRO_DEVICE_JOYPAD).
    //   bit0=A, bit1=B, bit2=Select, bit3=Start, bit4=Up, bit5=Down,
    //   bit6=Left, bit7=Right, bit8=X, bit9=Y, bit10=L, bit11=R
    // Each core maps these to its own console layout.
    // L2/R2/L3/R3 are not exposed via this 12-bit interface — they require
    // RETRO_DEVICE_ANALOG / a wider bitfield.
    void setPad1(int bits);
    // Second controller (port 1) — used for local 2-player. Same bit layout.
    void setPad2(int bits);
    // Third controller (port 2) — used for 3+ player games via Multitap.
    void setPad3(int bits);
    // Fourth controller (port 3) — used for 4+ player games via Multitap.
    // Only pads 1-4 are exposed here (covers the vast majority of
    // multiplayer titles).
    void setPad4(int bits);

    // ★★ Analog stick axes for player 1 (int16 per axis).
    //   Feeds cb_input_state's RETRO_DEVICE_ANALOG queries. Pair with
    //   setPortDevice(0, RETRO_DEVICE_ANALOG) ("analog" input device setting).
    //   Cores without analog support ignore the values.
    void setAnalog1(int lx, int ly, int rx, int ry);

    // Full keyboard injection (DOS alt core) — see altcore_loader.h.
    // `keyCode` is a libretro RETROK_* code.
    void injectKeyDown(int keyCode, int modifiers);
    void injectKeyUp(int keyCode, int modifiers);

    void setRegion(int region);
    void setSampleRate(int hz);
    void setFastForward(int speed);

    // Switch a controller port between RETRO_DEVICE_JOYPAD (standard digital)
    // and RETRO_DEVICE_ANALOG (analog sticks). Queued; applied on the emu thread.
    void setPortDevice(int port, int device);
    // Core-reported refresh rate (e.g. 59.82614 NTSC / 50.0 PAL / 60.0).
    double videoRefreshRate();
    // Read & clear the count of frames actually presented by the core since
    // the last poll (FPS HUD — real game output rate, not the paced loop rate).
    int pollPresentedFrames();

    void saveState(int slot, const std::string& dstPath);
    bool loadState(int slot, const std::string& srcPath);

    // Pull the latest frame into `out` (w*h uint32, 0xAARRGGBB).
    bool getFrameBuffer(uint32_t* out, int w, int h);

    // Pull up to maxFrames stereo frames (2 int16 each) into `out`.
    int  readAudio(int16_t* out, int maxFrames);

    int  audioSampleRate();
    int  audioTargetSampleRate();

    void setPaths(const std::string& systemDir, const std::string& saveDir);
    void setSaveName(const std::string& name);

    // --- Hardware-accelerated rendering ---
    void setSurface(jobject surface);

    // --- Core options ---
    void setCoreOption(const std::string& key, const std::string& value);

    // --- Video geometry ---
    int  videoWidth();
    int  videoHeight();

    // --- Video filter (frontend post-processing) ---
    void setVideoFilter(int filter);
    void setHighQualityScaling(bool enabled);

    // ★ 分辨率倍数（前端整数放大，1..4）—— 运行中热切换，下一帧生效。
    void setResolutionScale(int scale);

    std::string lastError() const { return lastError_; }

private:
    Engine() = default;
    std::string lastError_;
};

} // namespace altcore
