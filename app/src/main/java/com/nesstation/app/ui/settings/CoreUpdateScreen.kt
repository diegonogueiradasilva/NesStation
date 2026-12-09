package com.nesstation.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tela de atualização de núcleos (v6).
 *
 * O que ela faz:
 *  - Lista os 7 núcleos libretro atualizáveis por download (buildbot do
 *    libretro, HTTPS): procurar atualização, baixar/instalar e restaurar o
 *    original embutido no APK.
 *  - Lista os núcleos estáticos (só mudam com uma nova compilação do app).
 *  - Permite cadastrar núcleos .so personalizados (file picker SAF) — eles
 *    ficam guardados e listados; o uso deles pelo motor ainda depende de um
 *    patch futuro do motor (ver CoreUpdateManager).
 *
 * Depois de atualizar ou restaurar, é preciso fechar e reabrir o app: o .so
 * já carregado fica na memória até o processo morrer.
 */
@Composable
fun CoreUpdateScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var refreshTick by remember { mutableStateOf(0) }
    var busyCoreId by remember { mutableStateOf<String?>(null) }
    var busyAll by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var checkDates by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var confirmRestore by remember { mutableStateOf<CoreUpdateEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var customName by remember { mutableStateOf("") }
    var customPlatform by remember { mutableStateOf("") }
    var confirmRemoveCustom by remember { mutableStateOf<CoreUpdateManager.CustomCoreInfo?>(null) }

    // File picker (SAF) para "Adicionar núcleo": escolhe o .so, depois abre
    // o diálogo de nome + plataforma.
    val pickCoreFile = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingUri = uri
            customName = ""
            customPlatform = ""
            showAddDialog = true
        }
    }

    // Recarrega a cada refreshTick (após instalar/restaurar/cadastrar).
    val tick = refreshTick
    val updatableCores = CoreRegistry.UPDATABLE_CORES
    val staticCores = CoreRegistry.STATIC_CORES
    val customCores = remember(tick) { CoreUpdateManager.listCustomCores(context) }

    fun installedInfo(core: CoreUpdateEntry): CoreUpdateManager.InstalledCoreInfo? =
        CoreUpdateManager.installedOverride(context, core.id)

    fun runCheck(core: CoreUpdateEntry) {
        scope.launch {
            busyCoreId = core.id
            statusMessage = context.getString(R.string.v6_core_update_checking)
            val result = CoreUpdateManager.checkBuildbotDate(core)
            busyCoreId = null
            when (result) {
                is CoreUpdateManager.CheckResult.Available -> {
                    checkDates = checkDates + (core.id to result.buildbotDateMillis)
                    val installed = installedInfo(core)
                    val alreadyNew = installed != null &&
                        installed.installedAtMillis >= result.buildbotDateMillis
                    statusMessage = if (alreadyNew) {
                        context.getString(R.string.v6_core_update_uptodate)
                    } else {
                        context.getString(R.string.v6_core_update_available) +
                            ": nightly " + CoreUpdateManager.formatDate(result.buildbotDateMillis)
                    }
                }
                is CoreUpdateManager.CheckResult.Unreachable -> {
                    statusMessage = context.getString(R.string.v6_core_update_no_network)
                }
            }
        }
    }

    fun runDownload(core: CoreUpdateEntry) {
        scope.launch {
            busyCoreId = core.id
            downloadProgress = 0
            statusMessage = context.getString(R.string.v6_core_update_downloading) +
                " " + core.displayName + "..."
            val result = CoreUpdateManager.downloadAndInstall(context, core) { progress ->
                downloadProgress = progress
            }
            busyCoreId = null
            when (result) {
                is CoreUpdateManager.InstallResult.Success -> {
                    statusMessage = context.getString(R.string.v6_core_update_success) +
                        " (" + core.displayName + " — " + result.versionLabel + ")"
                    refreshTick++
                }
                is CoreUpdateManager.InstallResult.Failure -> {
                    statusMessage = if (result.reason == "invalid_so") {
                        context.getString(R.string.v6_core_update_invalid_so)
                    } else {
                        context.getString(R.string.v6_core_update_failed) +
                            " (" + result.reason + ")"
                    }
                }
            }
        }
    }

    fun runUpdateAll() {
        scope.launch {
            busyAll = true
            var okCount = 0
            var failCount = 0
            for (core in updatableCores) {
                statusMessage = context.getString(R.string.v6_core_update_downloading) +
                    " " + core.displayName + "..."
                val result = CoreUpdateManager.downloadAndInstall(context, core) { progress ->
                    downloadProgress = progress
                }
                when (result) {
                    is CoreUpdateManager.InstallResult.Success -> okCount++
                    is CoreUpdateManager.InstallResult.Failure -> failCount++
                }
            }
            busyAll = false
            refreshTick++
            statusMessage = context.getString(R.string.v6_core_update_success) +
                " — " + okCount + " " +
                context.getString(R.string.v6_core_update_ok_count) +
                ", " + failCount + " " +
                context.getString(R.string.v6_core_update_fail_count) + ". " +
                context.getString(R.string.v6_core_update_restart_note)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = context.getString(R.string.v6_core_update_back)
                )
            }
            Text(
                text = context.getString(R.string.v6_core_update_title),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = context.getString(R.string.v6_core_update_restart_note),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Button(
                    onClick = { runUpdateAll() },
                    enabled = !busyAll && busyCoreId == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = context.getString(R.string.v6_core_update_update_all))
                }
                if (busyAll) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(text = downloadProgress.toString() + "%")
                    }
                }
            }

            statusMessage?.let { message ->
                item {
                    Text(
                        text = message,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            item {
                Text(
                    text = context.getString(R.string.v6_core_update_updatable_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = context.getString(R.string.v6_core_update_source_buildbot),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            items(updatableCores) { core ->
                val installed = installedInfo(core)
                val checkedDate = checkDates[core.id]
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = core.displayName + " — " + core.platformLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = context.getString(R.string.v6_core_update_bundled) +
                            ": " + core.bundledVersion,
                        fontSize = 13.sp
                    )
                    if (installed != null) {
                        Text(
                            text = context.getString(R.string.v6_core_update_installed) +
                                ": " + installed.versionLabel + " (" +
                                CoreUpdateManager.formatDate(installed.installedAtMillis) + ")",
                            fontSize = 13.sp
                        )
                    } else {
                        Text(
                            text = context.getString(R.string.v6_core_update_original),
                            fontSize = 13.sp
                        )
                    }
                    if (checkedDate != null) {
                        Text(
                            text = context.getString(R.string.v6_core_update_available) +
                                ": nightly " + CoreUpdateManager.formatDate(checkedDate),
                            fontSize = 13.sp
                        )
                    }
                    if (busyCoreId == core.id) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(text = downloadProgress.toString() + "%")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { runCheck(core) },
                            enabled = busyCoreId == null && !busyAll
                        ) {
                            Text(text = context.getString(R.string.v6_core_update_check))
                        }
                        Button(
                            onClick = { runDownload(core) },
                            enabled = busyCoreId == null && !busyAll
                        ) {
                            Text(text = context.getString(R.string.v6_core_update_download))
                        }
                        if (installed != null) {
                            OutlinedButton(
                                onClick = { confirmRestore = core },
                                enabled = busyCoreId == null && !busyAll
                            ) {
                                Text(text = context.getString(R.string.v6_core_update_restore))
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = context.getString(R.string.v6_core_update_static_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = context.getString(R.string.v6_core_update_static_note),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            items(staticCores) { core ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = core.displayName + " — " + core.platformLabel,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = context.getString(R.string.v6_core_update_bundled) +
                            ": " + core.bundledVersion,
                        fontSize = 13.sp
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = context.getString(R.string.v6_core_update_custom_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = context.getString(R.string.v6_core_update_custom_note),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { pickCoreFile.launch("*/*") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = context.getString(R.string.v6_core_update_add))
                }
            }

            items(customCores) { custom ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = custom.name + " — " + custom.platform,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = context.getString(R.string.v6_core_update_installed) +
                            ": " + CoreUpdateManager.formatDate(custom.installedAtMillis),
                        fontSize = 13.sp
                    )
                    OutlinedButton(
                        onClick = { confirmRemoveCustom = custom },
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(text = context.getString(R.string.v6_core_update_remove))
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    // Confirmar restauração do original.
    confirmRestore?.let { core ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text(text = context.getString(R.string.v6_core_update_confirm_title)) },
            text = { Text(text = context.getString(R.string.v6_core_update_confirm_restore)) },
            confirmButton = {
                TextButton(onClick = {
                    val restored = CoreUpdateManager.restoreOriginal(context, core.id)
                    statusMessage = if (restored) {
                        context.getString(R.string.v6_core_update_restored)
                    } else {
                        context.getString(R.string.v6_core_update_failed)
                    }
                    confirmRestore = null
                    refreshTick++
                }) {
                    Text(text = context.getString(R.string.v6_core_update_restore))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = null }) {
                    Text(text = context.getString(R.string.v6_core_update_cancel))
                }
            }
        )
    }

    // Cadastro do núcleo personalizado (nome + plataforma).
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(text = context.getString(R.string.v6_core_update_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text(text = context.getString(R.string.v6_core_update_custom_name)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = customPlatform,
                        onValueChange = { customPlatform = it },
                        label = { Text(text = context.getString(R.string.v6_core_update_custom_platform)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = pendingUri
                        showAddDialog = false
                        if (uri != null) {
                            scope.launch {
                                val id = withContext(Dispatchers.IO) {
                                    CoreUpdateManager.registerCustomCore(
                                        context, customName, customPlatform, uri
                                    )
                                }
                                statusMessage = if (id != null) {
                                    context.getString(R.string.v6_core_update_custom_saved)
                                } else {
                                    context.getString(R.string.v6_core_update_invalid_so)
                                }
                                refreshTick++
                            }
                        }
                    },
                    enabled = customName.isNotBlank() && customPlatform.isNotBlank()
                ) {
                    Text(text = context.getString(R.string.v6_core_update_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(text = context.getString(R.string.v6_core_update_cancel))
                }
            }
        )
    }

    // Confirmar remoção de núcleo personalizado.
    confirmRemoveCustom?.let { custom ->
        AlertDialog(
            onDismissRequest = { confirmRemoveCustom = null },
            title = { Text(text = context.getString(R.string.v6_core_update_confirm_title)) },
            text = { Text(text = custom.name) },
            confirmButton = {
                TextButton(onClick = {
                    CoreUpdateManager.removeCustomCore(context, custom.id)
                    statusMessage = context.getString(R.string.v6_core_update_custom_removed)
                    confirmRemoveCustom = null
                    refreshTick++
                }) {
                    Text(text = context.getString(R.string.v6_core_update_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveCustom = null }) {
                    Text(text = context.getString(R.string.v6_core_update_cancel))
                }
            }
        )
    }
}
