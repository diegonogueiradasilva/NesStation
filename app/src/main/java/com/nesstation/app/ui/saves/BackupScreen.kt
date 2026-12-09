package com.nesstation.app.ui.saves

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.storage.BackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tela de backup e configurações — v7.
 *
 * Duas seções, ambas com arquivo único via seletor de arquivos do sistema:
 *   - Backup completo: saves + save states + configurações. Restaurar
 *     substitui tudo (com confirmação) e pede reinício do app.
 *   - Configurações: só as preferências (mapeamentos de gamepad, modos de
 *     ícone e nomes editados, temas, filtros e o resto). Importar também
 *     pede confirmação antes de substituir e reinício depois.
 *
 * Aberta a partir da seção Armazenamento das Configurações (FSD e Neon)
 * — rota `backup`, ver pontos de integração no relatório da v7.
 */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Pair<Uri, BackupManager.BackupInfo>?>(null) }
    var pendingSettingsImport by remember { mutableStateOf<Pair<Uri, BackupManager.BackupInfo>?>(null) }
    var invalidFile by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }

    val createFullLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = context.getString(R.string.v7_backup_creating)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        BackupManager.createBackup(context, BackupManager.BackupKind.FULL, out)
                    }
                }
            }
            busy = null
            val info = result.getOrNull()
            Toast.makeText(
                context,
                if (info != null) context.getString(R.string.v7_backup_created)
                else context.getString(
                    R.string.v7_backup_failed,
                    result.exceptionOrNull()?.message ?: ""
                ),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val createSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = context.getString(R.string.v7_backup_creating)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        BackupManager.createBackup(context, BackupManager.BackupKind.SETTINGS, out)
                    }
                }
            }
            busy = null
            val info = result.getOrNull()
            Toast.makeText(
                context,
                if (info != null) context.getString(R.string.v7_settings_exported)
                else context.getString(
                    R.string.v7_settings_export_failed,
                    result.exceptionOrNull()?.message ?: ""
                ),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        BackupManager.peekBackup(input)
                    }
                }.getOrNull()
            }
            if (info == null) {
                invalidFile = true
            } else {
                pendingRestore = uri to info
            }
        }
    }

    val importSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        BackupManager.peekBackup(input)
                    }
                }.getOrNull()
            }
            if (info == null || info.kind != BackupManager.BackupKind.SETTINGS) {
                invalidFile = true
            } else {
                pendingSettingsImport = uri to info
            }
        }
    }

    fun doRestore(uri: Uri, successRes: Int) {
        scope.launch {
            busy = context.getString(R.string.v7_backup_restoring)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        BackupManager.restoreBackup(context, input)
                    }
                }
            }
            busy = null
            val restore = result.getOrNull()
            if (restore?.ok == true) {
                Toast.makeText(
                    context,
                    context.getString(successRes),
                    Toast.LENGTH_SHORT
                ).show()
                showRestartDialog = true
            } else {
                val reason = restore?.error
                    ?: result.exceptionOrNull()?.message ?: ""
                Toast.makeText(
                    context,
                    context.getString(R.string.v7_backup_failed, reason),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF12121A))
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Text("‹", color = Color.White, fontSize = 28.sp)
            }
            Text(
                stringResource(R.string.v7_backup_title),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        // -- Backup completo -------------------------------------------------
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF23233A)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.v7_backup_full),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.v7_backup_full_sub),
                    color = Color(0xFFB0B0C0),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        createFullLauncher.launch(
                            BackupManager.suggestedFileName(BackupManager.BackupKind.FULL)
                        )
                    },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.v7_backup_create))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { restoreLauncher.launch(arrayOf("application/zip", "*/*")) },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.v7_backup_restore),
                        color = Color.White
                    )
                }
            }
        }

        // -- Configurações (exportar/importar) -------------------------------
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF23233A)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.v7_settings_export_title),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.v7_settings_export_sub),
                    color = Color(0xFFB0B0C0),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        createSettingsLauncher.launch(
                            BackupManager.suggestedFileName(BackupManager.BackupKind.SETTINGS)
                        )
                    },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.v7_settings_export))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { importSettingsLauncher.launch(arrayOf("application/zip", "*/*")) },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.v7_settings_import),
                        color = Color.White
                    )
                }
            }
        }

        busy?.let { message ->
            Text(
                message,
                color = Color(0xFFFFD54F),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
    }

    // -- Diálogo: confirmar restauração do backup completo ------------------
    pendingRestore?.let { (uri, info) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.v7_backup_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.v7_backup_confirm_msg))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        formatBackupInfo(info),
                        color = Color(0xFF9090A0),
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    doRestore(uri, R.string.v7_backup_restored)
                }) { Text(stringResource(R.string.v7_backup_restore)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    // -- Diálogo: confirmar importação de configurações ----------------------
    pendingSettingsImport?.let { (uri, info) ->
        AlertDialog(
            onDismissRequest = { pendingSettingsImport = null },
            title = { Text(stringResource(R.string.v7_settings_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.v7_settings_confirm_msg))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        formatBackupInfo(info),
                        color = Color(0xFF9090A0),
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingSettingsImport = null
                    doRestore(uri, R.string.v7_settings_imported)
                }) { Text(stringResource(R.string.v7_settings_import)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingSettingsImport = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    // -- Diálogo: arquivo inválido -------------------------------------------
    if (invalidFile) {
        AlertDialog(
            onDismissRequest = { invalidFile = false },
            title = { Text(stringResource(R.string.v7_backup_title)) },
            text = { Text(stringResource(R.string.v7_backup_invalid)) },
            confirmButton = {
                TextButton(onClick = { invalidFile = false }) {
                    Text(stringResource(R.string.ui_close))
                }
            }
        )
    }

    // -- Diálogo: reiniciar para aplicar o restore ---------------------------
    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            title = { Text(stringResource(R.string.v7_backup_restart_title)) },
            text = { Text(stringResource(R.string.v7_backup_restart_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    showRestartDialog = false
                    BackupManager.restartApp(context)
                }) { Text(stringResource(R.string.v7_backup_restart_now)) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    Text(stringResource(R.string.ui_close))
                }
            }
        )
    }
}

/** Linha de resumo do backup para o diálogo de confirmação. */
private fun formatBackupInfo(info: BackupManager.BackupInfo): String {
    val date = if (info.createdAt > 0L) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(Date(info.createdAt))
    } else {
        "?"
    }
    val kind = if (info.kind == BackupManager.BackupKind.FULL) "FULL" else "SETTINGS"
    return "$kind · $date · ${info.entries} arquivos"
}
