package com.nesstation.app.core.jni

import android.view.Surface

/**
 * JNI surface to libaltcore.so (v8 generic alternative-core bridge).
 *
 * Pull-model interface — Kotlin owns the emulation loop and pulls frames /
 * audio on demand. The native side dlopen()s a prebuilt libretro core .so
 * at runtime and forwards retro_* calls. Which core .so is loaded is
 * selected per game via [selectCore] / [ensureLoaded] (see [AltCoreSpec]
 * in CoreRegistry.kt) — one bridge drives every alternative core:
 * Nestopia (NES), bsnes (SNES), Gambatte (GB/GBC), VBA-Next (GBA),
 * PicoDrive (MD/SMS/GG/32X), Mednafen PCE Fast (PCE), SwanStation (PSX),
 * DOSBox-SVN (DOS) and MAME 2003-Plus (Arcade).
 *
 * Switching cores in-process works because the native unload() dlclose()s
 * the core library: select another core, load the next ROM, and the new
 * .so is dlopen()'d fresh.
 *
 * All alt cores use the standard 12-button libretro gamepad layout (same
 * bit layout as SNES):
 *   bit0  = A              bit1  = B              bit2  = Select
 *   bit3  = Start          bit4  = Up    bit5  = Down
 *   bit6  = Left           bit7  = Right
 *   bit8  = X              bit9  = Y
 *   bit10 = L              bit11 = R
 * Each core maps these to its own console layout.
 *
 * Analog sticks (port 0) and full keyboard input (RETRO_DEVICE_KEYBOARD,
 * DOS alt core) are available via [setAnalog1] / [injectKeyDown] /
 * [injectKeyUp] — cores without analog/keyboard support ignore them.
 */
object AltCoreNative {

    @Volatile private var loaded = false

    /** File name of the currently selected core .so (e.g. "nestopia_libretro_android.so"). */
    @Volatile private var selectedLibFileName: String? = null

    /**
     * Select which alternative core .so the next loadRom() will use.
     * Safe to call while another alt core is loaded: the native unload()
     * dlclose()s the old core, and the next loadRom() dlopen()s the new one.
     */
    fun selectCore(libFileName: String) {
        if (libFileName.isBlank()) return
        selectedLibFileName = libFileName
        // If the bridge is already loaded, point the native loader at the
        // new .so right away (the actual dlopen happens on the next load).
        if (loaded) {
            try {
                findCoreLibPath(libFileName)?.let { setCoreLibPath(it) }
            } catch (_: Throwable) { /* best-effort */ }
        }
    }

    /**
     * Load libaltcore.so (once) and point it at the selected core .so.
     * @param libFileName core .so file name; defaults to the last [selectCore] value.
     */
    fun ensureLoaded(libFileName: String? = null): Boolean {
        if (libFileName != null) selectedLibFileName = libFileName
        if (loaded) {
            // Refresh the path in case the selection changed since load.
            try {
                selectedLibFileName?.let { name ->
                    findCoreLibPath(name)?.let { setCoreLibPath(it) }
                }
            } catch (_: Throwable) { /* best-effort */ }
            return true
        }
        loaded = try {
            System.loadLibrary("altcore")
            try {
                selectedLibFileName?.let { name ->
                    findCoreLibPath(name)?.let { setCoreLibPath(it) }
                }
            } catch (_: Throwable) { /* best-effort */ }
            true
        } catch (e: UnsatisfiedLinkError) {
            android.util.Log.e("AltCoreNative", "Failed to load libaltcore.so", e)
            false
        } catch (e: SecurityException) {
            false
        }
        return loaded
    }

    /**
     * Find the absolute path to an alternative core .so in the app's native
     * library directory. Returns null if not found.
     */
    private fun findCoreLibPath(libFileName: String): String? {
        return try {
            val ctx = appContext ?: PsxNative.appContext ?: return null
            val nativeDir = ctx.applicationInfo.nativeLibraryDir
            val libFile = java.io.File(nativeDir, libFileName)
            if (libFile.exists()) libFile.absolutePath else null
        } catch (_: Throwable) { null }
    }

    /** Set the absolute path to the alternative core .so for dlopen. */
    @JvmStatic external fun setCoreLibPath(path: String)

    /**
     * App context — set by NesApp.onCreate so AltCoreNative can locate the
     * core .so files. Falls back to [PsxNative.appContext] (same app, already
     * set by NesApp), so no NesApp change is strictly required.
     */
    @Volatile var appContext: android.content.Context? = null

    @JvmStatic external fun loadRom(path: String): Boolean
    @JvmStatic external fun unload()
    @JvmStatic external fun reset(hard: Boolean)
    @JvmStatic external fun runFrame()

    /** Standard libretro gamepad (port 0). See class doc for bit layout. */
    @JvmStatic external fun setPad1(bits: Int)
    /** Second controller (port 1, player 2). Same bit layout as [setPad1]. */
    @JvmStatic external fun setPad2(bits: Int)
    /** Third controller (port 2). Same bit layout as setPad1. */
    @JvmStatic external fun setPad3(bits: Int)
    /** Fourth controller (port 3). Same bit layout as setPad1. */
    @JvmStatic external fun setPad4(bits: Int)

    /**
     * Analog stick axes (1P / port 0). int16 per axis (-32768..32767).
     * Read by cb_input_state's RETRO_DEVICE_ANALOG queries — virtual stick /
     * hardware axes / key-mapped stick directions all flow through here.
     * Pair with setControllerDevice(0, 5) (analog device). Cores without
     * analog support ignore the values. Neutral = all 0.
     */
    @JvmStatic external fun setAnalog1(lx: Int, ly: Int, rx: Int, ry: Int)

    @JvmStatic external fun setRegion(region: Int)
    @JvmStatic external fun setSampleRate(rate: Int)
    @JvmStatic external fun setFastForward(speed: Int)

    /**
     * Switch a controller port between digital and analog.
     * @param port 0..3
     * @param device RETRO_DEVICE_JOYPAD (1) or RETRO_DEVICE_ANALOG (5).
     *        Queued natively; applied on the emulation thread before the next
     *        frame — safe to call from the UI thread at any time.
     */
    @JvmStatic external fun setControllerDevice(port: Int, device: Int)

    /** Core-reported refresh rate in Hz (e.g. 60.0 / 59.94 / 50.0). */
    @JvmStatic external fun videoFps(): Double

    /**
     * Read & clear the count of frames actually presented by the core since
     * the last poll. The FPS HUD polls once per second and converts to a
     * real frame rate — in-game slowdowns show up as a lower number instead
     * of the frame limiter's target.
     */
    @JvmStatic external fun pollPresentedFrames(): Int

    @JvmStatic external fun saveState(slot: Int, path: String): Boolean
    @JvmStatic external fun loadState(slot: Int, path: String): Boolean

    @JvmStatic external fun getFrameBuffer(out: IntArray): Boolean
    @JvmStatic external fun readAudio(out: ShortArray): Int
    @JvmStatic external fun audioSampleRate(): Int
    @JvmStatic external fun audioTargetSampleRate(): Int
    @JvmStatic external fun setPaths(systemDir: String, saveDir: String)
    @JvmStatic external fun setSaveName(name: String)
    @JvmStatic external fun lastError(): String

    @JvmStatic external fun setSurface(surface: Surface?)

    /**
     * Set a core option by key and value (pass-through to the core's
     * libretro variable system). Keys are per-core (e.g. "nestopia_...",
     * "bsnes_...", "swanstation_..."). Unknown keys are ignored by the core.
     * Alt cores run on their own upstream defaults; only set options the
     * app actually needs (see [AltCoreSpec.coreOptions]).
     */
    @JvmStatic external fun setCoreOption(key: String, value: String)

    /**
     * ★★ v69 full-core RAM cheats: push the patch list (5 Ints per entry:
     * enabled / address (region offset) / value / byte count 1|2|4 /
     * bitmask, 0 = whole write). Empty array = clear all. The core
     * replays the patches before every runFrame (RetroArch-style per-frame
     * poke). Layout matches core/jni/shared/cheat_engine.h.
     */
    @JvmStatic external fun cheatSetList(list: IntArray)

    @JvmStatic external fun videoWidth(): Int
    @JvmStatic external fun videoHeight(): Int

    /** Video filter types (same as other cores): 0=none, 1=scanline, 2=crt, 3=dot, ... */
    @JvmStatic external fun setVideoFilter(filter: Int)

    /** Control native surface buffer geometry. false=fast, true=sharp. */
    @JvmStatic external fun setHighQualityScaling(enabled: Boolean)

    /**
     * Resolution multiplier (frontend integer upscale, 1..4): the presented
     * output is nearest-neighbor scaled by N before going on screen — sharp
     * pixels instead of a blurry stretch. Hot-switchable at runtime (atomic
     * write, effective on the next frame). Works for 2D/CG/FMV alike.
     */
    @JvmStatic external fun setResolutionScale(scale: Int)

    /** Check whether the alternative core .so was successfully dlopen()'d. */
    @JvmStatic external fun isCoreLibLoaded(): Boolean

    /**
     * v8 full keyboard injection (DOS alt core — DOSBox-SVN).
     * [keyCode] is a libretro RETROK_* code (see DosKeys in DosNative.kt).
     * Updates the pressed-keys array AND forwards the event to the core's
     * keyboard callback — DOSBox reads keys through the callback. Non-DOS
     * alt cores ignore keyboard input.
     */
    @JvmStatic external fun injectKeyDown(keyCode: Int, modifiers: Int)

    /** Inject a keyboard key-up event. See [injectKeyDown]. */
    @JvmStatic external fun injectKeyUp(keyCode: Int, modifiers: Int)
}
