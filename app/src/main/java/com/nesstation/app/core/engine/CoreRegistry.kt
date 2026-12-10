package com.nesstation.app.core.engine

import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform

/**
 * v8 — registry of the ALTERNATIVE cores (one optional second core per
 * platform) and their capabilities.
 *
 * Every alternative core runs through the SAME generic layer
 * ([AltCoreNative] + [AltCoreEngine] + altcore_loader.cpp), so every
 * app-level feature works identically on both cores of a platform:
 * button mapping + Octopus overlay, movable/hidden virtual buttons, save
 * states, cheats, rewind/fast-forward, on-screen FPS, filters, screen
 * formats, recording, macros, per-game profiles, themes and the manual —
 * all of them hook at the [EmulatorEngine] interface or the UI level,
 * never at a per-core implementation. Nothing is duplicated per core and
 * there are no facade functions.
 *
 * The flags below describe only what depends on the CORE ITSELF:
 *   - [supportsSaveStates]: retro_serialize / retro_unserialize. When
 *     false, save states AND rewind (which is built on save states) do
 *     not work on this core — the picker warns the user.
 *   - [supportsRamCheats]: the core exposes SYSTEM_RAM / SAVE_RAM via
 *     retro_get_memory_data, so the shared RAM-patch cheat engine works.
 *   - [supportsAnalog]: the core honors RETRO_DEVICE_ANALOG on port 0.
 *   - [supportsKeyboard]: full RETROK_* keyboard injection works.
 *   - [supportsNetplay]: the core is deterministic pull-model, so the
 *     app's frameHook lockstep netplay works on it.
 *
 * Frame generation and Turnip drivers are Eden/Cemu-only features and
 * neither system has an alternative core, so they are unaffected by the
 * core choice.
 *
 * Sources: all alternative .so files come from the official libretro
 * buildbot nightlies (https://buildbot.libretro.com/nightly/android/latest/
 * <abi>/, 2026-12-09), validated as ELF + retro_* symbols on arm64-v8a,
 * armeabi-v7a and x86_64 before being added to jniLibs.
 */
data class AltCoreSpec(
    /** Platform this alternative core belongs to. */
    val platform: GamePlatform,
    /** Stable id, e.g. "nestopia". Used as the per-game choice key. */
    val id: String,
    /** Display name shown in the picker, e.g. "Nestopia". */
    val displayName: String,
    /** Core name + version, e.g. "Nestopia UE 1.52.1". */
    val coreName: String,
    /** File name of the prebuilt libretro .so in jniLibs/<abi>/. */
    val libFileName: String,
    /** Where the .so came from (buildbot nightly date). */
    val source: String,
    /** Kotlin frame-buffer size (must cover the core's max output). */
    val frameBufferW: Int,
    val frameBufferH: Int,
    /** Core honors RETRO_DEVICE_ANALOG on port 0. */
    val supportsAnalog: Boolean,
    /** Full RETROK_* keyboard injection works. */
    val supportsKeyboard: Boolean,
    /** retro_serialize / retro_unserialize work (save states + rewind). */
    val supportsSaveStates: Boolean,
    /** Core exposes SYSTEM_RAM/SAVE_RAM (shared RAM-patch cheats work). */
    val supportsRamCheats: Boolean,
    /** Deterministic pull-model core (frameHook lockstep netplay works). */
    val supportsNetplay: Boolean,
    /** Optional user-facing caveat (string resource, shown in the picker). */
    val caveatResId: Int? = null,
    /** Core options applied before load (upstream defaults otherwise). */
    val coreOptions: Map<String, String> = emptyMap()
)

object CoreRegistry {

    /** Primary (default) core display name per platform — unchanged from v7. */
    fun primaryName(platform: GamePlatform): String = when (platform) {
        GamePlatform.NES -> "FCEUX 2.2.3 (NostalgiaLite)"
        GamePlatform.SFC -> "snes9x (master)"
        GamePlatform.GB -> "mGBA (master)"
        GamePlatform.GBA -> "mGBA (master)"
        GamePlatform.MD -> "Genesis Plus GX"
        GamePlatform.PCE -> "Geargrafx"
        GamePlatform.PSX -> "PCSX-ReARMed"
        GamePlatform.DOS -> "DOSBox-Pure"
        GamePlatform.ARCADE -> "FBNeo"
        else -> ""
    }

    /** The alternative core for a platform, or null when the platform has none. */
    fun altCoreFor(platform: GamePlatform): AltCoreSpec? = ALT_CORES[platform]

    /** All platforms that offer an alternative core. */
    fun platformsWithAltCore(): Set<GamePlatform> = ALT_CORES.keys

    private val ALT_CORES: Map<GamePlatform, AltCoreSpec> = mapOf(
        GamePlatform.NES to AltCoreSpec(
            platform = GamePlatform.NES,
            id = "nestopia",
            displayName = "Nestopia",
            coreName = "Nestopia UE 1.52.1",
            libFileName = "nestopia_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 512, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true
        ),
        GamePlatform.SFC to AltCoreSpec(
            platform = GamePlatform.SFC,
            id = "bsnes",
            displayName = "bsnes",
            coreName = "bsnes (accuracy)",
            libFileName = "bsnes_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 1024, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            // Accuracy-focused core: heavier than snes9x — warn slower phones.
            caveatResId = R.string.v8_caveat_bsnes_perf
        ),
        GamePlatform.GB to AltCoreSpec(
            platform = GamePlatform.GB,
            id = "gambatte",
            displayName = "Gambatte",
            coreName = "Gambatte (GB/GBC)",
            libFileName = "gambatte_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 512, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true
        ),
        GamePlatform.GBA to AltCoreSpec(
            platform = GamePlatform.GBA,
            id = "vba_next",
            displayName = "VBA-Next",
            coreName = "VBA-Next (GBA/GBC)",
            libFileName = "vba_next_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 512, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            // Older, lighter core — less accurate than mGBA on some games.
            caveatResId = R.string.v8_caveat_vba_accuracy
        ),
        GamePlatform.MD to AltCoreSpec(
            platform = GamePlatform.MD,
            id = "picodrive",
            displayName = "PicoDrive",
            coreName = "PicoDrive (MD/SMS/GG/32X)",
            libFileName = "picodrive_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 512, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            caveatResId = R.string.v8_caveat_picodrive_32x
        ),
        GamePlatform.PCE to AltCoreSpec(
            platform = GamePlatform.PCE,
            id = "mednafen_pce_fast",
            displayName = "Mednafen PCE Fast",
            coreName = "Mednafen PCE Fast",
            libFileName = "mednafen_pce_fast_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 1024, frameBufferH = 512,
            supportsAnalog = false,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            // PCE-CD games need the syscard BIOS, same as the primary core.
            caveatResId = R.string.v8_caveat_pce_cd
        ),
        GamePlatform.PSX to AltCoreSpec(
            platform = GamePlatform.PSX,
            id = "swanstation",
            displayName = "SwanStation",
            coreName = "SwanStation (DuckStation libretro)",
            libFileName = "swanstation_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 1024, frameBufferH = 512,
            supportsAnalog = true,
            supportsKeyboard = false,
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            caveatResId = R.string.v8_caveat_swanstation_bios
        ),
        GamePlatform.DOS to AltCoreSpec(
            platform = GamePlatform.DOS,
            id = "dosbox_svn",
            displayName = "DOSBox-SVN",
            coreName = "DOSBox-SVN",
            libFileName = "dosbox_svn_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 1024, frameBufferH = 768,
            supportsAnalog = false,
            supportsKeyboard = true,
            // Core limitation (verified against the core itself: no save
            // state strings/behavior — vanilla DOSBox has no serialize;
            // save states are a DOSBox-Pure feature). Save states AND
            // rewind do NOT work on this core; the picker warns clearly.
            // In-game saving still works normally.
            supportsSaveStates = false,
            // RAM cheats are not offered on DOS in this app (the primary
            // DOSBox-Pure core does not implement RamCheatEngine either).
            supportsRamCheats = false,
            // DOSBox-SVN is not lockstep-safe for the app's netplay hook.
            supportsNetplay = false,
            caveatResId = R.string.v8_caveat_dosbox_svn_cheats
        ),
        GamePlatform.ARCADE to AltCoreSpec(
            platform = GamePlatform.ARCADE,
            id = "mame2003_plus",
            displayName = "MAME 2003-Plus",
            coreName = "MAME 2003-Plus (MAME 0.78)",
            libFileName = "mame2003_plus_libretro_android.so",
            source = "libretro buildbot nightly 2026-12-09",
            frameBufferW = 1024, frameBufferH = 768,
            supportsAnalog = false,
            supportsKeyboard = false,
            // Save states work for most drivers; a few drivers are flagged
            // GAME_DOESNT_SERIALIZE by MAME itself (per-game limitation,
            // the core reports the failure and the UI shows the error).
            supportsSaveStates = true,
            supportsRamCheats = true,
            supportsNetplay = true,
            caveatResId = R.string.v8_caveat_mame_romset
        )
    )
}
