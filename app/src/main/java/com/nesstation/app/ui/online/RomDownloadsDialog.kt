package com.nesstation.app.ui.online

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.R

/**
 * ★ v6: ROM 下载列表 —— 浏览器内下载的 ROM 的进度 / 平台 / 导入结果。
 * 由 WebGameScreen 工具栏的下载按钮打开；数据源为 RomDownloadManager.downloads。
 */
@Composable
fun RomDownloadsDialog(
    items: List<RomDownloadItem>,
    onDismiss: () -> Unit,
    onClearFinished: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.v6_rom_downloads),
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (items.isEmpty()) {
                    Text(
                        stringResource(R.string.v6_rom_no_downloads),
                        color = Color(0xFF4A5568),
                        fontSize = 13.sp
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                        items(items, key = { it.downloadId }) { item ->
                            RomDownloadRow(item)
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onClearFinished) {
                Text(stringResource(R.string.v6_rom_clear_finished))
            }
        }
    )
}

@Composable
private fun RomDownloadRow(item: RomDownloadItem) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = item.fileName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF1E2A3A),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = item.platform?.displayName ?: "ZIP",
                fontSize = 11.sp,
                color = Color(0xFF8A7BFF)
            )
        }
        val statusText = when (item.status) {
            RomDownloadStatus.DOWNLOADING ->
                stringResource(R.string.v6_rom_status_downloading, item.progress)
            RomDownloadStatus.QUEUED ->
                stringResource(R.string.v6_rom_status_queued)
            RomDownloadStatus.COMPLETED ->
                stringResource(R.string.v6_rom_status_imported)
            RomDownloadStatus.FAILED ->
                stringResource(R.string.v6_rom_status_failed)
        }
        Text(text = statusText, fontSize = 12.sp, color = Color(0xFF4A5568))
        if (item.status == RomDownloadStatus.DOWNLOADING ||
            item.status == RomDownloadStatus.QUEUED
        ) {
            LinearProgressIndicator(
                progress = { item.progress / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
        if (item.importedTitles.isNotEmpty()) {
            Text(
                text = item.importedTitles.joinToString(", "),
                fontSize = 11.sp,
                color = Color(0xFF27AE60)
            )
        }
        item.error?.let { err ->
            Text(text = err, fontSize = 11.sp, color = Color(0xFFE74C3C))
        }
    }
}
