package com.nesstation.app.ui.settings

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Gerenciador de atualização de núcleos (v6).
 *
 * Como funciona:
 *  - Os 7 núcleos libretro com ponto de dlopen (ver [CoreRegistry.UPDATABLE_CORES])
 *    são carregados por *Native.findCoreLibPath(), que agora consulta
 *    [overridePathFor] ANTES de procurar o .so embutido no APK. Se existir um
 *    override válido em filesDir/core-updates/, ele é usado; senão, o embutido.
 *  - O .so baixado NUNCA é executado aqui: só é copiado, validado (magic ELF
 *    + tamanho plausível + presença do símbolo retro_init) e entregue ao motor
 *    na próxima carga do núcleo. O motor continua sendo o único a dar dlopen.
 *  - Downloads só por HTTPS, só do buildbot do libretro
 *    (https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/).
 *  - A troca só vale depois de reiniciar o app: o .so já carregado fica na
 *    memória até o processo morrer (o *Native guarda `loaded` e o loader
 *    nativo guarda o handle do dlopen).
 *
 * Limites honestos (não esconder do usuário):
 *  - Núcleos estáticos (NES/SNES/GBA/NDS/Cemu/Eden/3DS/NGC/PS2/J2ME) NÃO
 *    podem ser atualizados por aqui — só com uma nova compilação do app.
 *  - Núcleos personalizados ("Adicionar núcleo") são guardados e listados,
 *    mas o motor ainda não sabe carregar um núcleo arbitrário — o uso deles
 *    depende de um patch futuro do motor. O cadastro em si já funciona.
 *  - dlopen() de um .so em filesDir é permitido pela política SELinux do
 *    Android (permissão `execute` em app_data_file; só execve() é bloqueado),
 *    mas NÃO foi testado neste aparelho — se o dlopen falhar, o loader tenta
 *    o .so embutido como fallback.
 */
object CoreUpdateManager {

    /** Subpasta de filesDir onde vivem os overrides. */
    const val OVERRIDE_DIR_NAME = "core-updates"

    /** SharedPreferences com os metadados dos overrides. */
    private const val PREFS_NAME = "core_updates"

    /** Menor .so plausível de núcleo (o menor embutido tem ~1,5 MB). */
    const val MIN_CORE_SIZE_BYTES = 256L * 1024L

    /** Maior .so plausível de núcleo (o maior embutido tem ~72 MB). */
    const val MAX_CORE_SIZE_BYTES = 200L * 1024L * 1024L

    /** Prefixo dos arquivos de núcleos personalizados. */
    private const val CUSTOM_PREFIX = "custom_"

    // ------------------------------------------------------------------
    // Metadados
    // ------------------------------------------------------------------

    /** Informação sobre um override instalado. */
    data class InstalledCoreInfo(
        val coreId: String,
        val fileName: String,
        val versionLabel: String,
        val source: String,
        val installedAtMillis: Long
    )

    /** Informação sobre um núcleo personalizado cadastrado. */
    data class CustomCoreInfo(
        val id: String,
        val name: String,
        val platform: String,
        val fileName: String,
        val installedAtMillis: Long
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Data legível (dd/MM/yyyy) a partir de millis. */
    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(millis))

    /** Data/hora legível a partir de millis. */
    fun formatDateTime(millis: Long): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            .format(Date(millis))

    // ------------------------------------------------------------------
    // Override — ponto único usado pelos *Native.findCoreLibPath()
    // ------------------------------------------------------------------

    fun overrideDir(context: Context): File =
        File(context.filesDir, OVERRIDE_DIR_NAME).apply { if (!exists()) mkdirs() }

    fun overrideFile(context: Context, fileName: String): File =
        File(overrideDir(context), fileName)

    /**
     * Caminho absoluto do override para [fileName], ou null se não houver
     * override válido. É isto que os *Native consultam antes do embutido.
     * Um arquivo presente mas inválido é IGNORADO (nunca devolvido), para o
     * motor cair no .so embutido em vez de quebrar.
     */
    fun overridePathFor(context: Context?, fileName: String): String? {
        if (context == null) return null
        return try {
            val file = overrideFile(context.applicationContext, fileName)
            if (file.exists() && isValidCoreSo(file)) file.absolutePath else null
        } catch (_: Throwable) {
            null
        }
    }

    /** Override instalado para um núcleo do registro, ou null. */
    fun installedOverride(context: Context, coreId: String): InstalledCoreInfo? {
        val p = prefs(context)
        val fileName = p.getString(coreId + ".file", null) ?: return null
        val file = overrideFile(context, fileName)
        if (!file.exists()) return null
        return InstalledCoreInfo(
            coreId = coreId,
            fileName = fileName,
            versionLabel = p.getString(coreId + ".version", "") ?: "",
            source = p.getString(coreId + ".source", "") ?: "",
            installedAtMillis = p.getLong(coreId + ".installedAt", 0L)
        )
    }

    // ------------------------------------------------------------------
    // Validação — nunca executar o .so aqui, só inspecionar bytes
    // ------------------------------------------------------------------

    /**
     * Validação mínima de um candidato a núcleo: magic ELF (0x7F 'E' 'L' 'F')
     * no início e tamanho plausível. Não garante que o núcleo funciona — só
     * que é um ELF arm64 de tamanho compatível com um núcleo libretro.
     */
    fun isValidCoreSo(file: File): Boolean {
        return try {
            if (!file.isFile) return false
            val size = file.length()
            if (size < MIN_CORE_SIZE_BYTES || size > MAX_CORE_SIZE_BYTES) return false
            val header = ByteArray(20)
            FileInputStream(file).use { input ->
                if (input.read(header) != 20) return false
            }
            // e_machine (bytes 18-19, little-endian) == EM_AARCH64 (183):
            // o updater baixa só arm64-v8a; recusa ELF de outra arquitetura.
            val machine = (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
            header[0] == 0x7F.toByte() &&
                header[1] == 'E'.code.toByte() &&
                header[2] == 'L'.code.toByte() &&
                header[3] == 'F'.code.toByte() &&
                machine == 183
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Procura o símbolo retro_init nos primeiros 8 MB do arquivo. Um núcleo
     * libretro válido sempre exporta retro_init; um ELF qualquer (ou um zip
     * renomeado) não. Varredura por bytes, sem executar nada.
     */
    fun containsRetroInit(file: File): Boolean {
        return try {
            val needle = "retro_init".toByteArray(Charsets.US_ASCII)
            val buffer = ByteArray(1024 * 1024)
            var previousTail = ByteArray(0)
            var readTotal = 0L
            val limit = 8L * 1024L * 1024L
            FileInputStream(file).use { input ->
                while (readTotal < limit) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    readTotal += read
                    val chunk = previousTail + buffer.copyOf(read)
                    if (indexOfBytes(chunk, needle) >= 0) return true
                    previousTail = if (chunk.size >= needle.size - 1) {
                        chunk.copyOfRange(chunk.size - (needle.size - 1), chunk.size)
                    } else {
                        chunk
                    }
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        var i = 0
        while (i <= haystack.size - needle.size) {
            var match = true
            var j = 0
            while (j < needle.size) {
                if (haystack[i + j] != needle[j]) {
                    match = false
                    break
                }
                j++
            }
            if (match) return i
            i++
        }
        return -1
    }

    // ------------------------------------------------------------------
    // Download do buildbot (HTTPS apenas)
    // ------------------------------------------------------------------

    /** Resultado de uma verificação de atualização. */
    sealed class CheckResult {
        /** Data de modificação do nightly no buildbot (millis, epoch). */
        data class Available(val buildbotDateMillis: Long) : CheckResult()
        object Unreachable : CheckResult()
    }

    /**
     * Verifica (HEAD) a data do nightly no buildbot. Sem baixar o zip.
     * Retorna [CheckResult.Unreachable] sem rede ou com qualquer erro HTTP.
     */
    suspend fun checkBuildbotDate(core: CoreUpdateEntry): CheckResult =
        withContext(Dispatchers.IO) {
            val urlString = CoreRegistry.buildbotUrl(core) ?: return@withContext CheckResult.Unreachable
            if (!urlString.startsWith("https://buildbot.libretro.com/")) {
                return@withContext CheckResult.Unreachable
            }
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 15000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    return@withContext CheckResult.Unreachable
                }
                val lastModified = connection.lastModified
                if (lastModified <= 0L) CheckResult.Unreachable
                else CheckResult.Available(lastModified)
            } catch (_: Throwable) {
                CheckResult.Unreachable
            } finally {
                connection?.disconnect()
            }
        }

    /** Resultado de um download + instalação. */
    sealed class InstallResult {
        data class Success(val versionLabel: String) : InstallResult()
        data class Failure(val reason: String) : InstallResult()
    }

    /**
     * Baixa o zip nightly do buildbot, extrai o primeiro .so, valida
     * (ELF + tamanho + retro_init) e instala como override do núcleo.
     * [onProgress] recebe 0..100 durante o download. Roda em IO.
     * Em qualquer falha, nada é instalado e o núcleo embutido continua valendo.
     */
    suspend fun downloadAndInstall(
        context: Context,
        core: CoreUpdateEntry,
        onProgress: (Int) -> Unit
    ): InstallResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val urlString = CoreRegistry.buildbotUrl(core)
            ?: return@withContext InstallResult.Failure("no_source")
        if (!urlString.startsWith("https://buildbot.libretro.com/")) {
            return@withContext InstallResult.Failure("bad_source")
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 120000
                instanceFollowRedirects = true
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext InstallResult.Failure("http_" + connection.responseCode)
            }
            val totalBytes = connection.contentLengthLong
            val buildbotDate = connection.lastModified
            val zipFile = File(appContext.cacheDir, "core_" + core.id + ".zip")
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(zipFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            onProgress(((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            onProgress(100)

            // Extrai o primeiro .so do zip (o nome interno varia: flycast e
            // ppsspp vêm sem o prefixo "lib"). O arquivo instalado sempre
            // usa o nome canônico embutido ([CoreUpdateEntry.bundledFileName]).
            val tempSo = File(appContext.cacheDir, "core_" + core.id + ".so")
            var foundSo = false
            ZipInputStream(FileInputStream(zipFile)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".so")) {
                        FileOutputStream(tempSo).use { output ->
                            zip.copyTo(output)
                        }
                        foundSo = true
                        break
                    }
                    entry = zip.nextEntry
                }
            }
            zipFile.delete()
            if (!foundSo || !tempSo.exists()) {
                tempSo.delete()
                return@withContext InstallResult.Failure("no_so_in_zip")
            }
            if (!isValidCoreSo(tempSo) || !containsRetroInit(tempSo)) {
                tempSo.delete()
                return@withContext InstallResult.Failure("invalid_so")
            }

            val target = overrideFile(appContext, core.bundledFileName)
            if (target.exists()) target.delete()
            val moved = tempSo.renameTo(target)
            if (!moved) {
                tempSo.copyTo(target, overwrite = true)
                tempSo.delete()
            }
            target.setReadable(true, false)

            val versionLabel = if (buildbotDate > 0L) {
                "nightly " + formatDate(buildbotDate)
            } else {
                "nightly " + formatDate(System.currentTimeMillis())
            }
            prefs(appContext).edit()
                .putString(core.id + ".file", core.bundledFileName)
                .putString(core.id + ".version", versionLabel)
                .putString(core.id + ".source", "buildbot")
                .putLong(core.id + ".installedAt", System.currentTimeMillis())
                .apply()
            InstallResult.Success(versionLabel)
        } catch (_: Throwable) {
            InstallResult.Failure("network")
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Apaga o override e os metadados — o núcleo volta a ser o embutido no
     * APK na próxima carga (reinicie o app).
     */
    fun restoreOriginal(context: Context, coreId: String): Boolean {
        return try {
            val entry = CoreRegistry.byId(coreId) ?: return false
            if (entry.bundledFileName.isEmpty()) return false
            val file = overrideFile(context.applicationContext, entry.bundledFileName)
            if (file.exists()) file.delete()
            prefs(context.applicationContext).edit()
                .remove(coreId + ".file")
                .remove(coreId + ".version")
                .remove(coreId + ".source")
                .remove(coreId + ".installedAt")
                .apply()
            true
        } catch (_: Throwable) {
            false
        }
    }

    // ------------------------------------------------------------------
    // Núcleos personalizados ("Adicionar núcleo")
    // ------------------------------------------------------------------

    /** Lista os núcleos personalizados cadastrados. */
    fun listCustomCores(context: Context): List<CustomCoreInfo> {
        val p = prefs(context)
        val ids = p.getStringSet("custom.ids", emptySet()) ?: emptySet()
        return ids.mapNotNull { id ->
            val fileName = p.getString("custom." + id + ".file", null) ?: return@mapNotNull null
            CustomCoreInfo(
                id = id,
                name = p.getString("custom." + id + ".name", "") ?: "",
                platform = p.getString("custom." + id + ".platform", "") ?: "",
                fileName = fileName,
                installedAtMillis = p.getLong("custom." + id + ".installedAt", 0L)
            )
        }.sortedBy { it.name.lowercase(Locale.getDefault()) }
    }

    /**
     * Cadastra um .so escolhido pelo usuário (SAF) como núcleo personalizado.
     * Copia o arquivo para filesDir/core-updates/ e guarda nome + plataforma.
     * O arquivo é validado (ELF + tamanho + retro_init) antes de aceitar.
     * Retorna o id gerado, ou null se o arquivo for inválido.
     */
    fun registerCustomCore(
        context: Context,
        name: String,
        platform: String,
        sourceUri: Uri
    ): String? {
        val appContext = context.applicationContext
        return try {
            val cleanName = name.trim().take(60)
            val cleanPlatform = platform.trim().take(60)
            if (cleanName.isEmpty() || cleanPlatform.isEmpty()) return null
            val id = "c" + System.currentTimeMillis().toString(36)
            val fileName = CUSTOM_PREFIX + id + ".so"
            val target = overrideFile(appContext, fileName)
            appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (!isValidCoreSo(target) || !containsRetroInit(target)) {
                target.delete()
                return null
            }
            target.setReadable(true, false)
            val p = prefs(appContext)
            val ids = (p.getStringSet("custom.ids", emptySet()) ?: emptySet()).toMutableSet()
            ids.add(id)
            p.edit()
                .putStringSet("custom.ids", ids)
                .putString("custom." + id + ".file", fileName)
                .putString("custom." + id + ".name", cleanName)
                .putString("custom." + id + ".platform", cleanPlatform)
                .putLong("custom." + id + ".installedAt", System.currentTimeMillis())
                .apply()
            id
        } catch (_: Throwable) {
            null
        }
    }

    /** Remove um núcleo personalizado (arquivo + metadados). */
    fun removeCustomCore(context: Context, customId: String): Boolean {
        return try {
            val appContext = context.applicationContext
            val p = prefs(appContext)
            val fileName = p.getString("custom." + customId + ".file", null)
            if (fileName != null) {
                val file = overrideFile(appContext, fileName)
                if (file.exists()) file.delete()
            }
            val ids = (p.getStringSet("custom.ids", emptySet()) ?: emptySet()).toMutableSet()
            ids.remove(customId)
            p.edit()
                .putStringSet("custom.ids", ids)
                .remove("custom." + customId + ".file")
                .remove("custom." + customId + ".name")
                .remove("custom." + customId + ".platform")
                .remove("custom." + customId + ".installedAt")
                .apply()
            true
        } catch (_: Throwable) {
            false
        }
    }
}
