package com.nesstation.app.core.storage

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * ★★ v7: busca de drivers Turnip no GitHub ★★
 *
 * O usuário digita o nome/modelo do celular (ex.: "moto g84 5G") e o app
 * pesquisa nas releases dos repositórios conhecidos de drivers Turnip o
 * pacote compatível com a GPU do aparelho, mostrando o link de download
 * para ele baixar e importar em Ajustes → Switch → drivers.
 *
 * Fontes (repositórios públicos de drivers no formato AdrenoTools —
 * zip com meta.json + .so, o mesmo formato que o Eden aceita):
 *   · K11MCH1/AdrenoToolsDrivers — principal (Turnip Mesa + drivers
 *     Qualcomm extraídos; builds regular/Gmem/Sysmem/a8xx)
 *   · StevenMXZ/Adreno-Tools-Drivers — Turnip Gen8 (Adreno 8xx) e série R
 *   · Weab-chan/freedreno_turnip-CI — builds CI do Mesa Turnip
 *   · MrPurple/purple-turnip — Turnip para Adreno 7xx
 *   · bmdhacks/armsx2-turnip — Turnip empacotado para emuladores
 *
 * Compatibilidade por GPU (Turnip é driver Vulkan Mesa para Adreno):
 *   · Adreno 6xx/7xx — suportado (builds regulares; a710/a720 preferem
 *     a variante Gmem, segundo as notas do K11MCH1)
 *   · Adreno 8xx — beta (só builds Gen8/a8xx; K11MCH1 marca como
 *     "very beta", use por sua conta e risco)
 *   · Adreno 5xx ou mais antigo / Mali / PowerVR — Turnip não se aplica;
 *     o app recomenda manter o driver do sistema.
 *
 * A busca usa a API pública do GitHub sem autenticação (limite de 60
 * requisições/hora para /releases). NADA é baixado automaticamente: o
 * download só acontece quando o usuário toca em "Baixar e importar".
 *
 * Como a compatibilidade é decidida:
 *   1. GPU do aparelho detectada (Vulkan via Eden, ou palpite por SoC
 *      conhecido a partir de Build.MODEL/HARDWARE quando o núcleo Eden
 *      não está carregado);
 *   2. cada asset de release é classificado pela família Adreno no nome
 *      (a6xx/a7xx/a8xx/gen8/gmem/sysmem) ou "genérico" (build regular do
 *      K11MCH1 cobre 6xx+7xx);
 *   3. resultados compatíveis primeiro, depois os demais (marcados).
 */
object TurnipDriverSearch {

    /** Repositórios consultados (ordem = prioridade). */
    val KNOWN_REPOS = listOf(
        "K11MCH1/AdrenoToolsDrivers",
        "StevenMXZ/Adreno-Tools-Drivers",
        "Weab-chan/freedreno_turnip-CI",
        "MrPurple/purple-turnip",
        "bmdhacks/armsx2-turnip"
    )

    private const val GITHUB_API = "https://api.github.com"
    private const val CONNECT_TIMEOUT_MS = 15000
    private const val READ_TIMEOUT_MS = 30000
    private const val MAX_RESULTS = 20

    enum class AdrenoFamily { A6XX, A7XX, A8XX, OTHER_ADRENO, NON_ADRENO, UNKNOWN }

    enum class DriverKind { TURNIP, QUALCOMM }

    data class DeviceGpuInfo(
        val model: String,
        val hardware: String,
        val gpuModel: String,
        val adrenoNumber: Int?,
        val family: AdrenoFamily,
        /** true = Turnip se aplica a este aparelho; false = manter driver do sistema. */
        val turnipSupported: Boolean,
        /** Explicação curta da compatibilidade (para exibir na tela). */
        val supportNote: String
    )

    data class TurnipDriverResult(
        val repo: String,
        val releaseName: String,
        val tag: String,
        val assetName: String,
        val downloadUrl: String,
        val htmlUrl: String,
        val sizeBytes: Long,
        val publishedAt: String,
        val kind: DriverKind,
        /** null = compatibilidade desconhecida (verificar nas notas da release). */
        val compatible: Boolean?,
        val compatNote: String
    )

    data class SearchOutcome(
        val items: List<TurnipDriverResult>,
        /** null = ok; "no_network" | "rate_limit" | "empty" | "http_<code>". */
        val error: String?
    )

    // ------------------------------------------------------------------
    // Detecção da GPU do aparelho
    // ------------------------------------------------------------------

    /**
     * Detecta modelo + GPU. Ordem: Vulkan (nome real do dispositivo, ex.:
     * "Adreno (TM) 619") via Eden quando o núcleo está carregado; senão
     * palpite por SoC conhecido a partir de Build.MODEL/HARDWARE.
     */
    fun detectDeviceGpu(context: Context): DeviceGpuInfo {
        val model = Build.MODEL ?: ""
        val hardware = Build.HARDWARE ?: ""
        var gpuModel = ""
        try {
            if (com.nesstation.app.core.jni.EdenNative.ensureLoaded()) {
                gpuModel = try {
                    org.yuzu.yuzu_emu.NativeLibrary.getGpuModel() ?: ""
                } catch (_: Throwable) { "" }
            }
        } catch (_: Throwable) {
        }
        if (gpuModel.isBlank() || gpuModel == "Unknown") gpuModel = ""
        var adreno = parseAdrenoNumber(gpuModel)
        if (adreno == null) adreno = guessAdrenoFromText("$model $hardware")
        val family = familyOf(adreno, gpuModel)
        val (supported, note) = when (family) {
            AdrenoFamily.A6XX -> true to
                "Adreno ${adreno ?: ""} (6xx): Turnip suportado — builds regulares."
            AdrenoFamily.A7XX -> true to
                "Adreno ${adreno ?: ""} (7xx): Turnip suportado — a710/a720 preferem a variante Gmem."
            AdrenoFamily.A8XX -> true to
                "Adreno ${adreno ?: ""} (8xx): Turnip em beta — só builds Gen8/a8xx, use com cautela."
            AdrenoFamily.OTHER_ADRENO -> false to
                "Adreno ${adreno ?: ""}: Turnip atual não cobre esta geração — mantenha o driver do sistema."
            AdrenoFamily.NON_ADRENO -> false to
                "GPU não-Adreno: o Turnip é só para Adreno — mantenha o driver do sistema."
            AdrenoFamily.UNKNOWN -> false to
                "GPU não identificada: confira a compatibilidade nas notas da release antes de instalar."
        }
        return DeviceGpuInfo(
            model = model, hardware = hardware, gpuModel = gpuModel,
            adrenoNumber = adreno, family = family,
            turnipSupported = supported, supportNote = note.trim()
        )
    }

    /** "Adreno (TM) 619" / "Turnip Adreno (TM) 730" -> 619 / 730. */
    fun parseAdrenoNumber(gpuModel: String): Int? {
        if (gpuModel.isBlank()) return null
        val m = Regex("(?i)adreno[^0-9]*([0-9]{3})").find(gpuModel) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    /**
     * Palpite de Adreno por SoC conhecido (quando o Vulkan não está
     * acessível). Ex.: moto g84 5G = Snapdragon 695 = Adreno 619.
     * Retorna null quando o SoC não é conhecido — nunca inventa GPU.
     */
    fun guessAdrenoFromText(text: String): Int? {
        val t = text.lowercase()
        // 1. Modelo conhecido (o nome do aparelho nem sempre traz o SoC:
        //    "moto g84 5G" = Snapdragon 695 = Adreno 619).
        val models = listOf(
            "moto g84" to 619, "g84" to 619
        )
        for ((key, gpu) in models) {
            if (t.contains(key)) return gpu
        }
        // 2. Codinome da plataforma Qualcomm (Build.BOARD/HARDWARE).
        val codenames = listOf(
            "sun" to 830, "sm8750" to 830, "pineapple" to 750, "sm8650" to 750,
            "kalama" to 740, "sm8550" to 740, "taro" to 730, "sm8475" to 730,
            "sm8450" to 730, "yupik" to 662, "lahaina" to 660, "sm8350" to 660,
            "sm8250" to 650, "sm8150" to 640, "holi" to 619, "sm6375" to 619
        )
        for ((key, gpu) in codenames) {
            if (t.contains(key)) return gpu
        }
        // 3. Nome comercial do SoC. Ordem importa: "8 gen 3" antes de "8 gen 1".
        val table = listOf(
            "8 elite" to 830, "8 gen 3" to 750, "8 gen 2" to 740,
            "8+ gen 1" to 730, "8 gen 1" to 730, "7+ gen 2" to 725,
            "7 gen 1" to 662, "6 gen 1" to 710, "888" to 660,
            "870" to 650, "865" to 650, "855" to 640, "845" to 630,
            "778g" to 642, "778" to 642, "780g" to 642, "750g" to 619,
            "750" to 619, "695" to 619, "680" to 610, "665" to 610,
            "662" to 610, "460" to 610, "4 gen 2" to 613
        )
        for ((key, gpu) in table) {
            if (t.contains(key)) return gpu
        }
        return null
    }

    fun familyOf(adrenoNumber: Int?, gpuModel: String): AdrenoFamily {
        val n = adrenoNumber
        if (n == null) {
            val g = gpuModel.lowercase()
            return when {
                g.contains("mali") || g.contains("powervr") ||
                    g.contains("apple") || g.contains("tegra") ||
                    g.contains("xclipse") -> AdrenoFamily.NON_ADRENO
                g.contains("adreno") -> AdrenoFamily.UNKNOWN
                else -> AdrenoFamily.UNKNOWN
            }
        }
        return when (n / 100) {
            6 -> AdrenoFamily.A6XX
            7 -> AdrenoFamily.A7XX
            8 -> AdrenoFamily.A8XX
            else -> AdrenoFamily.OTHER_ADRENO
        }
    }

    // ------------------------------------------------------------------
    // Classificação de assets
    // ------------------------------------------------------------------

    /**
     * Família Adreno que um asset cobre, pelo nome do arquivo/release.
     * null = genérico (build regular: cobre 6xx+7xx no K11MCH1).
     */
    fun assetFamily(assetName: String, releaseName: String, body: String): AdrenoFamily? {
        val t = ("$assetName $releaseName $body").lowercase()
        return when {
            t.contains("a8xx") || t.contains("gen8") || t.contains("gen 8") -> AdrenoFamily.A8XX
            t.contains("a7xx") || t.contains("a710") || t.contains("a720") ||
                t.contains("a730") || t.contains("a740") || t.contains("a750") -> AdrenoFamily.A7XX
            t.contains("a6xx") || t.contains("a619") || t.contains("a640") ||
                t.contains("a650") || t.contains("a660") -> AdrenoFamily.A6XX
            else -> null
        }
    }

    /** Compatibilidade do asset com a família do aparelho (null = desconhecida). */
    fun assetCompatible(assetFamily: AdrenoFamily?, deviceFamily: AdrenoFamily): Boolean? {
        if (deviceFamily == AdrenoFamily.UNKNOWN) return null
        if (deviceFamily == AdrenoFamily.NON_ADRENO ||
            deviceFamily == AdrenoFamily.OTHER_ADRENO
        ) return false
        if (assetFamily == null) {
            // Build genérico: cobre 6xx+7xx; para 8xx só vale build Gen8/a8xx.
            return deviceFamily != AdrenoFamily.A8XX
        }
        return assetFamily == deviceFamily
    }

    // ------------------------------------------------------------------
    // Busca nas releases (API do GitHub)
    // ------------------------------------------------------------------

    /**
     * Pesquisa releases dos repositórios conhecidos.
     * @param query texto do usuário (modelo do celular, GPU, versão...);
     *   vazio = só os lançamentos mais recentes de cada repo.
     * @return resultados ordenados: compatíveis primeiro, mais recentes antes.
     */
    suspend fun searchReleases(
        query: String,
        device: DeviceGpuInfo
    ): SearchOutcome = withContext(Dispatchers.IO) {
        val tokens = query.lowercase().split(Regex("\\s+"))
            .filter { it.length >= 2 }
        val found = ArrayList<TurnipDriverResult>()
        var anyOk = false
        var rateLimited = false
        for (repo in KNOWN_REPOS) {
            val url = "$GITHUB_API/repos/$repo/releases?per_page=8"
            val json = try {
                httpGet(url)
            } catch (e: HttpException) {
                if (e.code == 403 || e.code == 429) rateLimited = true
                null
            } catch (_: Exception) {
                null
            } ?: continue
            anyOk = true
            try {
                val releases = JSONArray(json)
                for (i in 0 until releases.length()) {
                    val rel = releases.getJSONObject(i)
                    val releaseName = rel.optString("name", "")
                    val tag = rel.optString("tag_name", "")
                    val htmlUrl = rel.optString("html_url", "")
                    val published = rel.optString("published_at", "")
                    val body = rel.optString("body", "")
                    val assets = rel.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        val name = asset.optString("name", "")
                        if (!name.lowercase().endsWith(".zip")) continue
                        val lower = name.lowercase()
                        val isDriverZip = lower.contains("turnip") ||
                            lower.contains("adreno") ||
                            lower.contains("qualcomm") ||
                            lower.contains("vulkan")
                        if (!isDriverZip) continue
                        // Filtro por texto do usuário (nome/tag/asset/corpo).
                        if (tokens.isNotEmpty()) {
                            val hay = "$releaseName $tag $name $body".lowercase()
                            if (tokens.none { hay.contains(it) }) continue
                        }
                        val kind = if (lower.contains("qualcomm") &&
                            !lower.contains("turnip")
                        ) DriverKind.QUALCOMM else DriverKind.TURNIP
                        val fam = assetFamily(name, releaseName, body)
                        val compat = assetCompatible(fam, device.family)
                        val note = compatNoteFor(fam, compat, name)
                        found.add(
                            TurnipDriverResult(
                                repo = repo, releaseName = releaseName.ifBlank { tag },
                                tag = tag, assetName = name,
                                downloadUrl = asset.optString("browser_download_url", ""),
                                htmlUrl = htmlUrl,
                                sizeBytes = asset.optLong("size", 0),
                                publishedAt = published, kind = kind,
                                compatible = compat, compatNote = note
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (!anyOk) {
            return@withContext SearchOutcome(
                emptyList(),
                if (rateLimited) "rate_limit" else "no_network"
            )
        }
        val sorted = found.sortedWith(
            compareByDescending<TurnipDriverResult> { it.compatible == true }
                .thenByDescending { it.compatible != false }
                .thenByDescending { it.publishedAt }
        ).take(MAX_RESULTS)
        SearchOutcome(sorted, if (sorted.isEmpty()) "empty" else null)
    }

    private fun compatNoteFor(
        family: AdrenoFamily?,
        compatible: Boolean?,
        assetName: String
    ): String {
        val lower = assetName.lowercase()
        val variant = when {
            lower.contains("gmem") -> " · variante Gmem (recomendada para a710/a720)"
            lower.contains("sysmem") -> " · variante Sysmem"
            lower.contains("patched") -> " · build com patches extras"
            lower.contains("oneui") -> " · variante One UI (Samsung)"
            else -> ""
        }
        return when (compatible) {
            true -> "Compatível com este aparelho$variant"
            false -> "Não é para a GPU deste aparelho$variant"
            null -> "Compatibilidade não confirmada — confira as notas da release$variant"
        }
    }

    // ------------------------------------------------------------------
    // Consulta digitada pelo usuário
    // ------------------------------------------------------------------

    /**
     * Termos da consulta que filtram drivers (versão, variante, GPU):
     * "v26", "r8", "gen8", "gmem", "sysmem", "turnip", "qualcomm",
     * "a6xx"/"a7xx"/"a8xx" ou um número Adreno ("619"). Um nome de modelo
     * puro ("moto g84 5G") não tem termo de driver — nesse caso a busca
     * filtra só pela compatibilidade com a GPU, sem excluir releases.
     */
    fun driverTerms(query: String): List<String> {
        return query.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { token ->
                token.length >= 2 && (
                    token.startsWith("v") && token.drop(1).firstOrNull()?.isDigit() == true ||
                        token.startsWith("r") && token.drop(1).firstOrNull()?.isDigit() == true ||
                        token.startsWith("gen") ||
                        token == "gmem" || token == "sysmem" ||
                        token == "turnip" || token == "qualcomm" ||
                        token == "patched" || token == "oneui" ||
                        token.matches(Regex("a[678]xx")) ||
                        token.matches(Regex("a[0-9]{3}")) ||
                        token.matches(Regex("[0-9]{3}"))
                    )
            }
    }

    /**
     * Se a consulta nomear um SoC/GPU conhecido ("moto g84 5G" -> Adreno
     * 619), usa essa GPU como base da compatibilidade; senão mantém a GPU
     * detectada do aparelho.
     */
    fun resolveQueryDevice(query: String, device: DeviceGpuInfo): DeviceGpuInfo {
        val guessed = guessAdrenoFromText(query) ?: return device
        if (guessed == device.adrenoNumber) return device
        val family = familyOf(guessed, "Adreno $guessed")
        val (supported, note) = when (family) {
            AdrenoFamily.A6XX -> true to
                "Adreno $guessed (6xx): Turnip suportado — builds regulares."
            AdrenoFamily.A7XX -> true to
                "Adreno $guessed (7xx): Turnip suportado — a710/a720 preferem a variante Gmem."
            AdrenoFamily.A8XX -> true to
                "Adreno $guessed (8xx): Turnip em beta — só builds Gen8/a8xx, use com cautela."
            else -> false to
                "Adreno $guessed: Turnip atual não cobre esta geração — mantenha o driver do sistema."
        }
        return device.copy(
            adrenoNumber = guessed, family = family,
            turnipSupported = supported, supportNote = note
        )
    }

    // ------------------------------------------------------------------
    // Download explícito (só quando o usuário pedir)
    // ------------------------------------------------------------------

    /**
     * Baixa o zip do driver para o cache do app. Chamado SOMENTE a partir
     * do toque em "Baixar e importar" na tela de busca — nunca automático.
     * @return arquivo baixado, ou null em caso de falha.
     */
    suspend fun downloadDriver(
        context: Context,
        url: String,
        fileName: String,
        onProgress: ((Int) -> Unit)? = null
    ): File? = withContext(Dispatchers.IO) {
        try {
            val base = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val safeName = if (base.lowercase().endsWith(".zip")) base else "$base.zip"
            val dir = File(context.cacheDir, "turnip").apply { mkdirs() }
            val out = File(dir, safeName)
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 120000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NesStation")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var read: Int
                        var done = 0L
                        while (input.read(buf).also { read = it } >= 0) {
                            output.write(buf, 0, read)
                            done += read
                            if (total > 0) onProgress?.invoke(((done * 100) / total).toInt())
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (!out.isFile || out.length() < 1024) {
                out.delete()
                return@withContext null
            }
            // Checagem mínima de zip (assinatura PK\x03\x04 ou diretório vazio).
            val magic = ByteArray(4)
            out.inputStream().use { it.read(magic) }
            if (!(magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte())) {
                out.delete()
                return@withContext null
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // HTTP mínimo (sem dependências novas)
    // ------------------------------------------------------------------

    class HttpException(val code: Int) : Exception("HTTP $code")

    /** GET com JSON; lança HttpException em status de erro. */
    fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "NesStation")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw HttpException(code)
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

}
