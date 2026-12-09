package com.nesstation.app.achievements

import android.content.Context
import com.nesstation.app.R
import com.nesstation.app.core.storage.RomStore
import org.json.JSONObject

/**
 * ★★ v7 — Conquistas LOCAIS por jogo (estilo RetroAchievements, sem servidor).
 *
 * ## Por que não é o RetroAchievements oficial
 * O RetroAchievements (retroachievements.org) exige três coisas que este
 * projeto não tem e que não dá para inventar sem o usuário:
 *  1. **Conta no site + credencial** — login/senha ou token do usuário no
 *     retroachievements.org. A tarefa proíbe criar conta e pedir credencial.
 *  2. **rcheevos (rc_client) nativo em cada núcleo** — nenhum dos 19 núcleos
 *     do NesStation integra o rcheevos (busca por `rcheevos`/`rc_client` em
 *     `core/` não retornou nada; o único comentário sobre RA no projeto diz
 *     que o GameBox "has no RA"). Integrar exigiria expor a RAM de cada
 *     núcleo via JNI e compilar o rcheevos para cada um — trabalho de
 *     núcleo, fora do escopo desta v7.
 *  3. **Catálogo de conquistas por jogo no servidor** — as conquistas
 *     oficiais são definidas por jogo (hash da ROM) no site; sem conta e
 *     sem rcheevos não há como desbloqueá-las.
 *
 * ## O que foi implementado no lugar
 * Conquistas locais, 100% offline, avaliadas a partir de dados que o app
 * já guarda ([RomStore]: jogos na biblioteca, favoritos, tempo de jogo,
 * última vez jogado) + contadores próprios deste arquivo (sessões e tempo
 * por jogo, batalhas online criadas/entradas, convites compartilhados).
 *
 * ## Como o tempo/sessões passam a ser contados
 * Hoje [RomStore.addPlayTime] só é chamado pelo fluxo do Dreamcast e
 * `lastPlayedAt` só é atualizado para jogos Java — ou seja, para NES/SNES/
 * etc. esses campos ficam zerados. Por isso existe [recordSession]: o
 * integrador (ver relatório da v7) chama [recordSession] na saída do
 * emulador com a duração da sessão, e a partir daí as conquistas de tempo
 * e de sessões passam a funcionar em todos os núcleos, sem tocar em
 * nenhum núcleo. As conquistas de biblioteca/favoritos/netplay já
 * funcionam sem nenhuma integração extra.
 */
object LocalAchievements {

    private const val PREFS = "local_achievements_v7"
    private const val KEY_SESSIONS_TOTAL = "sessions_total"
    private const val KEY_TIME_TOTAL_MS = "time_total_ms"
    private const val KEY_NETPLAY_HOSTED = "netplay_hosted"
    private const val KEY_NETPLAY_JOINED = "netplay_joined"
    private const val KEY_INVITES_SHARED = "invites_shared"
    private const val KEY_PER_GAME = "per_game_json"
    private const val KEY_UNLOCKED = "unlocked_json"

    /** Jogos de batalha usam id sintético `battle_...` — não contam como jogo local. */
    private const val BATTLE_ID_PREFIX = "battle_"

    /** Sessão mínima para contar como "uma partida" (evita contar abre-fecha). */
    private const val MIN_SESSION_MS = 10_000L

    enum class NetplayEvent { HOSTED, JOINED, INVITE_SHARED }

    /** Métrica que uma conquista observa. */
    enum class Metric {
        SESSIONS_TOTAL,
        TIME_TOTAL_MS,
        TIME_SINGLE_GAME_MS,
        GAMES_IN_LIBRARY,
        GAMES_PLAYED,
        FAVORITES,
        NETPLAY_ANY,
        NETPLAY_HOSTED,
        NETPLAY_JOINED,
        NETPLAY_INVITES
    }

    /** Definição de uma conquista (título/descrição vivem em strings.xml). */
    data class Def(
        val id: String,
        val titleRes: Int,
        val descRes: Int,
        val points: Int,
        val metric: Metric,
        val target: Long,
        /** "play" = jogando · "netplay" = batalha online (agrupamento na tela). */
        val category: String
    )

    /** Estado de uma conquista para exibição. */
    data class State(
        val def: Def,
        val current: Long,
        val unlocked: Boolean,
        val unlockedAt: Long
    ) {
        val target: Long get() = def.target
        val progress: Float get() = if (def.target <= 0L) 1f else (current.toFloat() / def.target).coerceIn(0f, 1f)
    }

    /** Resultado da avaliação: todos os estados + as que acabaram de desbloquear. */
    data class Evaluation(val states: List<State>, val newlyUnlocked: List<State>) {
        val totalPoints: Int get() = states.filter { it.unlocked }.sumOf { it.def.points }
        val unlockedCount: Int get() = states.count { it.unlocked }
    }

    val DEFS: List<Def> = listOf(
        Def("first_game", R.string.v7_ach_first_game_title, R.string.v7_ach_first_game_desc, 10, Metric.SESSIONS_TOTAL, 1L, "play"),
        Def("collector_5", R.string.v7_ach_collector_5_title, R.string.v7_ach_collector_5_desc, 10, Metric.GAMES_IN_LIBRARY, 5L, "play"),
        Def("collector_25", R.string.v7_ach_collector_25_title, R.string.v7_ach_collector_25_desc, 25, Metric.GAMES_IN_LIBRARY, 25L, "play"),
        Def("favorite_3", R.string.v7_ach_favorite_3_title, R.string.v7_ach_favorite_3_desc, 10, Metric.FAVORITES, 3L, "play"),
        Def("time_30m", R.string.v7_ach_time_30m_title, R.string.v7_ach_time_30m_desc, 15, Metric.TIME_SINGLE_GAME_MS, 30L * 60L * 1000L, "play"),
        Def("time_3h", R.string.v7_ach_time_3h_title, R.string.v7_ach_time_3h_desc, 30, Metric.TIME_SINGLE_GAME_MS, 3L * 60L * 60L * 1000L, "play"),
        Def("total_5h", R.string.v7_ach_total_5h_title, R.string.v7_ach_total_5h_desc, 25, Metric.TIME_TOTAL_MS, 5L * 60L * 60L * 1000L, "play"),
        Def("sessions_25", R.string.v7_ach_sessions_25_title, R.string.v7_ach_sessions_25_desc, 20, Metric.SESSIONS_TOTAL, 25L, "play"),
        Def("netplay_first", R.string.v7_ach_netplay_first_title, R.string.v7_ach_netplay_first_desc, 15, Metric.NETPLAY_ANY, 1L, "netplay"),
        Def("netplay_host_5", R.string.v7_ach_netplay_host_5_title, R.string.v7_ach_netplay_host_5_desc, 20, Metric.NETPLAY_HOSTED, 5L, "netplay"),
        Def("netplay_join_5", R.string.v7_ach_netplay_join_5_title, R.string.v7_ach_netplay_join_5_desc, 20, Metric.NETPLAY_JOINED, 5L, "netplay"),
        Def("netplay_invite_3", R.string.v7_ach_netplay_invite_3_title, R.string.v7_ach_netplay_invite_3_desc, 15, Metric.NETPLAY_INVITES, 3L, "netplay")
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Registra uma sessão de jogo local (chamar na saída do emulador — ver
     * relatório da v7 para o ponto exato). Sessões de batalha (`battle_...`)
     * e sessões com menos de 10 s são ignoradas. O tempo é somado mesmo
     * quando a sessão não conta (a sessão em si só conta acima de 10 s).
     */
    fun recordSession(context: Context, gameId: String, playedMs: Long) {
        if (gameId.isBlank() || gameId.startsWith(BATTLE_ID_PREFIX)) return
        if (playedMs <= 0L) return
        val p = prefs(context)
        val perGame = readPerGame(p.getString(KEY_PER_GAME, null))
        val entry = perGame.optJSONObject(gameId) ?: JSONObject()
        entry.put("ms", entry.optLong("ms", 0L) + playedMs)
        if (playedMs >= MIN_SESSION_MS) {
            entry.put("sessions", entry.optLong("sessions", 0L) + 1L)
        }
        perGame.put(gameId, entry)
        p.edit()
            .putString(KEY_PER_GAME, perGame.toString())
            .putLong(KEY_TIME_TOTAL_MS, p.getLong(KEY_TIME_TOTAL_MS, 0L) + playedMs)
            .putLong(
                KEY_SESSIONS_TOTAL,
                p.getLong(KEY_SESSIONS_TOTAL, 0L) + if (playedMs >= MIN_SESSION_MS) 1L else 0L
            )
            .apply()
    }

    /** Registra um evento de netplay (chamado pelos fluxos de sala/convite). */
    fun recordNetplayEvent(context: Context, event: NetplayEvent) {
        val p = prefs(context)
        val key = when (event) {
            NetplayEvent.HOSTED -> KEY_NETPLAY_HOSTED
            NetplayEvent.JOINED -> KEY_NETPLAY_JOINED
            NetplayEvent.INVITE_SHARED -> KEY_INVITES_SHARED
        }
        p.edit().putLong(key, p.getLong(key, 0L) + 1L).apply()
    }

    /**
     * Avalia todas as conquistas com os dados atuais, persiste as que
     * acabaram de desbloquear (com a data) e devolve os estados + as novas.
     * Idempotente: chamar de novo não duplica desbloqueios.
     */
    fun evaluate(context: Context): Evaluation {
        val p = prefs(context)
        val library: List<com.nesstation.app.core.model.GameEntry> = try { RomStore.loadAll(context) } catch (_: Exception) { emptyList() }
        val perGame = readPerGame(p.getString(KEY_PER_GAME, null))

        // Maior tempo num mesmo jogo: soma o que o RomStore já tem (ex.: DC)
        // com o que recordSession contou, por jogo.
        var maxSingleGameMs = 0L
        val playedIds = HashSet<String>()
        for (entry in library) {
            val mine = perGame.optJSONObject(entry.id)?.optLong("ms", 0L) ?: 0L
            val total = entry.playTimeMs + mine
            if (total > maxSingleGameMs) maxSingleGameMs = total
            if (entry.lastPlayedAt > 0L || mine > 0L) playedIds.add(entry.id)
        }
        // Jogos que só existem no meu contador (ex.: removidos da biblioteca).
        val keys = perGame.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val mine = perGame.optJSONObject(id)?.optLong("ms", 0L) ?: 0L
            if (mine > maxSingleGameMs) maxSingleGameMs = mine
            if (mine > 0L) playedIds.add(id)
        }

        // Tempo já registrado no RomStore (ex.: Dreamcast) — somado ao meu
        // contador para o total geral. Loop explícito em vez de fold/sumOf:
        // o tipo de GameEntry não existe no classpath isolado do kotlinc 1.9.0
        // e o fold falhava a inferência dos parâmetros do lambda.
        var romStoreTimeMs = 0L
        for (entry in library) {
            romStoreTimeMs += entry.playTimeMs
        }

        val hosted = p.getLong(KEY_NETPLAY_HOSTED, 0L)
        val joined = p.getLong(KEY_NETPLAY_JOINED, 0L)
        val values = mapOf<Metric, Long>(
            Metric.SESSIONS_TOTAL to p.getLong(KEY_SESSIONS_TOTAL, 0L),
            Metric.TIME_TOTAL_MS to (romStoreTimeMs + p.getLong(KEY_TIME_TOTAL_MS, 0L)),
            Metric.TIME_SINGLE_GAME_MS to maxSingleGameMs,
            Metric.GAMES_IN_LIBRARY to library.size.toLong(),
            Metric.GAMES_PLAYED to playedIds.size.toLong(),
            Metric.FAVORITES to library.count { it.isFavorite }.toLong(),
            Metric.NETPLAY_ANY to (hosted + joined),
            Metric.NETPLAY_HOSTED to hosted,
            Metric.NETPLAY_JOINED to joined,
            Metric.NETPLAY_INVITES to p.getLong(KEY_INVITES_SHARED, 0L)
        )

        val unlocked = readUnlocked(p.getString(KEY_UNLOCKED, null))
        val newly = ArrayList<State>()
        val states = DEFS.map { def ->
            val current = values[def.metric] ?: 0L
            val wasUnlocked = unlocked.has(def.id)
            val unlockedAt = if (wasUnlocked) unlocked.optLong(def.id, 0L) else 0L
            val nowUnlocked = wasUnlocked || current >= def.target
            val at = if (!wasUnlocked && nowUnlocked) {
                val now = System.currentTimeMillis()
                unlocked.put(def.id, now)
                now
            } else unlockedAt
            val state = State(def, current, nowUnlocked, at)
            if (!wasUnlocked && nowUnlocked) newly.add(state)
            state
        }
        if (newly.isNotEmpty()) {
            p.edit().putString(KEY_UNLOCKED, unlocked.toString()).apply()
        }
        return Evaluation(states, newly)
    }

    private fun readPerGame(raw: String?): JSONObject {
        if (raw.isNullOrBlank()) return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    private fun readUnlocked(raw: String?): JSONObject {
        if (raw.isNullOrBlank()) return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }
}
