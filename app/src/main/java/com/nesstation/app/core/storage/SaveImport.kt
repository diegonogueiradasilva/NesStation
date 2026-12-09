package com.nesstation.app.core.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.model.GamePlatform
import java.io.File

/**
 * Importar saves de outros emuladores — v7.
 *
 * O que é suportado (cópia direta, sem conversão, porque o formato já é o
 * mesmo que o núcleo espera):
 *   - NES / SFC / GB / GBA / MD / PCE / PSX / DOS / ARCADE: SRAM crua
 *     (`.srm` / `.sav` / `.bin`) — é o mesmo formato que o RetroArch e os
 *     emuladores standalone gravam, e o mesmo que o app já usa
 *     (`<saveName>.srm` no diretório interno de saves, ou `<ROM>.srm` ao
 *     lado da ROM no modo `core_builtin`).
 *   - NDS: `.sav` cruo do melonDS / DeSmuME (o app usa `<saveName>.sav`).
 *
 * O destino espelha exatamente a regra do EmulatorScreen (saveName =
 * `game.id.lowercase()` no modo `nesstation`; basename da ROM no modo
 * `core_builtin`, com a mesma derivação de diretório real a partir de
 * URIs SAF).
 *
 * NÃO conversível / não suportado nesta versão (a UI informa, sem travar):
 *   - `.dsv` do DeSmuME: tem cabeçalho próprio ("DeSmuME" no início do
 *     arquivo) — detectado aqui e recusado com orientação.
 *   - PSX memory card (`.mcr`), PS2 (`.ps2`), DC VMU (`.bin` de VMU):
 *     os nomes internos dos arquivos são gerenciados pelo código nativo
 *     dos núcleos e não aparecem em nenhum lugar do código Kotlin do app
 *     — adivinhar o nome arriscaria sobrescrever o arquivo errado.
 *   - PSP (SAVEDATA é uma pasta), N3DS (save dentro do sdmc do Azahar),
 *     NGC/Wii (GC memcard `.raw` / save do Wii em pasta), Wii U (save na
 *     mlc01 do Cemu), Switch (save na NAND do Eden), JAVA (save interno
 *     do núcleo J2ME): não são um único arquivo de bateria.
 */
object SaveImport {

    /** Teto de sanidade para um save de bateria (SRAM/flash vai até 128KB). */
    const val MAX_BATTERY_SAVE_BYTES = 8L * 1024 * 1024

    private val RAW_EXTENSIONS = setOf("srm", "sav", "bin")

    /** Plataformas cujo save de bateria é um único arquivo importável. */
    val SUPPORTED_PLATFORMS = setOf(
        GamePlatform.NES,
        GamePlatform.SFC,
        GamePlatform.GB,
        GamePlatform.GBA,
        GamePlatform.MD,
        GamePlatform.PCE,
        GamePlatform.PSX,
        GamePlatform.DOS,
        GamePlatform.ARCADE,
        GamePlatform.NDS
    )

    enum class ImportProblem {
        /** Plataforma sem arquivo de bateria importável (ver doc do objeto). */
        UNSUPPORTED_PLATFORM,
        /** Extensão fora de .srm/.sav/.bin (ex.: .mcr, .ps2, .zip). */
        UNSUPPORTED_EXTENSION,
        /** .dsv do DeSmuME (cabeçalho próprio, precisa exportar .sav puro). */
        DESMUME_DSV,
        /** Arquivo maior que [MAX_BATTERY_SAVE_BYTES]. */
        TOO_LARGE,
        /** Não foi possível resolver o arquivo de destino. */
        NO_TARGET
    }

    data class ImportPlan(
        val game: GameEntry,
        val sourceName: String,
        val sourceSize: Long,
        val targetFile: File?,
        val willOverwrite: Boolean,
        val problem: ImportProblem?
    ) {
        val canImport: Boolean get() = problem == null && targetFile != null
    }

    /**
     * Analisa o arquivo escolhido e resolve o destino, sem copiar nada.
     * A UI mostra [ImportPlan.targetFile] e [ImportPlan.willOverwrite]
     * e só chama [executeImport] após a confirmação do usuário.
     */
    fun planImport(context: Context, game: GameEntry, sourceUri: Uri): ImportPlan {
        val sourceName = queryDisplayName(context, sourceUri) ?: "save"
        val sourceSize = querySize(context, sourceUri)
        if (game.platform !in SUPPORTED_PLATFORMS) {
            return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.UNSUPPORTED_PLATFORM)
        }
        val ext = sourceName.substringAfterLast('.', "").lowercase()
        if (ext == "dsv") {
            return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.DESMUME_DSV)
        }
        if (ext !in RAW_EXTENSIONS) {
            return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.UNSUPPORTED_EXTENSION)
        }
        if (sourceSize > MAX_BATTERY_SAVE_BYTES) {
            return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.TOO_LARGE)
        }
        if (isDesmumeDsv(context, sourceUri)) {
            return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.DESMUME_DSV)
        }
        val target = resolveTarget(context, game)
            ?: return ImportPlan(game, sourceName, sourceSize, null, false, ImportProblem.NO_TARGET)
        return ImportPlan(game, sourceName, sourceSize, target, target.exists(), null)
    }

    /**
     * Copia o arquivo de origem para o destino do plano (via arquivo
     * temporário + rename, para nunca deixar um save pela metade).
     * Reforça o teto de tamanho durante a cópia (caso o tamanho informado
     * pelo provider esteja errado). Devolve false em qualquer falha.
     */
    fun executeImport(context: Context, plan: ImportPlan, sourceUri: Uri): Boolean {
        val target = plan.targetFile ?: return false
        return try {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".v7tmp")
            var copied = 0L
            var tooLarge = false
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        copied += read
                        if (copied > MAX_BATTERY_SAVE_BYTES) {
                            tooLarge = true
                            break
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: return false
            if (tooLarge) {
                tmp.delete()
                return false
            }
            if (copied <= 0L) {
                tmp.delete()
                return false
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Resolve o arquivo de destino do save de bateria deste jogo, com a
     * mesma regra do EmulatorScreen: modo `nesstation` → diretório interno
     * de saves + `game.id.lowercase()`; modo `core_builtin` → ao lado da
     * ROM com o basename da ROM (NDS usa `.sav`, os demais `.srm`).
     */
    fun resolveTarget(context: Context, game: GameEntry): File? {
        val savesDir = File(context.filesDir, "saves").apply { mkdirs() }
        val ext = if (game.platform == GamePlatform.NDS) "sav" else "srm"
        val mode = try {
            PadLayoutStore.load(context).globalSaveMode
        } catch (_: Throwable) {
            "nesstation"
        }
        val defaultName = "${game.id.lowercase()}.$ext"
        if (mode != "core_builtin") return File(savesDir, defaultName)
        val romPath = game.romPath ?: return File(savesDir, defaultName)
        // 1) Caminho real de arquivo: diretório da ROM, se gravável.
        if (!romPath.startsWith("content://")) {
            val romFile = File(romPath)
            if (romFile.exists()) {
                val dir = romFile.parentFile
                if (dir != null && dir.canWrite()) {
                    return File(dir, "${romFile.nameWithoutExtension}.$ext")
                }
                return File(savesDir, "${romFile.nameWithoutExtension}.$ext")
            }
            return File(savesDir, defaultName)
        }
        // 2) content:// — tenta derivar o diretório real (mesma regra do
        // EmulatorScreen.deriveRealDirFromSafUri); senão, interno + nome
        // original da ROM.
        val base = romDisplayBaseName(context, romPath) ?: game.id.lowercase()
        val realDir = deriveRealDirFromSafUri(romPath)
        if (realDir != null && realDir.canWrite()) return File(realDir, "$base.$ext")
        return File(savesDir, "$base.$ext")
    }

    /** Detecta o cabeçalho "DeSmuME" no início do arquivo (.dsv). */
    private fun isDesmumeDsv(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val head = ByteArray(16)
                val read = input.read(head)
                read >= 7 &&
                    String(head, 0, 7, Charsets.US_ASCII).equals("DeSmuME", ignoreCase = true)
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (!uri.toString().startsWith("content://")) {
            return uri.lastPathSegment?.substringAfterLast('/')
        }
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun querySize(context: Context, uri: Uri): Long {
        if (!uri.toString().startsWith("content://")) return -1L
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getLong(idx) else -1L
            } ?: -1L
        } catch (_: Throwable) {
            -1L
        }
    }

    /** Nome-base da ROM a partir de uma URI content:// (sem extensão). */
    private fun romDisplayBaseName(context: Context, romPath: String): String? {
        var name: String? = null
        try {
            val uri = Uri.parse(romPath)
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                )
                if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
            }
        } catch (_: Throwable) {
        }
        if (name.isNullOrBlank()) {
            name = Uri.decode(Uri.parse(romPath).lastPathSegment ?: "")
                ?.substringAfterLast('/')
        }
        return name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
    }

    /**
     * Deriva o diretório real no armazenamento a partir de uma URI SAF
     * (document/tree). Mesma regra do EmulatorScreen.deriveRealDirFromSafUri:
     * só volume `primary` ou com hífen (ex.: 17FB-1E12).
     */
    private fun deriveRealDirFromSafUri(romPath: String): File? {
        return try {
            val uri = Uri.parse(romPath)
            val lastSeg = Uri.decode(uri.lastPathSegment ?: return null)
            if (!lastSeg.contains(':')) return null
            val volume = lastSeg.substringBefore(':', "").trim()
            val pathPart = lastSeg.substringAfter(':', "").trimStart('/')
            if (pathPart.isBlank()) return null
            val storageRoot = when {
                volume.equals("primary", ignoreCase = true) -> "/storage/emulated/0"
                volume.contains('-') -> "/storage/$volume"
                else -> return null
            }
            File(storageRoot, pathPart).parentFile
        } catch (_: Throwable) {
            null
        }
    }
}
