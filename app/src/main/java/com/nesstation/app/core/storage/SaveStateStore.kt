package com.nesstation.app.core.storage

import android.content.Context
import android.graphics.Bitmap
import com.nesstation.app.core.engine.EmulatorEngine
import com.nesstation.app.core.engine.FrameCapture
import com.nesstation.app.core.model.GamePlatform
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Save states com miniatura — v7.
 *
 * Amplia o sistema que já existia no app (EmulatorScreen.SlotPickerDialog):
 * os arquivos continuam os mesmos — `<filesDir>/saves/<gameId>_slot<N>.state`
 * (10 slots por jogo, 0..9) — e cada slot ganha um arquivo lado a lado com a
 * miniatura da tela no momento do save:
 * `<filesDir>/saves/<gameId>_slot<N>.png`.
 *
 * A miniatura é gravada pelo [captureThumbnail], que deve ser chamado pelo
 * EmulatorScreen logo após um `engine.saveState()` bem-sucedido (ver pontos
 * de integração no relatório da v7). Sem esse gancho, os slots antigos
 * continuam funcionando, só sem miniatura.
 *
 * Switch (Eden) e Wii U (Cemu) guardam o estado dentro do núcleo, não no
 * arquivo `.state` (Eden nem escreve mais o marcador desde a v12; Cemu
 * escreve um marcador de texto). Para eles, a miniatura PNG continua útil
 * e [deleteSlot] apaga só os arquivos — o slot nativo não tem API de
 * exclusão no Kotlin, e isso é devolvido em [DeleteResult.nativeSlotKept].
 */
object SaveStateStore {

    /** Quantidade de slots por jogo (igual ao SlotPickerDialog existente). */
    const val SLOT_COUNT = 10

    /** Largura máxima da miniatura em px (altura proporcional). */
    const val THUMB_MAX_WIDTH = 320

    const val PREFS_NAME = "v7_save_states"
    private const val KEY_PENDING_GAME = "pending_game_id"
    private const val KEY_PENDING_SLOT = "pending_slot"

    fun savesDir(context: Context): File =
        File(context.filesDir, "saves").apply { mkdirs() }

    fun stateFile(context: Context, gameId: String, slot: Int): File =
        File(savesDir(context), "${gameId}_slot${slot}.state")

    fun thumbnailFile(context: Context, gameId: String, slot: Int): File =
        File(savesDir(context), "${gameId}_slot${slot}.png")

    /**
     * Metadados reais de um slot nativo (Switch/Wii U), vindos do núcleo
     * (Eden `quickSaveInfo()` / Cemu `quickSaveInfo()`). O EmulatorScreen
     * converte o `SlotState` dele para este tipo ao chamar [listSlots].
     */
    data class NativeSlotInfo(
        val slot: Int,
        val exists: Boolean,
        val lastModified: Long,
        val sizeBytes: Long
    )

    /** Um slot na lista: existência, data/hora, tamanho e miniatura (se houver). */
    data class SaveSlotInfo(
        val slot: Int,
        val exists: Boolean,
        val lastModified: Long,
        val sizeBytes: Long,
        val thumbnail: File?
    )

    data class DeleteResult(
        /** true se algum arquivo (.state e/ou .png) foi apagado. */
        val filesDeleted: Boolean,
        /** true quando o slot nativo do núcleo continua lá (Switch/Wii U). */
        val nativeSlotKept: Boolean
    )

    /**
     * Lista os 10 slots de um jogo. Sem [nativeInfo], a existência vem do
     * arquivo `.state` (comportamento do SlotPickerDialog). Com [nativeInfo]
     * (Switch/Wii U, vindo do núcleo), a existência/tamanho/data vêm dele —
     * o arquivo `.state` é ignorado, como já faz o diálogo em jogo.
     * A miniatura, nos dois casos, vem do PNG lado a lado, se existir.
     */
    fun listSlots(
        context: Context,
        gameId: String,
        nativeInfo: Map<Int, NativeSlotInfo>? = null
    ): List<SaveSlotInfo> {
        val dir = savesDir(context)
        return (0 until SLOT_COUNT).map { slot ->
            val thumb = File(dir, "${gameId}_slot${slot}.png").takeIf { it.exists() }
            val native = nativeInfo?.get(slot)
            if (native != null) {
                SaveSlotInfo(slot, native.exists, native.lastModified, native.sizeBytes, thumb)
            } else {
                val file = File(dir, "${gameId}_slot${slot}.state")
                if (file.exists()) {
                    SaveSlotInfo(slot, true, file.lastModified(), file.length(), thumb)
                } else {
                    SaveSlotInfo(slot, false, 0L, 0L, thumb)
                }
            }
        }
    }

    /** true se o jogo tem ao menos um slot com save. */
    fun hasAnySlot(context: Context, gameId: String): Boolean =
        listSlots(context, gameId).any { it.exists }

    /**
     * Apaga o save de um slot (.state + miniatura .png). Para Switch/Wii U
     * o slot nativo do núcleo NÃO é apagado (não existe API para isso no
     * Kotlin) — [DeleteResult.nativeSlotKept] avisa a UI disso.
     */
    fun deleteSlot(
        context: Context,
        gameId: String,
        slot: Int,
        platform: GamePlatform
    ): DeleteResult {
        var deleted = false
        try {
            if (stateFile(context, gameId, slot).delete()) deleted = true
        } catch (_: Throwable) {
        }
        try {
            if (thumbnailFile(context, gameId, slot).delete()) deleted = true
        } catch (_: Throwable) {
        }
        val nativeKept = platform == GamePlatform.NSWITCH || platform == GamePlatform.WIIU
        return DeleteResult(deleted, nativeKept)
    }

    /**
     * Captura o frame atual do núcleo e grava como miniatura PNG do slot.
     * Gancho para o EmulatorScreen chamar após `saveState()` com sucesso.
     * Devolve false se não houver frame (ex.: núcleo sem suporte a captura)
     * — o save em si nunca depende da miniatura.
     */
    fun captureThumbnail(
        context: Context,
        engine: EmulatorEngine,
        gameId: String,
        slot: Int
    ): Boolean {
        return try {
            val capture: FrameCapture = engine.captureFrame() ?: return false
            if (capture.width <= 0 || capture.height <= 0) return false
            val src = Bitmap.createBitmap(
                capture.pixels, capture.width, capture.height, Bitmap.Config.ARGB_8888
            )
            val scaled = if (capture.width > THUMB_MAX_WIDTH) {
                val h = (capture.height * THUMB_MAX_WIDTH / capture.width).coerceAtLeast(1)
                Bitmap.createScaledBitmap(src, THUMB_MAX_WIDTH, h, true)
            } else {
                src
            }
            try {
                thumbnailFile(context, gameId, slot).outputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
                }
            } finally {
                if (scaled !== src) scaled.recycle()
                src.recycle()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    // -- Carregar um slot ao abrir o jogo (a partir da Biblioteca) --------
    //
    // A tela de saves (biblioteca) não tem o núcleo rodando, então "Carregar"
    // só grava a intenção aqui; o EmulatorScreen, após o loadRom com sucesso,
    // chama [consumePendingLoad] e aplica `engine.loadState(slot, file)`.
    // Guardado em SharedPreferences (não em memória) para sobreviver a um
    // reinício do processo no meio do caminho.

    fun setPendingLoad(context: Context, gameId: String, slot: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING_GAME, gameId)
            .putInt(KEY_PENDING_SLOT, slot)
            .apply()
    }

    /** Devolve o slot pendente para este jogo (e o consome), ou null. */
    fun consumePendingLoad(context: Context, gameId: String): Int? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_PENDING_GAME, null) != gameId) return null
        val slot = prefs.getInt(KEY_PENDING_SLOT, -1)
        prefs.edit().remove(KEY_PENDING_GAME).remove(KEY_PENDING_SLOT).apply()
        return slot.takeIf { it in 0 until SLOT_COUNT }
    }

    /** Formata epoch millis como "yyyy-MM-dd HH:mm" (igual ao SlotPickerDialog). */
    fun formatSlotTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                .format(Date(epochMillis))
        } catch (_: Throwable) {
            ""
        }
    }

    /** Formata tamanho como "N.N B / KB / MB / GB" (igual ao SlotPickerDialog). */
    fun formatSlotSize(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024
        val gb = mb * 1024
        return when {
            bytes >= gb -> "%.2f GB".format(bytes / gb)
            bytes >= mb -> "%.1f MB".format(bytes / mb)
            bytes >= kb -> "%.1f KB".format(bytes / kb)
            else -> "$bytes B"
        }
    }
}
