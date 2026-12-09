package com.nesstation.app.ui.emulator

import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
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
    "java_select" -> R.string.v6_j2me_key_pound
    "java_start" -> R.string.v6_j2me_key_end
    else -> R.string.v6_j2me_key_fire
}

@Composable
fun J2meGamepadMapperScreen(
    gameKey: String?,
    gameTitle: String,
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
                        Text(
                            text = if (waitingTouchButton != null && pendingTouchPoint == null) {
                                stringResource(R.string.v6_j2me_touch_waiting_point)
                            } else if (pendingTouchPoint != null) {
                                stringResource(R.string.v6_j2me_waiting_button)
                            } else {
                                stringResource(R.string.v6_j2me_touch_hint)
                            },
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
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
