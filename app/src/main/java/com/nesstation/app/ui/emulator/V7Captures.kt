package com.nesstation.app.ui.emulator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.DisplayMetrics
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.nesstation.app.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ===========================================================================
// ★ v7 — Gravação de gameplay + galeria de capturas.
//
//   Vídeo: MediaProjection + MediaRecorder (grava a TELA INTEIRA, por isso
//   funciona em TODOS os núcleos — inclusive os de desenho direto, como
//   Cemu/Eden/Citra, nos quais engine.captureFrame() devolve null e o
//   print não funciona). No Android 14 (targetSdk 34) a projeção exige um
//   foreground service do tipo mediaProjection — ver
//   [GameplayRecordingService] (o serviço só segura a notificação; a
//   gravação em si vive no [GameplayRecorder]).
//   Sem áudio: só vídeo, para não pedir RECORD_AUDIO nem gravar o
//   microfone sem querer.
//   Foto (print): reaproveita o engine.captureFrame() que o menu ⋮ já
//   tinha (onScreenshot) — nada duplicado; a galeria só lista os arquivos
//   que esse fluxo já salva em Pictures/screenshots.
//   Galeria: lista vídeos (Movies/recordings) e fotos, com miniatura,
//   abrir, compartilhar (FileProvider + ACTION_SEND) e excluir.
// ===========================================================================

/** Um item da galeria: vídeo .mp4 ou foto .png/.jpg. */
data class V7CaptureItem(
    val file: File,
    val isVideo: Boolean,
    val modifiedAt: Long
)

/** Pastas e listagem dos arquivos gravados. */
object CapturesStore {
    fun screenshotsDir(ctx: Context): File {
        val dir = File(
            ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: ctx.filesDir,
            "screenshots"
        )
        dir.mkdirs()
        return dir
    }

    fun recordingsDir(ctx: Context): File {
        val dir = File(
            ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir,
            "recordings"
        )
        dir.mkdirs()
        return dir
    }

    /** Novo arquivo de vídeo (nome com jogo + data/hora). */
    fun newVideoFile(ctx: Context, gameTitle: String): File {
        val safe = gameTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        return File(recordingsDir(ctx), "${safe}_${ts}.mp4")
    }

    fun list(ctx: Context): List<V7CaptureItem> {
        val out = ArrayList<V7CaptureItem>()
        for (dir in listOf(recordingsDir(ctx), screenshotsDir(ctx))) {
            val files = try { dir.listFiles() } catch (_: Exception) { null } ?: continue
            for (f in files) {
                if (!f.isFile) continue
                val name = f.name.lowercase(Locale.ROOT)
                when {
                    name.endsWith(".mp4") -> out.add(V7CaptureItem(f, true, f.lastModified()))
                    name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") ->
                        out.add(V7CaptureItem(f, false, f.lastModified()))
                }
            }
        }
        return out.sortedByDescending { it.modifiedAt }
    }

    /** Uri compartilhável do arquivo (FileProvider ${applicationId}.fileprovider). */
    fun shareUri(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
}

/**
 * Gravador de gameplay via MediaProjection + MediaRecorder.
 * Uso: start(resultCode, data, file) → stop() devolve o arquivo.
 * O [MediaProjection] é criado aqui; o foreground service
 * ([GameplayRecordingService]) deve estar rodando ANTES do start
 * (Android 14 exige, senão getMediaProjection lança SecurityException).
 */
class GameplayRecorder(private val context: Context) {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var started = false

    val isRecording: Boolean get() = started

    @Suppress("DEPRECATION")
    fun start(resultCode: Int, data: Intent, file: File): Boolean {
        if (started) return false
        try {
            val metrics: DisplayMetrics = context.resources.displayMetrics
            val rawW: Int = metrics.widthPixels
            val rawH: Int = metrics.heightPixels
            // Limita a 720p para o arquivo não ficar gigante.
            val scale = minOf(1f, 1280f / maxOf(rawW, rawH).toFloat())
            val width = ((rawW * scale).toInt() / 2 * 2).coerceAtLeast(320)
            val height = ((rawH * scale).toInt() / 2 * 2).coerceAtLeast(240)
            val dpi = metrics.densityDpi

            val manager =
                context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, data)
            val recorder = MediaRecorder()
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(file.absolutePath)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoSize(width, height)
            recorder.setVideoFrameRate(30)
            recorder.setVideoEncodingBitRate(8_000_000)
            recorder.prepare()

            val display = projection.createVirtualDisplay(
                "NesStationRecording",
                width, height, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface, null, null
            )
            recorder.start()
            mediaProjection = projection
            virtualDisplay = display
            mediaRecorder = recorder
            outputFile = file
            started = true
            return true
        } catch (e: Exception) {
            releaseQuietly()
            return false
        }
    }

    /** Para a gravação e devolve o arquivo final (ou null se falhou). */
    fun stop(): File? {
        if (!started) return null
        val file = outputFile
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        releaseQuietly()
        started = false
        return if (file != null && file.exists() && file.length() > 0) file else null
    }

    private fun releaseQuietly() {
        try { mediaRecorder?.reset() } catch (_: Exception) {}
        try { mediaRecorder?.release() } catch (_: Exception) {}
        mediaRecorder = null
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { mediaProjection?.stop() } catch (_: Exception) {}
        mediaProjection = null
        outputFile = null
    }
}

/**
 * Foreground service mínimo para a gravação de tela no Android 14+.
 * Só existe para satisfazer a exigência do MediaProjection (tipo
 * mediaProjection); não grava nada sozinho. A notificação é persistente
 * enquanto grava e some ao parar.
 */
class GameplayRecordingService : Service() {
    companion object {
        const val ACTION_START = "com.nesstation.app.RECORD_START"
        const val ACTION_STOP = "com.nesstation.app.RECORD_STOP"
        private const val NOTIF_ID = 4401
        private const val CHANNEL_ID = "gameplay_recording"

        fun start(ctx: Context) {
            val intent = Intent(ctx, GameplayRecordingService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(ctx, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            val intent = Intent(ctx, GameplayRecordingService::class.java).setAction(ACTION_STOP)
            try {
                ctx.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.v7_cap_notification_title),
                        NotificationManager.IMPORTANCE_LOW
                    )
                    manager.createNotificationChannel(channel)
                }
                val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Notification.Builder(this, CHANNEL_ID)
                        .setContentTitle(getString(R.string.v7_cap_notification_title))
                        .setContentText(getString(R.string.v7_cap_notification_text))
                        .setSmallIcon(android.R.drawable.ic_media_play)
                        .setOngoing(true)
                        .build()
                } else {
                    @Suppress("DEPRECATION")
                    Notification.Builder(this)
                        .setContentTitle(getString(R.string.v7_cap_notification_title))
                        .setContentText(getString(R.string.v7_cap_notification_text))
                        .setSmallIcon(android.R.drawable.ic_media_play)
                        .setOngoing(true)
                        .build()
                }
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        startForeground(
                            NOTIF_ID, notification,
                            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        startForeground(NOTIF_ID, notification)
                    }
                } catch (_: Exception) {
                }
            }
            ACTION_STOP -> {
                try { stopForeground(true) } catch (_: Exception) {}
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
}

// ---------------------------------------------------------------------------
// Galeria (diálogo): vídeos + fotos, miniatura, abrir, compartilhar, excluir.
// ---------------------------------------------------------------------------

@Composable
fun V7CapturesGalleryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(CapturesStore.list(context)) }
    var showVideos by remember { mutableStateOf(true) }
    var viewing by remember { mutableStateOf<V7CaptureItem?>(null) }
    var confirmDelete by remember { mutableStateOf<V7CaptureItem?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val filtered = remember(items, showVideos) { items.filter { it.isVideo == showVideos } }

    fun share(item: V7CaptureItem) {
        try {
            val uri = CapturesStore.shareUri(context, item.file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (item.isVideo) "video/mp4" else "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(
                    intent, context.getString(R.string.v7_cap_share)
                ).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: Exception) {
            info = context.getString(R.string.v7_cap_open_failed) + ": " + (e.message ?: "")
        }
    }

    fun open(item: V7CaptureItem) {
        if (item.isVideo) {
            try {
                val uri = CapturesStore.shareUri(context, item.file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                info = context.getString(R.string.v7_cap_open_failed) + ": " + (e.message ?: "")
            }
        } else {
            viewing = item
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(context.getString(R.string.v7_game_close))
            }
        },
        title = { Text(context.getString(R.string.v7_cap_gallery)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = { showVideos = true }) {
                        Text(
                            context.getString(R.string.v7_cap_videos),
                            color = if (showVideos) Color(0xFFFFD66B) else Color.White
                        )
                    }
                    TextButton(onClick = { showVideos = false }) {
                        Text(
                            context.getString(R.string.v7_cap_photos),
                            color = if (!showVideos) Color(0xFFFFD66B) else Color.White
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    Text(
                        context.getString(R.string.v7_cap_empty),
                        fontSize = 13.sp, color = Color(0xFF8FA0B5),
                        modifier = Modifier.padding(top = 12.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(420.dp)
                    ) {
                        items(filtered, key = { it.file.absolutePath }) { item ->
                            CaptureThumbCard(
                                item = item,
                                onOpen = { open(item) },
                                onShare = { share(item) },
                                onDelete = { confirmDelete = item }
                            )
                        }
                    }
                }
                info?.let {
                    Text(it, fontSize = 12.sp, color = Color(0xFF7ED957), modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    )

    // Visualização da foto em tamanho maior.
    val viewItem = viewing
    if (viewItem != null) {
        AlertDialog(
            onDismissRequest = { viewing = null },
            confirmButton = {
                Row {
                    TextButton(onClick = { share(viewItem); viewing = null }) {
                        Text(context.getString(R.string.v7_cap_share))
                    }
                    TextButton(onClick = { viewing = null }) {
                        Text(context.getString(R.string.v7_game_close))
                    }
                }
            },
            title = { Text(viewItem.file.name, fontSize = 13.sp) },
            text = {
                val bitmap = remember(viewItem) {
                    try {
                        BitmapFactory.decodeFile(viewItem.file.absolutePath)
                    } catch (_: Exception) {
                        null
                    }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(320.dp)
                    )
                } else {
                    Text(context.getString(R.string.v7_cap_open_failed), fontSize = 13.sp)
                }
            }
        )
    }

    // Confirmação de exclusão.
    val delItem = confirmDelete
    if (delItem != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        if (delItem.file.delete()) {
                            items = CapturesStore.list(context)
                            info = context.getString(R.string.v7_cap_deleted)
                        }
                    } catch (_: Exception) {
                    }
                    confirmDelete = null
                }) { Text(context.getString(R.string.v7_cap_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(context.getString(R.string.v7_game_close))
                }
            },
            title = { Text(context.getString(R.string.v7_cap_delete_confirm, delItem.file.name)) },
            text = {}
        )
    }
}

@Composable
private fun CaptureThumbCard(
    item: V7CaptureItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val thumb = remember(item) { captureThumbnail(item) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1E2A3A), RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .background(Color.Black, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (item.isVideo) {
                Icon(
                    Icons.Rounded.PlayArrow, null, tint = Color.White,
                    modifier = Modifier.size(32.dp)
                        .background(Color(0x88000000), androidx.compose.foundation.shape.CircleShape)
                        .padding(4.dp)
                )
            }
            Icon(
                if (item.isVideo) Icons.Rounded.Movie else Icons.Rounded.PhotoLibrary,
                null, tint = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(18.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            item.file.name, fontSize = 11.sp, color = Color.White, maxLines = 1
        )
        Text(
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(item.modifiedAt)),
            fontSize = 10.sp, color = Color(0xFF8FA0B5)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Share, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Delete, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Miniatura: frame do vídeo (MediaMetadataRetriever) ou foto reduzida. */
private fun captureThumbnail(item: V7CaptureItem): Bitmap? {
    return try {
        if (item.isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(item.file.absolutePath)
                retriever.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        } else {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeFile(item.file.absolutePath, opts)
        }
    } catch (_: Exception) {
        null
    }
}
