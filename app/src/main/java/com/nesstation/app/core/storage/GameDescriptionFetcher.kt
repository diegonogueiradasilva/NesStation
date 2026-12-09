package com.nesstation.app.core.storage

import android.content.Context
import android.util.Log
import com.nesstation.app.core.model.GameEntry
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/**
 * v7: descrição automática dos jogos da biblioteca.
 *
 * Fonte: Wikipédia pública (API `action=query`, sem chave e sem conta —
 * a mesma filosofia da fonte de capas que o app já usa, o banco público
 * de miniaturas libretro, que não tem descrições). O app não tinha
 * nenhuma fonte de descrição antes; nenhuma API nova com chave foi
 * inventada: a Wikipédia é aberta e não exige cadastro.
 *
 * Fluxo:
 *   1. limpa o título do jogo (tira tags `(USA)`/`[!]`/`(Disc 1)`);
 *   2. busca o artigo na Wikipédia do idioma do app (pt → pt.wikipedia.org,
 *      es → es.wikipedia.org, demais → en) com `list=search`;
 *   3. lê o resumo (`prop=extracts`, 3 frases) do primeiro resultado;
 *   4. sem artigo em pt/es, tenta de novo em inglês.
 *
 * A descrição é salva no [RomStore] ([RomStore.setDescription]) e os
 * jogos sem artigo são marcados como "já tentado" (SharedPreferences
 * "game_descriptions") para o lote não refazer a mesma busca a cada
 * abertura de plataforma. Tudo roda em thread IO; falha de rede só
 * retorna null e nunca quebra o lote.
 */
object GameDescriptionFetcher {

    private const val TAG = "GameDescFetcher"
    private const val USER_AGENT = "NesStation/1.0 (Android; description-fetcher)"
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 10000
    private const val MAX_BODY_BYTES = 256 * 1024
    private const val PREFS_NAME = "game_descriptions"
    private const val KEY_TRIED = "tried_ids"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun triedIds(context: Context): MutableSet<String> =
        prefs(context).getStringSet(KEY_TRIED, emptySet())?.toMutableSet()
            ?: mutableSetOf()

    private fun markTried(context: Context, gameId: String) {
        val set = triedIds(context)
        if (set.add(gameId)) {
            prefs(context).edit().putStringSet(KEY_TRIED, set).apply()
        }
    }

    /** Este jogo já teve a descrição buscada (com ou sem sucesso)? */
    fun wasTried(context: Context, gameId: String): Boolean =
        gameId in triedIds(context)

    /** Título limpo para buscar: sem tags de região/dump nem sublinhados. */
    private fun cleanSearchTitle(game: GameEntry): String {
        var t = game.customTitle?.takeIf { it.isNotBlank() } ?: game.title
        t = t.replace(Regex("\\[[^\\]]*\\]"), " ")
        t = t.replace(Regex("\\([^)]*\\)"), " ")
        t = t.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        return t
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as? HttpURLConnection)
            ?: return null
        return try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.connect()
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_BODY_BYTES) return null
            String(bytes, Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Busca o resumo de [query] na Wikipédia de [lang] (ex.: "pt").
     * Retorna null quando não há artigo ou a rede falhou.
     */
    private fun fetchFromWikipedia(query: String, lang: String): String? {
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Throwable) {
            return null
        }
        val searchUrl = "https://$lang.wikipedia.org/w/api.php" +
            "?action=query&list=search&srsearch=$encoded&srlimit=1&format=json"
        val searchJson = httpGet(searchUrl) ?: return null
        val title = try {
            JSONObject(searchJson).optJSONObject("query")
                ?.optJSONArray("search")?.optJSONObject(0)
                ?.optString("title")?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        } ?: return null
        val titleEncoded = try {
            URLEncoder.encode(title, "UTF-8")
        } catch (_: Throwable) {
            return null
        }
        val extractUrl = "https://$lang.wikipedia.org/w/api.php" +
            "?action=query&prop=extracts&exintro=1&explaintext=1" +
            "&exsentences=3&titles=$titleEncoded&format=json"
        val extractJson = httpGet(extractUrl) ?: return null
        return try {
            val pages = JSONObject(extractJson).optJSONObject("query")
                ?.optJSONObject("pages") ?: return null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val extract = page.optString("extract", "").trim()
                if (extract.isNotBlank()) return extract
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Descrição de um jogo (já salva primeiro; senão busca online).
     * Chamar em thread IO. Retorna null quando não há descrição.
     * Não marca "já tentado" nem salva — ver [fetchAndSaveDescription].
     */
    fun fetchDescription(context: Context, game: GameEntry): String? {
        game.description?.takeIf { it.isNotBlank() }?.let { return it }
        val query = cleanSearchTitle(game)
        if (query.isBlank()) return null
        val lang = when (LocaleHelper.resolveLocale(context).language.lowercase()) {
            "pt" -> "pt"
            "es" -> "es"
            else -> "en"
        }
        for (wikiLang in listOf(lang, "en").distinct()) {
            try {
                val desc = fetchFromWikipedia(query, wikiLang)
                if (!desc.isNullOrBlank()) return desc
            } catch (t: Throwable) {
                Log.w(TAG, "Wikipedia ($wikiLang) falhou para '$query': ${t.message}")
            }
        }
        return null
    }

    /**
     * Busca, marca como tentado e salva no [RomStore] quando encontrada.
     * Retorna a descrição ou null.
     */
    fun fetchAndSaveDescription(context: Context, game: GameEntry): String? {
        val desc = fetchDescription(context, game)
        markTried(context, game.id)
        if (!desc.isNullOrBlank()) {
            RomStore.setDescription(context, game.id, desc)
        }
        return desc
    }

    /**
     * Lote: busca a descrição dos jogos que ainda não têm e que nunca
     * foram tentados. Retorna quantas descrições foram encontradas.
     * Chamar em thread IO.
     */
    fun fetchMissingDescriptions(
        context: Context,
        games: List<GameEntry>,
        onProgress: ((Int, Int) -> Unit)? = null
    ): Int {
        val pending = games.filter {
            it.description.isNullOrBlank() && !wasTried(context, it.id)
        }
        var done = 0
        var fetched = 0
        for (game in pending) {
            val desc = try {
                fetchAndSaveDescription(context, game)
            } catch (_: Throwable) {
                null
            }
            if (!desc.isNullOrBlank()) fetched++
            done++
            onProgress?.invoke(done, pending.size)
        }
        return fetched
    }
}
