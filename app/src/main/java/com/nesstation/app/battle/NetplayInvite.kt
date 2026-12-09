package com.nesstation.app.battle

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.nesstation.app.R
import com.nesstation.app.achievements.LocalAchievements
import kotlin.concurrent.thread

/**
 * ★★ v7 — Convite netplay por código/link + entrar numa sala por código.
 *
 * O que já existia: o servidor de batalha (Go, em `server/`, público em
 * afei.ddns.net:1808/1909) já cria salas com id aleatório de 8 caracteres
 * ([BattleApi.createRoom]/[BattleApi.joinRoom]/[BattleApi.rooms]) e a
 * [BattleScreen] já lista salas e entra nelas pelas mesas do fliperama.
 * O que faltava — e este arquivo implementa — era o **convite**: copiar /
 * compartilhar o código da sala e entrar digitando (ou colando) esse código,
 * sem precisar procurar a sala na lista.
 *
 * ## Formato do convite
 * - Código: o próprio id da sala (8 caracteres, ex.: `AB12CD34`).
 * - Link: `nesstation://netplay?room=AB12CD34&game=kof97` — texto pronto para
 *   compartilhar. O deep link AINDA NÃO abre o app sozinho: falta o
 *   intent-filter no AndroidManifest.xml e a rota no NesApp (ver relatório
 *   da v7). Quem recebe o link copia o código e usa "Entrar com código".
 *
 * ## Rede local (LAN)
 * Não foi preciso código novo: o servidor Go já escuta em todas as
 * interfaces (`httpAddr: ":1808"`, `tcpAddr: ":1909"` em
 * `server/config.json`) e o app já permite trocar o endereço do servidor
 * (BattleScreen > Configurações do servidor). Para jogar na Wi-Fi de casa
 * basta rodar o servidor num PC na mesma rede e apontar o app para ele —
 * o convite por código funciona exatamente igual. Passos no relatório.
 */
object NetplayInvite {

    /** Esquema do link de convite (texto; deep link real é trabalho futuro). */
    const val INVITE_SCHEME = "nesstation://netplay"

    /** Código de sala tem 8 caracteres alfanuméricos (randomID()[:8] no servidor). */
    private val CODE_REGEX = Regex("[A-Za-z0-9]{8}")
    private val ROOM_PARAM_REGEX = Regex("room=([A-Za-z0-9]{4,16})", RegexOption.IGNORE_CASE)

    /** Resultado de [joinByCode]. */
    sealed class JoinResult {
        /** Sala encontrada, ROM pronta e join aceito pelo servidor. */
        data class Success(val room: BattleApi.Room, val game: BattleApi.Game, val tcpAddr: String) : JoinResult()
        /** Falha — [message] já está em linguagem do usuário. */
        data class Error(val message: String) : JoinResult()
    }

    /** Código de exibição (sempre maiúsculo). */
    fun displayCode(roomId: String): String = roomId.trim().uppercase()

    /**
     * Extrai o código de sala de um texto colado: aceita o código puro
     * (`AB12CD34`), o link (`nesstation://netplay?room=AB12CD34&game=kof97`)
     * ou o texto inteiro do convite. Retorna "" quando não há código válido.
     */
    fun normalizeCode(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val text = raw.trim()
        ROOM_PARAM_REGEX.find(text)?.let { return it.groupValues[1].uppercase() }
        CODE_REGEX.find(text)?.let { return it.value.uppercase() }
        return ""
    }

    /** Link de convite da sala (texto; ver cabeçalho sobre o deep link). */
    fun buildInviteLink(roomId: String, gameId: String): String {
        val code = displayCode(roomId)
        return if (gameId.isBlank()) "$INVITE_SCHEME?room=$code"
        else "$INVITE_SCHEME?room=$code&game=$gameId"
    }

    /** Texto completo do convite, pronto para compartilhar. */
    fun buildInviteText(context: Context, roomId: String, gameTitle: String, gameId: String): String {
        val code = displayCode(roomId)
        return context.getString(
            R.string.v7_netplay_invite_text,
            code,
            gameTitle.ifBlank { gameId },
            buildInviteLink(roomId, gameId)
        )
    }

    /** Copia o código da sala para a área de transferência. */
    fun copyCode(context: Context, roomId: String): Boolean {
        return try {
            val code = displayCode(roomId)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("NesStation", code))
            Toast.makeText(context, R.string.v7_netplay_invite_copied, Toast.LENGTH_SHORT).show()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Abre o seletor de compartilhamento com o convite da sala.
     * Também registra o evento para a conquista local "Chamou os amigos".
     */
    fun shareInvite(context: Context, roomId: String, gameTitle: String, gameId: String): Boolean {
        return try {
            val text = buildInviteText(context, roomId, gameTitle, gameId)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(intent, context.getString(R.string.v7_netplay_share_chooser))
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            LocalAchievements.recordNetplayEvent(context, LocalAchievements.NetplayEvent.INVITE_SHARED)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Entra numa sala pelo código, fazendo todo o fluxo que a BattleScreen
     * faz ao clicar numa mesa: procura a sala na lista do servidor, resolve
     * o jogo, baixa a ROM se ainda não existir e chama joinRoom.
     *
     * Roda em thread de fundo (a API é HttpURLConnection bloqueante, igual
     * ao resto do módulo battle); [onProgress] e [onResult] são chamados na
     * thread principal. [onProgress] recebe 0f..1f durante o download da ROM
     * (ou null quando não está baixando).
     */
    fun joinByCode(
        context: Context,
        rawCode: String,
        onProgress: ((Float?) -> Unit)? = null,
        onResult: (JoinResult) -> Unit
    ) {
        val appContext = context.applicationContext
        val code = normalizeCode(rawCode)
        val mainHandler = Handler(Looper.getMainLooper())
        fun postResult(result: JoinResult) {
            mainHandler.post { onResult(result) }
        }
        fun postProgress(p: Float?) {
            if (onProgress == null) return
            mainHandler.post { onProgress.invoke(p) }
        }
        if (code.isEmpty()) {
            postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_empty)))
            return
        }
        if (!BattleSession.isLoggedIn(appContext)) {
            postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_login)))
            return
        }
        thread(name = "netplay-join-by-code", isDaemon = true) {
            try {
                val api = BattleApi(appContext)
                val rooms = api.rooms()
                val room = rooms.firstOrNull { it.id.equals(code, ignoreCase = true) }
                if (room == null) {
                    postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_not_found)))
                    return@thread
                }
                val games = api.games()
                val game = games.firstOrNull { it.id == room.gameId }
                if (game == null) {
                    postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_not_found)))
                    return@thread
                }
                if (!BattleRomStore.hasRom(appContext, game.fileName)) {
                    postProgress(0f)
                    api.downloadRom(game, BattleRomStore.romFile(appContext, game.fileName)) { done: Long, total: Long ->
                        if (total > 0) postProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                    postProgress(null)
                }
                val token = BattleSession.getToken(appContext)
                if (token.isNullOrBlank()) {
                    postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_login)))
                    return@thread
                }
                val (joined, tcp) = api.joinRoom(room.id, token, spectate = false)
                LocalAchievements.recordNetplayEvent(appContext, LocalAchievements.NetplayEvent.JOINED)
                postResult(JoinResult.Success(joined, game, tcp))
            } catch (e: Exception) {
                if (e is BattleApi.ApiException && e.code == 401) {
                    BattleSession.logout(appContext)
                    postResult(JoinResult.Error(appContext.getString(R.string.v7_netplay_join_login)))
                } else {
                    postResult(JoinResult.Error(e.message ?: appContext.getString(R.string.v7_netplay_join_not_found)))
                }
            }
        }
    }
}
