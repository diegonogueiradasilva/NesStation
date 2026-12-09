package com.nesstation.app.ui.emulator

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.core.engine.EmulatorEngine
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.ui.settings.KeyMapStore
import com.nesstation.app.ui.settings.KeymapScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// ===========================================================================
// ★ v7 — Recursos dentro do jogo (todos os núcleos, salvo indicação contrária).
//
//   · Mapeamento ao vivo com o jogo PAUSADO (decisão de UX própria do diego —
//     o Octopus edita com o jogo rodando; aqui o jogo pausa ao abrir o editor
//     e continua de onde parou ao salvar/cancelar — ver EmulatorScreen).
//   · Botão oculto continua funcionando: esconder só zera a opacidade do
//     desenho — o vínculo físico (KeyMapStore) e os pontos de toque seguem
//     ativos. O editor Octopus já desenhava assim desde a v6; a v7 só
//     acrescenta a opção "mostrar botões só com controle conectado".
//   · Botões virtuais móveis/redimensionáveis por jogo: editor Octopus da v6
//     (OverlayEditor) — a v7 acrescenta o rótulo do botão físico vinculado
//     em cada botão do editor + pontos de toque (Octopus) para NDS/DOS.
//   · Perfis de keymap por jogo (modo Gamepad/Teclado), com troca no menu
//     durante o jogo e carregamento automático ao abrir o jogo.
//   · Rewind por snapshots de save state (núcleos leves).
//   · Download de cheats prontos do banco público libretro-database.
//   · FPS na tela (liga/desliga no menu do jogo; o HUD já existia na v6).
//   · Teclado e mouse Bluetooth como entrada.
//   · Economia de bateria por limite de FPS (EmulatorEngine.setFrameLimit).
// ===========================================================================

/**
 * Preferências v7 por jogo (SharedPreferences próprio — não mexe no
 * PadLayoutStore da v6, cujo save/load tem 254 campos).
 * Chave = "<gameId>|<nome>".
 */
object V7GamePrefs {
    private const val PREFS = "v7_ingame_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(gameId: String, name: String) = gameId + "|" + name

    fun isRewindEnabled(ctx: Context, gameId: String): Boolean =
        prefs(ctx).getBoolean(key(gameId, "rewind"), false)

    fun setRewindEnabled(ctx: Context, gameId: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(key(gameId, "rewind"), enabled).apply()
    }

    fun isBatterySaver(ctx: Context, gameId: String): Boolean =
        prefs(ctx).getBoolean(key(gameId, "battery"), false)

    fun setBatterySaver(ctx: Context, gameId: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(key(gameId, "battery"), enabled).apply()
    }

    /** FPS-alvo do modo economia de bateria (padrão 30). */
    fun batteryFps(ctx: Context, gameId: String): Int =
        prefs(ctx).getInt(key(gameId, "battery_fps"), 30).coerceIn(20, 60)

    fun isKeyboardEnabled(ctx: Context, gameId: String): Boolean =
        prefs(ctx).getBoolean(key(gameId, "keyboard"), true)

    fun setKeyboardEnabled(ctx: Context, gameId: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(key(gameId, "keyboard"), enabled).apply()
    }

    fun isMouseEnabled(ctx: Context, gameId: String): Boolean =
        prefs(ctx).getBoolean(key(gameId, "mouse"), true)

    fun setMouseEnabled(ctx: Context, gameId: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(key(gameId, "mouse"), enabled).apply()
    }

    /** Octopus: botões virtuais visíveis só quando há controle físico. */
    fun isShowPadOnlyWithGamepad(ctx: Context, gameId: String): Boolean =
        prefs(ctx).getBoolean(key(gameId, "pad_only_gamepad"), false)

    fun setShowPadOnlyWithGamepad(ctx: Context, gameId: String, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(key(gameId, "pad_only_gamepad"), enabled).apply()
    }

    fun activeKeymapProfile(ctx: Context, gameId: String): String? =
        prefs(ctx).getString(key(gameId, "keymap_profile"), null)

    fun setActiveKeymapProfile(ctx: Context, gameId: String, name: String?) {
        val ed = prefs(ctx).edit()
        if (name == null) ed.remove(key(gameId, "keymap_profile")) else ed.putString(key(gameId, "keymap_profile"), name)
        ed.apply()
    }

    fun activeKeymapMode(ctx: Context, gameId: String): String =
        prefs(ctx).getString(key(gameId, "keymap_mode"), "gamepad") ?: "gamepad"

    /** Perfil de keymap ativo do NÚCLEO (vale para todos os jogos da plataforma). */
    fun activeCoreKeymapProfile(ctx: Context, platform: GamePlatform): String? =
        prefs(ctx).getString("core_profile|" + platform.name, null)

    fun setActiveCoreKeymapProfile(ctx: Context, platform: GamePlatform, name: String?) {
        val ed = prefs(ctx).edit()
        if (name == null) ed.remove("core_profile|" + platform.name)
        else ed.putString("core_profile|" + platform.name, name)
        ed.apply()
    }

    fun setActiveKeymapMode(ctx: Context, gameId: String, mode: String) {
        prefs(ctx).edit().putString(key(gameId, "keymap_mode"), mode).apply()
    }
}

// ---------------------------------------------------------------------------
// Rewind — anel de snapshots de save state.
//
// O motor é o mesmo saveState/loadState do menu Salvar/Carregar: a cada
// intervalo grava um snapshot num arquivo rotativo (rewind/rw<N>.state) e
// "voltar 10 s" carrega o snapshot de ~10 s atrás e descarta os mais novos
// (a linha do tempo recomeça dali — igual ao rewind do RetroArch).
// A captura roda em Dispatchers.IO e desliga sozinha se o núcleo devolver
// false ou lançar exceção (núcleo sem save state ou estado pesado demais).
// ---------------------------------------------------------------------------

/** Núcleos leves com saveState rápido o bastante para snapshot periódico. */
fun v7RewindSupported(platform: GamePlatform): Boolean = when (platform) {
    GamePlatform.NES, GamePlatform.SFC, GamePlatform.GB, GamePlatform.GBA,
    GamePlatform.MD, GamePlatform.PCE, GamePlatform.PSX, GamePlatform.NDS,
    GamePlatform.DOS, GamePlatform.ARCADE -> true
    // Sem suporte: JAVA (saveState sempre false), PS2/NGCWII/N3DS/WIIU/
    // NSWITCH/PSP (estado enorme/lento ou com travas internas — um snapshot
    // a cada 2 s congelaria o jogo) e PGM3/afbn (saveState sempre false).
    else -> false
}

/** Intervalo entre snapshots por plataforma (DOSBox-Pure tem estado grande). */
fun v7RewindIntervalMs(platform: GamePlatform): Long =
    if (platform == GamePlatform.DOS) 4000L else 2000L

/** Quantos snapshots o anel guarda (janela total ~20 s nos leves). */
fun v7RewindDepth(platform: GamePlatform): Int =
    if (platform == GamePlatform.DOS) 6 else 10

class V7RewindManager(
    private val engine: EmulatorEngine,
    private val dir: File,
    private val intervalMs: Long = 2000L,
    private val depth: Int = 10
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val lock = Any()
    /** (slot nativo, arquivo) em ordem cronológica. */
    private val snapshots = ArrayDeque<Pair<Int, File>>()
    private var nextSlot = 0

    /** false depois da primeira falha de captura — o núcleo não aguenta. */
    @Volatile var supported = true
        private set

    /** Quantos segundos dá para voltar neste momento. */
    fun secondsAvailable(): Int =
        synchronized(lock) { (snapshots.size * intervalMs / 1000L).toInt() }

    /** Começa a captura periódica. [isRunning] = jogo rodando (não pausado). */
    fun start(isRunning: () -> Boolean) {
        scope.launch {
            while (isActive) {
                delay(intervalMs)
                if (!supported) continue
                if (!isRunning()) continue
                capture()
            }
        }
    }

    private fun capture() {
        synchronized(lock) {
            try {
                dir.mkdirs()
                val slot = nextSlot % 10
                val file = File(dir, "rw" + slot + ".state")
                val ok = engine.saveState(slot, file)
                if (!ok) {
                    supported = false
                    return
                }
                snapshots.addLast(slot to file)
                while (snapshots.size > depth) {
                    val old = snapshots.removeFirst()
                    try { old.second.delete() } catch (_: Throwable) {}
                }
                nextSlot++
            } catch (_: Throwable) {
                supported = false
            }
        }
    }

    /**
     * Volta [seconds] segundos: carrega o snapshot correspondente e descarta
     * os mais novos. O chamador deve pausar o jogo antes e retomar depois.
     */
    fun rewind(seconds: Int): Boolean {
        synchronized(lock) {
            if (snapshots.isEmpty()) return false
            val stepsBack = (seconds * 1000L / intervalMs).toInt().coerceIn(1, snapshots.size)
            val idx = snapshots.size - stepsBack
            val target = snapshots.getOrNull(idx) ?: return false
            while (snapshots.size > idx + 1) {
                val dropped = snapshots.removeLast()
                try { dropped.second.delete() } catch (_: Throwable) {}
            }
            return try {
                engine.loadState(target.first, target.second)
            } catch (_: Throwable) {
                false
            }
        }
    }

    /** Para a captura e apaga os snapshots (sair do jogo). */
    fun stop() {
        try { scope.cancel() } catch (_: Throwable) {}
        synchronized(lock) {
            for (entry in snapshots) {
                try { entry.second.delete() } catch (_: Throwable) {}
            }
            snapshots.clear()
        }
    }
}

// ---------------------------------------------------------------------------
// Perfis de keymap por jogo (Octopus: 1 keymap por jogo, vários perfis,
// separados por modo Gamepad/Teclado, troca no menu durante o jogo).
//
// O vínculo em si continua no KeyMapStore global (é ele que o
// resolveKeyBits lê a cada tecla — por isso a troca vale na hora, sem
// reiniciar). O perfil é um snapshot: ao salvar, copia os vínculos atuais
// do jogador 1 (buildKeyActions da plataforma); ao aplicar, limpa os
// vínculos da plataforma e restaura o snapshot. Teclas sem vínculo
// personalizado seguem o mapeamento padrão do núcleo.
// ---------------------------------------------------------------------------

data class V7KeymapProfileMeta(
    val name: String,
    val mode: String,
    val scope: KeymapScope = KeymapScope.GAME
)

object V7KeymapProfiles {
    private const val PREFS = "v7_keymap_profiles_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun profileKey(
        platform: GamePlatform,
        gameId: String,
        name: String,
        scope: KeymapScope = KeymapScope.GAME
    ): String =
        if (scope == KeymapScope.CORE) "p|" + platform.name + "|__core__|" + name
        else "p|" + platform.name + "|" + gameId + "|" + name

    private fun indexKey(
        platform: GamePlatform,
        gameId: String,
        scope: KeymapScope = KeymapScope.GAME
    ): String =
        if (scope == KeymapScope.CORE) "idx|" + platform.name + "|__core__"
        else "idx|" + platform.name + "|" + gameId

    /** Nomes não podem conter '|' nem ',' (separadores do índice). */
    fun sanitizeName(raw: String): String =
        raw.trim().replace("|", "").replace(",", "").take(40)

    /**
     * Perfis do jogo + perfis do núcleo (o jogo vem primeiro; na colisão
     * de nomes o do jogo vence, como nos vínculos).
     */
    fun list(ctx: Context, platform: GamePlatform, gameId: String): List<V7KeymapProfileMeta> {
        val out = ArrayList<V7KeymapProfileMeta>()
        for (scope in listOf(KeymapScope.GAME, KeymapScope.CORE)) {
            val raw = prefs(ctx).getString(indexKey(platform, gameId, scope), "") ?: ""
            if (raw.isBlank()) continue
            for (name in raw.split(",")) {
                if (name.isBlank()) continue
                if (out.any { it.name == name }) continue
                val json = prefs(ctx).getString(profileKey(platform, gameId, name, scope), null)
                    ?: continue
                val mode = try { JSONObject(json).optString("mode", "gamepad") } catch (_: Throwable) { "gamepad" }
                out.add(V7KeymapProfileMeta(name, mode, scope))
            }
        }
        return out
    }

    fun exists(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        name: String,
        scope: KeymapScope = KeymapScope.GAME
    ): Boolean =
        prefs(ctx).contains(profileKey(platform, gameId, name, scope))

    /**
     * Salva os vínculos EFETIVOS do jogador 1 (jogo > núcleo > padrão) como
     * um perfil — do jogo (só este jogo) ou do núcleo (toda a plataforma).
     */
    fun saveCurrent(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        name: String,
        mode: String,
        scope: KeymapScope = KeymapScope.GAME
    ): Boolean {
        val clean = sanitizeName(name)
        if (clean.isEmpty()) return false
        val bindings = JSONObject()
        for (action in buildKeyActions(platform)) {
            val code = KeyMapStore.getScoped(ctx, action.id + "_p1", gameId) ?: continue
            bindings.put(action.id + "_p1", code)
        }
        val obj = JSONObject()
        obj.put("mode", mode)
        obj.put("scope", if (scope == KeymapScope.CORE) "core" else "game")
        obj.put("bindings", bindings)
        val ed = prefs(ctx).edit()
        ed.putString(profileKey(platform, gameId, clean, scope), obj.toString())
        val names = list(ctx, platform, gameId)
            .filter { it.scope == scope }.map { it.name }.toMutableList()
        if (!names.contains(clean)) names.add(clean)
        ed.putString(indexKey(platform, gameId, scope), names.joinToString(","))
        ed.apply()
        return true
    }

    /**
     * Aplica o perfil: limpa e restaura o snapshot SÓ na camada do perfil
     * (jogo ou núcleo) — a outra camada continua valendo por baixo, e a
     * prioridade jogo > núcleo é preservada.
     */
    fun apply(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        name: String,
        scope: KeymapScope = KeymapScope.GAME
    ): Boolean {
        val raw = prefs(ctx).getString(profileKey(platform, gameId, name, scope), null)
            ?: return false
        val parsedScope = try {
            if (JSONObject(raw).optString("scope", "game") == "core") KeymapScope.CORE
            else KeymapScope.GAME
        } catch (_: Throwable) {
            scope
        }
        val bindings = try {
            JSONObject(raw).optJSONObject("bindings") ?: return false
        } catch (_: Throwable) {
            return false
        }
        for (action in buildKeyActions(platform)) {
            KeyMapStore.removeScoped(ctx, action.id + "_p1", parsedScope, gameId)
        }
        val keys = bindings.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val code = bindings.optInt(id, 0)
            if (code != 0) {
                KeyMapStore.putScoped(ctx, id, code, parsedScope, gameId)
                KeyMapStore.markManualScoped(ctx, id, parsedScope, gameId)
            }
        }
        return true
    }

    fun delete(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        name: String,
        scope: KeymapScope = KeymapScope.GAME
    ) {
        val ed = prefs(ctx).edit()
        ed.remove(profileKey(platform, gameId, name, scope))
        val names = list(ctx, platform, gameId)
            .filter { it.scope == scope }.map { it.name }.filter { it != name }
        ed.putString(indexKey(platform, gameId, scope), names.joinToString(","))
        ed.apply()
    }
}

/**
 * Diálogo de perfis de controle do jogo (abre no menu ⋮ durante o jogo).
 * [onApply] = o chamador grava o perfil/modo ativo em V7GamePrefs e avisa.
 */
@Composable
fun V7KeymapProfileDialog(
    platform: GamePlatform,
    gameId: String,
    activeProfile: String?,
    activeMode: String,
    onApply: (name: String, mode: String, scope: KeymapScope) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var profiles by remember { mutableStateOf(V7KeymapProfiles.list(context, platform, gameId)) }
    var newName by remember { mutableStateOf("") }
    var newMode by remember { mutableStateOf(activeMode) }
    // ★ v7: alcance do perfil — jogo (só este jogo) ou núcleo (toda a plataforma).
    var newScope by remember { mutableStateOf(KeymapScope.GAME) }
    var info by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(com.nesstation.app.R.string.v7_game_close))
            }
        },
        title = {
            Text(context.getString(com.nesstation.app.R.string.v7_game_profiles))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    context.getString(com.nesstation.app.R.string.v7_game_profile_hint),
                    fontSize = 12.sp, color = Color(0xFF8FA0B5), lineHeight = 17.sp
                )
                if (profiles.isEmpty()) {
                    Text(
                        context.getString(com.nesstation.app.R.string.v7_game_profile_empty),
                        fontSize = 13.sp, color = Color.White
                    )
                }
                for (meta in profiles) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                meta.name + if (meta.name == activeProfile) " ✓" else "",
                                fontSize = 14.sp, color = Color.White
                            )
                            Text(
                                (if (meta.scope == KeymapScope.CORE) context.getString(com.nesstation.app.R.string.v7_scope_core_short)
                                else context.getString(com.nesstation.app.R.string.v7_scope_game_short)) +
                                    " · " +
                                    if (meta.mode == "keyboard") context.getString(com.nesstation.app.R.string.v7_game_profile_mode_keyboard)
                                    else context.getString(com.nesstation.app.R.string.v7_game_profile_mode_gamepad),
                                fontSize = 11.sp, color = Color(0xFF8FA0B5)
                            )
                        }
                        TextButton(onClick = {
                            if (V7KeymapProfiles.apply(context, platform, gameId, meta.name, meta.scope)) {
                                onApply(meta.name, meta.mode, meta.scope)
                                info = context.getString(com.nesstation.app.R.string.v7_game_profile_applied, meta.name)
                            }
                        }) { Text(context.getString(com.nesstation.app.R.string.v7_game_profile_apply)) }
                        TextButton(onClick = {
                            V7KeymapProfiles.delete(context, platform, gameId, meta.name, meta.scope)
                            profiles = V7KeymapProfiles.list(context, platform, gameId)
                            info = context.getString(com.nesstation.app.R.string.v7_game_profile_deleted, meta.name)
                        }) { Text(context.getString(com.nesstation.app.R.string.v7_game_profile_delete)) }
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(context.getString(com.nesstation.app.R.string.v7_game_profile_new_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                // ★ v7: alcance do novo perfil (jogo ou núcleo).
                V7ScopeSelector(
                    selected = newScope,
                    onSelect = { newScope = it }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { newMode = "gamepad" }) {
                        Text(
                            context.getString(com.nesstation.app.R.string.v7_game_profile_mode_gamepad),
                            color = if (newMode == "gamepad") Color(0xFFFFD66B) else Color.White
                        )
                    }
                    TextButton(onClick = { newMode = "keyboard" }) {
                        Text(
                            context.getString(com.nesstation.app.R.string.v7_game_profile_mode_keyboard),
                            color = if (newMode == "keyboard") Color(0xFFFFD66B) else Color.White
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val clean = V7KeymapProfiles.sanitizeName(newName)
                        if (clean.isEmpty()) {
                            info = context.getString(com.nesstation.app.R.string.v7_game_profile_name_empty)
                        } else if (V7KeymapProfiles.saveCurrent(context, platform, gameId, clean, newMode, newScope)) {
                            profiles = V7KeymapProfiles.list(context, platform, gameId)
                            newName = ""
                            onApply(clean, newMode, newScope)
                            info = context.getString(com.nesstation.app.R.string.v7_game_profile_saved, clean)
                        }
                    }) { Text(context.getString(com.nesstation.app.R.string.v7_game_profile_save_current)) }
                }
                info?.let { Text(it, fontSize = 12.sp, color = Color(0xFF7ED957)) }
            }
        }
    )
}

// ---------------------------------------------------------------------------
// Pontos de toque (Octopus: toque injetado na coordenada do botão virtual).
//
// Um ponto = tecla física do controle/teclado → toque down/up EXATAMENTE em
// (fx, fy) normalizados da tela do jogo; pressionar-e-segurar mantém o
// toque, soltar encerra. Vale onde o núcleo lê toque: NDS (tela inferior) e
// DOS (botão do mouse na posição atual do cursor). J2ME já tem o próprio
// (J2meGamepadProfiles.touchMapping, v4). Nos demais núcleos não há entrada
// de toque — o editor nem oferece criar pontos neles.
// ---------------------------------------------------------------------------

data class V7TouchPoint(val keyCode: Int, val fx: Float, val fy: Float)

/** Núcleos com entrada de toque/mouse onde o ponto de toque funciona. */
fun v7TouchPointsSupported(platform: GamePlatform): Boolean =
    platform == GamePlatform.NDS || platform == GamePlatform.DOS

object V7TouchPoints {
    private const val PREFS = "v7_ingame_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(gameId: String) = gameId + "|touch_points"

    fun load(ctx: Context, gameId: String): List<V7TouchPoint> {
        val raw = prefs(ctx).getString(key(gameId), null) ?: return emptyList()
        val out = ArrayList<V7TouchPoint>()
        try {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    V7TouchPoint(
                        keyCode = o.optInt("key", 0),
                        fx = o.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f),
                        fy = o.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)
                    )
                )
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun save(ctx: Context, gameId: String, points: List<V7TouchPoint>) {
        val arr = org.json.JSONArray()
        for (p in points) {
            val o = JSONObject()
            o.put("key", p.keyCode)
            o.put("x", p.fx.toDouble())
            o.put("y", p.fy.toDouble())
            arr.put(o)
        }
        prefs(ctx).edit().putString(key(gameId), arr.toString()).apply()
    }
}

/** Estado de "qual ponto está pressionado" + roteamento tecla → toque. */
class V7TouchInjector {
    private val pressed = HashSet<Int>()

    /**
     * [down] = KeyEvent ACTION_DOWN (true) / ACTION_UP (false).
     * Devolve true se a tecla tem ponto de toque (o chamador não deve
     * tratá-la também como botão do controle). O [sink] recebe
     * (fx, fy, pressionado) e injeta o toque no núcleo.
     */
    fun onKey(
        keyCode: Int,
        down: Boolean,
        points: Map<Int, V7TouchPoint>,
        sink: (fx: Float, fy: Float, down: Boolean) -> Unit
    ): Boolean {
        val point = points[keyCode] ?: return false
        if (down) {
            if (pressed.add(keyCode)) sink(point.fx, point.fy, true)
        } else {
            if (pressed.remove(keyCode)) sink(point.fx, point.fy, false)
        }
        return true
    }

    /** Solta todos os pontos (abrir menu / pausar / sair do jogo). */
    fun releaseAll(points: Map<Int, V7TouchPoint>, sink: (fx: Float, fy: Float, down: Boolean) -> Unit) {
        val copy = pressed.toList()
        pressed.clear()
        for (keyCode in copy) {
            points[keyCode]?.let { sink(it.fx, it.fy, false) }
        }
    }
}

// ---------------------------------------------------------------------------
// Cheats prontos — download do banco público libretro-database (GitHub).
//
// Fonte: https://github.com/libretro/libretro-database — pasta cht/<sistema>/
// com arquivos "<Nome do jogo> (Região).cht" no formato RetroArch .cht
// (o mesmo que o RamCheatsContent já lê/escreve). O download tenta o nome
// do jogo como está na biblioteca e variações com região (USA/World/
// Europe/Japan); precisa de internet no aparelho. Se nenhum arquivo
// existir com esse nome, devolve -1 e a UI orienta a importação manual.
// ---------------------------------------------------------------------------

/** Pasta cht/<...> do libretro-database para cada plataforma (null = sem pasta). */
fun v7LibretroCheatDir(platform: GamePlatform): String? = when (platform) {
    GamePlatform.NES -> "Nintendo - Nintendo Entertainment System"
    GamePlatform.SFC -> "Nintendo - Super Nintendo Entertainment System"
    GamePlatform.GB -> "Nintendo - Game Boy"
    GamePlatform.GBA -> "Nintendo - Game Boy Advance"
    GamePlatform.MD -> "Sega - Mega Drive - Genesis"
    GamePlatform.PCE -> "NEC - PC Engine - TurboGrafx 16"
    GamePlatform.PSX -> "Sony - PlayStation"
    GamePlatform.NDS -> "Nintendo - Nintendo DS"
    GamePlatform.ARCADE -> "FBNeo - Arcade Games"
    else -> null
}

/** Variações do nome do arquivo .cht a tentar (o banco usa "Nome (Região)"). */
fun v7CheatTitleCandidates(gameTitle: String): List<String> {
    val out = ArrayList<String>()
    val raw = gameTitle.trim()
    if (raw.isEmpty()) return out
    val base = raw.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
        .replace(Regex("\\s*\\[[^]]*\\]\\s*$"), "").trim()
    val bases = linkedSetOf(raw, base)
    for (b in bases) {
        if (b.isEmpty()) continue
        out.add(b)
        out.add(b + " (USA)")
        out.add(b + " (World)")
        out.add(b + " (USA, Europe)")
        out.add(b + " (Europe)")
        out.add(b + " (Japan)")
    }
    return out.distinct().take(12)
}

/**
 * Baixa o .cht pronto do jogo e grava em ramCheatFile (substitui o atual).
 * Devolve a quantidade de cheats do arquivo, ou -1 se nenhum arquivo
 * existir / falhar a rede. Roda em Dispatchers.IO.
 */
suspend fun v7DownloadLibretroCheats(
    ctx: Context,
    gameTitle: String,
    platform: GamePlatform,
    cheatKey: String
): Int = withContext(Dispatchers.IO) {
    val dir = v7LibretroCheatDir(platform) ?: return@withContext -1
    val dst = ramCheatFile(ctx, cheatKey)
    for (title in v7CheatTitleCandidates(gameTitle)) {
        val encodedDir = URLEncoder.encode(dir, "UTF-8").replace("+", "%20")
        val encodedTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val urlStr = "https://raw.githubusercontent.com/libretro/libretro-database/master/cht/" +
            encodedDir + "/" + encodedTitle + ".cht"
        try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", "NesStation/4.3")
            conn.connect()
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                continue
            }
            dst.parentFile?.mkdirs()
            conn.inputStream.use { input ->
                dst.outputStream().use { output -> input.copyTo(output) }
            }
            conn.disconnect()
            if (dst.length() <= 0) continue
            return@withContext parseRetroArchCht(dst).size
        } catch (_: Throwable) {
            continue
        }
    }
    -1
}

// ---------------------------------------------------------------------------
// Economia de bateria — limite de FPS.
//
// Aplica EmulatorEngine.setFrameLimit (0 = sem limite). Motores com loop
// Kotlin (NES/SFC/GB/GBA/MD/PCE/PSX/NDS-melonds/DOS/FBN) e DC/PSP honram o
// limite no pacing do FramePacer; os demais (PS2, NGC/Wii, 3DS, Wii U,
// Switch, Java) ignoram (default no-op da interface) — a UI avisa.
// O jogo fica mais lento (metade da velocidade a 30 FPS), mas a thread de
// emulação faz metade do trabalho: menos CPU/GPU = menos bateria. O limite
// é ignorado durante o fast-forward (não faz sentido limitar e acelerar).
// ---------------------------------------------------------------------------

/** Plataformas cujo motor honra setFrameLimit (as demais ignoram). */
fun v7FrameLimitSupported(platform: GamePlatform): Boolean = when (platform) {
    GamePlatform.NES, GamePlatform.SFC, GamePlatform.GB, GamePlatform.GBA,
    GamePlatform.MD, GamePlatform.PCE, GamePlatform.PSX, GamePlatform.NDS,
    GamePlatform.DOS, GamePlatform.ARCADE, GamePlatform.DC, GamePlatform.PSP -> true
    else -> false
}

fun v7ApplyBatterySaver(engine: EmulatorEngine, enabled: Boolean, targetFps: Int = 30) {
    try {
        engine.setFrameLimit(if (enabled) targetFps.coerceIn(20, 60) else 0)
    } catch (_: Throwable) {
    }
}
