package com.nesstation.app.core.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.model.GamePlatform
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile

/**
 * v7: lê a ROM de dentro de .zip e .7z sem exigir descompactação manual.
 *
 * - .zip: `java.util.zip` (já usado no app).
 * - .7z: Apache Commons Compress (`SevenZFile`) + `org.tukaani:xz` para
 *   LZMA/LZMA2 — dependências novas no `gradle/libs.versions.toml` e no
 *   `app/build.gradle.kts`. Antes não havia nenhuma biblioteca 7z no app
 *   (o detector de plataforma dizia "7z não dá para espiar").
 *
 * Estratégia: o jogo importado continua apontando para o arquivo
 * compactado ([GameEntry.romPath]); ao abrir, a ROM é extraída uma vez
 * para `<filesDir>/extracted-roms/<gameId>/` e o caminho passa a ser o da
 * ROM extraída, com o compactado original guardado em
 * [GameEntry.archiveRomPath] para re-extrair se o arquivo sumir.
 *
 * Não extrai: Arcade (o .zip/.7z É a ROM do FBNeo), Dreamcast (o
 * EmulatorScreen já lê .zip/.7z nativamente), Switch (rejeita compactados
 * na importação), Java (.jar é lido direto pelo J2ME-Loader) e DOS
 * (.dosz é lido direto pelo DOSBox-Pure).
 *
 * Segurança: proteção contra zip-slip (o destino final tem que ficar
 * dentro da pasta do jogo), teto de 4 GB por arquivo e 8 GB no total.
 */
object ArchiveRomExtractor {

    private const val TAG = "ArchiveRomExtractor"
    private const val MAX_ENTRY_BYTES = 4L * 1024 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 8L * 1024 * 1024 * 1024
    private const val COPY_BUFFER_SIZE = 64 * 1024

    /**
     * Plataformas cujo núcleo não lê .zip/.7z e precisam da ROM extraída.
     */
    private val EXTRACT_PLATFORMS = setOf(
        GamePlatform.NES, GamePlatform.SFC, GamePlatform.GB, GamePlatform.GBA,
        GamePlatform.MD, GamePlatform.PCE, GamePlatform.NDS, GamePlatform.N3DS,
        GamePlatform.NGCWII, GamePlatform.WIIU, GamePlatform.PSX,
        GamePlatform.PS2, GamePlatform.PSP
    )

    /**
     * Extensões tratadas como ROM jogável dentro de um arquivo compactado
     * (cartuchos + imagens de CD + executáveis de cada núcleo).
     */
    private val ROM_ENTRY_EXTS = setOf(
        "nes", "fds", "unf", "unif", "smc", "sfc", "swc", "fig", "bs",
        "gb", "sgb", "gbc", "gba",
        "md", "smd", "gen", "sms", "gg", "sg", "68k",
        "pce", "sgx", "hes",
        "nds", "app", "ids", "srl", "dsi", "3ds", "cci", "cxi",
        "gcm", "rvz", "gcz", "wbfs", "wad", "dol", "nkit", "ciso",
        "wud", "wux", "wua", "wuhb", "rpx",
        "xci", "nsp", "nca", "nro",
        "pbp", "m3u", "ecm", "mdf", "mds", "cso", "elf",
        "gdi", "cdi", "lst",
        "cue", "bin", "iso", "img", "ccd", "sub", "chd"
    )

    data class ArchiveEntry(val name: String, val size: Long)

    fun isArchivePath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val lower = path.lowercase()
        return lower.endsWith(".zip") || lower.endsWith(".7z")
    }

    fun platformNeedsExtraction(platform: GamePlatform): Boolean =
        platform in EXTRACT_PLATFORMS

    /** Este jogo está num .zip/.7z e precisa ser extraído antes de abrir. */
    fun needsExtraction(game: GameEntry): Boolean =
        platformNeedsExtraction(game.platform) && isArchivePath(game.romPath)

    private fun openArchiveStream(context: Context, path: String): InputStream? {
        return if (path.startsWith("content://")) {
            try {
                context.contentResolver.openInputStream(Uri.parse(path))
            } catch (_: Throwable) {
                null
            }
        } else {
            val f = File(path)
            if (f.isFile) {
                try {
                    f.inputStream()
                } catch (_: Throwable) {
                    null
                }
            } else null
        }
    }

    /**
     * Arquivo local para abrir um .7z com [SevenZFile] (precisa de acesso
     * aleatório). `content://` é copiado para um temporário no cache.
     */
    private fun archiveFileFor7z(context: Context, path: String): File? {
        if (path.startsWith("content://")) {
            val tmp = File(context.cacheDir, "probe7z_${System.currentTimeMillis()}.7z")
            val input = openArchiveStream(context, path) ?: return null
            return try {
                input.use { src ->
                    tmp.outputStream().use { out -> src.copyTo(out) }
                }
                tmp
            } catch (_: Throwable) {
                try {
                    tmp.delete()
                } catch (_: Throwable) {
                }
                null
            }
        }
        val f = File(path)
        return if (f.isFile) f else null
    }

    private fun listZipEntries(context: Context, path: String): List<ArchiveEntry> {
        val out = mutableListOf<ArchiveEntry>()
        val stream = openArchiveStream(context, path) ?: return emptyList()
        stream.use { input ->
            ZipInputStream(input.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        out.add(ArchiveEntry(entry.name, entry.size.coerceAtLeast(0)))
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return out
    }

    private fun list7zEntries(context: Context, path: String): List<ArchiveEntry> {
        val file = archiveFileFor7z(context, path) ?: return emptyList()
        val isTemp = file.parentFile == context.cacheDir
        return try {
            SevenZFile(file).use { sz ->
                val out = mutableListOf<ArchiveEntry>()
                var e = sz.nextEntry
                while (e != null) {
                    if (!e.isDirectory) {
                        out.add(ArchiveEntry(e.name, e.size.coerceAtLeast(0)))
                    }
                    e = sz.nextEntry
                }
                out
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (isTemp) {
                try {
                    file.delete()
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** Lista as entradas (não-diretórios) de um .zip/.7z. Falha → lista vazia. */
    fun listEntries(context: Context, archivePath: String): List<ArchiveEntry> {
        return try {
            when {
                archivePath.endsWith(".zip", ignoreCase = true) ->
                    listZipEntries(context, archivePath)
                archivePath.endsWith(".7z", ignoreCase = true) ->
                    list7zEntries(context, archivePath)
                else -> emptyList()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Classifica um arquivo compactado pelo conteúdo (espia as entradas),
     * no mesmo espírito de `PlatformDetector.detectFromExtensions`:
     * extensão típica de arcade → ARCADE; senão, a primeira extensão de
     * ROM reconhecida; só imagem de CD → segue o [hintPlatform]; sem
     * sinal → o próprio [hintPlatform]. Null quando não dá para abrir.
     *
     * Usado na importação de .7z (o detector antigo devolvia ARCADE para
     * qualquer .7z) e no re-escaneamento de pastas.
     */
    fun probePlatform(
        context: Context,
        archivePath: String,
        archiveName: String,
        hintPlatform: GamePlatform?
    ): GamePlatform? {
        val entries = listEntries(context, archivePath)
        if (entries.isEmpty()) return null
        val exts = entries.map {
            it.name.substringAfterLast('.', "").lowercase()
        }.filter { it.isNotEmpty() }
        if (exts.any { it in PlatformDetector.ARCADE_ROM_EXTENSIONS }) {
            return GamePlatform.ARCADE
        }
        try {
            if (ArcadeTitleMapper.lookupByFileName(archiveName) != null) {
                return GamePlatform.ARCADE
            }
        } catch (_: Throwable) {
        }
        for (ext in exts) {
            if (ext in PlatformDetector.CD_IMAGE_EXTENSIONS) continue
            GamePlatform.fromExtension(ext)?.let { return it }
        }
        if (exts.any { it in PlatformDetector.CD_IMAGE_EXTENSIONS }) {
            return when (hintPlatform) {
                GamePlatform.MD -> GamePlatform.MD
                GamePlatform.PCE -> GamePlatform.PCE
                GamePlatform.DOS -> GamePlatform.DOS
                GamePlatform.PSX -> GamePlatform.PSX
                GamePlatform.PS2 -> GamePlatform.PS2
                GamePlatform.DC -> GamePlatform.DC
                GamePlatform.N3DS -> GamePlatform.N3DS
                GamePlatform.NGCWII -> GamePlatform.NGCWII
                GamePlatform.PSP -> GamePlatform.PSP
                GamePlatform.WIIU -> GamePlatform.WIIU
                else -> hintPlatform ?: GamePlatform.MD
            }
        }
        return hintPlatform
    }

    private fun chooseMainEntry(romEntries: List<ArchiveEntry>): ArchiveEntry? {
        if (romEntries.isEmpty()) return null
        romEntries.firstOrNull {
            it.name.endsWith(".cue", ignoreCase = true)
        }?.let { return it }
        return romEntries.maxByOrNull { it.size }
    }

    /** Destino seguro dentro de [destDir] (proteção contra zip-slip). */
    private fun safeDestFile(destDir: File, entryName: String): File? {
        val clean = entryName.replace('\\', '/').trimStart('/')
        if (clean.isEmpty() || clean.contains("..")) return null
        val dest = File(destDir, clean)
        val destCanonical = try {
            dest.canonicalPath
        } catch (_: Throwable) {
            return null
        }
        val dirCanonical = try {
            destDir.canonicalPath
        } catch (_: Throwable) {
            return null
        }
        if (destCanonical != dirCanonical &&
            !destCanonical.startsWith("$dirCanonical/")
        ) return null
        return dest
    }

    private fun extractZip(
        context: Context,
        source: String,
        destDir: File,
        wanted: Set<String>
    ): Boolean {
        val stream = openArchiveStream(context, source) ?: return false
        var total = 0L
        var ok = true
        try {
            stream.use { input ->
                ZipInputStream(input.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name in wanted) {
                            val outFile = safeDestFile(destDir, entry.name)
                            if (outFile == null) {
                                ok = false
                                break
                            }
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().buffered().use { out ->
                                val buf = ByteArray(COPY_BUFFER_SIZE)
                                var n = zis.read(buf)
                                while (n >= 0) {
                                    total += n
                                    if (total > MAX_TOTAL_BYTES) {
                                        ok = false
                                        break
                                    }
                                    out.write(buf, 0, n)
                                    n = zis.read(buf)
                                }
                            }
                            if (!ok) break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (_: Throwable) {
            ok = false
        }
        return ok
    }

    private fun extract7z(
        context: Context,
        source: String,
        destDir: File,
        wanted: Set<String>
    ): Boolean {
        val file = archiveFileFor7z(context, source) ?: return false
        val isTemp = file.parentFile == context.cacheDir
        var total = 0L
        var ok = true
        try {
            SevenZFile(file).use { sz ->
                var e = sz.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name in wanted) {
                        val outFile = safeDestFile(destDir, e.name)
                        if (outFile == null) {
                            ok = false
                            break
                        }
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().buffered().use { out ->
                            val buf = ByteArray(COPY_BUFFER_SIZE)
                            var n = sz.read(buf)
                            while (n >= 0) {
                                total += n
                                if (total > MAX_TOTAL_BYTES) {
                                    ok = false
                                    break
                                }
                                out.write(buf, 0, n)
                                n = sz.read(buf)
                            }
                        }
                        if (!ok) break
                    }
                    e = sz.nextEntry
                }
            }
        } catch (_: Throwable) {
            ok = false
        } finally {
            if (isTemp) {
                try {
                    file.delete()
                } catch (_: Throwable) {
                }
            }
        }
        return ok
    }

    private fun markerText(source: String, entries: List<ArchiveEntry>): String {
        val hash = entries.joinToString("|") { "${it.name}:${it.size}" }.hashCode()
        return "$source\n$hash\n"
    }

    private fun markerMatches(
        marker: File,
        source: String,
        entries: List<ArchiveEntry>
    ): Boolean {
        if (!marker.isFile) return false
        return try {
            marker.readText() == markerText(source, entries)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Extrai a ROM de dentro de um .zip/.7z para
     * `<filesDir>/extracted-roms/<gameId>/` e retorna o arquivo principal
     * (.cue quando houver; senão, o maior arquivo de ROM). Extrai também
     * os demais arquivos de ROM do pacote (ex.: o .bin junto ao .cue).
     * Se a extração anterior ainda for válida (mesmo pacote), reutiliza.
     * Falha (sem ROM reconhecível, arquivo corrompido, 7z criptografado)
     * → null. Chamar em thread IO.
     */
    fun extractForGame(
        context: Context,
        game: GameEntry,
        archivePath: String? = null
    ): File? {
        val source = archivePath ?: game.romPath ?: return null
        if (!isArchivePath(source)) return null
        val entries = listEntries(context, source)
        // Tamanho 0 = desconhecido no streaming de zip: aceita e deixa o
        // teto total decidir durante a cópia.
        val romEntries = entries.filter { e ->
            val ext = e.name.substringAfterLast('.', "").lowercase()
            ext in ROM_ENTRY_EXTS &&
                (e.size == 0L || e.size in 1..MAX_ENTRY_BYTES) &&
                !e.name.startsWith("__MACOSX", ignoreCase = true)
        }
        if (romEntries.isEmpty()) {
            Log.w(TAG, "nenhuma ROM reconhecivel dentro de $source")
            return null
        }
        val main = chooseMainEntry(romEntries) ?: return null
        val destDir = File(context.filesDir, "extracted-roms/${game.id}")
            .apply { mkdirs() }
        val marker = File(destDir, ".source")
        val mainFile = safeDestFile(destDir, main.name) ?: return null
        if (markerMatches(marker, source, entries) &&
            mainFile.isFile && mainFile.length() > 0
        ) {
            return mainFile
        }
        try {
            destDir.listFiles()?.forEach {
                if (it.name != ".source") it.deleteRecursively()
            }
        } catch (_: Throwable) {
        }
        val wanted = romEntries.map { it.name }.toSet()
        val ok = if (source.endsWith(".zip", ignoreCase = true)) {
            extractZip(context, source, destDir, wanted)
        } else {
            extract7z(context, source, destDir, wanted)
        }
        if (!ok || !mainFile.isFile || mainFile.length() <= 0) {
            try {
                destDir.deleteRecursively()
            } catch (_: Throwable) {
            }
            return null
        }
        try {
            marker.writeText(markerText(source, entries))
        } catch (_: Throwable) {
        }
        return mainFile
    }
}
