package com.nesstation.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R
import com.nesstation.app.core.storage.TurnipDriverSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ★★ v7: busca de drivers Turnip no GitHub ★★
 *
 * O usuário digita o modelo do celular (a GPU detectada do aparelho é o
 * padrão) e o app pesquisa nas releases dos repositórios conhecidos de
 * drivers Turnip o pacote compatível, mostrando o link de download.
 *
 * NADA é baixado automaticamente: cada resultado tem "Abrir download"
 * (abre o link no navegador) e "Baixar e importar" (baixa o zip e já
 * instala no Eden — só quando o usuário toca). Depois de importar, o
 * driver passa a valer ao reiniciar o jogo (adrenotools carrega o .so
 * na criação da instância Vulkan de cada partida; se o .so falhar, o
 * núcleo volta sozinho ao driver do sistema — ver EdenDriverSection).
 *
 * Fontes: releases no GitHub de K11MCH1/AdrenoToolsDrivers,
 * StevenMXZ/Adreno-Tools-Drivers, Weab-chan/freedreno_turnip-CI,
 * MrPurple/purple-turnip e bmdhacks/armsx2-turnip (ver
 * [TurnipDriverSearch.KNOWN_REPOS]). Busca via API pública do GitHub,
 * sem login (limite de 60 requisições/hora).
 */
@Composable
fun TurnipDriverSearchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val device = remember {
        TurnipDriverSearch.detectDeviceGpu(context)
    }
    var query by remember { mutableStateOf(device.model) }
    var searching by remember { mutableStateOf(false) }
    var results by remember {
        mutableStateOf<List<TurnipDriverSearch.TurnipDriverResult>>(emptyList())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var searchedOnce by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    fun runSearch() {
        val q = query.trim()
        val effectiveDevice = TurnipDriverSearch.resolveQueryDevice(q, device)
        val terms = TurnipDriverSearch.driverTerms(q).joinToString(" ")
        searching = true
        error = null
        scope.launch {
            val outcome = TurnipDriverSearch.searchReleases(terms, effectiveDevice)
            searching = false
            searchedOnce = true
            results = outcome.items
            error = outcome.error
        }
    }

    // Primeira busca automática: lançamentos recentes compatíveis com a
    // GPU detectada (a consulta inicial não filtra por texto).
    LaunchedEffect(Unit) { runSearch() }

    fun openDownload(url: String) {
        if (url.isBlank()) return
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.v7_turnip_download_fail),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun downloadAndImport(result: TurnipDriverSearch.TurnipDriverResult) {
        if (downloading != null) return
        downloading = result.assetName
        importStatus = null
        scope.launch {
            val file = TurnipDriverSearch.downloadDriver(
                context, result.downloadUrl, result.assetName
            ) { pct ->
                // Progresso simples via texto de status (sem recomposição
                // a cada pacote: só atualiza a cada 10%).
                if (pct % 10 == 0) {
                    importStatus = context.getString(
                        R.string.v7_turnip_downloading, result.assetName
                    )
                }
            }
            if (file == null) {
                downloading = null
                Toast.makeText(
                    context,
                    context.getString(R.string.v7_turnip_download_fail),
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val install = withContext(Dispatchers.IO) {
                try {
                    if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) {
                        return@withContext "no_eden"
                    }
                    val engine = com.nesstation.app.core.engine.EdenEngine.get()
                    try { engine.coreInitOnce() } catch (_: Throwable) {}
                    val res = org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(
                        context, context.applicationInfo.nativeLibraryDir,
                        Uri.fromFile(file)
                    )
                    when (res) {
                        org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.INSTALLED -> "ok"
                        org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.MIN_API -> "min_api"
                        else -> "invalid"
                    }
                } catch (_: Throwable) {
                    "invalid"
                }
            }
            downloading = null
            val active = try {
                org.yuzu.yuzu_emu.utils.GpuDriverHelper.installedCustomDriverData.name
            } catch (_: Throwable) { null }
            when (install) {
                "ok" -> {
                    importStatus = context.getString(
                        R.string.v7_turnip_import_ok, active ?: result.assetName
                    )
                    Toast.makeText(context, importStatus, Toast.LENGTH_LONG).show()
                }
                "min_api" -> Toast.makeText(
                    context,
                    context.getString(R.string.v7_turnip_import_minapi),
                    Toast.LENGTH_LONG
                ).show()
                "no_eden" -> Toast.makeText(
                    context,
                    context.getString(R.string.v7_turnip_no_eden),
                    Toast.LENGTH_LONG
                ).show()
                else -> Toast.makeText(
                    context,
                    context.getString(R.string.v7_turnip_import_fail),
                    Toast.LENGTH_LONG
                ).show()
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
                context.getString(R.string.v7_turnip_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // --- Aparelho detectado ---
            item {
                SettingsSection(context.getString(R.string.v7_turnip_device_title)) {
                    Text(
                        context.getString(R.string.v7_turnip_device_model, device.model),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (device.gpuModel.isNotBlank()) {
                        Text(
                            context.getString(R.string.v7_turnip_device_gpu, device.gpuModel),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        device.supportNote,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                    )
                }
            }

            // --- Busca ---
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(context.getString(R.string.v7_turnip_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = { runSearch() },
                    enabled = !searching,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(context.getString(R.string.v7_turnip_search_button))
                }
            }

            if (searching) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text(
                            context.getString(R.string.v7_turnip_searching),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            if (error != null && !searching) {
                item {
                    Text(
                        when (error) {
                            "rate_limit" -> context.getString(R.string.v7_turnip_error_rate)
                            "empty" -> context.getString(R.string.v7_turnip_no_results)
                            else -> context.getString(R.string.v7_turnip_error_network)
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (searchedOnce && !searching && error == null && results.isEmpty()) {
                item {
                    Text(
                        context.getString(R.string.v7_turnip_no_results),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            if (importStatus != null) {
                item {
                    Text(
                        importStatus ?: "",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            // --- Resultados ---
            items(results, key = { it.repo + "/" + it.tag + "/" + it.assetName }) { result ->
                val badgeColor = when (result.compatible) {
                    true -> androidx.compose.ui.graphics.Color(0xFF27AE60)
                    false -> androidx.compose.ui.graphics.Color(0xFFB00020)
                    null -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                }
                val badge = when (result.compatible) {
                    true -> context.getString(R.string.v7_turnip_compatible)
                    false -> context.getString(R.string.v7_turnip_incompatible)
                    null -> context.getString(R.string.v7_turnip_check)
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            result.releaseName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            result.repo + " · " +
                                if (result.kind == TurnipDriverSearch.DriverKind.TURNIP) {
                                    context.getString(R.string.v7_turnip_kind_turnip)
                                } else {
                                    context.getString(R.string.v7_turnip_kind_qualcomm)
                                },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                        )
                        Text(
                            result.assetName,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (result.sizeBytes > 0) {
                            Text(
                                context.getString(
                                    R.string.v7_turnip_size,
                                    formatSize(result.sizeBytes)
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f)
                            )
                        }
                        Text(
                            "$badge — ${result.compatNote}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                        Spacer(Modifier.size(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { openDownload(result.downloadUrl) }) {
                                Text(context.getString(R.string.v7_turnip_open_download))
                            }
                            Button(
                                onClick = { downloadAndImport(result) },
                                enabled = downloading == null
                            ) {
                                Text(
                                    if (downloading == result.assetName) {
                                        context.getString(R.string.v7_turnip_downloading_short)
                                    } else {
                                        context.getString(R.string.v7_turnip_download_import)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // --- Fontes ---
            item {
                Text(
                    context.getString(R.string.v7_turnip_sources),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    modifier = Modifier.padding(bottom = 24.dp)
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> "%d KB".format(bytes / 1024)
        else -> "$bytes B"
    }
}
