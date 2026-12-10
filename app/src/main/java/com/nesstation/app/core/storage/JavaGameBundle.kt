package com.nesstation.app.core.storage

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import ru.playsoftware.j2meloader.config.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pacote de jogo Java (estilo "app bundle" do JL-Plus): exporta e importa
 * UM jogo Java instalado com tudo que pertence a ele — diretório convertido
 * (converted.dex, res.jar, ícone, dados RMS), config.json do jogo e dados
 * FileConnection — num único arquivo .zip com manifesto.
 *
 * Por que existe: o backup total da v7 ([BackupManager]) não cobre o
 * diretório do J2ME-Loader (converted/, configs/, data/), então um jogo
 * Java com saves e configurações não tinha como ser transferido para
 * outro aparelho (ou restaurado sozinho). Este pacote preenche essa lacuna
 * sem tocar no fluxo de instalação: importar é só repor os diretórios, e
 * o jogo reaparece na biblioteca ([JavaGameStore.loadAll] escaneia o
 * diretório converted/).
 *
 * Segurança: proteção contra zip-slip (caminho canônico), limite de
 * tamanho total e por arquivo, e nome de diretório validado — um pacote
 * nunca escreve fora dos três diretórios do J2ME-Loader.
 *
 * Pré-condição: NÃO importar o pacote de um jogo enquanto ele está em
 * execução (o MIDlet tem arquivos abertos). A UI deve verificar antes
 * (ex.: o jogo atual da sessão) e pedir confirmação de substituição —
 * ver gancho no relatório v8-forks. Exportar com o jogo rodando é seguro
 * (só leitura).
 */
object JavaGameBundle {
    private const val TAG = "JavaGameBundle"

    const val MAGIC = "nesstation-java-bundle"
    const val VERSION = 1
    const val MANIFEST_NAME = "manifest.json"

    /** Limites anti zip-bomb (um jogo Java convertido tem poucos MB). */
    private const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
    private const val MAX_SINGLE_FILE_BYTES = 128L * 1024 * 1024

    data class BundleInfo(
        val gameDirName: String,
        val title: String?,
        val entries: Int,
        val totalBytes: Long,
        val createdAt: Long
    )

    sealed class ImportOutcome {
        data class Imported(val info: BundleInfo, val files: Int) : ImportOutcome()
        data class AlreadyExists(val gameDirName: String, val group: String) : ImportOutcome()
        data class Failed(val reason: String) : ImportOutcome()
    }

    /** Nome de arquivo sugerido para exportar (sem caminho). */
    fun bundleFileName(title: String?): String {
        val base = (title ?: "jogo-java")
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .take(60)
            .ifEmpty { "jogo-java" }
        return "$base.javabundle.zip"
    }

    // -- Exportação ---------------------------------------------------------

    /**
     * Escreve o pacote de [gameDirName] em [out] (não fecha [out]).
     * Null se o jogo não existe ou os diretórios do J2ME não estão acessíveis.
     */
    fun exportBundle(context: Context, gameDirName: String, out: OutputStream): BundleInfo? {
        if (!isValidGameDirName(gameDirName)) return null
        val dirs = try {
            gameDirs(gameDirName)
        } catch (e: Exception) {
            Log.w(TAG, "export: can't resolve J2ME dirs", e)
            return null
        }
        val present = dirs.filter { (_, dir) -> dir.isDirectory }
        if (present.isEmpty()) return null
        val title = readGameTitle(dirs.first { it.first == "game" }.second)

        val entries = ArrayList<String>()
        var totalBytes = 0L
        for ((prefix, dir) in present) {
            dir.walkTopDown().filter { it.isFile }.forEach { file ->
                if (file.length() > MAX_SINGLE_FILE_BYTES) return@forEach
                entries.add(prefix + "/" + file.relativeTo(dir).path.replace(File.separatorChar, '/'))
            }
        }
        val manifest = JSONObject().apply {
            put("magic", MAGIC)
            put("version", VERSION)
            put("gameDirName", gameDirName)
            put("title", title)
            put("createdAt", System.currentTimeMillis())
            put("entries", JSONArray(entries))
        }
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_NAME))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for ((prefix, dir) in present) {
                dir.walkTopDown().filter { it.isFile && it.length() <= MAX_SINGLE_FILE_BYTES }
                    .forEach { file ->
                        val name = prefix + "/" + file.relativeTo(dir).path.replace(File.separatorChar, '/')
                        zip.putNextEntry(ZipEntry(name))
                        FileInputStream(file).use { input -> totalBytes += input.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
        }
        return BundleInfo(gameDirName, title, entries.size, totalBytes, System.currentTimeMillis())
    }

    // -- Leitura do manifesto (para o diálogo de confirmação) ---------------

    /** Lê só o manifesto de um pacote, sem extrair nada. Null se inválido. */
    fun peekBundle(input: InputStream): BundleInfo? {
        return try {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == MANIFEST_NAME) {
                        val bytes = zip.readBytes()
                        return parseManifest(bytes)
                    }
                    entry = zip.nextEntry
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "peekBundle failed", e)
            null
        }
    }

    private fun parseManifest(bytes: ByteArray): BundleInfo? {
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            if (json.optString("magic") != MAGIC) return null
            if (json.optInt("version", -1) != VERSION) return null
            val name = json.optString("gameDirName")
            if (!isValidGameDirName(name)) return null
            BundleInfo(
                gameDirName = name,
                title = json.optString("title").ifEmpty { null },
                entries = json.optJSONArray("entries")?.length() ?: 0,
                totalBytes = 0L,
                createdAt = json.optLong("createdAt", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    // -- Importação -----------------------------------------------------------

    /**
     * Importa um pacote. Extrai para staging no cache, valida o manifesto e
     * move cada grupo para o seu diretório. Sem [overwrite], se o jogo já
     * existir devolve [ImportOutcome.AlreadyExists] sem alterar nada.
     */
    fun importBundle(
        context: Context,
        input: InputStream,
        overwrite: Boolean = false
    ): ImportOutcome {
        val stage = File(context.cacheDir, "java-bundle-stage-${System.currentTimeMillis()}")
        return try {
            stage.mkdirs()
            var totalBytes = 0L
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && name != MANIFEST_NAME) {
                        val target = File(stage, name)
                        // Proteção contra zip-slip.
                        if (!target.canonicalPath.startsWith(stage.canonicalPath + File.separator)) {
                            return ImportOutcome.Failed("Entrada inválida no pacote: $name")
                        }
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            val buf = ByteArray(64 * 1024)
                            var n: Int
                            while (zip.read(buf).also { n = it } >= 0) {
                                totalBytes += n
                                if (totalBytes > MAX_TOTAL_BYTES) {
                                    return ImportOutcome.Failed("Pacote maior que o limite (256 MB)")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            val manifestFile = File(stage, MANIFEST_NAME)
            if (!manifestFile.isFile) {
                return ImportOutcome.Failed("Pacote sem manifesto (não é um pacote Java)")
            }
            val info = parseManifest(manifestFile.readBytes())
                ?: return ImportOutcome.Failed("Manifesto do pacote inválido")
            val targets = try {
                gameDirs(info.gameDirName)
            } catch (e: Exception) {
                return ImportOutcome.Failed("Não foi possível resolver os diretórios Java: ${e.message}")
            }
            if (!overwrite) {
                for ((group, dir) in targets) {
                    val staged = File(stage, group)
                    if (staged.isDirectory && dir.exists()) {
                        return ImportOutcome.AlreadyExists(info.gameDirName, group)
                    }
                }
            }
            var movedFiles = 0
            for ((group, dir) in targets) {
                val staged = File(stage, group)
                if (!staged.isDirectory) continue
                val groupFiles = staged.walkTopDown().count { it.isFile }
                dir.parentFile?.mkdirs()
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
                if (!moveDir(staged, dir)) {
                    return ImportOutcome.Failed("Falha ao instalar o grupo $group")
                }
                movedFiles += groupFiles
            }
            ImportOutcome.Imported(info, movedFiles)
        } catch (e: Exception) {
            Log.w(TAG, "importBundle failed", e)
            ImportOutcome.Failed(e.message ?: "Falha na importação")
        } finally {
            runCatching { stage.deleteRecursively() }
        }
    }

    // -- Auxiliares -----------------------------------------------------------

    /** (grupo no zip, diretório real) para um jogo. */
    private fun gameDirs(gameDirName: String): List<Pair<String, File>> {
        val converted = File(Config.getAppDir())
        val configs = File(Config.getConfigsDir())
        val data = File(Config.getDataDir())
        return listOf(
            "game" to File(converted, gameDirName),
            "config" to File(configs, gameDirName),
            "data" to File(data, gameDirName)
        )
    }

    private fun isValidGameDirName(name: String): Boolean {
        if (name.isEmpty() || name.length > 128) return false
        if (name == "." || name == "..") return false
        return name.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' } &&
            name.first().isLetterOrDigit()
    }

    /** Título do jogo a partir do converted.dex.conf (MIDlet-Name). */
    private fun readGameTitle(gameDir: File): String? {
        return try {
            val conf = File(gameDir, Config.MIDLET_MANIFEST_FILE)
            if (!conf.isFile) return null
            conf.readLines().firstNotNullOfOrNull { line ->
                val parts = line.split(':', limit = 2)
                if (parts.size == 2 && parts[0].trim() == "MIDlet-Name") {
                    parts[1].trim().ifEmpty { null }
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Move um diretório (rename; se falhar, copia e apaga a origem). */
    private fun moveDir(src: File, dst: File): Boolean {
        if (src.renameTo(dst)) return true
        return try {
            src.copyRecursively(dst, overwrite = true)
            src.deleteRecursively()
            true
        } catch (_: Exception) {
            false
        }
    }
}
