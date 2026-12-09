package com.nesstation.app.ui.emulator

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.ButtonLayout
import com.nesstation.app.core.storage.PadLayout
import com.nesstation.app.core.storage.PadLayoutStore
import com.nesstation.app.ui.settings.KeyMapStore
import com.nesstation.app.ui.settings.KeymapScope
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ===========================================================================
// ★ v7 — Exportar / importar layout de botões virtuais (arquivo JSON).
//
//   O arquivo leva: posições + tamanhos + transparência de cada botão
//   (paisagem e retrato), opacidade global, esconder-botões, modo de
//   tela e filtro — E os vínculos com o gamepad (ação → tecla física,
//   com o alcance de cada um: jogo ou núcleo).
//   Exportar: seletor de arquivos do sistema (CreateDocument) — o
//   usuário salva o .json e manda para o amigo (WhatsApp, etc.).
//   Importar: seletor de arquivos (GetContent) → resumo do conteúdo →
//   CONFIRMAÇÃO antes de substituir o layout atual do jogo.
//   Na importação os vínculos do jogo vão para a camada do jogo atual
//   e os do núcleo para a camada do núcleo (mesma regra de prioridade:
//   jogo vence núcleo). Layout de outro núcleo é recusado.
//   O layout exportado é o DO JOGO (override por jogo); sem override,
//   exporta o layout da plataforma.
// ===========================================================================

object V7LayoutShare {
    private const val FORMAT_VERSION = 1

    /** (chave, layout) dos botões genéricos — paisagem e retrato. */
    fun genericButtons(layout: PadLayout): List<Pair<String, ButtonLayout>> {
        return listOf(
            "dpad" to layout.dpad, "a" to layout.btnA, "b" to layout.btnB,
            "x" to layout.btnX, "y" to layout.btnY,
            "l" to layout.btnL, "r" to layout.btnR,
            "start" to layout.btnStart, "select" to layout.btnSelect,
            "ta" to layout.btnTurboA, "tb" to layout.btnTurboB,
            "qs" to layout.btnQuickSave, "ql" to layout.btnQuickLoad,
            "dpad_p" to layout.dpadP, "a_p" to layout.btnAP, "b_p" to layout.btnBP,
            "x_p" to layout.btnXP, "y_p" to layout.btnYP,
            "l_p" to layout.btnLP, "r_p" to layout.btnRP,
            "start_p" to layout.btnStartP, "select_p" to layout.btnSelectP,
            "ta_p" to layout.btnTurboAP, "tb_p" to layout.btnTurboBP,
            "qs_p" to layout.btnQuickSaveP, "ql_p" to layout.btnQuickLoadP
        )
    }

    private fun buttonJson(b: ButtonLayout): JSONObject {
        val obj = JSONObject()
        obj.put("x", b.x.toDouble())
        obj.put("y", b.y.toDouble())
        obj.put("sizeDp", b.sizeDp)
        obj.put("alpha", b.alpha.toDouble())
        return obj
    }

    private fun parseButton(obj: JSONObject?): ButtonLayout? {
        if (obj == null) return null
        return try {
            ButtonLayout(
                x = obj.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                y = obj.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
                sizeDp = obj.optInt("sizeDp", 56).coerceIn(24, 300),
                alpha = obj.optDouble("alpha", 1.0).toFloat().coerceIn(0.05f, 1f)
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Gera o JSON de exportação do layout atual. */
    fun exportJson(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        gameTitle: String,
        layout: PadLayout
    ): String {
        val root = JSONObject()
        root.put("format", "nesstation-layout")
        root.put("version", FORMAT_VERSION)
        root.put("platform", platform.name)
        root.put("gameId", gameId)
        root.put("gameTitle", gameTitle)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("opacity", layout.opacity.toDouble())
        root.put("hideAllVirtualButtons", layout.hideAllVirtualButtons)
        root.put("screenFitMode", layout.screenFitMode)
        root.put("videoFilter", layout.videoFilter)
        val buttons = JSONObject()
        for ((key, b) in genericButtons(layout)) {
            buttons.put(key, buttonJson(b))
        }
        root.put("buttons", buttons)
        val bindings = JSONArray()
        for (action in buildKeyActions(platform)) {
            val id = action.id + "_p1"
            val code = KeyMapStore.getScoped(ctx, id, gameId) ?: continue
            val entry = JSONObject()
            entry.put("action", id)
            entry.put("keyCode", code)
            entry.put(
                "scope",
                if (KeyMapStore.scopeOf(ctx, id, gameId) == KeymapScope.GAME) "game" else "core"
            )
            bindings.put(entry)
        }
        root.put("bindings", bindings)
        return root.toString(2)
    }

    fun exportFileName(gameTitle: String): String {
        val safe = gameTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        return "layout_${safe}_${ts}.json"
    }

    data class ImportSummary(
        val buttonCount: Int,
        val opacity: Float,
        val bindingCount: Int,
        val gameTitle: String
    )

    sealed class ImportResult {
        data class Ready(val layout: PadLayout, val bindings: List<Triple<String, Int, KeymapScope>>, val summary: ImportSummary) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }

    /** Valida o JSON importado (não aplica nada ainda). */
    fun parseImport(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        current: PadLayout,
        jsonText: String
    ): ImportResult {
        val root: JSONObject
        try {
            root = JSONObject(jsonText)
        } catch (e: Exception) {
            return ImportResult.Error(ctx.getString(R.string.v7_layout_invalid, e.message ?: ""))
        }
        if (root.optString("format", "") != "nesstation-layout" || root.optInt("version", 0) != FORMAT_VERSION) {
            return ImportResult.Error(ctx.getString(R.string.v7_layout_invalid, "formato"))
        }
        val filePlatform = root.optString("platform", "")
        if (filePlatform != platform.name) {
            return ImportResult.Error(ctx.getString(R.string.v7_layout_wrong_platform, filePlatform))
        }
        val parsed = HashMap<String, ButtonLayout>()
        val buttonsObj = root.optJSONObject("buttons")
        if (buttonsObj != null) {
            val keys = buttonsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                parseButton(buttonsObj.optJSONObject(key))?.let { parsed[key] = it }
            }
        }
        val next = current.copy {
            opacity = root.optDouble("opacity", current.opacity.toDouble()).toFloat().coerceIn(0.3f, 1f)
            hideAllVirtualButtons = root.optBoolean("hideAllVirtualButtons", hideAllVirtualButtons)
            screenFitMode = root.optString("screenFitMode", screenFitMode)
            videoFilter = root.optString("videoFilter", videoFilter)
            fun apply(key: String, set: (ButtonLayout) -> Unit) {
                parsed[key]?.let { set(it) }
            }
            apply("dpad") { dpad = it }
            apply("a") { btnA = it }
            apply("b") { btnB = it }
            apply("x") { btnX = it }
            apply("y") { btnY = it }
            apply("l") { btnL = it }
            apply("r") { btnR = it }
            apply("start") { btnStart = it }
            apply("select") { btnSelect = it }
            apply("ta") { btnTurboA = it }
            apply("tb") { btnTurboB = it }
            apply("qs") { btnQuickSave = it }
            apply("ql") { btnQuickLoad = it }
            apply("dpad_p") { dpadP = it }
            apply("a_p") { btnAP = it }
            apply("b_p") { btnBP = it }
            apply("x_p") { btnXP = it }
            apply("y_p") { btnYP = it }
            apply("l_p") { btnLP = it }
            apply("r_p") { btnRP = it }
            apply("start_p") { btnStartP = it }
            apply("select_p") { btnSelectP = it }
            apply("ta_p") { btnTurboAP = it }
            apply("tb_p") { btnTurboBP = it }
            apply("qs_p") { btnQuickSaveP = it }
            apply("ql_p") { btnQuickLoadP = it }
        }
        val bindings = ArrayList<Triple<String, Int, KeymapScope>>()
        val arr = root.optJSONArray("bindings")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val action = entry.optString("action", "")
                val code = entry.optInt("keyCode", 0)
                if (action.isEmpty() || code == 0) continue
                val scope =
                    if (entry.optString("scope", "game") == "core") KeymapScope.CORE else KeymapScope.GAME
                bindings.add(Triple(action, code, scope))
            }
        }
        return ImportResult.Ready(
            layout = next,
            bindings = bindings,
            summary = ImportSummary(
                buttonCount = parsed.size,
                opacity = next.opacity,
                bindingCount = bindings.size,
                gameTitle = root.optString("gameTitle", "")
            )
        )
    }

    /** Aplica o layout importado (chamar SÓ após a confirmação do usuário). */
    fun applyImport(
        ctx: Context,
        platform: GamePlatform,
        gameId: String,
        ready: ImportResult.Ready
    ) {
        PadLayoutStore.saveGameLayout(ctx, ready.layout, platform, gameId)
        for ((action, code, scope) in ready.bindings) {
            KeyMapStore.putScoped(ctx, action, code, scope, gameId)
            KeyMapStore.markManualScoped(ctx, action, scope, gameId)
        }
    }
}

// ---------------------------------------------------------------------------
// Diálogo exportar/importar (abre no menu ⋮ durante o jogo).
// ---------------------------------------------------------------------------

@Composable
fun V7LayoutShareDialog(
    platform: GamePlatform,
    gameId: String,
    gameTitle: String,
    padLayout: PadLayout,
    onLayoutImported: (PadLayout) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<V7LayoutShare.ImportResult.Ready?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val json = V7LayoutShare.exportJson(context, platform, gameId, gameTitle, padLayout)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            }
            info = context.getString(R.string.v7_layout_exported)
        } catch (e: Exception) {
            info = context.getString(R.string.v7_layout_invalid, e.message ?: "")
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@rememberLauncherForActivityResult
            when (val result = V7LayoutShare.parseImport(context, platform, gameId, padLayout, text)) {
                is V7LayoutShare.ImportResult.Ready -> pendingImport = result
                is V7LayoutShare.ImportResult.Error -> info = result.message
            }
        } catch (e: Exception) {
            info = context.getString(R.string.v7_layout_invalid, e.message ?: "")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.v7_game_close))
            }
        },
        title = { Text(context.getString(R.string.v7_layout_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                Text(
                    context.getString(R.string.v7_layout_hint),
                    fontSize = 12.sp, color = Color(0xFF8FA0B5), lineHeight = 17.sp
                )
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = {
                        exportLauncher.launch(V7LayoutShare.exportFileName(gameTitle))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(context.getString(R.string.v7_layout_export)) }
                TextButton(
                    onClick = { importLauncher.launch("application/json") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(context.getString(R.string.v7_layout_import)) }
                info?.let {
                    Text(
                        it, fontSize = 12.sp, color = Color(0xFF7ED957),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    )

    // Confirmação antes de substituir o layout atual.
    val pending = pendingImport
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            confirmButton = {
                TextButton(onClick = {
                    V7LayoutShare.applyImport(context, platform, gameId, pending)
                    onLayoutImported(pending.layout)
                    pendingImport = null
                    info = context.getString(R.string.v7_layout_imported)
                    Toast.makeText(
                        context,
                        context.getString(R.string.v7_layout_imported),
                        Toast.LENGTH_SHORT
                    ).show()
                    onDismiss()
                }) { Text(context.getString(R.string.v7_layout_confirm_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) {
                    Text(context.getString(R.string.v7_game_close))
                }
            },
            title = { Text(context.getString(R.string.v7_layout_confirm_replace)) },
            text = {
                Column {
                    Text(
                        context.getString(
                            R.string.v7_layout_summary,
                            pending.summary.buttonCount,
                            (pending.summary.opacity * 100).toInt(),
                            pending.summary.bindingCount
                        ),
                        fontSize = 13.sp, color = Color.White
                    )
                    if (pending.summary.gameTitle.isNotBlank()) {
                        Text(
                            context.getString(
                                R.string.v7_layout_from_game,
                                pending.summary.gameTitle
                            ),
                            fontSize = 12.sp, color = Color(0xFF8FA0B5)
                        )
                    }
                }
            }
        )
    }
}
