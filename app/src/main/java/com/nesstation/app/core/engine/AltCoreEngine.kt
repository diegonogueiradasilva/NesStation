package com.nesstation.app.core.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.Surface
import com.nesstation.app.core.jni.AltCoreNative
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * v8 — generic engine for ALL alternative cores (see [CoreRegistry]).
 *
 * One engine class drives every alt core (Nestopia, bsnes, Gambatte,
 * VBA-Next, PicoDrive, Mednafen PCE Fast, SwanStation, DOSBox-SVN, MAME
 * 2003-Plus) through the shared [AltCoreNative] bridge. The [AltCoreSpec]
 * only parameterizes which prebuilt libretro .so is dlopen()'d, the frame
 * buffer size and the core options — there is NO per-core logic here.
 *
 * Because this engine implements the same [EmulatorEngine] (+
 * [RamCheatEngine]) interface as every primary engine, all app-level
 * features work identically on the alternative core: button mapping +
 * Octopus overlay, movable/hidden virtual buttons, save states, cheats,
 * rewind/fast-forward, on-screen FPS, filters, screen formats, recording,
 * macros, per-game profiles, themes and the manual. The only features
 * that can differ per core are the ones flagged in [AltCoreSpec]
 * (save states / RAM cheats / analog / keyboard / netplay) — those are
 * core limitations, shown as warnings in [V8CorePickerDialog].
 *
 * Architecture mirrors [PsxEngine] (from which this engine derives):
 *   - Emulation thread: runs game frames, renders to surface, paces to
 *     the core's refresh rate
 *   - Audio thread: reads from the native ring buffer (core-rate
 *     passthrough), writes to AudioTrack with BLOCKING mode
 *
 * Button bit layout (12 buttons, same as SNES):
 *   bit0=A, bit1=B, bit2=Select, bit3=Start,
 *   bit4=Up, bit5=Down, bit6=Left, bit7=Right,
 *   bit8=X, bit9=Y, bit10=L, bit11=R
 * Each core maps these to its own console layout.
 */
class AltCoreEngine private constructor(val spec: AltCoreSpec) : EmulatorEngine, RamCheatEngine, DosInputEngine {

    /**
     * Alt-core frame buffer. Sized from the spec (1024x512 covers every
     * 2D alt core; DOSBox-SVN SVGA and MAME 2003-Plus need 1024x768).
     */
    override val frameBuffer = IntArray(spec.frameBufferW * spec.frameBufferH)

    // ★★ v69 full-core RAM cheats: patch list straight to the core JNI
    // (see RamCheatEngine). No-op when the core exposes no RAM regions.
    override fun pushCheatPatchList(list: IntArray) {
        try { AltCoreNative.cheatSetList(list) } catch (_: Throwable) {}
    }

    private val running = AtomicBoolean(false)
    private var thread: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val audioRunning = AtomicBoolean(false)
    private var audioThread: Thread? = null

    @Volatile override var isLoaded = false
        private set

    @Volatile private var _ffSpeed = 0
    // ★ v7 battery saver: frame limit (0 = no limit; fast-forward ignores it).
    @Volatile private var _frameLimitHz = 0
    @Volatile private var hasSurface = false
    @Volatile private var _paused = false

    /** Core-reported refresh rate; used for pacing. */
    @Volatile private var _targetHz: Int = 60

    /** FPS HUD: timestamp (ns) of the last presented-frames poll. */
    @Volatile private var _fpsPollNs: Long = 0L

    // === Netplay (lockstep hook) ===
    @Volatile private var _frameHook: NetplayHook? = null
    @Volatile private var _netFrame: Long = 0L
    override var frameHook: NetplayHook?
        get() = _frameHook
        set(value) {
            _frameHook = value
            _netFrame = 0L
        }

    /** Lock for all lifecycle methods to prevent restart conflicts. */
    private val lifecycleLock = Any()

    override fun ensureLoaded(): Boolean =
        AltCoreNative.ensureLoaded(spec.libFileName)

    override fun loadRom(
        rom: File,
        systemDir: String,
        saveDir: String,
        onFrame: () -> Unit
    ): Boolean = synchronized(lifecycleLock) {
        if (!ensureLoaded()) return false

        cleanup()

        AltCoreNative.setPaths(systemDir, saveDir)

        // Per-core options from the registry (upstream defaults otherwise).
        // Applied BEFORE loadRom so the core picks them up at init via
        // GET_VARIABLE / GET_VARIABLE_UPDATE.
        for ((key, value) in spec.coreOptions) {
            try { AltCoreNative.setCoreOption(key, value) } catch (_: Throwable) {}
        }

        if (!AltCoreNative.loadRom(rom.absolutePath)) {
            return false
        }
        isLoaded = true

        AltCoreNative.setFastForward(_ffSpeed)

        // Controller-port devices (standard digital vs analog) may already
        // have been queued by applyCoreOptions — they will be applied on
        // the emu thread at the first stepFrame().

        // Pace to the core's own refresh rate (NTSC ~59.94 / PAL 50.0).
        val coreFps = AltCoreNative.videoFps()
        _targetHz = if (coreFps > 10.0 && coreFps < 500.0) Math.round(coreFps).toInt() else 60

        // Default audio — open the AudioTrack at the core's own sample rate
        // (no TV-mode 48kHz special handling; AudioFlinger handles any
        // device-rate conversion with its standard high-quality path).
        val rate = AltCoreNative.audioSampleRate().takeIf { it > 0 } ?: 48000
        startAudio(rate)

        running.set(true)
        thread = thread(name = "altcore-loop-${spec.id}", isDaemon = true) {
            try {
                android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY
                )
                while (running.get()) {
                    if (_paused) {
                        try { Thread.sleep(16) } catch (_: InterruptedException) { break }
                        continue
                    }

                    val t0 = System.nanoTime()

                    if (!running.get()) break

                    // === Netplay lockstep ===
                    val npHook = _frameHook
                    if (npHook != null) {
                        val pads = npHook.beforeFrame(_netFrame)
                        if (pads != null) {
                            AltCoreNative.setPad1(pads.first)
                            AltCoreNative.setPad2(pads.second)
                        }
                    }

                    AltCoreNative.runFrame()

                    if (npHook != null) {
                        npHook.afterFrame(_netFrame)
                        _netFrame++
                    }

                    if (!running.get()) break

                    if (!hasSurface) {
                        AltCoreNative.getFrameBuffer(frameBuffer)
                    }

                    onFrame()

                    // Pacing — paced to the CORE refresh rate:
                    //  - Normal: target Hz as reported by the core
                    //    (59.94 NTSC / 50 PAL) → correct speed + audio pitch.
                    //  - Fast-forward (_ffSpeed > 0): divide the frame budget
                    //    by the multiplier so emulation runs up to N× speed.
                    val ff = _ffSpeed
                    var hz = if (ff > 0) _targetHz * ff else _targetHz
                    // ★ v7 battery saver: frame limit (fast-forward ignores it).
                    val limit = _frameLimitHz
                    if (limit > 0 && ff <= 0) hz = minOf(hz, limit)
                    val paced = FramePacer.pace(t0, hz.coerceIn(30, 600))
                    if (!paced) break
                }
            } catch (t: Throwable) {
                android.util.Log.e("AltCoreEngine", "Emulation thread crashed (${spec.id})", t)
            }
        }
        return true
    }

    override fun setSurface(surface: Surface?) {
        hasSurface = surface != null
        AltCoreNative.setSurface(surface)
    }

    override fun setSaveName(name: String) {
        AltCoreNative.setSaveName(name)
    }

    override fun setCoreOption(key: String, value: String) {
        AltCoreNative.setCoreOption(key, value)
    }

    override fun videoWidth(): Int = if (isLoaded) AltCoreNative.videoWidth() else 320
    override fun videoHeight(): Int = if (isLoaded) AltCoreNative.videoHeight() else 240

    /**
     * Real FPS for the FPS HUD: poll the core's "actually presented frames"
     * counter and convert with the real elapsed time. In-game slowdowns
     * show up as a lower number instead of the frame limiter's target.
     */
    override fun realtimeFps(): Double {
        if (!isLoaded) return 0.0
        return try {
            val frames = AltCoreNative.pollPresentedFrames()
            val now = System.nanoTime()
            val last = _fpsPollNs
            _fpsPollNs = now
            if (frames <= 0 || last <= 0L) 0.0
            else frames * 1_000_000_000.0 / (now - last).coerceAtLeast(1)
        } catch (t: Throwable) { 0.0 }
    }

    override fun setVideoFilter(filter: Int) = AltCoreNative.setVideoFilter(filter)
    override fun setHighQualityScaling(enabled: Boolean) = AltCoreNative.setHighQualityScaling(enabled)

    /**
     * Resolution multiplier (frontend integer upscale, 1..4): the presented
     * output is nearest-neighbor scaled by N before going on screen.
     * Hot-switchable at runtime (effective on the next frame).
     */
    fun setResolutionScale(scale: Int) = AltCoreNative.setResolutionScale(scale)

    override fun setFastForward(speed: Int) {
        _ffSpeed = speed
        if (isLoaded) AltCoreNative.setFastForward(speed)
    }

    // ★ v7 battery saver (see EmulatorEngine.setFrameLimit).
    override fun setFrameLimit(hz: Int) {
        _frameLimitHz = hz.coerceIn(0, 120)
    }

    override fun setPaused(paused: Boolean) {
        _paused = paused
    }

    private fun startAudio(sampleRate: Int) {
        stopAudio()
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufSize = (minBuf * 4).coerceAtLeast(8192)
            audioTrack = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
                bufSize,
                AudioTrack.MODE_STREAM,
                AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
            )
            audioTrack?.play()
        } catch (e: Exception) {
            audioTrack = null
        }

        audioRunning.set(true)
        audioThread = thread(name = "altcore-audio-${spec.id}", isDaemon = true) {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val buf = ShortArray(4096)
            try {
                while (audioRunning.get()) {
                    try {
                        val n = AltCoreNative.readAudio(buf)
                        if (n > 0) {
                            audioTrack?.write(buf, 0, n * 2, AudioTrack.WRITE_BLOCKING)
                        } else {
                            Thread.sleep(2)
                        }
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("AltCoreEngine", "Audio thread crashed (${spec.id})", t)
            }
        }
    }

    private fun stopAudio() {
        audioRunning.set(false)
        audioThread?.let {
            it.interrupt()
            try { it.join(200) } catch (_: InterruptedException) {}
        }
        audioThread = null
        audioTrack?.let {
            try { it.stop() } catch (_: Exception) {}
            try { it.release() } catch (_: Exception) {}
        }
        audioTrack = null
    }

    override fun reset(hard: Boolean) = synchronized(lifecycleLock) {
        AltCoreNative.reset(hard)
    }

    override fun unload() = synchronized(lifecycleLock) {
        cleanup()
    }

    override fun shutdown() = synchronized(lifecycleLock) {
        cleanup()
    }

    private fun cleanup() {
        try { setSurface(null) } catch (_: Throwable) {}
        running.set(false)
        thread?.let { t ->
            t.interrupt()
            for (attempt in 0 until 6) {
                try { t.join(500) } catch (_: InterruptedException) { break }
                if (!t.isAlive) break
            }
        }
        thread = null
        try { stopAudio() } catch (_: Throwable) {}
        if (isLoaded) {
            try { AltCoreNative.unload() } catch (_: Throwable) {}
            isLoaded = false
        }
        _paused = false
        _ffSpeed = 0
        hasSurface = false
        _targetHz = 60
        _fpsPollNs = 0L
    }

    override fun setPad1(bits: Int) = AltCoreNative.setPad1(bits)
    override fun setPad2(bits: Int) = AltCoreNative.setPad2(bits)
    fun setPad3(bits: Int) = AltCoreNative.setPad3(bits)
    fun setPad4(bits: Int) = AltCoreNative.setPad4(bits)

    /**
     * Analog stick axes (1P): lx/ly = left stick, rx/ry = right stick.
     * Normalized -1..1 → int16 pushed to the core. Pair with [setPadTypes]
     * analog mode (RETRO_DEVICE_ANALOG). Cores without analog support
     * ignore the values (see [AltCoreSpec.supportsAnalog]).
     */
    fun setAnalogAxes(lx: Float, ly: Float, rx: Float, ry: Float) {
        if (!isLoaded) return
        AltCoreNative.setAnalog1(
            (lx * 32767f).toInt(), (ly * 32767f).toInt(),
            (rx * 32767f).toInt(), (ry * 32767f).toInt()
        )
    }

    /**
     * Switch controller ports between the standard digital pad and analog.
     * Values map to libretro device ids:
     *   RETRO_DEVICE_NONE = 0, RETRO_DEVICE_JOYPAD = 1, RETRO_DEVICE_ANALOG = 5.
     * Thread-safe: queued natively and applied before the next emulated frame.
     */
    fun setControllerDevice(port: Int, device: Int) = AltCoreNative.setControllerDevice(port, device)

    /** Convenience: configure ports 0+1 from the settings panel pad types
     *  ("standard" -> JOYPAD, anything else -> analog). */
    fun setPadTypes(type1: String, type2: String) {
        setControllerDevice(0, if (type1 == "standard") 1 else 5)
        setControllerDevice(1, if (type2 == "standard") 1 else 5)
    }

    /**
     * v8 DOS alt core: inject a keyboard key-down event.
     * [keyCode] is a DosKeys constant (libretro RETROK_* code).
     * Same signature as [DosEngine.injectKeyDown] so the DOS keyboard
     * overlay can call either engine. Non-DOS alt cores ignore it.
     */
    override fun injectKeyDown(keyCode: Int, modifiers: Int) =
        AltCoreNative.injectKeyDown(keyCode, modifiers)

    /** Inject a keyboard key-up event. [keyCode] is a DosKeys constant. */
    override fun injectKeyUp(keyCode: Int, modifiers: Int) =
        AltCoreNative.injectKeyUp(keyCode, modifiers)

    /**
     * v8: mouse não suportado no núcleo alternativo (o frontend genérico
     * `altcore_loader` não implementa RETRO_DEVICE_MOUSE). No-op
     * documentado — teclado e gamepad funcionam normalmente. Ver
     * [DosInputEngine].
     */
    override fun injectMouseMove(dx: Int, dy: Int) {
        android.util.Log.d("AltCoreEngine", "injectMouseMove ignorado (mouse não suportado neste núcleo alternativo)")
    }

    override fun injectMouseButton(button: Int, pressed: Boolean) {
        android.util.Log.d("AltCoreEngine", "injectMouseButton ignorado (mouse não suportado neste núcleo alternativo)")
    }

    override fun setRegion(region: Int) = AltCoreNative.setRegion(region)
    override fun setSampleRate(rate: Int) = AltCoreNative.setSampleRate(rate)
    override fun saveState(slot: Int, dst: File): Boolean = AltCoreNative.saveState(slot, dst.absolutePath)
    override fun loadState(slot: Int, src: File): Boolean = AltCoreNative.loadState(slot, src.absolutePath)

    override fun captureFrame(): FrameCapture? {
        if (!isLoaded) return null
        val w = videoWidth()
        val h = videoHeight()
        if (w <= 0 || h <= 0) return null
        val buf = IntArray(w * h)
        // getFrameBuffer's return value only means "a new frame since the
        // last read" — the render loop consumes that flag every frame, so
        // the UI side almost always gets false. The native side copies the
        // latest rendered frame into buf regardless (it only bails early
        // when the core is not loaded, already guarded by isLoaded above),
        // so the return value is not used to judge success here.
        AltCoreNative.getFrameBuffer(buf)
        return FrameCapture(buf, w, h)
    }

    override fun lastError(): String = AltCoreNative.lastError()

    companion object {
        private val instances = mutableMapOf<String, AltCoreEngine>()

        /** One cached engine instance per alternative core id. */
        fun get(spec: AltCoreSpec): AltCoreEngine = synchronized(instances) {
            instances.getOrPut(spec.id) { AltCoreEngine(spec) }
        }

        fun ensureLoaded(spec: AltCoreSpec) = get(spec).ensureLoaded()
    }
}
