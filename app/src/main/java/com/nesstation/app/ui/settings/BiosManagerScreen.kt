package com.nesstation.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.storage.BiosCheck
import com.nesstation.app.core.storage.BiosFileSpec
import com.nesstation.app.core.storage.BiosFileState
import com.nesstation.app.core.storage.BiosGroupStatus
import com.nesstation.app.core.storage.BiosManager
import com.nesstation.app.core.storage.BiosSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ★★ v7: Gerenciador de BIOS ★★
 *
 * Mostra, para cada sistema, quais arquivos de BIOS o núcleo espera, em
 * qual pasta eles devem ficar e se já estão presentes e válidos
 * (existência + MD5/tamanho quando conhecidos — ver [BiosManager]).
 * Arquivos que faltam (ou divergem) podem ser importados pelo seletor de
 * arquivos do sistema; o arquivo é copiado para a pasta correta com o
 * nome exato que o núcleo espera.
 *
 * Nenhuma BIOS vem com o app e nada é baixado — só verificação local e
 * importação de arquivos que o usuário já tem.
 *
 * Entrada (a ligar depois — esta tela não é referenciada por ninguém
 * ainda): rota "bios_manager" no NesApp (PhoneNavHost + TvNavHost) e uma
 * linha em SettingsScreen, ao lado da seção Turnip — ver o relatório v7.
 */

private data class BiosEntry(
    val system: BiosSystem,
    val states: List<BiosFileState>,
    val status: BiosGroupStatus
)

/** Rota sugerida para o NesApp (a ligar depois): "bios_manager". */
const val BIOS_MANAGER_ROUTE = "bios_manager"

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        val rounded = (mb * 10.0).toInt() / 10.0
        "$rounded MB"
    }
}

@Composable
fun BiosManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<BiosEntry>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<Pair<BiosSystem, BiosFileSpec>?>(null) }

    fun refresh() {
        scanning = true
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                BiosManager.systems().map { sys ->
                    val states = BiosManager.checkSystem(context, sys)
                    BiosEntry(sys, states, BiosManager.groupStatus(sys, states))
                }
            }
            entries = all
            scanning = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pending = pendingImport
        pendingImport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val (system, spec) = pending
        scope.launch {
            val dest = withContext(Dispatchers.IO) {
                try {
                    Result.success(BiosManager.importBios(context, uri, system, spec))
                } catch (e: Exception) {
                    Result.failure<java.io.File>(e)
                }
            }
            dest.onSuccess { file ->
                statusMsg = context.getString(R.string.v7_bios_imported, file.name)
                Toast.makeText(context, statusMsg, Toast.LENGTH_LONG).show()
                refresh()
            }.onFailure { e ->
                statusMsg = context.getString(R.string.v7_bios_import_failed, e.message ?: "")
                Toast.makeText(context, statusMsg, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                context.getString(R.string.v7_bios_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { refresh() }) {
                Text(context.getString(R.string.v7_bios_refresh))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    context.getString(R.string.v7_bios_sub),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            if (statusMsg != null) {
                item {
                    Text(
                        statusMsg ?: "",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
            if (scanning) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            context.getString(R.string.v7_bios_scanning),
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            items(entries) { entry ->
                BiosSystemCard(
                    entry = entry,
                    onImport = { spec ->
                        pendingImport = entry.system to spec
                        importLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
            item {
                val noBios = BiosManager.NO_BIOS_PLATFORMS.joinToString(", ") { it.displayName }
                Text(
                    context.getString(R.string.v7_bios_no_bios_needed, noBios),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun BiosSystemCard(
    entry: BiosEntry,
    onImport: (BiosFileSpec) -> Unit
) {
    val context = LocalContext.current
    val system = entry.system
    val statusText = when (entry.status) {
        BiosGroupStatus.OK -> context.getString(R.string.v7_bios_status_ok)
        BiosGroupStatus.INCOMPLETE -> context.getString(R.string.v7_bios_status_incomplete)
        BiosGroupStatus.MISMATCH -> context.getString(R.string.v7_bios_status_mismatch)
    }
    val statusColor = when (entry.status) {
        BiosGroupStatus.OK -> Color(0xFF4CAF50)
        BiosGroupStatus.INCOMPLETE -> Color(0xFFFFC107)
        BiosGroupStatus.MISMATCH -> Color(0xFFF44336)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    system.platform.displayName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    statusText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
            Spacer(Modifier.size(4.dp))
            Text(
                context.getString(
                    R.string.v7_bios_dir,
                    BiosManager.dirFor(context, system).absolutePath
                ),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            val noteRes = when {
                system.bundled -> R.string.v7_bios_bundled
                system.minRequired > 0 -> R.string.v7_bios_note_required
                else -> R.string.v7_bios_note_optional
            }
            Text(
                context.getString(noteRes),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 4.dp)
            )
            if (system.minRequired == 1) {
                Text(
                    context.getString(R.string.v7_bios_any_one),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.size(8.dp))
            entry.states.forEach { state ->
                BiosFileRow(
                    state = state,
                    showImport = !system.bundled &&
                        (state.check == BiosCheck.MISSING || state.check == BiosCheck.MISMATCH),
                    onImport = { onImport(state.spec) }
                )
            }
        }
    }
}

@Composable
private fun BiosFileRow(
    state: BiosFileState,
    showImport: Boolean,
    onImport: () -> Unit
) {
    val context = LocalContext.current
    val (mark, markColor, statusText) = when (state.check) {
        BiosCheck.VALID -> Triple("✓", Color(0xFF4CAF50), context.getString(R.string.v7_bios_valid))
        BiosCheck.PRESENT -> Triple("✓", Color(0xFFFFC107), context.getString(R.string.v7_bios_present))
        BiosCheck.MISSING -> Triple("✗", Color(0xFFF44336), context.getString(R.string.v7_bios_missing))
        BiosCheck.MISMATCH -> Triple("⚠", Color(0xFFF44336), context.getString(R.string.v7_bios_mismatch))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                mark,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = markColor,
                modifier = Modifier.padding(end = 8.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.spec.fileName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (state.spec.required) {
                        Text(
                            " · " + context.getString(R.string.v7_bios_required),
                            fontSize = 11.sp,
                            color = Color(0xFFF44336)
                        )
                    }
                }
                Text(
                    state.spec.label,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
            if (showImport) {
                Button(onClick = onImport) {
                    Text(context.getString(R.string.v7_bios_import))
                }
            }
        }
        Row {
            Spacer(Modifier.size(23.dp))
            Column {
                Text(
                    statusText,
                    fontSize = 12.sp,
                    color = markColor
                )
                if (state.exists) {
                    Text(
                        context.getString(R.string.v7_turnip_size, formatSize(state.sizeBytes)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    if (state.md5 != null) {
                        Text(
                            context.getString(R.string.v7_bios_md5, state.md5.take(16) + "…"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}
