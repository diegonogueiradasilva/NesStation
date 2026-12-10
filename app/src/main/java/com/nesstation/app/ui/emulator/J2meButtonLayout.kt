package com.nesstation.app.ui.emulator

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.storage.ButtonLayout
import com.nesstation.app.core.storage.PadLayout
import com.nesstation.app.ui.settings.KeyMapStore
import org.json.JSONObject

/**
 * Layout por botão do teclado virtual J2ME, persistido POR JOGO — no padrão
 * do editor estilo Octopus: cada botão virtual tem posição (fx/fy),
 * tamanho/escala e transparência próprios, além de visibilidade individual.
 *
 * Não há API reutilizável de layout por botão no [PadLayoutStore] (o
 * [PadLayout] só tem posições globais por plataforma: dpad/btnA/... e os
 * grupos javaPhoneGrid/javaPhoneTop) e o [PadLayoutStore] pertence ao outro
 * agente — por isso o armazenamento vive aqui, em SharedPreferences próprio
 * (`j2me_button_layout_v1`, uma chave por jogo, a mesma chave de
 * [com.nesstation.app.core.storage.JavaGameSettingsStore.gameKey]: o nome do
 * diretório do jogo).
 *
 * Modelo: DELTAS sobre a geometria base do [PadLayout] — o editor move um
 * botão guardando só o deslocamento (dx/dy em fração da tela), a escala de
 * tamanho e o alpha. Sem override, vale o layout global; o botão continua
 * existindo no caminho de entrada mesmo quando oculto (detalhe 1 do diego):
 * ocultar esconde SÓ o desenho — o hit-test do overlay e o vínculo com o
 * gamepad (via [KeyMapStore]) continuam funcionando.
 */

// ===========================================================================
// Modelo + persistência
// ===========================================================================

/** Override de um botão: deslocamento, escala, alpha e visibilidade. */
data class J2meButtonOverride(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val sizeScale: Float = 1f,
    val alpha: Float? = null,
    val visible: Boolean = true
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("dx", dx.toDouble())
        o.put("dy", dy.toDouble())
        o.put("scale", sizeScale.toDouble())
        if (alpha != null) o.put("alpha", alpha.toDouble())
        o.put("visible", visible)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject?): J2meButtonOverride {
            if (o == null) return J2meButtonOverride()
            return J2meButtonOverride(
                dx = o.optDouble("dx", 0.0).toFloat(),
                dy = o.optDouble("dy", 0.0).toFloat(),
                sizeScale = o.optDouble("scale", 1.0).toFloat().coerceIn(0.4f, 2.5f),
                alpha = if (o.has("alpha")) o.optDouble("alpha", 1.0).toFloat().coerceIn(0.05f, 1f) else null,
                visible = o.optBoolean("visible", true)
            )
        }
    }
}

/** Layout por botão de um jogo: ocultar-tudo + overrides por botão. */
data class J2meButtonLayout(
    val hideAll: Boolean = false,
    val overrides: Map<String, J2meButtonOverride> = emptyMap()
) {
    fun overrideFor(id: String): J2meButtonOverride = overrides[id] ?: J2meButtonOverride()

    /** Oculto = ocultar-tudo ligado OU o botão marcado como invisível. */
    fun isHidden(id: String): Boolean = hideAll || !overrideFor(id).visible

    fun withOverride(id: String, o: J2meButtonOverride): J2meButtonLayout =
        copy(overrides = overrides + (id to o))

    fun withoutOverride(id: String): J2meButtonLayout =
        copy(overrides = overrides - id)

    fun withHideAll(hidden: Boolean): J2meButtonLayout = copy(hideAll = hidden)

    fun toJson(): JSONObject {
        val buttons = JSONObject()
        for ((id, o) in overrides) buttons.put(id, o.toJson())
        return JSONObject().put("hideAll", hideAll).put("buttons", buttons)
    }

    companion object {
        fun fromJson(raw: String?): J2meButtonLayout {
            if (raw.isNullOrBlank()) return J2meButtonLayout()
            return try {
                val o = JSONObject(raw)
                val map = LinkedHashMap<String, J2meButtonOverride>()
                val buttons = o.optJSONObject("buttons")
                if (buttons != null) {
                    val it = buttons.keys()
                    while (it.hasNext()) {
                        val id = it.next()
                        map[id] = J2meButtonOverride.fromJson(buttons.optJSONObject(id))
                    }
                }
                J2meButtonLayout(
                    hideAll = o.optBoolean("hideAll", false),
                    overrides = map
                )
            } catch (_: Exception) {
                J2meButtonLayout()
            }
        }
    }
}

object J2meButtonLayoutStore {
    private const val PREFS_NAME = "j2me_button_layout_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context, gameKey: String?): J2meButtonLayout {
        if (gameKey == null) return J2meButtonLayout()
        return J2meButtonLayout.fromJson(prefs(context).getString(gameKey, null))
    }

    fun save(context: Context, gameKey: String?, layout: J2meButtonLayout) {
        if (gameKey == null) return
        prefs(context).edit().putString(gameKey, layout.toJson().toString()).apply()
    }

    /** Apaga todos os overrides do jogo (volta ao layout global). */
    fun reset(context: Context, gameKey: String?) {
        if (gameKey == null) return
        prefs(context).edit().remove(gameKey).apply()
    }
}

// ===========================================================================
// Ids de botão + geometria efetiva (overlay e editor usam o mesmo cálculo)
// ===========================================================================

/** Botões do modo controle (gamepad). */
val J2ME_GAMEPAD_BUTTON_IDS: List<String> =
    listOf("dpad", "a", "b", "x", "y", "start", "select")

/** Teclas do modo telefone: 12 do teclado numérico + 4 da linha de função. */
fun j2mePhoneKeyId(label: String): String = when (label) {
    "*" -> "num_star"
    "#" -> "num_pound"
    else -> "num_$label"
}

fun j2mePhoneTopId(label: String): String = when (label) {
    "L" -> "top_l"
    "F" -> "top_f"
    "R" -> "top_r"
    else -> "top_c"
}

/** Layout efetivo de um botão do modo controle: base do PadLayout + override. */
fun J2meButtonLayout.effectiveLayout(base: ButtonLayout, id: String): ButtonLayout {
    val o = overrideFor(id)
    return ButtonLayout(
        x = (base.x + o.dx).coerceIn(0f, 1f),
        y = (base.y + o.dy).coerceIn(0f, 1f),
        sizeDp = (base.sizeDp * o.sizeScale).toInt().coerceIn(24, 240)
    )
}

/** Alpha efetivo de um botão: override ou a transparência global do J2ME. */
fun J2meButtonLayout.alphaFor(id: String, defaultAlpha: Float): Float =
    overrideFor(id).alpha ?: defaultAlpha

/** Ação JAVA vinculada a um botão virtual (para remapeamento no editor). */
fun j2meButtonActionId(buttonId: String): String? = when (buttonId) {
    "a" -> "java_a"
    "b" -> "java_b"
    "x" -> "java_x"
    "y" -> "java_y"
    "start" -> "java_start"
    "select" -> "java_select"
    else -> null
}

/**
 * Ação JAVA das teclas do modo telefone (teclado "123" e linha L/F/R/C) —
 * ★ v8: as teclas do telefone também são remapeáveis, sem exceção.
 * L/F/R/C reutilizam as ações dos botões equivalentes do modo controle.
 */
fun j2mePhoneButtonActionId(buttonId: String): String? = when (buttonId) {
    "num_0" -> "java_num_0"
    "num_1" -> "java_num_1"
    "num_2" -> "java_num_2"
    "num_3" -> "java_num_3"
    "num_4" -> "java_num_4"
    "num_5" -> "java_num_5"
    "num_6" -> "java_num_6"
    "num_7" -> "java_num_7"
    "num_8" -> "java_num_8"
    "num_9" -> "java_num_9"
    "num_star" -> "java_star"
    "num_pound" -> "java_pound"
    "top_l" -> "java_b"
    "top_f" -> "java_a"
    "top_r" -> "java_x"
    "top_c" -> "java_start"
    else -> null
}

/** Rótulo da função J2ME de um botão virtual (string localizada). */
fun j2meButtonFunctionRes(buttonId: String): Int = when (buttonId) {
    "dpad" -> R.string.v6_j2me_dpad
    "a" -> R.string.v6_j2me_key_fire
    "b" -> R.string.v6_j2me_key_soft_left
    "x" -> R.string.v6_j2me_key_soft_right
    "y" -> R.string.v6_j2me_key_star
    "start" -> R.string.v6_j2me_key_end
    "select" -> R.string.v6_j2me_key_pound
    // ★ v8: teclas do telefone (rótulos "Tecla N" / "Tecla *" / "Tecla #").
    "num_0" -> R.string.v8_j2me_key_num_0
    "num_1" -> R.string.v8_j2me_key_num_1
    "num_2" -> R.string.v8_j2me_key_num_2
    "num_3" -> R.string.v8_j2me_key_num_3
    "num_4" -> R.string.v8_j2me_key_num_4
    "num_5" -> R.string.v8_j2me_key_num_5
    "num_6" -> R.string.v8_j2me_key_num_6
    "num_7" -> R.string.v8_j2me_key_num_7
    "num_8" -> R.string.v8_j2me_key_num_8
    "num_9" -> R.string.v8_j2me_key_num_9
    "num_star" -> R.string.v8_j2me_key_num_star
    "num_pound" -> R.string.v8_j2me_key_num_pound
    "top_l" -> R.string.v6_j2me_key_soft_left
    "top_f" -> R.string.v6_j2me_key_fire
    "top_r" -> R.string.v6_j2me_key_soft_right
    "top_c" -> R.string.v6_j2me_key_end
    else -> R.string.v6_j2me_key_fire
}

/** Rótulo curto de um botão virtual (desenho no editor/overlay). */
fun j2meButtonShortLabel(buttonId: String): String = when (buttonId) {
    "dpad" -> "D-pad"
    "start" -> "START"
    "select" -> "SELECT"
    else -> buttonId.uppercase()
}

// ===========================================================================
// Teclas de gamepad aceitas na captura (editor + tela de mapeamento)
// ===========================================================================

object J2meGamepadKeys {
    fun isGamepadKey(keyCode: Int): Boolean = when (keyCode) {
        android.view.KeyEvent.KEYCODE_DPAD_UP,
        android.view.KeyEvent.KEYCODE_DPAD_DOWN,
        android.view.KeyEvent.KEYCODE_DPAD_LEFT,
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
        android.view.KeyEvent.KEYCODE_DPAD_CENTER,
        android.view.KeyEvent.KEYCODE_BUTTON_A,
        android.view.KeyEvent.KEYCODE_BUTTON_B,
        android.view.KeyEvent.KEYCODE_BUTTON_X,
        android.view.KeyEvent.KEYCODE_BUTTON_Y,
        android.view.KeyEvent.KEYCODE_BUTTON_L1,
        android.view.KeyEvent.KEYCODE_BUTTON_R1,
        android.view.KeyEvent.KEYCODE_BUTTON_L2,
        android.view.KeyEvent.KEYCODE_BUTTON_R2,
        android.view.KeyEvent.KEYCODE_BUTTON_START,
        android.view.KeyEvent.KEYCODE_BUTTON_SELECT,
        android.view.KeyEvent.KEYCODE_BUTTON_THUMBL,
        android.view.KeyEvent.KEYCODE_BUTTON_THUMBR -> true
        else -> false
    }
}

// ===========================================================================
// Editor estilo Octopus dos botões virtuais J2ME
// ===========================================================================

/** Base do PadLayout de um botão do modo controle (retrato ou paisagem). */
private fun gamepadBaseLayout(padLayout: PadLayout, isPortrait: Boolean, id: String): ButtonLayout =
    when (id) {
        "dpad" -> if (isPortrait) padLayout.dpadP else padLayout.dpad
        "a" -> if (isPortrait) padLayout.btnAP else padLayout.btnA
        "b" -> if (isPortrait) padLayout.btnBP else padLayout.btnB
        "x" -> if (isPortrait) padLayout.btnXP else padLayout.btnX
        "y" -> if (isPortrait) padLayout.btnYP else padLayout.btnY
        "start" -> if (isPortrait) padLayout.btnStartP else padLayout.btnStart
        else -> if (isPortrait) padLayout.btnSelectP else padLayout.btnSelect
    }

/** Retângulos dos botões do modo controle (mesma matemática do overlay). */
private fun editorGamepadRects(
    padLayout: PadLayout,
    isPortrait: Boolean,
    surfaceSize: IntSize,
    density: androidx.compose.ui.unit.Density,
    layout: J2meButtonLayout
): Map<String, Rect> {
    val out = LinkedHashMap<String, Rect>()
    for (id in J2ME_GAMEPAD_BUTTON_IDS) {
        val eff = layout.effectiveLayout(gamepadBaseLayout(padLayout, isPortrait, id), id)
        val sizePx = with(density) { eff.sizeDp.dp.toPx() }
        val ws = if (id == "start" || id == "select") 2.2f else 1f
        val hs = if (id == "start" || id == "select") 0.7f else 1f
        val w = sizePx * ws
        val h = sizePx * hs
        val cx = surfaceSize.width * eff.x
        val cy = surfaceSize.height * eff.y
        out[id] = Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
    }
    return out
}

/**
 * Retângulos do teclado "123" do modo controle (mesma matemática do
 * [J2meGamepadOverlay] em J2meOverlay.kt: teclas de 34dp, gap de 4dp,
 * grade centrada, centro vertical 40% em retrato / 50% em paisagem).
 * ★ v8: o teclado "123" não aparecia no editor — só existia no jogo.
 * Agora ele é desenhado e arrastável na aba do controle, com os mesmos
 * overrides (num_1…num_pound) do modo telefone.
 */
private fun editorGamepadNumRects(
    padLayout: PadLayout,
    isPortrait: Boolean,
    areaSize: IntSize,
    density: androidx.compose.ui.unit.Density,
    layout: J2meButtonLayout
): Map<String, Rect> {
    val out = LinkedHashMap<String, Rect>()
    val numKeySizeDp = 34.dp
    val numGapDp = 4.dp
    val numKeySizePx = with(density) { numKeySizeDp.toPx() }
    val numGapPx = with(density) { numGapDp.toPx() }
    val numGridWidth = 3 * numKeySizePx + 2 * numGapPx
    val numGridHeight = 4 * numKeySizePx + 3 * numGapPx
    val numCenterY = if (isPortrait) areaSize.height * 0.40f else areaSize.height * 0.50f
    val numGridLeft = (areaSize.width - numGridWidth) / 2f
    val numGridTop = numCenterY - numGridHeight / 2f
    val labels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    labels.forEachIndexed { idx, label ->
        val row = idx / 3
        val col = idx % 3
        val id = j2mePhoneKeyId(label)
        val o = layout.overrideFor(id)
        val size = numKeySizePx * o.sizeScale
        val cx = numGridLeft + col * (numKeySizePx + numGapPx) + numKeySizePx / 2f +
            o.dx * areaSize.width
        val cy = numGridTop + row * (numKeySizePx + numGapPx) + numKeySizePx / 2f +
            o.dy * areaSize.height
        out[id] = Rect(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
    }
    return out
}

/** Retângulos das teclas do modo telefone (mesma matemática do overlay). */
private fun editorPhoneRects(
    padLayout: PadLayout,
    surfaceSize: IntSize,
    density: androidx.compose.ui.unit.Density,
    layout: J2meButtonLayout
): Map<String, Rect> {
    val out = LinkedHashMap<String, Rect>()
    val keySizeDp = padLayout.javaPhoneGrid.sizeDp.dp.coerceIn(28.dp, 72.dp)
    val keyGapDp = 6.dp
    val keySizePx = with(density) { keySizeDp.toPx() }
    val keyGapPx = with(density) { keyGapDp.toPx() }
    val gridWidth = 3 * keySizePx + 2 * keyGapPx
    val gridHeight = 4 * keySizePx + 3 * keyGapPx
    val gridLeft = surfaceSize.width * padLayout.javaPhoneGrid.x - gridWidth / 2f
    val gridTop = surfaceSize.height * padLayout.javaPhoneGrid.y - gridHeight / 2f
    val labels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    labels.forEachIndexed { idx, label ->
        val row = idx / 3
        val col = idx % 3
        val id = j2mePhoneKeyId(label)
        val o = layout.overrideFor(id)
        val size = keySizePx * o.sizeScale
        val cx = gridLeft + col * (keySizePx + keyGapPx) + keySizePx / 2f +
            o.dx * surfaceSize.width
        val cy = gridTop + row * (keySizePx + keyGapPx) + keySizePx / 2f +
            o.dy * surfaceSize.height
        out[id] = Rect(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
    }
    val topSizeDp = padLayout.javaPhoneTop.sizeDp.dp.coerceIn(24.dp, 60.dp)
    val topSizePx = with(density) { topSizeDp.toPx() }
    val topSlot = keySizePx + keyGapPx
    val topRowLeft = surfaceSize.width * padLayout.javaPhoneTop.x - 2f * topSlot
    val topCy = surfaceSize.height * padLayout.javaPhoneTop.y
    val topLabels = listOf("L", "F", "R", "C")
    topLabels.forEachIndexed { i, label ->
        val id = j2mePhoneTopId(label)
        val o = layout.overrideFor(id)
        val size = topSizePx * o.sizeScale
        val cx = topRowLeft + topSlot * (i + 0.5f) + o.dx * surfaceSize.width
        val cy = topCy + o.dy * surfaceSize.height
        out[id] = Rect(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
    }
    return out
}

private fun editorButtonColor(id: String): Color = when (id) {
    "dpad" -> Color(0xFF39445A)
    "a" -> Color(0xFFE74C3C)
    "b" -> Color(0xFFE67E22)
    "x" -> Color(0xFF3498DB)
    "y" -> Color(0xFF2ECC71)
    "start", "select" -> Color(0xFF95A5A6)
    "top_l", "top_r" -> Color(0xFF3498DB)
    "top_f" -> Color(0xFFE74C3C)
    "top_c" -> Color(0xFF95A5A6)
    else -> Color(0xFF5A6B84)
}

private fun editorButtonLabel(id: String): String = when (id) {
    "dpad" -> "D-pad"
    "start" -> "START"
    "select" -> "SELECT"
    "num_star" -> "*"
    "num_pound" -> "#"
    "top_l" -> "L"
    "top_f" -> "F"
    "top_r" -> "R"
    "top_c" -> "C"
    else -> id.removePrefix("num_").uppercase()
}

/**
 * Editor dos botões virtuais J2ME (estilo Octopus):
 * - arrastar move o botão (dx/dy por jogo);
 * - sliders de tamanho e transparência do botão selecionado;
 * - ocultar/mostrar por botão e ocultar-tudo/mostrar-tudo num ÚNICO controle
 *   (toca esconde, toca de novo mostra — detalhe 2 do diego);
 * - remapear: tocar num botão com ação JAVA mostra o vínculo atual e o botão
 *   "Remapear" captura o próximo botão do controle (via [KeyMapStore]);
 * - botões ocultos aparecem como fantasmas no editor para poderem ser
 *   selecionados e mostrados de novo (no jogo, só o desenho some — detalhe 1).
 */
@Composable
fun J2meButtonLayoutEditor(
    gameKey: String?,
    gameTitle: String,
    padLayout: PadLayout,
    surfaceSize: IntSize,
    isPortrait: Boolean,
    onClose: () -> Unit,
    onOpenMapper: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var layout by remember(gameKey) {
        mutableStateOf(J2meButtonLayoutStore.load(context, gameKey))
    }
    var mode by remember { mutableStateOf("gamepad") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var capturingAction by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }

    fun persist(next: J2meButtonLayout) {
        layout = next
        J2meButtonLayoutStore.save(context, gameKey, next)
    }

    BackHandler { onClose() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) { }
    }

    // ★ v8 (causa raiz do "arrasta e nada acontece" + "botões não aparecem
    //   desenhados"): a área de edição NÃO tem o tamanho da tela do jogo
    //   (surfaceSize) — ela fica entre o cabeçalho e o painel inferior.
    //   Os retângulos eram calculados com surfaceSize e caíam fora da área
    //   visível (botões "sumidos"), e o hit-test errava o dedo. Mede a área
    //   real e usa ELA como base: as posições são frações, então o layout
    //   relativo é o mesmo do jogo.
    var areaSize by remember { mutableStateOf(IntSize.Zero) }
    val editSize = if (areaSize.width > 0 && areaSize.height > 0) areaSize else surfaceSize
    val currentEditSize by rememberUpdatedState(editSize)
    // ★ v8: durante o arrastar, o painel inferior fica congelado (ver
    //   `dragging` abaixo) — sem isso, selecionar o botão faria o painel
    //   crescer, a área encolher e o gesto morrer no meio.
    var dragging by remember { mutableStateOf(false) }

    val rects: Map<String, Rect> = remember(layout, mode, editSize, isPortrait) {
        if (mode == "gamepad") {
            editorGamepadRects(padLayout, isPortrait, editSize, density, layout) +
                editorGamepadNumRects(padLayout, isPortrait, editSize, density, layout)
        } else {
            editorPhoneRects(padLayout, editSize, density, layout)
        }
    }
    val currentLayout by rememberUpdatedState(layout)
    val currentRects by rememberUpdatedState(rects)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val actionId = capturingAction ?: return@onPreviewKeyEvent false
                val keyCode = event.nativeKeyEvent.keyCode
                if (!J2meGamepadKeys.isGamepadKey(keyCode)) return@onPreviewKeyEvent false
                KeyMapStore.put(context, actionId + "_p1", keyCode)
                val gk = gameKey
                if (gk != null) {
                    val active = J2meGamepadProfiles.activeProfile(context, gk)
                    if (active != null) {
                        J2meGamepadProfiles.upsertProfile(
                            context, gk, active.withKeyMapping(actionId, keyCode)
                        )
                    }
                }
                capturingAction = null
                true
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.v6_j2me_editor_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = gameTitle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End
                )
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.Close,
                        stringResource(R.string.v6_j2me_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                TextButton(onClick = { mode = "gamepad"; selectedId = null }) {
                    Text(
                        stringResource(R.string.v6_j2me_tab_gamepad),
                        color = if (mode == "gamepad") MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontWeight = if (mode == "gamepad") FontWeight.Bold else FontWeight.Normal
                    )
                }
                TextButton(onClick = { mode = "phone"; selectedId = null }) {
                    Text(
                        stringResource(R.string.v6_j2me_tab_phone),
                        color = if (mode == "phone") MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontWeight = if (mode == "phone") FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
            // Área de edição: botões desenhados nas posições efetivas.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        RoundedCornerShape(12.dp)
                    )
                    .onSizeChanged { areaSize = it }
                    // ★ v8: key só no modo — o tamanho vem via
                    //   currentEditSize (rememberUpdatedState), como no
                    //   J2mePhoneLayoutEditor: se a key incluísse o tamanho,
                    //   qualquer resize da área cancelaria o gesto no meio.
                    .pointerInput(mode) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            // ★ v8: em sobreposição (ex.: tecla "123" sobre o
                            //   direcional) vence o MENOR retângulo — é o que
                            //   o dedo está mirando.
                            val hitId = currentRects.entries
                                .filter { (_, r) -> r.contains(down.position) }
                                .minByOrNull { (_, r) -> r.width * r.height }?.key
                            if (hitId != null) {
                                selectedId = hitId
                                capturingAction = null
                                dragging = true
                                val start = currentLayout.overrideFor(hitId)
                                val startX = down.position.x
                                val startY = down.position.y
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: continue
                                        change.consume()
                                        if (!change.pressed) break
                                        // ★ v8: deltas em fração da ÁREA de
                                        //   edição (não da tela do jogo) —
                                        //   o botão acompanha o dedo 1:1.
                                        val w = currentEditSize.width.coerceAtLeast(1)
                                        val h = currentEditSize.height.coerceAtLeast(1)
                                        val dxFrac = (change.position.x - startX) / w
                                        val dyFrac = (change.position.y - startY) / h
                                        layout = currentLayout.withOverride(
                                            hitId,
                                            start.copy(
                                                dx = (start.dx + dxFrac).coerceIn(-1f, 1f),
                                                dy = (start.dy + dyFrac).coerceIn(-1f, 1f)
                                            )
                                        )
                                    }
                                } finally {
                                    dragging = false
                                    // Salva mesmo se o gesto for cancelado
                                    // (ex.: troca de aba no meio do arrastar)
                                    // — senão o deslocamento se perde.
                                    persist(layout)
                                }
                            } else {
                                selectedId = null
                            }
                        }
                    }
            ) {
                for ((id, rect) in rects) {
                    val hidden = layout.isHidden(id)
                    val selected = selectedId == id
                    val shape = if (id == "dpad" || id.startsWith("num_") || id.startsWith("top_")) {
                        RoundedCornerShape(8.dp)
                    } else {
                        CircleShape
                    }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }
                            .size(
                                width = with(density) { rect.width.toDp() },
                                height = with(density) { rect.height.toDp() }
                            )
                            .alpha(if (hidden) 0.35f else 1f)
                            .background(editorButtonColor(id), shape)
                            .border(
                                width = if (selected) 3.dp else 0.dp,
                                color = Color(0xFFFFD66B),
                                shape = shape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = editorButtonLabel(id),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (rects.isEmpty()) {
                    Text(
                        text = stringResource(R.string.v6_j2me_editor_hint),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
            // Aviso de captura de remapeamento.
            if (capturingAction != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.v6_j2me_waiting_button),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { capturingAction = null }) {
                        Text(stringResource(R.string.v6_j2me_cancel))
                    }
                }
            }
            // Painel inferior: botão selecionado + controles globais.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                // ★ v8: durante o arrastar o painel fica no estado "nada
                //   selecionado" — se ele crescesse agora, a área de edição
                //   encolheria e os botões pulariam no meio do gesto.
                val sel = if (dragging) null else selectedId
                if (sel != null) {
                    val o = layout.overrideFor(sel)
                    val hidden = layout.isHidden(sel)
                    Text(
                        text = editorButtonLabel(sel),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    // ★ v8: no modo telefone as teclas também têm ação
                    //   (j2mePhoneButtonActionId) e podem ser remapeadas.
                    val actionId = if (mode == "gamepad") j2meButtonActionId(sel)
                    else j2mePhoneButtonActionId(sel)
                    if (sel == "dpad") {
                        Text(
                            text = stringResource(R.string.v6_j2me_dpad),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                        for (dir in listOf("java_up", "java_down", "java_left", "java_right")) {
                            J2meEditorRemapRow(
                                actionId = dir,
                                capturing = capturingAction == dir,
                                onCapture = { capturingAction = dir }
                            )
                        }
                    } else if (actionId != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.v6_j2me_function) + ": " +
                                    stringResource(j2meButtonFunctionRes(sel)),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            J2meEditorRemapRow(
                                actionId = actionId,
                                capturing = capturingAction == actionId,
                                onCapture = { capturingAction = actionId }
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.v6_j2me_touch_only),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    }
                    if (hidden) {
                        Text(
                            text = stringResource(R.string.v6_j2me_hidden_note),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.v6_j2me_button_size),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            modifier = Modifier.width(96.dp)
                        )
                        Slider(
                            value = o.sizeScale,
                            onValueChange = { v ->
                                layout = layout.withOverride(sel, o.copy(sizeScale = v))
                            },
                            onValueChangeFinished = { persist(layout) },
                            valueRange = 0.5f..2.0f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(o.sizeScale * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.End
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.v6_j2me_button_alpha),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            modifier = Modifier.width(96.dp)
                        )
                        Slider(
                            value = layout.alphaFor(sel, padLayout.javaOpacity),
                            onValueChange = { v ->
                                layout = layout.withOverride(sel, o.copy(alpha = v))
                            },
                            onValueChangeFinished = { persist(layout) },
                            valueRange = 0.1f..1.0f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(layout.alphaFor(sel, padLayout.javaOpacity) * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.End
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            persist(layout.withOverride(sel, o.copy(visible = !o.visible)))
                        }) {
                            Text(
                                if (o.visible) stringResource(R.string.v6_j2me_hide_button)
                                else stringResource(R.string.v6_j2me_show_button)
                            )
                        }
                        TextButton(onClick = { persist(layout.withoutOverride(sel)) }) {
                            Text(stringResource(R.string.v6_j2me_reset_layout))
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.v6_j2me_editor_hint),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Ocultar/mostrar é UM ÚNICO liga/desliga (detalhe 2).
                    Button(onClick = { persist(layout.withHideAll(!layout.hideAll)) }) {
                        Text(
                            if (layout.hideAll) stringResource(R.string.v6_j2me_show_all)
                            else stringResource(R.string.v6_j2me_hide_all)
                        )
                    }
                    if (onOpenMapper != null) {
                        TextButton(onClick = onOpenMapper) {
                            Text(stringResource(R.string.v6_j2me_map_gamepad))
                        }
                    }
                    TextButton(onClick = {
                        J2meButtonLayoutStore.reset(context, gameKey)
                        layout = J2meButtonLayout()
                    }) {
                        Text(stringResource(R.string.v6_j2me_reset_layout))
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** Linha de remapeamento de uma ação JAVA no editor (vínculo atual + capturar). */
@Composable
private fun J2meEditorRemapRow(
    actionId: String,
    capturing: Boolean,
    onCapture: () -> Unit
) {
    val context = LocalContext.current
    val bound = KeyMapStore.get(context, actionId + "_p1")
    val label = if (bound != null) KeyMapStore.keyCodeToLabel(context, bound)
    else stringResource(R.string.v6_j2me_default_binding)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Text(
            text = stringResource(j2meActionLabelRes(actionId)),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            fontSize = 13.sp,
            modifier = Modifier.padding(end = 8.dp)
        )
        TextButton(onClick = onCapture) {
            Text(
                if (capturing) stringResource(R.string.v6_j2me_waiting_button)
                else stringResource(R.string.v6_j2me_remap_button),
                color = if (capturing) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** Rótulo de uma ação JAVA (reaproveita as chaves da tela de mapeamento). */
private fun j2meActionLabelRes(actionId: String): Int = when (actionId) {
    "java_up" -> R.string.v6_j2me_key_up
    "java_down" -> R.string.v6_j2me_key_down
    "java_left" -> R.string.v6_j2me_key_left
    "java_right" -> R.string.v6_j2me_key_right
    "java_a" -> R.string.v6_j2me_key_fire
    "java_b" -> R.string.v6_j2me_key_soft_left
    "java_select" -> R.string.v6_j2me_key_pound
    "java_start" -> R.string.v6_j2me_key_end
    else -> R.string.v6_j2me_key_fire
}
