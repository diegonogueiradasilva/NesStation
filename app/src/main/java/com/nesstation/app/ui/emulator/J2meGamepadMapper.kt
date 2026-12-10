package com.nesstation.app.ui.emulator

import android.graphics.Bitmap
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.storage.ButtonLayout
import com.nesstation.app.ui.settings.GamepadStyle
import com.nesstation.app.ui.settings.GamepadStyleStore
import com.nesstation.app.ui.settings.KeyMapStore

/**
 * Tela de mapeamento ao vivo do controle para jogos Java/J2ME (estilo
 * J2ME-Loader v4/v5): perfis por jogo, presets por gênero, mapeamento de
 * teclas ao vivo e mapeamento por toque.
 *
 * Ao vivo = sem reiniciar: cada mudança escreve no [KeyMapStore] (lido a
 * cada tecla pressionada pelo EmulatorScreen) e salva o perfil; ao voltar
 * para o jogo o novo mapeamento já vale. O perfil ativo do jogo é aplicado
 * ao abrir o jogo (ver trecho de wiring no relatório).
 *
 * Exclusão mútua (igual ao v5): um botão não pode ser ao mesmo tempo tecla
 * e toque — mapear um lado limpa o outro.
 */

private val TOUCH_BUTTONS: List<Int> = listOf(
    KeyEvent.KEYCODE_BUTTON_A,
    KeyEvent.KEYCODE_BUTTON_B,
    KeyEvent.KEYCODE_BUTTON_X,
    KeyEvent.KEYCODE_BUTTON_Y,
    KeyEvent.KEYCODE_BUTTON_L1,
    KeyEvent.KEYCODE_BUTTON_R1,
    KeyEvent.KEYCODE_BUTTON_L2,
    KeyEvent.KEYCODE_BUTTON_R2,
    KeyEvent.KEYCODE_BUTTON_START,
    KeyEvent.KEYCODE_BUTTON_SELECT
)

private fun shortGamepadLabel(keyCode: Int): String = when (keyCode) {
    KeyEvent.KEYCODE_BUTTON_A -> "A"
    KeyEvent.KEYCODE_BUTTON_B -> "B"
    KeyEvent.KEYCODE_BUTTON_X -> "X"
    KeyEvent.KEYCODE_BUTTON_Y -> "Y"
    KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
    KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
    KeyEvent.KEYCODE_BUTTON_L2 -> "L2"
    KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
    KeyEvent.KEYCODE_BUTTON_START -> "ST"
    KeyEvent.KEYCODE_BUTTON_SELECT -> "SEL"
    else -> "?"
}

private fun mapperActionLabelRes(actionId: String): Int = when (actionId) {
    "java_up" -> R.string.v6_j2me_key_up
    "java_down" -> R.string.v6_j2me_key_down
    "java_left" -> R.string.v6_j2me_key_left
    "java_right" -> R.string.v6_j2me_key_right
    "java_a" -> R.string.v6_j2me_key_fire
    "java_b" -> R.string.v6_j2me_key_soft_left
    // ★ v8: X e Y agora são ações remapeáveis (SOFT_RIGHT e STAR no
    //   motor) — antes só existiam no caminho padrão e não apareciam
    //   na lista de teclas do mapeador.
    "java_x" -> R.string.v6_j2me_key_soft_right
    // ★ v8: "Y (*)" para não confundir com a tecla "*" do telefone.
    "java_y" -> R.string.v8_j2me_key_y_star
    "java_select" -> R.string.v6_j2me_key_pound
    "java_start" -> R.string.v6_j2me_key_end
    // ★ v8: teclas do telefone (teclado "123" e modo telefone).
    "java_num_0" -> R.string.v8_j2me_key_num_0
    "java_num_1" -> R.string.v8_j2me_key_num_1
    "java_num_2" -> R.string.v8_j2me_key_num_2
    "java_num_3" -> R.string.v8_j2me_key_num_3
    "java_num_4" -> R.string.v8_j2me_key_num_4
    "java_num_5" -> R.string.v8_j2me_key_num_5
    "java_num_6" -> R.string.v8_j2me_key_num_6
    "java_num_7" -> R.string.v8_j2me_key_num_7
    "java_num_8" -> R.string.v8_j2me_key_num_8
    "java_num_9" -> R.string.v8_j2me_key_num_9
    "java_star" -> R.string.v8_j2me_key_num_star
    "java_pound" -> R.string.v8_j2me_key_num_pound
    else -> R.string.v6_j2me_key_fire
}

@Composable
fun J2meGamepadMapperScreen(
    gameKey: String?,
    gameTitle: String,
    gameScreenshot: Bitmap? = null,
    onRefreshScreenshot: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var store by remember(gameKey) {
        mutableStateOf(J2meGamepadProfiles.loadStore(context, gameKey))
    }
    val activeProfile: J2meGamepadProfile? =
        store.profiles.find { it.name == store.activeName }

    var waitingKeyAction by remember { mutableStateOf<String?>(null) }
    var waitingTouchButton by remember { mutableStateOf<Int?>(null) }
    var pendingTouchPoint by remember { mutableStateOf<J2meTouchPoint?>(null) }
    var miniSize by remember { mutableStateOf(IntSize.Zero) }
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var showNewDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReplaceDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renameName by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<List<J2meGamepadProfile>?>(null) }
    val focusRequester = remember { FocusRequester() }

    val suggested = remember(gameTitle) { J2meGamepadProfiles.suggestPreset(gameTitle) }

    fun reloadStore() {
        store = J2meGamepadProfiles.loadStore(context, gameKey)
    }

    /** Salva o perfil e aplica na hora (KeyMapStore — vale sem reiniciar). */
    fun updateProfile(next: J2meGamepadProfile) {
        J2meGamepadProfiles.upsertProfile(context, gameKey, next)
        reloadStore()
        J2meGamepadProfiles.applyProfile(context, next)
    }

    fun setActiveProfile(name: String) {
        J2meGamepadProfiles.setActive(context, gameKey, name)
        reloadStore()
    }

    fun applyPreset(preset: J2meGamepadPreset) {
        val base = activeProfile ?: J2meGamepadProfile(
            name = J2meGamepadProfiles.uniqueName(
                store, context.getString(J2meGamepadPresets.nameRes(preset))
            ),
            presetId = preset.id
        )
        updateProfile(base.withPreset(preset))
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(
                        J2meGamepadProfiles.exportJson(store).toByteArray(Charsets.UTF_8)
                    )
                }
                Toast.makeText(
                    context,
                    context.getString(R.string.v6_j2me_export_done),
                    Toast.LENGTH_SHORT
                ).show()
            } catch (_: Exception) {
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val json = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: ""
                val imported = J2meGamepadProfiles.parseImport(json)
                if (imported == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.v6_j2me_import_error),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val conflicts = imported.filter { imp ->
                        store.profiles.any { it.name == imp.name }
                    }
                    if (conflicts.isEmpty()) {
                        val merged = J2meGamepadProfiles.mergeImport(store, imported, false)
                        J2meGamepadProfiles.saveStore(context, gameKey, merged)
                        reloadStore()
                        Toast.makeText(
                            context,
                            context.getString(R.string.v6_j2me_import_done),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        pendingImport = imported
                        showReplaceDialog = true
                    }
                }
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    context.getString(R.string.v6_j2me_import_error),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    BackHandler { onClose() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) { }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val keyCode = event.nativeKeyEvent.keyCode
                if (!J2meGamepadKeys.isGamepadKey(keyCode)) return@onPreviewKeyEvent false
                val active = activeProfile
                val waitingAction = waitingKeyAction
                val pendingPoint = pendingTouchPoint
                if (waitingAction != null && active != null) {
                    updateProfile(active.withKeyMapping(waitingAction, keyCode))
                    waitingKeyAction = null
                    return@onPreviewKeyEvent true
                }
                if (pendingPoint != null && active != null) {
                    updateProfile(active.withTouchMapping(keyCode, pendingPoint))
                    pendingTouchPoint = null
                    waitingTouchButton = null
                    return@onPreviewKeyEvent true
                }
                false
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.v6_j2me_mapper_title),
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
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.Close,
                        stringResource(R.string.v6_j2me_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.v6_j2me_applied_live),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                // Sugestão de perfil pronto pelo nome do jogo.
                if (suggested != null && activeProfile?.presetId != suggested.id) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.v6_j2me_preset_suggested) + ": " +
                                stringResource(J2meGamepadPresets.nameRes(suggested)),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { applyPreset(suggested) }) {
                            Text(stringResource(R.string.v6_j2me_preset_suggested))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                // Perfis deste jogo.
                Text(
                    text = stringResource(R.string.v6_j2me_profiles_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                if (gameKey == null) {
                    Text(
                        text = stringResource(R.string.v6_j2me_no_profiles),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else if (store.profiles.isEmpty()) {
                    Text(
                        text = stringResource(R.string.v6_j2me_no_profiles),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    Box {
                        TextButton(onClick = { profileMenuExpanded = true }) {
                            Text(
                                (activeProfile?.name ?: "") + "  ▾",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        DropdownMenu(
                            expanded = profileMenuExpanded,
                            onDismissRequest = { profileMenuExpanded = false }
                        ) {
                            for (p in store.profiles) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            p.name +
                                                if (p.name == store.activeName) "  ✓" else ""
                                        )
                                    },
                                    onClick = {
                                        profileMenuExpanded = false
                                        setActiveProfile(p.name)
                                    }
                                )
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    TextButton(onClick = {
                        newName = ""
                        showNewDialog = true
                    }) { Text(stringResource(R.string.v6_j2me_profile_new)) }
                    TextButton(
                        enabled = activeProfile != null,
                        onClick = {
                            renameName = activeProfile?.name ?: ""
                            showRenameDialog = true
                        }
                    ) { Text(stringResource(R.string.v6_j2me_profile_rename)) }
                    TextButton(
                        enabled = activeProfile != null,
                        onClick = {
                            val src = activeProfile ?: return@TextButton
                            J2meGamepadProfiles.duplicateProfile(context, gameKey, src.name)
                            reloadStore()
                        }
                    ) { Text(stringResource(R.string.v6_j2me_profile_duplicate)) }
                    TextButton(
                        enabled = activeProfile != null,
                        onClick = { showDeleteDialog = true }
                    ) { Text(stringResource(R.string.v6_j2me_profile_delete)) }
                    TextButton(
                        enabled = store.profiles.isNotEmpty(),
                        onClick = {
                            val safeTitle = gameTitle.replace(
                                Regex("[^a-zA-Z0-9_-]"), "_"
                            )
                            exportLauncher.launch("${safeTitle}_j2me_perfis.json")
                        }
                    ) { Text(stringResource(R.string.v6_j2me_profile_export)) }
                    TextButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Text(stringResource(R.string.v6_j2me_profile_import))
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Predefinições por gênero.
                Text(
                    text = stringResource(R.string.v6_j2me_preset_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    for (preset in J2meGamepadPreset.entries) {
                        FilterChip(
                            selected = activeProfile?.presetId == preset.id,
                            onClick = { applyPreset(preset) },
                            label = { Text(stringResource(J2meGamepadPresets.nameRes(preset))) }
                        )
                    }
                }
                val shownPreset = activeProfile?.let { J2meGamepadPreset.fromId(it.presetId) }
                if (shownPreset != null) {
                    Text(
                        text = stringResource(
                            J2meGamepadPresets.descriptionRes(shownPreset)
                        ),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                // ★ v8: botões virtuais DESENHADOS (iguais aos do jogo) —
                //   tocar no desenho inicia o mapeamento daquele botão no
                //   controle; todos os botões, sem exceção.
                Text(
                    text = stringResource(R.string.v8_j2me_mapper_pad_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                J2meMapperVirtualPad(
                    waitingAction = waitingKeyAction,
                    onPickAction = { actionId ->
                        waitingKeyAction = actionId
                        waitingTouchButton = null
                        pendingTouchPoint = null
                    }
                )
                Spacer(Modifier.height(12.dp))
                // Teclas J2ME — mapeamento ao vivo.
                Text(
                    text = stringResource(R.string.v6_j2me_keys_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.v6_j2me_keys_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                for (actionId in J2meGamepadPresets.JAVA_ACTIONS) {
                    val profileKey = activeProfile?.keyMapping?.get(actionId)
                    val globalKey = KeyMapStore.get(context, actionId + "_p1")
                    val boundLabel = when {
                        profileKey != null -> KeyMapStore.keyCodeToLabel(context, profileKey)
                        globalKey != null -> KeyMapStore.keyCodeToLabel(context, globalKey)
                        else -> stringResource(R.string.v6_j2me_default_binding)
                    }
                    val waiting = waitingKeyAction == actionId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (waiting) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = activeProfile != null) {
                                waitingKeyAction = actionId
                                waitingTouchButton = null
                                pendingTouchPoint = null
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(mapperActionLabelRes(actionId)),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (waiting) stringResource(R.string.v6_j2me_waiting_button)
                            else boundLabel,
                            color = if (waiting) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        TextButton(
                            enabled = activeProfile != null && profileKey != null,
                            onClick = {
                                val active = activeProfile ?: return@TextButton
                                updateProfile(active.withoutKeyMapping(actionId))
                            }
                        ) { Text(stringResource(R.string.v6_j2me_clear)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Botões de toque na tela.
                Text(
                    text = stringResource(R.string.v6_j2me_touch_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.v6_j2me_touch_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Row {
                    // Miniatura da tela do jogo: tocar marca o ponto.
                    Box(
                        modifier = Modifier
                            .width(180.dp)
                            .aspectRatio(0.75f)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(8.dp)
                            )
                            .background(Color.Black, RoundedCornerShape(8.dp))
                            .onSizeChanged { miniSize = it }
                            .pointerInput(waitingTouchButton) {
                                detectTapGestures { offset ->
                                    if (waitingTouchButton != null &&
                                        miniSize.width > 0 && miniSize.height > 0
                                    ) {
                                        pendingTouchPoint = J2meTouchPoint(
                                            (offset.x / miniSize.width).coerceIn(0f, 1f),
                                            (offset.y / miniSize.height).coerceIn(0f, 1f)
                                        )
                                    }
                                }
                            }
                    ) {
                        // ★ v8: a miniatura mostra o print real do jogo
                        // (V8GameCapture) — nunca mais um quadrado preto
                        // vazio. FillBounds mantém o mapa 1:1 entre o toque
                        // na miniatura e o ponto (fx, fy) no jogo.
                        if (gameScreenshot != null) {
                            Image(
                                bitmap = gameScreenshot.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.v8_j2me_capture_missing),
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 11.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center).padding(8.dp)
                            )
                        }
                        for ((kc, point) in activeProfile?.touchMapping ?: emptyMap()) {
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (point.fx * miniSize.width).toInt() - 14,
                                            (point.fy * miniSize.height).toInt() - 14
                                        )
                                    }
                                    .size(28.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary, CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    shortGamepadLabel(kc),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        val pending = pendingTouchPoint
                        if (pending != null) {
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            (pending.fx * miniSize.width).toInt() - 14,
                                            (pending.fy * miniSize.height).toInt() - 14
                                        )
                                    }
                                    .size(28.dp)
                                    .background(Color(0xFFFFD66B), CircleShape)
                                    .border(2.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("?", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        // ★ v8: o hint (v6_j2me_touch_hint) aparece UMA vez,
                        //   no topo da seção — aqui só o estado de espera.
                        val touchStatusText: String? = when {
                            waitingTouchButton != null && pendingTouchPoint == null ->
                                stringResource(R.string.v6_j2me_touch_waiting_point)
                            pendingTouchPoint != null ->
                                stringResource(R.string.v6_j2me_waiting_button)
                            else -> null
                        }
                        if (touchStatusText != null) {
                            Text(
                                text = touchStatusText,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (pendingTouchPoint != null) {
                            TextButton(onClick = {
                                pendingTouchPoint = null
                                waitingTouchButton = null
                            }) {
                                Text(stringResource(R.string.v6_j2me_cancel))
                            }
                        }
                    }
                }
                // ★ v8: o jogo segue rodando — o print pode ficar
                //   desatualizado; permite recapturar sem sair da tela.
                if (onRefreshScreenshot != null) {
                    TextButton(onClick = { onRefreshScreenshot() }) {
                        Text(stringResource(R.string.v8_j2me_capture_refresh))
                    }
                }
                Spacer(Modifier.height(8.dp))
                for (keyCode in TOUCH_BUTTONS) {
                    val point = activeProfile?.touchMapping?.get(keyCode)
                    val waiting = waitingTouchButton == keyCode
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (waiting) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = activeProfile != null) {
                                waitingTouchButton = keyCode
                                pendingTouchPoint = null
                                waitingKeyAction = null
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = KeyMapStore.keyCodeToLabel(context, keyCode),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (point != null) {
                                "(${(point.fx * 100).toInt()}%, ${(point.fy * 100).toInt()}%)"
                            } else {
                                stringResource(R.string.v6_j2me_touch_none)
                            },
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        TextButton(
                            enabled = activeProfile != null && point != null,
                            onClick = {
                                val active = activeProfile ?: return@TextButton
                                updateProfile(active.withoutTouchMapping(keyCode))
                            }
                        ) { Text(stringResource(R.string.v6_j2me_clear)) }
                    }
                }
                Text(
                    text = stringResource(R.string.v6_j2me_exclusive_hint),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }

    // Diálogo: novo perfil.
    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text(stringResource(R.string.v6_j2me_profile_new)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.v6_j2me_profile_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNewDialog = false
                    val preset = suggested ?: J2meGamepadPreset.DEFAULT
                    val baseName = newName.trim().ifEmpty {
                        context.getString(J2meGamepadPresets.nameRes(preset))
                    }
                    val profile = J2meGamepadProfile(
                        name = J2meGamepadProfiles.uniqueName(store, baseName),
                        presetId = preset.id,
                        keyMapping = J2meGamepadPresets.mappingFor(preset)
                    )
                    updateProfile(profile)
                    setActiveProfile(profile.name)
                }) { Text(stringResource(R.string.v6_j2me_profile_new)) }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text(stringResource(R.string.v6_j2me_cancel))
                }
            }
        )
    }

    // Diálogo: renomear perfil.
    if (showRenameDialog && activeProfile != null) {
        val current = activeProfile
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.v6_j2me_profile_rename)) },
            text = {
                OutlinedTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = { Text(stringResource(R.string.v6_j2me_profile_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRenameDialog = false
                    val ok = J2meGamepadProfiles.renameProfile(
                        context, gameKey, current.name, renameName
                    )
                    if (ok) reloadStore()
                    else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.v6_j2me_profile_name_taken),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) { Text(stringResource(R.string.v6_j2me_profile_rename)) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.v6_j2me_cancel))
                }
            }
        )
    }

    // Diálogo: excluir perfil.
    if (showDeleteDialog && activeProfile != null) {
        val current = activeProfile
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.v6_j2me_profile_delete)) },
            text = {
                Text(
                    stringResource(
                        R.string.v6_j2me_profile_delete_confirm, current.name
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    J2meGamepadProfiles.deleteProfile(context, gameKey, current.name)
                    reloadStore()
                }) { Text(stringResource(R.string.v6_j2me_profile_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.v6_j2me_cancel))
                }
            }
        )
    }

    // Diálogo: importar com nomes em conflito — confirmar substituição.
    // (captura em val local antes do teste para o smart cast funcionar:
    // pendingImport é var de estado e não sofre smart cast direto.)
    val imported = pendingImport
    if (showReplaceDialog && imported != null) {
        AlertDialog(
            onDismissRequest = {
                showReplaceDialog = false
                pendingImport = null
            },
            title = { Text(stringResource(R.string.v6_j2me_profile_import)) },
            text = { Text(stringResource(R.string.v6_j2me_profile_replace_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    showReplaceDialog = false
                    val merged = J2meGamepadProfiles.mergeImport(store, imported, true)
                    J2meGamepadProfiles.saveStore(context, gameKey, merged)
                    reloadStore()
                    pendingImport = null
                    Toast.makeText(
                        context,
                        context.getString(R.string.v6_j2me_import_done),
                        Toast.LENGTH_SHORT
                    ).show()
                }) { Text(stringResource(R.string.v6_j2me_profile_import)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReplaceDialog = false
                    pendingImport = null
                }) { Text(stringResource(R.string.v6_j2me_cancel)) }
            }
        )
    }
}

// ===========================================================================
// ★ v8: botões virtuais DESENHADOS na tela de mapeamento.
//
// Antes a tela só tinha linhas de texto ("Fire", "Soft left"...) e a
// miniatura preta dos pontos de toque — nenhum botão aparecia desenhado.
// Agora o controle virtual é desenhado com os MESMOS desenhos do jogo
// (J2meDpadCanvas / J2meActionButton / J2mePillButton / J2meNumericKey /
// J2meRoundActionKey de J2meOverlay.kt, com o mesmo estilo de controle
// escolhido — GamepadStyleStore) e tocar no desenho de um botão inicia
// a captura do botão do controle para aquela ação, como tocar na linha
// da lista. Todos os botões, sem exceção: direcional (4 zonas),
// A/B/X/Y, START/SELECT, teclado "123" e modo telefone (12 teclas +
// L/F/R/C). O botão em espera fica com borda amarela.
//
// O mapeamento continua valendo mesmo com o botão escondido no jogo:
// esconder só some o desenho — o vínculo vive no KeyMapStore, fora daqui.
// ===========================================================================

/** Um botão de face do desenho (rótulo lógico, ação, posição em fração). */
private data class J2meMapperFaceBtn(
    val logical: String,
    val actionId: String,
    val fx: Float,
    val fy: Float
)

@Composable
private fun J2meMapperVirtualPad(
    waitingAction: String?,
    onPickAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("gamepad") }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    val gamepadStyle = GamepadStyleStore.get(context) ?: GamepadStyle.GENERIC

    Column(modifier = modifier.fillMaxWidth()) {
        Row {
            TextButton(onClick = { mode = "gamepad" }) {
                Text(
                    stringResource(R.string.v8_j2me_mapper_pad_mode_gamepad),
                    color = if (mode == "gamepad") MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontWeight = if (mode == "gamepad") FontWeight.Bold else FontWeight.Normal
                )
            }
            TextButton(onClick = { mode = "phone" }) {
                Text(
                    stringResource(R.string.v8_j2me_mapper_pad_mode_phone),
                    color = if (mode == "phone") MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    fontWeight = if (mode == "phone") FontWeight.Bold else FontWeight.Normal
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    RoundedCornerShape(12.dp)
                )
                .onSizeChanged { padSize = it }
        ) {
            if (padSize.width > 0 && padSize.height > 0) {
                if (mode == "gamepad") {
                    J2meMapperGamepadDrawing(padSize, gamepadStyle, waitingAction, onPickAction)
                } else {
                    J2meMapperPhoneDrawing(padSize, waitingAction, onPickAction)
                }
            }
        }
        Text(
            text = stringResource(R.string.v6_j2me_keys_hint),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** Desenho do modo controle: direcional + A/B/X/Y + START/SELECT + "123". */
@Composable
private fun J2meMapperGamepadDrawing(
    padSize: IntSize,
    gamepadStyle: GamepadStyle,
    waitingAction: String?,
    onPickAction: (String) -> Unit
) {
    val density = LocalDensity.current
    val opacity = 0.9f

    // Direcional — desenho do jogo + 4 zonas de toque (a posição do toque
    // dentro do desenho decide a direção).
    val dpadLayout = ButtonLayout(x = 0.17f, y = 0.30f, sizeDp = 108)
    J2meDpadCanvas(dpadLayout, padSize, opacity, 0)
    val dpadSizePx = with(density) { dpadLayout.sizeDp.dp.toPx() }
    val dpadLeft = padSize.width * dpadLayout.x - dpadSizePx / 2f
    val dpadTop = padSize.height * dpadLayout.y - dpadSizePx / 2f
    val dpadWaiting = waitingAction == "java_up" || waitingAction == "java_down" ||
        waitingAction == "java_left" || waitingAction == "java_right"
    Box(
        modifier = Modifier
            .offset { IntOffset(dpadLeft.toInt(), dpadTop.toInt()) }
            .size(dpadLayout.sizeDp.dp)
            .border(
                width = if (dpadWaiting) 3.dp else 0.dp,
                color = Color(0xFFFFD66B),
                shape = CircleShape
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dx = offset.x - dpadSizePx / 2f
                    val dy = offset.y - dpadSizePx / 2f
                    val action = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        if (dx > 0) "java_right" else "java_left"
                    } else {
                        if (dy > 0) "java_down" else "java_up"
                    }
                    onPickAction(action)
                }
            }
    )

    // A/B/X/Y — losango, com rótulo e cor do estilo de controle escolhido.
    for (btn in listOf(
        J2meMapperFaceBtn("a", "java_a", 0.80f, 0.28f),
        J2meMapperFaceBtn("b", "java_b", 0.68f, 0.42f),
        J2meMapperFaceBtn("x", "java_x", 0.68f, 0.14f),
        J2meMapperFaceBtn("y", "java_y", 0.56f, 0.28f)
    )) {
        val layout = ButtonLayout(x = btn.fx, y = btn.fy, sizeDp = 54)
        J2meActionButton(
            GamepadStyleStore.faceLabel(gamepadStyle, btn.logical),
            Color(GamepadStyleStore.faceColor(gamepadStyle, btn.logical)),
            layout, padSize, opacity, false
        )
        J2meMapperTapTarget(layout, padSize, waitingAction == btn.actionId) {
            onPickAction(btn.actionId)
        }
    }

    // START / SELECT — pílulas.
    for ((label, actionId, fx) in listOf(
        Triple("START", "java_start", 0.40f),
        Triple("SELECT", "java_select", 0.60f)
    )) {
        val layout = ButtonLayout(x = fx, y = 0.55f, sizeDp = 30)
        J2mePillButton(label, layout, padSize, opacity, false)
        J2meMapperTapTargetPill(layout, padSize, waitingAction == actionId) {
            onPickAction(actionId)
        }
    }

    // Teclado "123" — mesma geometria do overlay (teclas 30dp, gap 5dp).
    val numKeySizeDp = 30.dp
    val numGapDp = 5.dp
    val numKeySizePx = with(density) { numKeySizeDp.toPx() }
    val numGapPx = with(density) { numGapDp.toPx() }
    val numGridWidth = 3 * numKeySizePx + 2 * numGapPx
    val numGridHeight = 4 * numKeySizePx + 3 * numGapPx
    val numCenterY = padSize.height * 0.79f
    val numGridLeft = (padSize.width - numGridWidth) / 2f
    val numGridTop = numCenterY - numGridHeight / 2f
    val numLabels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    numLabels.forEachIndexed { idx, label ->
        val row = idx / 3
        val col = idx % 3
        val cx = numGridLeft + col * (numKeySizePx + numGapPx) + numKeySizePx / 2f
        val cy = numGridTop + row * (numKeySizePx + numGapPx) + numKeySizePx / 2f
        val actionId = j2mePhoneButtonActionId(j2mePhoneKeyId(label)) ?: return@forEachIndexed
        J2meNumericKey(label, null, cx, cy, numKeySizeDp, opacity, false)
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (cx - numKeySizePx / 2f).toInt(),
                        (cy - numKeySizePx / 2f).toInt()
                    )
                }
                .size(numKeySizeDp)
                .border(
                    width = if (waitingAction == actionId) 3.dp else 0.dp,
                    color = Color(0xFFFFD66B),
                    shape = CircleShape
                )
                .clickable { onPickAction(actionId) }
        )
    }
}

/** Desenho do modo telefone: linha L/F/R/C + teclado numérico 3×4. */
@Composable
private fun J2meMapperPhoneDrawing(
    padSize: IntSize,
    waitingAction: String?,
    onPickAction: (String) -> Unit
) {
    val density = LocalDensity.current
    val opacity = 0.9f

    // Linha de função L/F/R/C.
    val topLabels = listOf("L" to "top_l", "F" to "top_f", "R" to "top_r", "C" to "top_c")
    val topColors = listOf(
        Color(0xFF3498DB), Color(0xFFE74C3C), Color(0xFF3498DB), Color(0xFF95A5A6)
    )
    val topSizeDp = 40.dp
    val topSizePx = with(density) { topSizeDp.toPx() }
    val topCy = padSize.height * 0.12f
    topLabels.forEachIndexed { i, (label, id) ->
        val cx = padSize.width * (0.32f + 0.12f * i)
        val actionId = j2mePhoneButtonActionId(id) ?: return@forEachIndexed
        J2meRoundActionKey(label, topColors[i], cx, topCy, topSizeDp, opacity, false)
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (cx - topSizePx / 2f).toInt(),
                        (topCy - topSizePx / 2f).toInt()
                    )
                }
                .size(topSizeDp)
                .border(
                    width = if (waitingAction == actionId) 3.dp else 0.dp,
                    color = Color(0xFFFFD66B),
                    shape = CircleShape
                )
                .clickable { onPickAction(actionId) }
        )
    }

    // Teclado numérico 3×4 (teclas 44dp, gap 8dp; dicas de direção como no jogo).
    val keySizeDp = 44.dp
    val keyGapDp = 8.dp
    val keySizePx = with(density) { keySizeDp.toPx() }
    val keyGapPx = with(density) { keyGapDp.toPx() }
    val gridWidth = 3 * keySizePx + 2 * keyGapPx
    val gridHeight = 4 * keySizePx + 3 * keyGapPx
    val gridLeft = (padSize.width - gridWidth) / 2f
    val gridTop = padSize.height * 0.62f - gridHeight / 2f
    val hints = mapOf("2" to "▲", "4" to "◀", "5" to "●", "6" to "▶", "8" to "▼")
    val labels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    labels.forEachIndexed { idx, label ->
        val row = idx / 3
        val col = idx % 3
        val cx = gridLeft + col * (keySizePx + keyGapPx) + keySizePx / 2f
        val cy = gridTop + row * (keySizePx + keyGapPx) + keySizePx / 2f
        val actionId = j2mePhoneButtonActionId(j2mePhoneKeyId(label)) ?: return@forEachIndexed
        J2meNumericKey(label, hints[label], cx, cy, keySizeDp, opacity, false)
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (cx - keySizePx / 2f).toInt(),
                        (cy - keySizePx / 2f).toInt()
                    )
                }
                .size(keySizeDp)
                .border(
                    width = if (waitingAction == actionId) 3.dp else 0.dp,
                    color = Color(0xFFFFD66B),
                    shape = CircleShape
                )
                .clickable { onPickAction(actionId) }
        )
    }
}

/** Alvo de toque transparente sobre um botão redondo desenhado. */
@Composable
private fun J2meMapperTapTarget(
    layout: ButtonLayout,
    surfaceSize: IntSize,
    waiting: Boolean,
    onTap: () -> Unit
) {
    val density = LocalDensity.current
    val sizePx = with(density) { layout.sizeDp.dp.toPx() }
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (surfaceSize.width * layout.x - sizePx / 2f).toInt(),
                    (surfaceSize.height * layout.y - sizePx / 2f).toInt()
                )
            }
            .size(layout.sizeDp.dp)
            .border(
                width = if (waiting) 3.dp else 0.dp,
                color = Color(0xFFFFD66B),
                shape = CircleShape
            )
            .clickable(onClick = onTap)
    )
}

/** Alvo de toque sobre uma pílula (START/SELECT: 2,2× de largura). */
@Composable
private fun J2meMapperTapTargetPill(
    layout: ButtonLayout,
    surfaceSize: IntSize,
    waiting: Boolean,
    onTap: () -> Unit
) {
    val density = LocalDensity.current
    val sizePx = with(density) { layout.sizeDp.dp.toPx() }
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (surfaceSize.width * layout.x - sizePx * 2.2f / 2f).toInt(),
                    (surfaceSize.height * layout.y - sizePx * 0.7f / 2f).toInt()
                )
            }
            .size(width = layout.sizeDp.dp * 2.2f, height = layout.sizeDp.dp * 0.7f)
            .border(
                width = if (waiting) 3.dp else 0.dp,
                color = Color(0xFFFFD66B),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onTap)
    )
}
