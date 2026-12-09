package com.nesstation.app.ui.saves

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nesstation.app.R
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.SaveImport
import com.nesstation.app.core.storage.SaveStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tela de saves de um jogo — v7.
 *
 * Mostra os 10 slots de save state do jogo com miniatura (PNG capturado
 * na hora do save dentro do jogo), data/hora e tamanho. Por slot:
 *   - Carregar: abre o jogo e carrega o slot (via
 *     [SaveStateStore.setPendingLoad]; o EmulatorScreen aplica o load
 *     após o loadRom — ver ponto de integração no relatório da v7).
 *   - Apagar: apaga o `.state` e a miniatura, com confirmação.
 *
 * Também importa um save de bateria de outro emulador (`.sav`/`.srm`)
 * para este jogo, com confirmação antes de substituir um save existente.
 *
 * Aberta a partir do menu de long-press do jogo na Biblioteca (rota
 * `save_states/{gameId}` — a integração está no relatório da v7).
 */
@Composable
fun SaveStatesScreen(
    game: GameEntry,
    onBack: () -> Unit,
    onPlayWithSlot: (GameEntry, Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNativeSlots = game.platform == GamePlatform.NSWITCH ||
        game.platform == GamePlatform.WIIU

    var slots by remember {
        mutableStateOf(SaveStateStore.listSlots(context, game.id))
    }
    var slotToDelete by remember { mutableStateOf<Int?>(null) }
    var slotToLoad by remember { mutableStateOf<Int?>(null) }
    var importPlan by remember { mutableStateOf<SaveImport.ImportPlan?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var importProblem by remember { mutableStateOf<SaveImport.ImportProblem?>(null) }

    fun refreshSlots() {
        slots = SaveStateStore.listSlots(context, game.id)
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val plan = withContext(Dispatchers.IO) {
                SaveImport.planImport(context, game, uri)
            }
            if (plan.problem != null) {
                importProblem = plan.problem
            } else {
                importUri = uri
                importPlan = plan
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF12121A))) {
        // Topo
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Text("‹", color = Color.White, fontSize = 28.sp)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    stringResource(R.string.v7_saves_title),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    game.customTitle?.takeIf { it.isNotBlank() } ?: game.title,
                    color = Color(0xFFB0B0C0),
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
        }

        Text(
            stringResource(R.string.v7_saves_hint),
            color = Color(0xFF9090A0),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
        if (isNativeSlots) {
            Text(
                stringResource(R.string.v7_saves_native_note),
                color = Color(0xFFFFD54F),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(stringResource(R.string.v7_saves_import_button), color = Color.White)
        }

        // Grade de slots
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(slots, key = { it.slot }) { info ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (info.exists) Color(0xFF23233A) else Color(0xFF1A1A26)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        // Miniatura (ou placeholder com o número do slot)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF0D0D16)),
                            contentAlignment = Alignment.Center
                        ) {
                            val thumb = info.thumbnail
                            if (thumb != null) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = stringResource(R.string.v7_saves_slot, info.slot),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    "${info.slot}",
                                    color = Color(0xFF55556A),
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.v7_saves_slot, info.slot),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (info.exists) {
                            Text(
                                SaveStateStore.formatSlotTime(info.lastModified),
                                color = Color(0xFFC8C8D8),
                                fontSize = 12.sp
                            )
                            Text(
                                SaveStateStore.formatSlotSize(info.sizeBytes),
                                color = Color(0xFF9090A0),
                                fontSize = 11.sp
                            )
                        } else {
                            Text(
                                stringResource(R.string.v7_saves_empty),
                                color = Color(0xFF707080),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { slotToLoad = info.slot },
                                enabled = info.exists,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.v7_saves_load), fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { slotToDelete = info.slot },
                                enabled = info.exists || info.thumbnail != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.ui_delete), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // -- Diálogo: confirmar apagar slot -------------------------------------
    slotToDelete?.let { slot ->
        AlertDialog(
            onDismissRequest = { slotToDelete = null },
            title = { Text(stringResource(R.string.v7_saves_delete_confirm_title)) },
            text = { Text(stringResource(R.string.v7_saves_delete_confirm_msg, slot)) },
            confirmButton = {
                TextButton(onClick = {
                    val target = slot
                    slotToDelete = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            SaveStateStore.deleteSlot(context, game.id, target, game.platform)
                        }
                        if (result.filesDeleted) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.v7_saves_deleted, target),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.v7_saves_delete_failed),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        if (result.nativeSlotKept) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.v7_saves_native_kept),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        refreshSlots()
                    }
                }) { Text(stringResource(R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { slotToDelete = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    // -- Diálogo: confirmar carregar slot (abre o jogo) ----------------------
    slotToLoad?.let { slot ->
        AlertDialog(
            onDismissRequest = { slotToLoad = null },
            title = { Text(stringResource(R.string.v7_saves_load)) },
            text = { Text(stringResource(R.string.v7_saves_load_note, slot)) },
            confirmButton = {
                TextButton(onClick = {
                    val target = slot
                    slotToLoad = null
                    onPlayWithSlot(game, target)
                }) { Text(stringResource(R.string.v7_saves_load)) }
            },
            dismissButton = {
                TextButton(onClick = { slotToLoad = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    // -- Diálogo: confirmar importação de save -------------------------------
    importPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { importPlan = null; importUri = null },
            title = { Text(stringResource(R.string.v7_import_title)) },
            text = {
                Column {
                    Text(plan.sourceName)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(
                        R.string.v7_import_target,
                        plan.targetFile?.absolutePath ?: ""
                    ))
                    if (plan.willOverwrite) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.v7_import_overwrite),
                            color = Color(0xFFFFD54F)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = importUri
                    importPlan = null
                    importUri = null
                    if (uri == null) return@TextButton
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            SaveImport.executeImport(context, plan, uri)
                        }
                        Toast.makeText(
                            context,
                            if (ok) context.getString(R.string.v7_import_ok)
                            else context.getString(R.string.v7_import_failed, ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }) { Text(stringResource(R.string.v7_import_title)) }
            },
            dismissButton = {
                TextButton(onClick = { importPlan = null; importUri = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    // -- Diálogo: formato/plataforma não suportado ---------------------------
    importProblem?.let { problem ->
        val message = when (problem) {
            SaveImport.ImportProblem.UNSUPPORTED_PLATFORM ->
                stringResource(R.string.v7_import_unsupported)
            SaveImport.ImportProblem.UNSUPPORTED_EXTENSION ->
                stringResource(R.string.v7_import_unsupported)
            SaveImport.ImportProblem.DESMUME_DSV ->
                stringResource(R.string.v7_import_dsv)
            SaveImport.ImportProblem.TOO_LARGE ->
                stringResource(R.string.v7_import_too_large)
            SaveImport.ImportProblem.NO_TARGET ->
                stringResource(R.string.v7_import_failed, "")
        }
        AlertDialog(
            onDismissRequest = { importProblem = null },
            title = { Text(stringResource(R.string.v7_import_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { importProblem = null }) {
                    Text(stringResource(R.string.ui_close))
                }
            }
        )
    }
}
