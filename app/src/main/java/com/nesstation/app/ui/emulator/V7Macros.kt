package com.nesstation.app.ui.emulator

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.ui.settings.KeyMapStore
import com.nesstation.app.ui.settings.KeymapScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// ===========================================================================
// ★ v7 — Macros de botões por jogo (ou por núcleo).
//
//   O que é gravado: o BITMASK do controle (o mesmo Int que chega ao
//   núcleo via routePadBits/setPad1). Todos os canais de entrada —
//   gamepad físico, botões virtuais, teclado mapeado, direcional do
//   analógico convertido em bits — convergem para esse bitmask, por isso
//   a gravação captura os apertos REAIS com timestamps (atraso desde o
//   evento anterior) e a execução repete a sequência na mesma ordem e
//   no mesmo ritmo.
//   Execução: uma coroutine reenvia cada evento com delay() e empurra os
//   bits direto ao motor (pushBitsToEngine — SEM passar por routePadBits,
//   que converteria o layout de novo e dobraria a conversão de NDS/PSX/
//   PS2/ARCADE/DC/PSP). Parar: cancela a coroutine e solta todos os
//   botões (bits 0).
//   Alcance: macro do JOGO (só neste jogo) ou do NÚCLEO (todos os jogos
//   do núcleo); na colisão de nomes, a do jogo vence. O vínculo com o
//   gamepad segue o mesmo alcance da macro.
//   LIMITAÇÕES (fidelidade): NÃO são capturados — eixos analógicos
//   verdadeiros (setAnalogAxes: PSP/DC/PS2 etc.), pontos de toque
//   Octopus (NDS/DOS), toques J2ME mapeados e mouse. Esses canais não
//   passam pelo bitmask; uma macro que dependa deles reproduz só a
//   parte digital. Analógico-como-direcional (stick virando bits de
//   direção) É capturado, pois vira bits antes de chegar ao motor.
//   Netplay: a execução empurra bits pelo mesmo caminho do jogador
//   local (setLocalPad quando há NetplayController); o oponente não vê
//   nada de especial — a macro é só entrada local.
// ===========================================================================

data class V7MacroEvent(val delayMs: Long, val bits: Int)

data class V7Macro(
    val name: String,
    val scope: KeymapScope,
    val events: List<V7MacroEvent>,
    val durationMs: Long,
    val createdAt: Long
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("v", 1)
        obj.put("name", name)
        obj.put("scope", if (scope == KeymapScope.GAME) "game" else "core")
        obj.put("durationMs", durationMs)
        obj.put("createdAt", createdAt)
        val arr = JSONArray()
        for (ev in events) {
            val e = JSONArray()
            e.put(ev.delayMs)
            e.put(ev.bits)
            arr.put(e)
        }
        obj.put("events", arr)
        return obj
    }

    companion object {
        fun fromJson(raw: String): V7Macro? {
            return try {
                val obj = JSONObject(raw)
                val name = obj.optString("name", "")
                if (name.isEmpty()) return null
                val scope =
                    if (obj.optString("scope", "game") == "core") KeymapScope.CORE else KeymapScope.GAME
                val events = ArrayList<V7MacroEvent>()
                val arr = obj.optJSONArray("events") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONArray(i) ?: continue
                    events.add(V7MacroEvent(e.optLong(0, 0L), e.optInt(1, 0)))
                }
                if (events.isEmpty()) return null
                V7Macro(
                    name = name,
                    scope = scope,
                    events = events,
                    durationMs = obj.optLong("durationMs", 0L),
                    createdAt = obj.optLong("createdAt", 0L)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** Armazenamento das macros (SharedPreferences próprio, por jogo/núcleo). */
object V7MacroStore {
    private const val PREFS = "v7_macros_v1"
    private const val CORE_GAME_ID = "__core__"
    const val MAX_DURATION_MS = 60_000L
    const val MAX_EVENTS = 3000

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun listKey(platform: GamePlatform, gameId: String, scope: KeymapScope): String =
        if (scope == KeymapScope.GAME) "g|" + gameId else "c|" + platform.name

    private fun bindKey(platform: GamePlatform, gameId: String, scope: KeymapScope, keyCode: Int): String =
        (if (scope == KeymapScope.GAME) "gb|" + gameId else "cb|" + platform.name) + "|" + keyCode

    fun sanitizeName(raw: String): String =
        raw.trim().replace("|", "").replace(",", "").take(40)

    private fun readList(ctx: Context, platform: GamePlatform, gameId: String, scope: KeymapScope): MutableList<V7Macro> {
        val raw = prefs(ctx).getString(listKey(platform, gameId, scope), null) ?: return ArrayList()
        val out = ArrayList<V7Macro>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                V7Macro.fromJson(arr.optString(i, ""))?.let { out.add(it) }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun writeList(ctx: Context, platform: GamePlatform, gameId: String, scope: KeymapScope, list: List<V7Macro>) {
        val arr = JSONArray()
        for (m in list) arr.put(m.toJson().toString())
        prefs(ctx).edit().putString(listKey(platform, gameId, scope), arr.toString()).apply()
    }

    /** Macros do jogo + do núcleo (o jogo vence na colisão de nomes). */
    fun list(ctx: Context, platform: GamePlatform, gameId: String): List<V7Macro> {
        val core = readList(ctx, platform, gameId, KeymapScope.CORE)
        val game = readList(ctx, platform, gameId, KeymapScope.GAME)
        val names = game.map { it.name }.toSet()
        return game + core.filter { it.name !in names }
    }

    fun get(ctx: Context, platform: GamePlatform, gameId: String, name: String): V7Macro? =
        list(ctx, platform, gameId).firstOrNull { it.name == name }

    fun save(ctx: Context, platform: GamePlatform, gameId: String, macro: V7Macro): Boolean {
        val clean = sanitizeName(macro.name)
        if (clean.isEmpty()) return false
        val list = readList(ctx, platform, gameId, macro.scope).filter { it.name != clean }.toMutableList()
        list.add(macro.copy(name = clean))
        writeList(ctx, platform, gameId, macro.scope, list)
        return true
    }

    fun delete(ctx: Context, platform: GamePlatform, gameId: String, name: String, scope: KeymapScope) {
        val list = readList(ctx, platform, gameId, scope).filter { it.name != name }
        writeList(ctx, platform, gameId, scope, list)
        // Limpa vínculos e a bola M que apontavam para ela.
        val p = prefs(ctx)
        val ed = p.edit()
        for ((k, v) in p.all) {
            if (v == name && (k.startsWith("gb|" + gameId + "|") || k.startsWith("cb|" + platform.name + "|"))) {
                ed.remove(k)
            }
        }
        val ball = ballMacro(ctx, gameId)
        if (ball != null && ball.first == scope && ball.second == name) {
            ed.remove("ball|" + gameId)
        }
        ed.apply()
    }

    // --- Vínculo com botão do gamepad (keyCode → macro) ---
    fun bindGamepad(ctx: Context, platform: GamePlatform, gameId: String, macroName: String, scope: KeymapScope, keyCode: Int) {
        prefs(ctx).edit().putString(bindKey(platform, gameId, scope, keyCode), macroName).apply()
    }

    fun unbindGamepad(ctx: Context, platform: GamePlatform, gameId: String, scope: KeymapScope, keyCode: Int) {
        prefs(ctx).edit().remove(bindKey(platform, gameId, scope, keyCode)).apply()
    }

    /** Macro vinculada a [keyCode]: a do jogo tem prioridade sobre a do núcleo. */
    fun macroForKey(ctx: Context, platform: GamePlatform, gameId: String, keyCode: Int): V7Macro? {
        val p = prefs(ctx)
        val gameName = p.getString(bindKey(platform, gameId, KeymapScope.GAME, keyCode), null)
        if (gameName != null) {
            get(ctx, platform, gameId, gameName)?.let { return it }
        }
        val coreName = p.getString(bindKey(platform, gameId, KeymapScope.CORE, keyCode), null)
        if (coreName != null) {
            get(ctx, platform, gameId, coreName)?.let { return it }
        }
        return null
    }

    /** keyCode vinculado a esta macro (para exibir o rótulo), ou null. */
    fun boundKey(ctx: Context, platform: GamePlatform, gameId: String, macro: V7Macro): Int? {
        val p = prefs(ctx)
        val prefix = if (macro.scope == KeymapScope.GAME) "gb|" + gameId + "|" else "cb|" + platform.name + "|"
        for ((k, v) in p.all) {
            if (v == macro.name && k.startsWith(prefix)) {
                return k.removePrefix(prefix).toIntOrNull()
            }
        }
        return null
    }

    /** Desvincula qualquer botão do controle desta macro. */
    fun unbindMacro(ctx: Context, platform: GamePlatform, gameId: String, macro: V7Macro) {
        val key = boundKey(ctx, platform, gameId, macro) ?: return
        unbindGamepad(ctx, platform, gameId, macro.scope, key)
    }

    // --- Botão virtual "M" (bola flutuante na tela) ---
    /** (alcance, nome) da macro atribuída ao botão M deste jogo, ou null. */
    fun ballMacro(ctx: Context, gameId: String): Pair<KeymapScope, String>? {
        val raw = prefs(ctx).getString("ball|" + gameId, null) ?: return null
        val parts = raw.split("|")
        if (parts.size != 2) return null
        val scope = if (parts[0] == "core") KeymapScope.CORE else KeymapScope.GAME
        return scope to parts[1]
    }

    fun setBallMacro(ctx: Context, gameId: String, macro: V7Macro?) {
        val ed = prefs(ctx).edit()
        if (macro == null) ed.remove("ball|" + gameId)
        else ed.putString(
            "ball|" + gameId,
            (if (macro.scope == KeymapScope.CORE) "core" else "game") + "|" + macro.name
        )
        ed.apply()
    }

    /** Posição normalizada (0..1) do botão M; padrão: topo, centro. */
    fun ballPos(ctx: Context, gameId: String): Pair<Float, Float> {
        val p = prefs(ctx)
        val x = p.getFloat("ballx|" + gameId, 0.5f)
        val y = p.getFloat("bally|" + gameId, 0.10f)
        return x to y
    }

    fun setBallPos(ctx: Context, gameId: String, x: Float, y: Float) {
        prefs(ctx).edit()
            .putFloat("ballx|" + gameId, x.coerceIn(0.03f, 0.97f))
            .putFloat("bally|" + gameId, y.coerceIn(0.03f, 0.97f))
            .apply()
    }
}

/**
 * Gravador: observa o bitmask roteado ([onBits]) e registra
 * (atraso-desde-o-evento-anterior, bits) a cada mudança.
 */
class V7MacroRecorder {
    private var startMs = 0L
    private var lastBits = 0
    private var lastEventMs = 0L
    private val events = ArrayList<V7MacroEvent>()

    var isRecording by mutableStateOf(false)
        private set
    var eventCount by mutableStateOf(0)
        private set
    var elapsedMs by mutableStateOf(0L)
        private set

    fun start() {
        events.clear()
        startMs = SystemClock.uptimeMillis()
        lastEventMs = startMs
        lastBits = 0
        eventCount = 0
        elapsedMs = 0L
        isRecording = true
    }

    fun onBits(bits: Int) {
        if (!isRecording || bits == lastBits) return
        val now = SystemClock.uptimeMillis()
        elapsedMs = now - startMs
        if (elapsedMs > V7MacroStore.MAX_DURATION_MS || events.size >= V7MacroStore.MAX_EVENTS) return
        events.add(V7MacroEvent(now - lastEventMs, bits))
        lastEventMs = now
        lastBits = bits
        eventCount = events.size
    }

    /** Finaliza e devolve a macro (null se nenhum botão foi apertado). */
    fun stop(name: String, scope: KeymapScope): V7Macro? {
        isRecording = false
        if (events.isEmpty()) return null
        val now = SystemClock.uptimeMillis()
        if (lastBits != 0) events.add(V7MacroEvent(now - lastEventMs, 0))
        return V7Macro(
            name = name,
            scope = scope,
            events = events.toList(),
            durationMs = now - startMs,
            createdAt = System.currentTimeMillis()
        )
    }

    fun cancel() {
        isRecording = false
        events.clear()
        eventCount = 0
        elapsedMs = 0L
    }
}

/** Executor: repete os eventos com os atrasos gravados; pode ser interrompido. */
class V7MacroPlayer {
    private var job: Job? = null

    var isPlaying by mutableStateOf(false)
        private set
    var playingName by mutableStateOf<String?>(null)
        private set

    fun play(
        scope: CoroutineScope,
        macro: V7Macro,
        pushBits: (Int) -> Unit,
        onDone: () -> Unit = {}
    ) {
        stop(pushBits)
        isPlaying = true
        playingName = macro.name
        job = scope.launch {
            try {
                for (ev in macro.events) {
                    delay(ev.delayMs)
                    if (!isActive) break
                    pushBits(ev.bits)
                }
            } finally {
                // Solta todos os botões ao terminar (ou ao interromper).
                pushBits(0)
                isPlaying = false
                playingName = null
                onDone()
            }
        }
    }

    fun stop(pushBits: (Int) -> Unit) {
        job?.cancel()
        job = null
        if (isPlaying) {
            pushBits(0)
            isPlaying = false
            playingName = null
        }
    }
}

/**
 * Sessão da macro dentro do jogo: gravador + executor + ganchos de entrada.
 * Criada uma vez por EmulatorScreen (remember); o [pushBits] é atualizado
 * a cada recomposição pelo chamador.
 */
class V7MacroSession(val platform: GamePlatform, val gameId: String) {
    val recorder = V7MacroRecorder()
    val player = V7MacroPlayer()
    var pushBits: (Int) -> Unit = {}
    private var lastTriggerMs = 0L
    private var lastTriggerKey = -1

    /**
     * Tecla do gamepad apertada: se há macro vinculada, alterna
     * executar/parar e devolve true (a tecla NÃO vira bits — a macro
     * vence o mapeamento normal). Ignorado durante a gravação.
     * O debounce de 300 ms funde o KeyDown+KeyUp do mesmo aperto.
     */
    fun onGamepadKey(ctx: Context, keyCode: Int, scope: CoroutineScope): Boolean {
        if (recorder.isRecording) return false
        val now = SystemClock.uptimeMillis()
        if (keyCode == lastTriggerKey && now - lastTriggerMs < 300) return false
        val macro = V7MacroStore.macroForKey(ctx, platform, gameId, keyCode) ?: return false
        lastTriggerKey = keyCode
        lastTriggerMs = now
        toggle(macro, scope)
        return true
    }

    fun toggle(macro: V7Macro, scope: CoroutineScope) {
        if (player.isPlaying && player.playingName == macro.name) {
            player.stop(pushBits)
        } else {
            player.play(scope, macro, pushBits)
        }
    }
}

// ---------------------------------------------------------------------------
// Diálogo de macros (abre no menu ⋮ durante o jogo).
// ---------------------------------------------------------------------------

@Composable
fun V7MacroDialog(
    session: V7MacroSession,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var macros by remember { mutableStateOf(V7MacroStore.list(context, session.platform, session.gameId)) }
    var newName by remember { mutableStateOf("") }
    var newScope by remember { mutableStateOf(KeymapScope.GAME) }
    var listeningFor by remember { mutableStateOf<V7Macro?>(null) }
    var confirmDelete by remember { mutableStateOf<V7Macro?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var ballVersion by remember { mutableStateOf(0) }
    val ballAssigned = remember(ballVersion) { V7MacroStore.ballMacro(context, session.gameId) }

    fun refresh() {
        macros = V7MacroStore.list(context, session.platform, session.gameId)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.v7_game_close))
            }
        },
        title = { Text(context.getString(R.string.v7_macro_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .onPreviewKeyEvent { event ->
                        // Captura do botão do controle para vincular à macro.
                        val target = listeningFor ?: return@onPreviewKeyEvent false
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val keyCode = event.nativeKeyEvent.keyCode
                        if (keyCode == 0 || keyCode == KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent true
                        V7MacroStore.bindGamepad(
                            context, session.platform, session.gameId,
                            target.name, target.scope, keyCode
                        )
                        info = context.getString(
                            R.string.v7_macro_bound,
                            KeyMapStore.keyCodeToLabel(context, keyCode)
                        )
                        listeningFor = null
                        refresh()
                        true
                    }
            ) {
                Text(
                    context.getString(R.string.v7_macro_hint),
                    fontSize = 12.sp, color = Color(0xFF8FA0B5), lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))

                if (session.recorder.isRecording) {
                    Text(
                        context.getString(R.string.v7_macro_recording),
                        fontSize = 13.sp, color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold
                    )
                    Text(
                        context.getString(
                            R.string.v7_macro_recording_status,
                            session.recorder.eventCount,
                            session.recorder.elapsedMs / 1000
                        ),
                        fontSize = 12.sp, color = Color.White
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(context.getString(R.string.v7_macro_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    V7ScopeSelector(
                        selected = newScope,
                        onSelect = { newScope = it }
                    )
                    Row {
                        TextButton(onClick = {
                            val clean = V7MacroStore.sanitizeName(newName)
                            if (clean.isEmpty()) {
                                info = context.getString(R.string.v7_macro_name_empty)
                                return@TextButton
                            }
                            val macro = session.recorder.stop(clean, newScope)
                            if (macro == null) {
                                info = context.getString(R.string.v7_macro_no_events)
                            } else if (V7MacroStore.save(context, session.platform, session.gameId, macro)) {
                                info = context.getString(R.string.v7_macro_saved, clean)
                                newName = ""
                                refresh()
                            }
                        }) { Text(context.getString(R.string.v7_macro_stop_save)) }
                        TextButton(onClick = {
                            session.recorder.cancel()
                            info = null
                        }) { Text(context.getString(R.string.v7_game_close)) }
                    }
                } else {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(context.getString(R.string.v7_macro_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    V7ScopeSelector(
                        selected = newScope,
                        onSelect = { newScope = it }
                    )
                    TextButton(onClick = {
                        session.recorder.start()
                        info = context.getString(R.string.v7_macro_recording)
                        onDismiss()
                        Toast.makeText(
                            context,
                            context.getString(R.string.v7_macro_recording),
                            Toast.LENGTH_LONG
                        ).show()
                    }) { Text(context.getString(R.string.v7_macro_record_new)) }
                }

                Spacer(Modifier.height(8.dp))
                if (macros.isEmpty()) {
                    Text(
                        context.getString(R.string.v7_macro_empty),
                        fontSize = 13.sp, color = Color.White
                    )
                }
                for (macro in macros) {
                    // Sem remember aqui: a lista muda de tamanho e remember
                    // dentro de loop quebra a ordem das chamadas do Compose.
                    val boundKey = V7MacroStore.boundKey(context, session.platform, session.gameId, macro)
                    val isPlaying = session.player.isPlaying && session.player.playingName == macro.name
                    val isBall = ballAssigned != null &&
                        ballAssigned.first == macro.scope && ballAssigned.second == macro.name
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    macro.name + if (isPlaying) " ▶" else "",
                                    fontSize = 14.sp, color = Color.White
                                )
                                Text(
                                    (if (macro.scope == KeymapScope.GAME) context.getString(R.string.v7_scope_game_short)
                                    else context.getString(R.string.v7_scope_core_short)) +
                                        " · " + context.getString(
                                        R.string.v7_macro_duration,
                                        macro.durationMs / 1000.0f,
                                        macro.events.size
                                    ) +
                                        (boundKey?.let { " · " + KeyMapStore.keyCodeToLabel(context, it) } ?: ""),
                                    fontSize = 11.sp, color = Color(0xFF8FA0B5)
                                )
                            }
                            TextButton(onClick = {
                                if (isPlaying) session.player.stop(session.pushBits)
                                else session.player.play(scope, macro, session.pushBits)
                            }) {
                                Text(
                                    if (isPlaying) context.getString(R.string.v7_macro_stop)
                                    else context.getString(R.string.v7_macro_play)
                                )
                            }
                            TextButton(onClick = { confirmDelete = macro }) {
                                Text(context.getString(R.string.v7_cap_delete))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (listeningFor == macro) {
                                Text(
                                    context.getString(R.string.v7_macro_bind_press),
                                    fontSize = 12.sp, color = Color(0xFFFFD66B)
                                )
                                TextButton(onClick = { listeningFor = null }) {
                                    Text(context.getString(R.string.v7_game_close))
                                }
                            } else {
                                TextButton(onClick = { listeningFor = macro }) {
                                    Text(context.getString(R.string.v7_macro_bind))
                                }
                                if (boundKey != null) {
                                    TextButton(onClick = {
                                        V7MacroStore.unbindMacro(context, session.platform, session.gameId, macro)
                                        refresh()
                                    }) {
                                        Text(context.getString(R.string.v7_macro_unbind))
                                    }
                                }
                            }
                            TextButton(onClick = {
                                if (isBall) V7MacroStore.setBallMacro(context, session.gameId, null)
                                else V7MacroStore.setBallMacro(context, session.gameId, macro)
                                ballVersion++
                                info = if (isBall) null else context.getString(R.string.v7_macro_ball_hint)
                            }) {
                                Text(
                                    context.getString(R.string.v7_macro_ball),
                                    color = if (isBall) Color(0xFFFFD66B) else Color.White
                                )
                            }
                        }
                    }
                }
                info?.let {
                    Text(it, fontSize = 12.sp, color = Color(0xFF7ED957), modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    )

    val del = confirmDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            confirmButton = {
                TextButton(onClick = {
                    V7MacroStore.delete(context, session.platform, session.gameId, del.name, del.scope)
                    if (session.player.isPlaying && session.player.playingName == del.name) {
                        session.player.stop(session.pushBits)
                    }
                    confirmDelete = null
                    info = context.getString(R.string.v7_macro_deleted)
                    refresh()
                }) { Text(context.getString(R.string.v7_cap_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(context.getString(R.string.v7_game_close))
                }
            },
            title = { Text(context.getString(R.string.v7_macro_delete_confirm, del.name)) },
            text = {}
        )
    }
}

/** Seletor de alcance Jogo/Núcleo (duas opções visíveis). */
@Composable
fun V7ScopeSelector(
    selected: KeymapScope,
    onSelect: (KeymapScope) -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSelect(KeymapScope.GAME) }) {
                Text(
                    context.getString(R.string.v7_scope_game),
                    color = if (selected == KeymapScope.GAME) Color(0xFFFFD66B) else Color.White
                )
            }
            TextButton(onClick = { onSelect(KeymapScope.CORE) }) {
                Text(
                    context.getString(R.string.v7_scope_core),
                    color = if (selected == KeymapScope.CORE) Color(0xFFFFD66B) else Color.White
                )
            }
        }
        Text(
            if (selected == KeymapScope.GAME) context.getString(R.string.v7_scope_hint_game)
            else context.getString(R.string.v7_scope_hint_core),
            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
        )
    }
}

// ---------------------------------------------------------------------------
// Botão virtual "M" (bola flutuante, como a de trocar de jogador):
// arrastar move (posição salva por jogo), tocar executa/para a macro.
// ---------------------------------------------------------------------------

@Composable
fun BoxScope.V7MacroBall(
    macroName: String,
    isPlaying: Boolean,
    surfaceSize: IntSize,
    initialX: Float,
    initialY: Float,
    onTap: () -> Unit,
    onMove: (Float, Float) -> Unit
) {
    var px by remember(initialX) { mutableStateOf(initialX) }
    var py by remember(initialY) { mutableStateOf(initialY) }
    var dragging by remember { mutableStateOf(false) }
    val buttonSize = 36.dp
    val sizePx = with(LocalDensity.current) { buttonSize.toPx() }
    val color = if (isPlaying) Color(0xFFE74C3C) else Color(0xFF8E44AD)

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset {
                IntOffset(
                    x = ((px * surfaceSize.width - sizePx / 2f)
                        .coerceIn(0f, (surfaceSize.width - sizePx).coerceAtLeast(0f))).toInt(),
                    y = ((py * surfaceSize.height - sizePx / 2f)
                        .coerceIn(0f, (surfaceSize.height - sizePx).coerceAtLeast(0f))).toInt()
                )
            }
            .size(buttonSize)
            .background(color.copy(alpha = 0.85f), CircleShape)
            .pointerInput(Unit) {
                detectTapGestures {
                    if (!dragging) onTap()
                }
            }
            .pointerInput(surfaceSize) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        dragging = false
                        val nx = px.coerceIn(0.03f, 0.97f)
                        val ny = py.coerceIn(0.03f, 0.97f)
                        px = nx; py = ny
                        onMove(nx, ny)
                    },
                    onDragCancel = {
                        dragging = false
                        onMove(px.coerceIn(0.03f, 0.97f), py.coerceIn(0.03f, 0.97f))
                    }
                ) { change, dragAmount ->
                    change.consume()
                    if (surfaceSize.width > 0 && surfaceSize.height > 0) {
                        px = (px + dragAmount.x / surfaceSize.width).coerceIn(0.03f, 0.97f)
                        py = (py + dragAmount.y / surfaceSize.height).coerceIn(0.03f, 0.97f)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isPlaying) "■" else "M",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
