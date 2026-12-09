package com.nesstation.app.ui.online

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import com.nesstation.app.R
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.PlatformDetector
import com.nesstation.app.core.storage.RomStore
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ★ v6: 下载浏览器内的 ROM 并直接导入游戏库。
 *
 * 流程：
 *  1. WebGameScreen 在每个 GameWebView 创建后调用 [attachTo] —— 覆盖
 *     GameWebView 自带的 DownloadListener（RomDownloadManager 不在
 *     GameWebView.kt 里，改那个文件不在本轮 scope 内）；
 *  2. 链接文件名是已知 ROM 扩展名（.nes/.smc/.gba/.gb/.nds/.iso/.zip
 *     等，见 [isRomFileName]）→ 走系统 DownloadManager 下载到公共
 *     Downloads/（与 GameWebView 原有行为一致，已验证可用），再按扩展
 *     名映射的平台搬到应用 ROM 目录 `<externalFilesDir>/roms/<PLATFORM>/`
 *     （游戏库自动扫描覆盖该目录），最后经 RomStore 入库；
 *  3. .zip 下载后解包（java.util.zip），只导入其中可识别的 ROM，街机
 *     zip（含 p1/sp1/c1 等特征或已知驱动名）整体按 ARCADE 入库；
 *  4. 其余文件（apk/图片/文档等）走 [downloadGeneric]，与 GameWebView
 *     原有通用下载行为一致（Downloads/ + Cookie/Referer 转发 + blob:/
 *     data: 兜底），不拦截、不破坏；
 *  5. 下载进度、导入结果通过 [downloads] 暴露，WebGameScreen 的
 *     “Downloads”对话框展示；导入完成/失败经 [onImportFinished] 回调
 *     弹 Toast（“ROM baixada e importada: <nome>”/ 失败原因）。
 *
 * 注意：blob:/data: 形式的 ROM 链接只有带 ROM 文件名时才能识别为 ROM
 * （走 RomDownloadBridge 桥接落盘再导入）；无文件名的 blob: 下载仍按
 * 旧行为经 NativeDownload 落到 Downloads/，用户可再手动导入。
 */
enum class RomDownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class RomDownloadItem(
    val downloadId: Long,
    val fileName: String,
    val platform: GamePlatform?,
    val status: RomDownloadStatus,
    val progress: Int,
    val importedTitles: List<String> = emptyList(),
    val error: String? = null
)

class RomDownloadManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _downloads = MutableStateFlow<List<RomDownloadItem>>(emptyList())
    val downloads: StateFlow<List<RomDownloadItem>> = _downloads

    /** 导入完成/失败时回调（主线程调用，内容已是可直接展示的文案）。 */
    var onImportFinished: ((String) -> Unit)? = null

    // ============================ 对外入口 ============================

    /**
     * 给一个 WebView 接上 ROM 下载拦截：注入 [JS_BRIDGE_NAME] 桥（blob:
     * ROM 落盘用）并覆盖 DownloadListener。ROM 链接走 [startDownload]，
     * 其余链接走与 GameWebView 一致的通用下载 [downloadGeneric]。
     */
    fun attachTo(webView: WebView) {
        try {
            webView.addJavascriptInterface(createJsBridge(), JS_BRIDGE_NAME)
        } catch (_: Exception) {
        }
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val fileName = parseFileName(contentDisposition, url)
                val scheme = try {
                    Uri.parse(url).scheme?.lowercase()
                } catch (_: Exception) {
                    null
                }
                when {
                    // blob: 链接 DownloadManager 不支持 —— 经页面 JS fetch 回
                    // 传桥接落盘再导入（文件名须带 ROM 扩展名才能识别）。
                    scheme == "blob" && isRomFileName(fileName) -> {
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.v6_rom_getting_content),
                            Toast.LENGTH_SHORT
                        ).show()
                        webView.evaluateJavascript(
                            blobFetchScript(
                                url, fileName,
                                "window.RomDownloadBridge.saveBase64Rom",
                                "window.RomDownloadBridge.failRom"
                            ),
                            null
                        )
                    }
                    // data: 链接 DownloadManager 也不支持 —— 直接解码再导入。
                    scheme == "data" && isRomFileName(fileName) -> {
                        importDataUrl(url, fileName)
                    }
                    isRomFileName(fileName) -> {
                        startDownload(url, userAgent, webView.url, fileName, mimeType)
                    }
                    else -> {
                        downloadGeneric(appContext, url, userAgent, contentDisposition, mimeType, webView)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "download listener failed", e)
                postToast(appContext.getString(R.string.v6_rom_download_failed, e.message ?: ""))
            }
        }
    }

    /**
     * 用系统 DownloadManager 下载一个 ROM 链接，完成后搬到对应平台的
     * ROM 目录并导入游戏库。扩展名未知时直接拒绝（不落到错误的文件夹）。
     */
    fun startDownload(
        url: String,
        userAgent: String?,
        referer: String?,
        fileName: String,
        mimeType: String?
    ) {
        val cleanName = sanitizeFileName(fileName)
        if (!isRomFileName(cleanName)) {
            postToast(appContext.getString(R.string.v6_rom_unsupported_file, cleanName))
            return
        }
        val platform = platformForFileName(cleanName)
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                if (!mimeType.isNullOrBlank()) {
                    try {
                        setMimeType(mimeType)
                    } catch (_: Exception) {
                    }
                }
                if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                // 会话 Cookie 转发 —— 登录后才能下载的文件此前 403
                try {
                    CookieManager.getInstance().getCookie(url)?.let {
                        addRequestHeader("Cookie", it)
                    }
                } catch (_: Exception) {
                }
                // Referer 转发 —— 防盗链站点此前直接拒绝
                if (!referer.isNullOrBlank()) addRequestHeader("Referer", referer)
                setTitle(cleanName)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                try {
                    allowScanningByMediaScanner()
                } catch (_: Exception) {
                }
                // 先落公共 Downloads/（GameWebView 已验证的路径），完成后再搬
                // 到 ROM 目录 —— 避免 DownloadManager 目的 URI 在部分设备上
                // 拒绝应用私有子目录导致的整单失败。
                try {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
                } catch (_: Exception) {
                    setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, cleanName)
                }
            }
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = dm.enqueue(request)
            addItem(RomDownloadItem(downloadId, cleanName, platform, RomDownloadStatus.QUEUED, 0))
            postToast(appContext.getString(R.string.v6_rom_download_started, cleanName))
            pollDownload(downloadId, cleanName, platform)
        } catch (e: Exception) {
            Log.w(TAG, "enqueue ROM download failed", e)
            postToast(appContext.getString(R.string.v6_rom_download_failed, e.message ?: ""))
        }
    }

    /** 清除已完成/失败的条目（保留进行中的）。 */
    fun clearFinished() {
        _downloads.update { list ->
            list.filter {
                it.status == RomDownloadStatus.QUEUED || it.status == RomDownloadStatus.DOWNLOADING
            }
        }
    }

    // ============================ 下载轮询 ============================

    private fun pollDownload(downloadId: Long, fileName: String, platform: GamePlatform?) {
        scope.launch {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            while (true) {
                delay(500)
                var status = DownloadManager.STATUS_PENDING
                var downloaded = 0L
                var total = -1L
                var reason = 0
                var localUri: String? = null
                try {
                    dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            status = cursor.getInt(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                            )
                            downloaded = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            )
                            total = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            )
                            reason = cursor.getInt(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                            )
                            localUri = cursor.getString(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
                            )
                        } else {
                            // 任务已被系统/用户移除
                            status = DownloadManager.STATUS_FAILED
                            reason = DownloadManager.ERROR_UNKNOWN
                        }
                    }
                } catch (_: Exception) {
                    status = DownloadManager.STATUS_FAILED
                    reason = DownloadManager.ERROR_UNKNOWN
                }
                val progress = if (total > 0L) {
                    ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                } else {
                    0
                }
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        updateItem(downloadId) {
                            it.copy(status = RomDownloadStatus.DOWNLOADING, progress = 100)
                        }
                        finishHttpDownload(downloadId, fileName, platform, localUri, total)
                        break
                    }
                    DownloadManager.STATUS_FAILED -> {
                        val msg = reasonMessage(reason)
                        updateItem(downloadId) {
                            it.copy(status = RomDownloadStatus.FAILED, error = msg)
                        }
                        postToast(appContext.getString(R.string.v6_rom_download_failed, msg))
                        break
                    }
                    else -> {
                        updateItem(downloadId) {
                            it.copy(status = RomDownloadStatus.DOWNLOADING, progress = progress)
                        }
                    }
                }
            }
        }
    }

    private fun finishHttpDownload(
        downloadId: Long,
        fileName: String,
        platform: GamePlatform?,
        localUri: String?,
        totalBytes: Long
    ) {
        val downloadedFile = resolveDownloadedFile(localUri, fileName)
        if (downloadedFile == null || !downloadedFile.exists() || downloadedFile.length() <= 0L) {
            val msg = appContext.getString(R.string.v6_rom_empty_file)
            updateItem(downloadId) { it.copy(status = RomDownloadStatus.FAILED, error = msg) }
            postToast(appContext.getString(R.string.v6_rom_download_failed, msg))
            return
        }
        // 大小校验：服务端声明的总字节数与落盘大小不一致 = 下载不完整
        if (totalBytes > 0L && downloadedFile.length() != totalBytes) {
            val msg = appContext.getString(R.string.v6_rom_empty_file)
            updateItem(downloadId) { it.copy(status = RomDownloadStatus.FAILED, error = msg) }
            postToast(appContext.getString(R.string.v6_rom_download_failed, msg))
            return
        }
        val result = importDownloadedFile(downloadedFile, fileName, platform)
        reportImportResult(downloadId, fileName, result)
    }

    private fun resolveDownloadedFile(localUri: String?, fileName: String): File? {
        if (localUri == null) return null
        return try {
            val uri = Uri.parse(localUri)
            if (uri.scheme == "content") {
                val tmp = File(appContext.cacheDir, "rom_dl_" + System.currentTimeMillis() + "_" + fileName)
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: return null
                tmp
            } else {
                val path = uri.path ?: return null
                val f = File(path)
                if (f.exists()) f else null
            }
        } catch (_: Exception) {
            null
        }
    }

    // ============================ 导入管线 ============================

    /** 单个导入结果：成功导入的条目，或失败原因文案。 */
    private data class ImportResult(val imported: List<GameEntry>, val error: String?)

    /**
     * 把已落盘的文件导入游戏库：zip 解包、7z/gz 按街机原样入库、裸 ROM
     * 按扩展名（.bin 按 MD 兜底）定平台后搬进 roms/&lt;PLATFORM&gt;/ 入库。
     */
    private fun importDownloadedFile(
        file: File,
        fileName: String,
        expectedPlatform: GamePlatform?
    ): ImportResult {
        if (!file.exists() || file.length() <= 0L) {
            return ImportResult(emptyList(), appContext.getString(R.string.v6_rom_empty_file))
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return try {
            when (ext) {
                "zip" -> importZip(file)
                "7z", "gz" -> {
                    // 7z/gz 无法用 java.util.zip 解包；按本应用约定整体视为街机
                    val dest = moveToRomsDir(file, GamePlatform.ARCADE)
                    val entry = RomStore.add(
                        appContext, fileName.substringBeforeLast('.'),
                        dest.absolutePath, GamePlatform.ARCADE
                    )
                    ImportResult(listOf(entry), null)
                }
                else -> {
                    val platform = expectedPlatform
                        ?: PlatformDetector.detectFromFile(file, hintPlatform = null)
                    val dest = moveToRomsDir(file, platform)
                    val entry = RomStore.add(
                        appContext, fileName.substringBeforeLast('.'),
                        dest.absolutePath, platform
                    )
                    ImportResult(listOf(entry), null)
                }
            }
        } catch (e: Exception) {
            ImportResult(
                emptyList(),
                e.message ?: appContext.getString(R.string.v6_rom_error_unknown)
            )
        }
    }

    /**
     * 解包 zip 并导入其中的 ROM：
     *  - 街机 zip（特征扩展 / 已知驱动名）→ 整个 zip 按 ARCADE 入库
     *    （街机 ROM 本身就是 zip，不解包）；
     *  - 其他 zip → 只解出扩展名可识别的 ROM（CD 镜像类跟随探头平台），
     *    逐个按平台入库；无可识别内容 → 失败，不导入垃圾。
     */
    private fun importZip(zipFile: File): ImportResult {
        val recognized = PlatformDetector.isZipContentRecognizable(zipFile)
            ?: run {
                try {
                    zipFile.delete()
                } catch (_: Exception) {
                }
                return ImportResult(emptyList(), appContext.getString(R.string.v6_rom_zip_no_rom))
            }
        if (recognized == GamePlatform.ARCADE) {
            val dest = moveToRomsDir(zipFile, GamePlatform.ARCADE)
            val entry = RomStore.add(
                appContext, zipFile.name.substringBeforeLast('.'),
                dest.absolutePath, GamePlatform.ARCADE
            )
            return ImportResult(listOf(entry), null)
        }
        val triples = mutableListOf<Triple<String, String, GamePlatform>>()
        try {
            ZipFile(zipFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val zipEntry = entries.nextElement()
                    if (zipEntry.isDirectory) continue
                    // 只取 basename —— 拒绝 zip 内带目录穿越的条目名
                    val entryName = zipEntry.name.substringAfterLast('/').substringAfterLast('\\')
                    if (entryName.isBlank()) continue
                    val entryExt = entryName.substringAfterLast('.', "").lowercase()
                    val platform = GamePlatform.fromExtension(entryExt)
                        ?: if (entryExt in PlatformDetector.CD_IMAGE_EXTENSIONS) recognized else null
                        ?: continue
                    val dest = uniqueFile(romsDirFor(platform), sanitizeFileName(entryName))
                    zip.getInputStream(zipEntry).use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (dest.length() > 0L) {
                        triples.add(
                            Triple(dest.name.substringBeforeLast('.'), dest.absolutePath, platform)
                        )
                    }
                }
            }
        } catch (e: Exception) {
            return ImportResult(
                emptyList(),
                e.message ?: appContext.getString(R.string.v6_rom_error_unknown)
            )
        }
        try {
            zipFile.delete()
        } catch (_: Exception) {
        }
        if (triples.isEmpty()) {
            return ImportResult(emptyList(), appContext.getString(R.string.v6_rom_zip_no_rom))
        }
        val added = RomStore.importGames(appContext, triples)
        return ImportResult(added, null)
    }

    private fun reportImportResult(downloadId: Long, fileName: String, result: ImportResult) {
        if (result.error != null) {
            updateItem(downloadId) { it.copy(status = RomDownloadStatus.FAILED, error = result.error) }
            postToast(appContext.getString(R.string.v6_rom_download_failed, result.error))
            return
        }
        val titles = result.imported.map { it.title }
        updateItem(downloadId) {
            it.copy(status = RomDownloadStatus.COMPLETED, progress = 100, importedTitles = titles)
        }
        val message = if (titles.size == 1) {
            appContext.getString(R.string.v6_rom_imported, titles.first())
        } else {
            appContext.getString(R.string.v6_rom_imported_many, titles.size, titles.joinToString(", "))
        }
        mainHandler.post { onImportFinished?.invoke(message) }
    }

    /**
     * 把已在内存里的 ROM 字节落盘并导入（blob:/data: 链接共用）：
     * 校验扩展名 → 写 roms/&lt;PLATFORM&gt;/ → 走同一导入管线。
     */
    private fun importBytes(bytes: ByteArray, fileName: String) {
        val tempId = -System.currentTimeMillis()
        Thread {
            try {
                val cleanName = sanitizeFileName(fileName)
                if (!isRomFileName(cleanName)) {
                    postToast(appContext.getString(R.string.v6_rom_unsupported_file, cleanName))
                    return@Thread
                }
                val platform = platformForFileName(cleanName)
                addItem(
                    RomDownloadItem(
                        tempId, cleanName, platform,
                        RomDownloadStatus.DOWNLOADING, 0
                    )
                )
                val dest = uniqueFile(romsDirFor(platform), cleanName)
                dest.outputStream().use { it.write(bytes) }
                val result = importDownloadedFile(dest, cleanName, platform)
                reportImportResult(tempId, cleanName, result)
            } catch (e: Exception) {
                updateItem(tempId) {
                    it.copy(
                        status = RomDownloadStatus.FAILED,
                        error = e.message ?: appContext.getString(R.string.v6_rom_error_unknown)
                    )
                }
                postToast(
                    appContext.getString(
                        R.string.v6_rom_download_failed,
                        e.message ?: ""
                    )
                )
            }
        }.start()
    }

    /** data: 链接的 ROM：解码后走 [importBytes]。 */
    private fun importDataUrl(url: String, fileName: String) {
        Thread {
            try {
                val comma = url.indexOf(',')
                if (comma <= 4) throw IllegalArgumentException("invalid data URL")
                val header = url.substring(5, comma)
                val payload = url.substring(comma + 1)
                val isBase64 = header.contains("base64", ignoreCase = true)
                val bytes = if (isBase64) {
                    android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                } else {
                    java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                }
                importBytes(bytes, fileName)
            } catch (e: Exception) {
                postToast(appContext.getString(R.string.v6_rom_download_failed, e.message ?: ""))
            }
        }.start()
    }

    // ============================ JS 桥（blob: ROM） ============================

    /**
     * blob: 链接的 ROM 经页面 JS fetch → base64 回传本桥接落盘再导入。
     * （与 GameWebView 的 NativeDownload 同款双通道模式；本桥只接 ROM，
     * 其余 blob: 仍走 NativeDownload 落 Downloads/。）
     */
    private fun createJsBridge(): Any {
        return object {
            @JavascriptInterface
            fun saveBase64Rom(name: String, mime: String, base64: String) {
                try {
                    val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
                    importBytes(bytes, name)
                } catch (e: Exception) {
                    postToast(appContext.getString(R.string.v6_rom_download_failed, e.message ?: ""))
                }
            }

            @JavascriptInterface
            fun failRom(reason: String) {
                postToast(appContext.getString(R.string.v6_rom_download_failed, reason))
            }
        }
    }

    // ============================ 目录 / 文件 ============================

    /** ROM 落盘根目录：游戏库自动扫描覆盖 getExternalFilesDir(null)。 */
    private fun romsDirFor(platform: GamePlatform?): File {
        val base = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "roms")
        val dir = if (platform == null) File(base, "Downloads") else File(base, platform.name)
        dir.mkdirs()
        return dir
    }

    /** 把文件搬进对应平台的 ROM 目录（同名加序号；搬不动则复制）。 */
    private fun moveToRomsDir(file: File, platform: GamePlatform): File {
        val dir = romsDirFor(platform)
        if (file.parentFile?.absolutePath == dir.absolutePath) return file
        val dest = uniqueFile(dir, file.name)
        val moved = try {
            file.renameTo(dest)
        } catch (_: Exception) {
            false
        }
        if (!moved) {
            file.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            if (dest.length() != file.length()) {
                throw IOException(appContext.getString(R.string.v6_rom_error_file))
            }
            file.delete()
        }
        return dest
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var n = 1
        while (candidate.exists()) {
            candidate = File(
                dir,
                base + " (" + n + ")" + if (ext.isNotEmpty()) "." + ext else ""
            )
            n++
        }
        return candidate
    }

    // ============================ 列表状态 ============================

    private fun addItem(item: RomDownloadItem) {
        _downloads.update { list -> list + item }
    }

    private fun updateItem(downloadId: Long, transform: (RomDownloadItem) -> RomDownloadItem) {
        _downloads.update { list ->
            list.map { if (it.downloadId == downloadId) transform(it) else it }
        }
    }

    private fun postToast(message: String) {
        mainHandler.post {
            Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun reasonMessage(reason: Int): String {
        val res = when (reason) {
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> R.string.v6_rom_error_space
            DownloadManager.ERROR_HTTP_DATA_ERROR,
            DownloadManager.ERROR_TOO_MANY_REDIRECTS,
            DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> R.string.v6_rom_error_http
            DownloadManager.ERROR_FILE_ERROR -> R.string.v6_rom_error_file
            else -> R.string.v6_rom_error_unknown
        }
        return appContext.getString(res)
    }

    companion object {
        private const val TAG = "RomDownloadManager"

        /** JS 桥名（页面内 window.RomDownloadBridge）。 */
        const val JS_BRIDGE_NAME = "RomDownloadBridge"

        /**
         * 是否为可导入的 ROM 文件名（下载拦截的唯一判定口）：
         * 已知 ROM 扩展名、压缩包（zip/7z/gz）、裸 .bin（按 MD 兜底）。
         * 其余一律不拦截，走通用下载。
         */
        fun isRomFileName(fileName: String): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return false
            if (ext == "zip" || ext == "7z" || ext == "gz") return true
            if (ext == "bin") return true
            return GamePlatform.fromExtension(ext) != null
        }

        /**
         * 文件名 → 平台（仅用于决定落盘子目录；.zip/.7z/.gz 归 null，
         * 平台在下载/解包后由 PlatformDetector 最终判定）。
         */
        fun platformForFileName(fileName: String): GamePlatform? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext == "zip" || ext == "7z" || ext == "gz") return null
            if (ext == "bin") return GamePlatform.MD
            return GamePlatform.fromExtension(ext)
        }

        /** 下载文件名解析：RFC 5987 filename*=UTF-8''… → filename="…" → URL 兑底。 */
        fun parseFileName(contentDisposition: String?, url: String): String {
            contentDisposition?.let { raw ->
                val utf8 = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
                    .find(raw)?.groupValues?.get(1)
                if (utf8 != null) {
                    return try {
                        java.net.URLDecoder.decode(utf8, "UTF-8")
                    } catch (_: Exception) {
                        utf8
                    }.replace("\r", "").replace("\n", "")
                }
                val plain = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
                    .find(raw)?.groupValues?.get(1)
                if (plain != null) {
                    return try {
                        java.net.URLDecoder.decode(plain, "UTF-8")
                    } catch (_: Exception) {
                        plain
                    }.replace("\r", "").replace("\n", "")
                }
            }
            val name = try {
                Uri.parse(url).lastPathSegment?.substringAfterLast('/') ?: "download"
            } catch (_: Exception) {
                "download"
            }
            return try {
                java.net.URLDecoder.decode(name, "UTF-8")
            } catch (_: Exception) {
                name
            }
        }

        /** 下载文件名清洗 —— 剥离路径分隔符与控制/非法字符，空名兑底时间戳名。 */
        fun sanitizeFileName(raw: String): String {
            val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[\\x00-\\x1F\"<>|:?*]"), "").trim()
            return cleaned.ifBlank { "download_" + System.currentTimeMillis() + ".bin" }
        }

        /**
         * 通用下载（非 ROM 文件）—— 与 GameWebView.handleExternalDownloadInner
         * 同款行为：http/https 走 DownloadManager 落公共 Downloads/（带 UA /
         * Cookie / Referer），data: 直接解码落盘，blob: 经页面 JS fetch →
         * NativeDownload 桥接落盘。覆盖 GameWebView 的 listener 后由本函数
         * 兜底，保证普通下载不回归。
         */
        fun downloadGeneric(
            context: Context,
            url: String,
            userAgent: String?,
            contentDisposition: String?,
            mimeType: String?,
            webView: WebView?
        ) {
            val appCtx = context.applicationContext
            val fileName = sanitizeFileName(parseFileName(contentDisposition, url))
            val scheme = try {
                Uri.parse(url).scheme?.lowercase()
            } catch (_: Exception) {
                null
            }
            when (scheme) {
                "http", "https" -> {
                    try {
                        val request = DownloadManager.Request(Uri.parse(url)).apply {
                            if (!mimeType.isNullOrBlank()) {
                                try {
                                    setMimeType(mimeType)
                                } catch (_: Exception) {
                                }
                            }
                            if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                            try {
                                CookieManager.getInstance().getCookie(url)?.let {
                                    addRequestHeader("Cookie", it)
                                }
                            } catch (_: Exception) {
                            }
                            try {
                                webView?.url?.takeIf { it.isNotBlank() }?.let {
                                    addRequestHeader("Referer", it)
                                }
                            } catch (_: Exception) {
                            }
                            setTitle(fileName)
                            setNotificationVisibility(
                                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                            )
                            try {
                                allowScanningByMediaScanner()
                            } catch (_: Exception) {
                            }
                            try {
                                setDestinationInExternalPublicDir(
                                    Environment.DIRECTORY_DOWNLOADS, fileName
                                )
                            } catch (_: Exception) {
                                setDestinationInExternalFilesDir(
                                    appCtx, Environment.DIRECTORY_DOWNLOADS, fileName
                                )
                            }
                        }
                        val dm = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                        dm.enqueue(request)
                        Toast.makeText(
                            appCtx,
                            appCtx.getString(R.string.v6_rom_generic_started, fileName),
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (e: Exception) {
                        // DownloadManager 建任务失败的最后一搏 —— 转交系统应用处理
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            appCtx.startActivity(intent)
                            Toast.makeText(
                                appCtx,
                                appCtx.getString(R.string.v6_rom_generic_started, fileName),
                                Toast.LENGTH_SHORT
                            ).show()
                        } catch (e2: Exception) {
                            Toast.makeText(
                                appCtx,
                                appCtx.getString(
                                    R.string.v6_rom_download_failed_generic,
                                    e2.message ?: e.message ?: ""
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                "data" -> {
                    // data: URI（base64/URL 编码内联文件）—— 直接解码落盘
                    Thread {
                        try {
                            val comma = url.indexOf(',')
                            if (comma > 4) {
                                val header = url.substring(5, comma)
                                val payload = url.substring(comma + 1)
                                val isBase64 = header.contains("base64", ignoreCase = true)
                                val bytes = if (isBase64) {
                                    android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                                } else {
                                    java.net.URLDecoder.decode(payload, "UTF-8")
                                        .toByteArray(Charsets.UTF_8)
                                }
                                val mime = header.substringBefore(';')
                                    .ifBlank { mimeType ?: "application/octet-stream" }
                                val saved = saveBytesToDownloads(appCtx, fileName, mime, bytes)
                                Handler(Looper.getMainLooper()).post {
                                    Toast.makeText(
                                        appCtx,
                                        appCtx.getString(R.string.v6_rom_saved, saved),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else {
                                throw IllegalArgumentException("invalid data URL")
                            }
                        } catch (e: Exception) {
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(
                                    appCtx,
                                    appCtx.getString(
                                        R.string.v6_rom_download_failed_generic,
                                        e.message ?: ""
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }.start()
                }
                "blob" -> {
                    // blob: URL —— 必须在创建该 blob 的同一个 WebView 页面里
                    // fetch，FileReader 转 base64 → NativeDownload 桥接落盘
                    // （GameWebView 原有行为；ROM 文件名场景由 attachTo 的
                    // RomDownloadBridge 分支处理，本处只兜非 ROM 文件）。
                    Toast.makeText(
                        appCtx,
                        appCtx.getString(R.string.v6_rom_getting_content),
                        Toast.LENGTH_SHORT
                    ).show()
                    val script = blobFetchScript(
                        url, fileName,
                        "window.NativeDownload.saveBase64",
                        "window.NativeDownload.fail"
                    )
                    webView?.evaluateJavascript(script, null)
                }
                else -> {
                    Toast.makeText(
                        appCtx,
                        appCtx.getString(R.string.v6_rom_unsupported_scheme),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        /**
         * blob: 取回脚本：页面内 fetch(blob) → FileReader 转 base64 →
         * 指定桥接落盘。saveCall/failCall 为页面内 JS 表达式
         * （如 window.NativeDownload.saveBase64）。
         */
        fun blobFetchScript(
            url: String,
            fileName: String,
            saveCall: String,
            failCall: String
        ): String {
            val urlJson = jsonQuote(url)
            val nameJson = jsonQuote(fileName)
            return """
                (function(){
                  if (window.__nsDlBusy) return; window.__nsDlBusy = 1;
                  try {
                    fetch($urlJson).then(function(r){ return r.blob(); }).then(function(b){
                      var fr = new FileReader();
                      fr.onload = function(){
                        try {
                          var d = String(fr.result);
                          var i = d.indexOf(',');
                          var head = d.slice(5, i);
                          var mime = head.split(';')[0] || 'application/octet-stream';
                          $saveCall($nameJson, mime, d.slice(i + 1));
                        } catch (e) { $failCall(String(e)); }
                        window.__nsDlBusy = 0;
                      };
                      fr.onerror = function(){ $failCall('read blob failed'); window.__nsDlBusy = 0; };
                      fr.readAsDataURL(b);
                    }).catch(function(e){ $failCall(String(e)); window.__nsDlBusy = 0; });
                  } catch (e) { $failCall(String(e)); window.__nsDlBusy = 0; }
                })();
            """.trimIndent()
        }

        /** 把任意字符串安全转义为 JSON 字符串字面量（含首尾双引号）。 */
        fun jsonQuote(s: String): String {
            return try {
                val arr = org.json.JSONArray()
                arr.put(s)
                val t = arr.toString()
                t.substring(1, t.length - 1)
            } catch (_: Exception) {
                // 兑底手工转义，绝不让下载流程抛异常
                "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", "\\n").replace("\r", "\\r") + "\""
            }
        }

        /** 字节流落 Downloads —— API 29+ 走 MediaStore，以下走应用外部目录， 均失败再兑底应用私有 files 目录。 */
        fun saveBytesToDownloads(context: Context, fileName: String, mimeType: String, data: ByteArray): String {
            return try {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(
                            android.provider.MediaStore.Downloads.MIME_TYPE,
                            mimeType.ifBlank { "application/octet-stream" }
                        )
                        put(
                            android.provider.MediaStore.Downloads.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS
                        )
                    }
                    val uri = context.contentResolver.insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                    ) ?: throw IOException("Falha ao gravar no MediaStore")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                        ?: throw IOException("Falha ao abrir o fluxo de saída")
                    "Download/" + fileName
                } else {
                    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: context.filesDir
                    val file = File(dir, fileName)
                    java.io.FileOutputStream(file).use { it.write(data) }
                    file.absolutePath
                }
            } catch (_: Exception) {
                val file = File(context.filesDir, fileName)
                java.io.FileOutputStream(file).use { it.write(data) }
                file.absolutePath
            }
        }
    }
}
