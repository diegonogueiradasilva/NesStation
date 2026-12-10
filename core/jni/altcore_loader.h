// SPDX-License-Identifier: MIT
// Generic libretro frontend surface for the v8 ALTERNATIVE cores.
// Derived from psx_loader.h — same stable C++ interface, parameterized by
// the core .so path (setCoreLibPath) instead of a hardcoded core name.
//
// One libaltcore.so drives ANY prebuilt libretro core: Nestopia (NES),
// bsnes (SNES), Gambatte (GB/GBC), VBA-Next (GBA), PicoDrive (MD/SMS/GG/
// 32X), Mednafen PCE Fast (PCE), SwanStation (PSX), DOSBox-SVN (DOS) and
// MAME 2003-Plus (Arcade). unload() dlclose()s the core library, so the
// next loadFromFile() can open a different core .so in the same process.
//
// Features (same as the PSX frontend it derives from):
//   * Runtime loading of the prebuilt libretro .so via dlopen()
//   * 12-button gamepad (RETRO_DEVICE_JOYPAD) on ports 0-3 + analog axes
//     on port 0 (RETRO_DEVICE_ANALOG)
//   * Dynamic ARGB frame buffer (up to 1024x768 — DOSBox SVGA max)
//   * Stereo audio ring buffer + resampler (shared implementation)
//   * Core options variable system (setCoreOption — pass-through; no
//     hardcoded defaults, each core uses its own upstream defaults)
//   * Pixel format conversion (XRGB8888 / RGB565 / 0RGB1555 -> ARGB)
//   * Hardware-accelerated rendering via ANativeWindow (SurfaceView)
//   * BIOS/system file lookup in the system directory (per-core; e.g.
//     SwanStation needs ps1 BIOS files, MAME needs its ROM sets)
//   * Save-RAM persistence via RETRO_MEMORY_SAVE_RAM (.srm alongside saves)
//
// All retro_* calls happen on a single emulation thread (see AltCoreEngine
// in Kotlin), so no extra internal locking is needed around the core
// itself. The frame and audio buffers are mutex-guarded because the UI /
// AudioTrack threads read them concurrently.

#pragma once
#include <string>
#include <cstdint>

namespace altcore::rom {

// Load a game with the currently selected alternative core (the .so
// set via setCoreLibPath). `path` is the ROM / disc image / ROM-set file.
// Path-only formats (.cue/.bin/.chd/.pbp/.m3u/.ecm/.img/.iso/.mdf/.ccd/
// .zip) are passed by path (the core opens them itself); other formats
// are tried by path first, then pre-loaded into memory on failure.
// Returns an empty string on success, an error message otherwise.
// `regionOut` receives 0 = NTSC, 1 = PAL (auto-detected from the core).
std::string loadFromFile(const std::string& path, int& regionOut);

void unload();

// v69 全核心金手指：取核心当前暴露的 SYSTEM_RAM / SAVE_RAM 区域指针。
// 指针归核心所有，仅在 emulation 线程的帧回调内使用；未加载游戏时两组均
// 返回 NULL/0（调用方按越界跳过处理）。见 shared/cheat_engine.h。
void cheatRamRegions(void** sysRam, size_t* sysSize,
                     void** saveRam, size_t* saveSize);

void resetEmulation(bool hard);
void stepFrame();

// 读取并清零自上次轮询以来核心真实提交（cb_video 非空）的帧数。
// FPS HUD 每秒轮询一次，得到的是游戏真实输出帧率（区别于被
// 帧率限制器凑出来的步进频率）。
int pollPresentedFrames();

// Queue a libretro controller-port device switch (RETRO_DEVICE_JOYPAD /
// RETRO_DEVICE_ANALOG ...). Applied on the emulation thread at the next
// stepFrame() — never directly from the caller thread.
void setPortDevice(int port, int device);
double videoRefreshRate();

bool copyFramebufferARGB(uint32_t* out, int w, int h);
int  readAudio(int16_t* out, int maxFrames);

int audioSampleRate();
int audioTargetSampleRate();

// Push controller state. `bits` layout (12 buttons, same as SNES):
//   bit0=A, bit1=B, bit2=Select, bit3=Start, bit4=Up, bit5=Down,
//   bit6=Left, bit7=Right, bit8=X, bit9=Y, bit10=L, bit11=R
// Each core maps these to its own console layout (e.g. NES: A/B,
// SNES: A/B/X/Y/L/R, PSX: Cross/Circle/Triangle/Square/L1/R1).
// L2 / R2 / L3 / R3 are only available on analog devices and require
// RETRO_DEVICE_ANALOG — not exposed via this 12-bit field.
// Supports up to 4 controllers via the standard 4 ports.
void setControllerInput(int port, uint16_t bits);

// ★★ Push analog stick axes (int16 per axis, -32768..32767).
//   cb_input_state reports these for RETRO_DEVICE_ANALOG queries id 0..3
//   (LX/LY/RX/RY) — combined with setPortDevice(port, RETRO_DEVICE_ANALOG)
//   this makes analog sticks fully drivable from Java (virtual stick /
//   hardware axes / key-mapped stick directions). Cores without analog
//   support ignore the values.
//   Port 0 only (local 1P); neutral = all zeros.
void setControllerAnalog(int port, int lx, int ly, int rx, int ry);

// v8: full keyboard injection (RETRO_DEVICE_KEYBOARD) — required by the
// DOS alternative core (DOSBox-SVN). Same mechanism as dos_loader.cpp:
// updates the pressed-keys array (polled via cb_input_state) AND forwards
// the event to the core's keyboard callback (registered via
// RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK) — DOSBox reads keys through the
// callback, so the array alone would leave keys "dead".
// `keyCode` is a libretro RETROK_* code (see DosKeys in DosNative.kt).
// Non-DOS alt cores ignore keyboard input.
void keyboardDown(int keyCode, int modifiers);
void keyboardUp(int keyCode, int modifiers);

// Set system (BIOS files) and save (.srm) directories.
void setPaths(const std::string& systemDir, const std::string& saveDir);

// Set an explicit .srm basename for the next ROM load.
void setSaveName(const std::string& name);

// Set the absolute path to the alternative core .so for dlopen
// (e.g. <nativeLibraryDir>/nestopia_libretro_android.so).
// Mandatory — loadFromFile fails without it. Switching cores in-process:
// unload() dlclose()s the old core, then set a new path and load again.
void setCoreLibPath(const std::string& path);

void applyRegion(int region);
void applySampleRate(int hz);
void applySpeed(float multiplier);

void saveStateToPath(int slot, const std::string& path);
bool loadStateFromPath(int slot, const std::string& path);

// --- Hardware-accelerated rendering ---
void setSurface(void* nativeWindow);

// --- Core options ---
void setCoreOption(const std::string& key, const std::string& value);

// --- Video geometry ---
int  videoWidth();
int  videoHeight();
void videoAspectRatio(int& num, int& den);

// --- Video filter (frontend post-processing) ---
void setVideoFilter(int filter);
void setHighQualityScaling(bool enabled);

// --- ★ 分辨率倍数（前端整数放大，参照 ARMSX upscale_multiplier 的前端实现）---
// 本接口在呈现层把核心输出按 1..4 整数倍最近邻放大后再上屏 ——
// 对任何画面（2D/CG/FMV/高分辨率模式）都立即生效，消除“糊成一片”的观感。
// scale: 1..4（超上限自动按帧尺寸收敛，见 cb_video）。
void setResolutionScale(int scale);

// Check whether the alternative core .so was successfully dlopen()'d.
bool isCoreLoaded();

} // namespace altcore::rom
