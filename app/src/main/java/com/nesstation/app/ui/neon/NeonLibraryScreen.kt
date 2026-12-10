package com.nesstation.app.ui.neon

import android.content.Intent
import com.nesstation.app.R
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as lazyGridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nesstation.app.core.model.GameEntry
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.ArcadeTitleMapper
import com.nesstation.app.core.storage.CoverFetcher
import com.nesstation.app.core.storage.JavaGameStore
import com.nesstation.app.core.storage.PlatformDetector
import com.nesstation.app.core.storage.RomStore
import com.nesstation.app.core.storage.SettingsRepository
import com.nesstation.app.core.storage.SystemIconMode
import com.nesstation.app.core.storage.SystemIconPrefs
import com.nesstation.app.ui.theme.AppThemeMode
import com.nesstation.app.ui.components.AppBackgroundState
import com.nesstation.app.ui.library.CoverCandidateDialog
import com.nesstation.app.ui.library.JavaGameSettingsDialog
import com.nesstation.app.ui.library.ROM_EXTENSIONS
import com.nesstation.app.ui.library.findDosLauncherInSafTree
import com.nesstation.app.ui.library.scanUriForRomsRecursive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ★★ Neon 3D 游戏库（完全重制版）—— 核心列表 + 每核心 3D 封面滚动 ★★
 *
 * 与主页的分工（用户需求）：核心列表【只】在游戏库页。结构：
 *   - 顶栏：返回 + 标题（游戏库/收藏/最近游玩 by [mode]）+ 工具栏
 *     （搜索 / 导入ROM / 导入文件夹 / 刷新 / 主页）
 *   - 左侧核心列表：全部 + 各平台（图标 + 名称 + 数量），选中青色辉光；
 *   - 右侧主视觉：当前核心游戏的 3D 封面滚动（[NeonFlow] 弧形导轨+透视+倒影）；
 *   - 信息条：选中游戏标题 + 平台徽章 + N of M 计数；
 *   - 长按（或 Y 键）：启动 / 收藏 / 重命名 / 删除 菜单。
 *
 * [mode]：all=游戏库 / fav=收藏 / recent=最近游玩（主页菜单行深链进来）。
 */
@Composable
fun NeonLibraryScreen(
    games: List<GameEntry>,
    mode: String = "all",
    onOpenGame: (GameEntry) -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onGamesChanged: () -> Unit = {},
    onOpenFsdLibrary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coverCache = remember { android.util.LruCache<String, android.graphics.Bitmap>(48) }

    // ---- 状态 ----
    var selectedCore by remember { mutableStateOf<GamePlatform?>(null) }   // null = 全部
    var searchQuery by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var longPressGame by remember { mutableStateOf<GameEntry?>(null) }
    // ★★ v8：Switch 小程序启动器对话框开关（Switch 页列表上方入口）
    var showAppletLauncher by remember { mutableStateOf(false) }
    var pendingRenameGame by remember { mutableStateOf<GameEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var pendingDeleteGame by remember { mutableStateOf<GameEntry?>(null) }
    var pendingJavaSettingsGame by remember { mutableStateOf<GameEntry?>(null) }
    var pendingIconGame by remember { mutableStateOf<GameEntry?>(null) }
    var pendingCoverGame by remember { mutableStateOf<GameEntry?>(null) }
    // v8: tema do app (AMOLED = preto puro nas visões novas).
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    val isPureBlack = themeMode == AppThemeMode.AMOLED || themeMode == AppThemeMode.MODERN_AMOLED
    // v8: nome do emulador — um único nome por sistema, compartilhado entre
    // os 4 estilos (mesmo SystemIconPrefs da biblioteca normal/FSD).
    var globalIconMode by remember { mutableStateOf(SystemIconPrefs.getGlobalMode(context)) }
    var platformIconModes by remember {
        mutableStateOf(
            GamePlatform.values().mapNotNull { p ->
                SystemIconPrefs.getModeOverride(context, p)?.let { p to it }
            }.toMap()
        )
    }
    var platformCustomNames by remember {
        mutableStateOf(
            GamePlatform.values().mapNotNull { p ->
                SystemIconPrefs.getCustomName(context, p)?.let { p to it }
            }.toMap()
        )
    }
    var previewPlatform by remember { mutableStateOf<GamePlatform?>(null) }
    var renamePlatform by remember { mutableStateOf<GamePlatform?>(null) }
    var showViewMenu by remember { mutableStateOf(false) }
    var pendingClearSaveGame by remember { mutableStateOf<GameEntry?>(null) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    // ★ 获取封面：批量下载当前核心缺失封面（与 FSD 游戏库同一套 CoverFetcher）
    var coverFetching by remember { mutableStateOf(false) }
    var coverProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // ---- 数据 ----
    val modeGames = remember(games, mode) {
        when (mode) {
            "fav" -> games.filter { it.isFavorite }
            "recent" -> games.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }
            else -> games
        }
    }
    val searching = searchActive && searchQuery.isNotBlank()
    val displayGames = remember(modeGames, selectedCore, searching, searchQuery) {
        if (searching) {
            modeGames.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    (it.customTitle?.contains(searchQuery, ignoreCase = true) ?: false)
            }
        } else if (selectedCore != null) {
            modeGames.filter { it.platform == selectedCore }
        } else {
            modeGames
        }
    }
    val countByCore = remember(modeGames) { modeGames.groupingBy { it.platform }.eachCount() }
    val coreOrder = remember {
        listOf(
            GamePlatform.NES, GamePlatform.SFC, GamePlatform.GB, GamePlatform.GBA,
            GamePlatform.MD, GamePlatform.PCE, GamePlatform.PSX, GamePlatform.PS2,
            GamePlatform.NDS, GamePlatform.N3DS, GamePlatform.NGCWII, GamePlatform.WIIU,
            GamePlatform.DC, GamePlatform.ARCADE, GamePlatform.DOS, GamePlatform.JAVA,
            GamePlatform.PSP, GamePlatform.NSWITCH
        )
    }
    val coreEntries = remember(modeGames, countByCore, coreOrder, searching, platformCustomNames) {
        if (searching) {
            // 搜索态：核心列表退位为单一「搜索结果」伪核心
            listOf(NeonCoreEntry(null, "Resultados da busca", displayGames.size))
        } else {
            buildList {
                add(NeonCoreEntry(null, "Todos", modeGames.size))
                coreOrder.forEach { p ->
                    val n = countByCore[p] ?: 0
                    // ★★★ 本轮修复（回应"neon的ui在没有导入游戏时没有显示对应
                    //   核心，也就无法导入对应游戏"）：旧实现 `if (n > 0)` 把
                    //   零游戏的核心全部隐藏 —— 全新安装/未导入任何游戏时
                    //   侧栏只剩「全部(0)」，无法选中目标核心（导入时的平台
                    //   提示 hint = selectedCore 无从生效，DOS/街机等需指定
                    //   核心导入的平台完全无法工作）。现在【全部核心始终显示】
                    //   （含 0 计）：选中某核心 → 导入ROM/导入文件夹以该核心为
                    //   平台提示，空库也能按核心导入。
                    // v8: nome completo (ou o nome editado), sem cortar — igual à v7 na biblioteca normal.
                    add(NeonCoreEntry(p, platformCustomNames[p] ?: SystemIconPrefs.fullName(p), n))
                }
            }
        }
    }

    // 切核心 / 搜索词变化回到第一个；列表变化收敛索引
    LaunchedEffect(selectedCore, searchQuery, searchActive) { selectedIndex = 0 }
    LaunchedEffect(displayGames.size) {
        if (selectedIndex >= displayGames.size) selectedIndex = 0
    }
    val selIdx = selectedIndex.coerceIn(0, (displayGames.size - 1).coerceAtLeast(0))
    val currentGame = displayGames.getOrNull(selIdx)

    // ---- 导入 / 刷新（与 FSD 游戏库同一套判定链，逻辑共享）----

    /** SAF 多选文件导入（CD 多文件去重：.cue 优先，跳过 .bin/.img/.sub 附属）。 */
    suspend fun importPickedFiles(uris: List<Uri>): String = withContext(Dispatchers.IO) {
        data class Picked(val uri: Uri, val name: String, val ext: String)
        val picked = mutableListOf<Picked>()
        uris.forEach { u ->
            val n = neonQueryDisplayName(u) ?: return@forEach
            val e = n.substringAfterLast('.', "").lowercase()
            if (e in ROM_EXTENSIONS) picked.add(Picked(u, n, e))
        }
        val exts = picked.map { it.ext }.toSet()
        val hasCue = "cue" in exts
        val hasCcd = "ccd" in exts
        val skipIfCue = setOf("img", "bin", "ccd", "sub", "iso")
        val skipIfCcd = setOf("img", "sub")
        val filtered = picked.filter { c ->
            when {
                c.ext == "sub" -> false
                hasCue && c.ext in skipIfCue -> false
                !hasCue && hasCcd && c.ext in skipIfCcd -> false
                else -> true
            }
        }
        val hint = selectedCore
        val items = mutableListOf<Triple<String, String, GamePlatform>>()
        filtered.forEach { pf ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    pf.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            val platform = PlatformDetector.detectFromUri(context, pf.uri, pf.name, hint)
            val title = when (platform) {
                GamePlatform.ARCADE -> ArcadeTitleMapper.resolveDisplayTitle(pf.name)
                GamePlatform.PSX ->
                    com.nesstation.app.core.storage.PsxTitleExtractor
                        .extractTitle(context, pf.uri.toString())
                        ?: pf.name.substringBeforeLast('.')
                else -> pf.name.substringBeforeLast('.')
            }
            items.add(Triple(title, pf.uri.toString(), platform))
        }
        val added = RomStore.importGames(context, items)
        withContext(Dispatchers.Main) { onGamesChanged() }
        if (added.isNotEmpty()) "${added.size} arquivos ROM importados" else "Nada novo (talvez já importado)"
    }

    /** SAF 文件夹导入（DOS 找启动器 / 其他平台递归扫描）。 */
    suspend fun importFolder(uri: Uri): String = withContext(Dispatchers.IO) {
        val hint = selectedCore
        if (hint == GamePlatform.DOS) {
            val launcher = findDosLauncherInSafTree(context, uri)
            if (launcher == null) {
                "A pasta selecionada não contém arquivo de inicialização do DOS (.bat / .exe / .com)\nSugestão de nome: play.bat / run.bat / START.BAT"
            } else {
                val launcherName = neonQueryDisplayName(launcher) ?: "dos_game.bat"
                val execName = launcherName.substringBeforeLast('.')
                val folderName = neonFolderNameFromTreeUri(uri)
                val title = if (folderName.isNotEmpty()) "$folderName($execName)" else execName
                RomStore.add(context, title, launcher.toString(), GamePlatform.DOS)
                withContext(Dispatchers.Main) { onGamesChanged() }
                "Jogo DOS importado: $title"
            }
        } else {
            // ★ Switch（Eden）扫描修复：只收 xci/nsp/nca/nro 直连格式 ——
            //   Eden 跑不了压缩包，旧扫描逐 zip SAF 探头极慢且会把固件 zip
            //   （全 .nca）误判成 Switch 游戏入库（与 LibraryScreen 同修复）。
            val restrictExts = if (hint == GamePlatform.NSWITCH)
                com.nesstation.app.core.storage.PlatformDetector.SWITCH_DIRECT_EXTENSIONS else null
            val romFiles = scanUriForRomsRecursive(context, uri, uri, maxDepth = 5, restrictExts = restrictExts)
            if (romFiles.isEmpty()) {
                if (hint == GamePlatform.NSWITCH) {
                    "A pasta selecionada não contém jogos de Switch (compatível com .xci / .nsp / .nca / .nro)\n" +
                        "O núcleo do Switch não executa jogos dentro de arquivos compactados (extraia zip/7z primeiro)"
                } else {
                    "A pasta selecionada não contém arquivos ROM (compatível com ${ROM_EXTENSIONS.joinToString().take(80)}…)"
                }
            } else {
                RomStore.setLastImportFolder(context, uri.toString(), hint)
                val items = mutableListOf<Triple<String, String, GamePlatform>>()
                romFiles.forEach { (name, fileUri) ->
                    try {
                        val platform = PlatformDetector.detectFromUri(context, fileUri, name, hint)
                        val title = when (platform) {
                            GamePlatform.ARCADE -> ArcadeTitleMapper.resolveDisplayTitle(name)
                            GamePlatform.PSX ->
                                com.nesstation.app.core.storage.PsxTitleExtractor
                                    .extractTitle(context, fileUri.toString())
                                    ?: name.substringBeforeLast('.')
                            else -> name.substringBeforeLast('.')
                        }
                        items.add(Triple(title, fileUri.toString(), platform))
                    } catch (_: Exception) { }
                }
                val added = RomStore.importGames(context, items)
                withContext(Dispatchers.Main) { onGamesChanged() }
                "${added.size} arquivos ROM importados da pasta"
            }
        }
    }

    /** 重扫当前核心（全部=所有核心）已导入文件夹：补新增 + 清失效。
     * ★★ 本轮新增：刷新同时枚举 Azahar NAND 已安装标题（CIA 安装的
     *   游戏/更新/DLC）补进 3DS 库 —— 解决“安装cia后界面没有刷新游戏
     *   或者说没有读取对应目录包括游戏和dlc等”。 */
    suspend fun refreshCurrent(): String = withContext(Dispatchers.IO) {
        val target = selectedCore
        // ★ 3DS：无论当前核心是否 3DS，NAND 已装标题都补入（选中 3DS 核心
        //   或全部时执行；其它核心选中时跳过避免无关 IO）
        var nandAdded = 0
        if (target == null || target == GamePlatform.N3DS) {
            try {
                nandAdded = com.nesstation.app.core.storage.CiaInstaller
                    .importInstalledTitles(context)
            } catch (_: Throwable) {}
        }
        val folders = RomStore.getImportedFolders(context)
            .filter { target == null || it.second == target }
        if (folders.isEmpty()) {
            if (nandAdded > 0) {
                withContext(Dispatchers.Main) { onGamesChanged() }
                "Atualização concluída: $nandAdded títulos instalados da NAND adicionados (jogos/atualizações/DLC)"
            } else {
                "Não há registro de pastas importadas (atualizar só faz sentido após importar uma pasta)"
            }
        } else {
            val snapshot = RomStore.loadAll(context)
            val knownPaths = snapshot.mapNotNull { it.romPath }.toHashSet()
            val removeIds = mutableSetOf<String>()
            val addItems = mutableListOf<Triple<String, String, GamePlatform>>()
            var lostAccess = false
            folders.forEach { (folderUriStr, hintPlatform) ->
                if (target != null && hintPlatform != target) return@forEach
                if (folderUriStr.startsWith("content://")) {
                    try {
                        val folderUri = Uri.parse(folderUriStr)
                        // ★ Switch（Eden）重扫只收直连格式（同导入路径修复）：
                        //   detectFromUri 是宽松判定，未知 zip 会跟随 hint 归
                        //   NSWITCH 入库 —— 这里直接在收集层挡掉压缩包。
                        val restrictExts = if (hintPlatform == GamePlatform.NSWITCH)
                            com.nesstation.app.core.storage.PlatformDetector.SWITCH_DIRECT_EXTENSIONS else null
                        val romFiles = scanUriForRomsRecursive(context, folderUri, folderUri, maxDepth = 5, restrictExts = restrictExts)
                        val found = romFiles.map { it.second.toString() }.toSet()
                        // 目录树前缀（防止误删兄弟目录的游戏）
                        val s = folderUriStr
                        val prefix = if (s.indexOf("/document/") > 0) s.substring(0, s.indexOf("/document/")) else s
                        snapshot.forEach { g ->
                            val p = g.romPath ?: return@forEach
                            if (!p.startsWith("content://")) return@forEach
                            if (g.platform != hintPlatform) return@forEach
                            val under = p == prefix || p.startsWith("$prefix/document/")
                            if (under && p !in found) removeIds.add(g.id)
                        }
                        romFiles.forEach { (name, u) ->
                            val us = u.toString()
                            if (us !in knownPaths) {
                                try {
                                    val platform = PlatformDetector.detectFromUri(context, u, name, hintPlatform)
                                    val title = when (platform) {
                                        GamePlatform.ARCADE -> ArcadeTitleMapper.resolveDisplayTitle(name)
                                        else -> name.substringBeforeLast('.')
                                    }
                                    addItems.add(Triple(title, us, platform))
                                    knownPaths.add(us)
                                } catch (_: Exception) { }
                            }
                        }
                    } catch (_: SecurityException) {
                        lostAccess = true
                    } catch (_: Exception) { }
                } else {
                    // 本地目录：目录消失/文件丢失的条目清理
                    val dir = File(folderUriStr)
                    if (!dir.exists()) {
                        snapshot.forEach { g ->
                            val p = g.romPath ?: return@forEach
                            if (g.platform == hintPlatform && p.startsWith(folderUriStr)) {
                                removeIds.add(g.id)
                            }
                        }
                    }
                }
            }
            val removed = if (removeIds.isNotEmpty()) RomStore.removeIds(context, removeIds) else 0
            val added = if (addItems.isNotEmpty()) RomStore.importGames(context, addItems).size else 0
            withContext(Dispatchers.Main) { onGamesChanged() }
            when {
                lostAccess -> "A permissão de algumas pastas expirou. Importe a pasta novamente."
                nandAdded > 0 -> "Atualização concluída: $added adicionados, $removed removidos,\n$nandAdded títulos instalados da NAND adicionados (jogos/atualizações/DLC)"
                else -> "Atualização concluída: $added adicionados, $removed removidos"
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (importing) { statusMsg = "A importação anterior ainda está em andamento"; return@rememberLauncherForActivityResult }
        importing = true
        scope.launch {
            try { statusMsg = importPickedFiles(uris) }
            catch (e: Exception) { statusMsg = "Falha na importação: ${e.message}" }
            finally { importing = false }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        if (importing) { statusMsg = "A importação anterior ainda está em andamento"; return@rememberLauncherForActivityResult }
        importing = true
        scope.launch {
            try { statusMsg = importFolder(uri) }
            catch (e: SecurityException) { statusMsg = "Sem permissão para acessar a pasta selecionada. Tente novamente." }
            catch (e: Exception) { statusMsg = "Falha ao importar a pasta: ${e.message}" }
            finally { importing = false }
        }
    }

    // ===== ★★ CIA 安装（3DS 专属，本轮新增 —— 回应"3ds核心新ui缺少安装cia
    //   按钮，安装cia后界面没有刷新游戏或者说没有读取对应目录包括游戏和dlc
    //   等"）：与经典 UI（LibraryScreen）同一套链路，逻辑共享
    //   [com.nesstation.app.core.storage.CiaInstaller] =====
    // .cia 是 3DS 安装包（数字版游戏 / 更新 / DLC），必须先装进 Azahar 的
    // NAND 才能启动。安装完成后枚举 NAND 已装标题（游戏+更新+DLC）补入库
    // 并刷新界面。
    var ciaInstallMsg by remember { mutableStateOf<String?>(null) }
    val ciaPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (importing) { statusMsg = "A importação anterior ainda está em andamento. Tente novamente em instantes."; return@rememberLauncherForActivityResult }
        importing = true
        scope.launch(Dispatchers.IO) {
            try {
                statusMsg = com.nesstation.app.core.storage.CiaInstaller.installCias(
                    context, uris,
                    onProgress = { name, max, progress ->
                        ciaInstallMsg = "Instalando $name…\n$progress / $max"
                    }
                )
                // ★ 安装后立即刷新界面（onGamesChanged 重载游戏列表）
                withContext(Dispatchers.Main) { onGamesChanged() }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { statusMsg = "Falha na instalação do CIA: ${e.message}" }
            } finally {
                ciaInstallMsg = null
                importing = false
            }
        }
    }

    // ★★ Java 平台专属：安装 JAR（与经典 UI LibraryScreen 的 jarPickerLauncher
    //   同款链路，逻辑共享 [com.nesstation.app.core.storage.JavaGameStore]）。
    //   J2ME 游戏是 .jar 安装包（非直接可启动镜像），必须先装进 Java 游戏库
    //   才能启动 —— 与 3DS 的 CIA 同一逻辑层级。
    //   ★ v4.0：改为批量安装（installJars，IO 线程）—— 支持 JAD+JAR 一起选中
    //   （索爱等机型专有 JAD 属性会 merge 进 manifest），失败时提示具体原因
    //   （不再笼统地报"请检查 JAR 文件是否有效"）。
    val jarPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
        }
        scope.launch {
            val (_, msg) = JavaGameStore.installJars(context, uris.toList())
            statusMsg = msg
            onGamesChanged()
        }
    }

    // ★ 自定义图标：SAF 选图 → 拷贝到内部目录 → RomStore.setCustomIcon
    //   （与 FSD 游戏库长按菜单「自定义图标」同一套链路）
    val iconPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val game = pendingIconGame
        if (uris.isEmpty() || game == null) {
            pendingIconGame = null
            return@rememberLauncherForActivityResult
        }
        val uri = uris.first()
        try {
            val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }
            val iconFile = File(iconsDir, "icon_${game.id}_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(uri)?.use { input ->
                iconFile.outputStream().use { output -> input.copyTo(output) }
            }
            RomStore.setCustomIcon(context, game.id, iconFile.absolutePath)
            onGamesChanged()
            statusMsg = "Ícone personalizado definido"
        } catch (e: Exception) {
            statusMsg = "Falha ao definir o ícone: ${e.message}"
        }
        pendingIconGame = null
    }

    /** ★ 获取封面：批量下载当前核心（全部=整库）缺失封面，进度实时显示在按钮上。 */
    fun fetchCoversManual() {
        if (coverFetching) return
        coverFetching = true
        scope.launch(Dispatchers.IO) {
            try {
                val target = if (searching) modeGames
                else modeGames.filter { selectedCore == null || it.platform == selectedCore }
                val fetched = CoverFetcher.fetchAllMissing(
                    context, target, onlyMissing = true, limit = 400,
                    onProgress = { done, total -> coverProgress = done to total }
                )
                if (fetched > 0) {
                    withContext(Dispatchers.Main) {
                        statusMsg = "$fetched capas de jogos obtidas"
                        onGamesChanged()
                    }
                } else {
                    val s = CoverFetcher.lastBatchStats
                    withContext(Dispatchers.Main) {
                        statusMsg = if (s.attempted == 0) {
                            "Não há jogos precisando baixar capa\n\n" + CoverFetcher.lastPendingInfo +
                                "\n(itens que já têm capa ou ícone personalizado não são baixados de novo)"
                        } else {
                            "Nenhuma capa nova foi baixada\n\n" + s.summary() +
                                "\n\nDiagnóstico completo gravado em:\nAndroid/data/com.nesstation.app/files/cover_debug.log"
                        }
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                withContext(Dispatchers.Main) { statusMsg = "Falha ao obter as capas: ${t.message}" }
            } finally {
                coverFetching = false
                coverProgress = null
            }
        }
    }

    // ★ 封面自动补齐：首次进入每个核心页时后台静默拉取该核心缺失封面
    //   （每核心一次，会话内不重复；JAVA 用本地图标、全部/搜索态不自动跑）
    val coverAutoDone = remember { mutableStateListOf<GamePlatform>() }
    LaunchedEffect(selectedCore, searching) {
        val core = selectedCore ?: return@LaunchedEffect
        if (searching) return@LaunchedEffect
        if (core == GamePlatform.JAVA) return@LaunchedEffect
        if (core in coverAutoDone) return@LaunchedEffect
        coverAutoDone.add(core)
        if (coverFetching) return@LaunchedEffect
        val platformGames = modeGames.filter { it.platform == core }
        if (platformGames.isEmpty()) return@LaunchedEffect
        val fetched = withContext(Dispatchers.IO) {
            try {
                CoverFetcher.fetchAllMissing(context, platformGames, limit = 200)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                0
            }
        }
        if (fetched > 0) onGamesChanged()
    }

    // ---- 布局 ----
    val isPortrait = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_PORTRAIT
    val modeTitle = when (mode) { "fav" -> "Jogos favoritos"; "recent" -> "Jogados recentemente"; else -> context.getString(R.string.ui_library) }
    val modeSub = when (mode) { "fav" -> "FAVORITES"; "recent" -> "RECENT"; else -> "GAME LIBRARY" }

    Box(modifier = modifier.fillMaxSize()) {
        // ★ 未设置全局背景时：背景 = 当前选中游戏封面全图（随选中切换淡入淡出）
        // v8: nas visões novas (grade/compacta) o tema AMOLED usa preto puro.
        if (isPureBlack && (NeonUi.isGrid || NeonUi.isCompact)) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        } else if (!AppBackgroundState.active) NeonCoverBackdrop(currentGame, coverCache)

        Column(modifier = Modifier.fillMaxSize()) {
            // ===== 顶栏：返回 + 标题 + 工具栏 =====
            // ★ 竖屏修复（需求："竖屏时游戏库右上方的搜索导入rom导入文件夹
            //   等按钮显示不完整应该支持滑动"）：竖屏时工具按钮下沉为标题
            //   下方的独立横向滑动行（不再被标题挤压截断）；横屏保持右侧
            //   内联排布（宽屏空间足够）。
            val toolbarContent: @Composable () -> Unit = {
                NeonToolbarButton(
                    icon = Icons.Rounded.Search,
                    label = context.getString(R.string.ui_search),
                    tint = if (searchActive) Neon.Accent else Neon.Text
                ) {
                    searchActive = !searchActive
                    if (!searchActive) searchQuery = ""
                }
                Spacer(Modifier.width(7.dp))
                // ★★ 安装入口按平台对齐经典 UI（FSD LibraryScreen）：
                //   - Java 平台：显示「安装JAR」（J2ME .jar 安装包专属入口，
                //     不显示导入ROM/导入文件夹 —— .jar 不是直接可启动镜像）
                //   - 3DS 平台：导入ROM/导入文件夹 + 「安装CIA」（数字版
                //     游戏/更新/DLC 安装包入口）
                //   - 其它平台：导入ROM/导入文件夹（不显示安装按钮 ——
                //     旧版无条件显示「安装CIA」属于平台错配）
                if (selectedCore == GamePlatform.JAVA) {
                    NeonToolbarButton(Icons.Rounded.Add, "Instalar JAR") {
                        try {
                            jarPickerLauncher.launch(
                                arrayOf("application/java-archive", "application/java", "*/*")
                            )
                        } catch (_: android.content.ActivityNotFoundException) {
                            statusMsg = "O seletor de arquivos do sistema não está disponível"
                        } catch (e: Exception) {
                            statusMsg = "Não foi possível abrir o seletor de arquivos: ${e.message}"
                        }
                    }
                } else {
                    NeonToolbarButton(Icons.Rounded.UploadFile, context.getString(R.string.ui_import_rom)) {
                        runCatching { filePickerLauncher.launch(arrayOf("*/*")) }
                    }
                    Spacer(Modifier.width(7.dp))
                    NeonToolbarButton(Icons.Rounded.CreateNewFolder, context.getString(R.string.ui_import_folder)) {
                        runCatching { folderPickerLauncher.launch(null) }
                    }
                    if (selectedCore == GamePlatform.N3DS) {
                        Spacer(Modifier.width(7.dp))
                        // ★★ CIA 安装入口（3DS 专属）：3DS 数字版游戏/更新/DLC
                        //   安装包（.cia）不能像普通 ROM 直接导入 —— 必须装进
                        //   Azahar NAND 后以「已安装标题」形式入库。安装后自动
                        //   枚举 NAND 补入库并刷新（见 ciaPickerLauncher）。
                        NeonToolbarButton(Icons.Rounded.Download, "Instalar CIA") {
                            runCatching { ciaPickerLauncher.launch(arrayOf("*/*")) }
                        }
                    }
                    // ★★ v9：Switch 小程序启动器入口迁到工具行 ★★
                    //   用户实测反馈：入口应在「导入文件夹 / 刷新」等按钮的
                    //   工具行里，且为 Switch 核心列表专属（v8 放在封面流
                    //   上方的悬浮按钮已移除，见右侧 Box 内墓碑）。
                    if (selectedCore == GamePlatform.NSWITCH) {
                        Spacer(Modifier.width(7.dp))
                        NeonToolbarButton(Icons.Rounded.Apps, "Miniprograma") {
                            showAppletLauncher = true
                        }
                    }
                }
                Spacer(Modifier.width(7.dp))
                NeonToolbarButton(Icons.Rounded.Refresh, context.getString(R.string.ui_refresh)) {
                    if (!refreshing) {
                        refreshing = true
                        scope.launch {
                            try { statusMsg = refreshCurrent() }
                            catch (e: Exception) { statusMsg = "Falha na atualização: ${e.message}" }
                            finally { refreshing = false }
                        }
                    }
                }
                Spacer(Modifier.width(7.dp))
                // ★ 获取封面：批量下载当前核心缺失封面（与 FSD 游戏库同款）
                NeonToolbarButton(
                    icon = Icons.Rounded.Image,
                    label = if (coverFetching) {
                        "Capas ${coverProgress?.first ?: 0}/${coverProgress?.second ?: 0}"
                    } else "Obter capas",
                    tint = if (coverFetching) Neon.Accent else Neon.Text
                ) { fetchCoversManual() }
                Spacer(Modifier.width(7.dp))
                NeonToolbarButton(Icons.Rounded.Home, context.getString(R.string.ui_home), tint = Neon.Accent, onClick = onHome)
                Spacer(Modifier.width(7.dp))
                // v8: trocar de visualização (FSD / Neon / Grade / Compacta) — um
                // toque, nos dois sentidos (ir e voltar, sem procurar em menus).
                Box {
                    NeonToolbarButton(
                        icon = Icons.Rounded.GridView,
                        label = context.getString(R.string.v8_view_button),
                        tint = Neon.Accent
                    ) { showViewMenu = true }
                    DropdownMenu(
                        expanded = showViewMenu,
                        onDismissRequest = { showViewMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.ui_style_fsd)) },
                            onClick = {
                                showViewMenu = false
                                NeonUi.set(context, "fsd")
                                onOpenFsdLibrary()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.ui_style_neon)) },
                            onClick = { showViewMenu = false; NeonUi.set(context, "neon") }
                        )
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.v8_view_grid)) },
                            onClick = { showViewMenu = false; NeonUi.set(context, "grid") }
                        )
                        DropdownMenuItem(
                            text = { Text(context.getString(R.string.v8_view_compact)) },
                            onClick = { showViewMenu = false; NeonUi.set(context, "compact") }
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack, null,
                    tint = Neon.TextHi,
                    modifier = Modifier
                        .size(38.dp)
                        .clickable { onBack() }
                        .padding(8.dp)
                )
                Column {
                    Text(modeTitle, color = Neon.TextHi, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "$modeSub · ${if (searching) "${displayGames.size} resultados" else "${modeGames.size} GAMES"}",
                        color = Neon.Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp
                    )
                }
                if (!isPortrait) {
                    Spacer(Modifier.weight(1f))
                    toolbarContent()
                    Spacer(Modifier.width(4.dp))
                }
            }
            // 竖屏：工具按钮独立成行 + 横向滑动（不再截断）
            if (isPortrait) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    toolbarContent()
                }
            }

            // ===== 搜索行 =====
            if (searchActive) {
                NeonSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            // ===== 主体：核心列表 + 封面流 =====
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // -- 左侧核心列表 --
                NeonCoreSidebar(
                    entries = coreEntries,
                    selected = if (searching) null else selectedCore,
                    searching = searching,
                    onSelect = { selectedCore = it },
                    onLongPress = { previewPlatform = it },
                    modifier = Modifier
                        .width(if (isPortrait) 150.dp else 172.dp)
                        .fillMaxSize()
                        .padding(start = 10.dp, top = 4.dp, bottom = 4.dp)
                )

                // -- 右侧 3D 封面流 --
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    // ★★ v8→v9：Switch 小程序启动器入口已迁至顶部工具行 ★★
                    //   用户实测反馈：“应该在导入文件夹 刷新等按钮那里，
                    //   switch核心游戏列表专属” —— 原在此处（封面流上方悬浮
                    //   按钮）的入口已删除，现位于工具行「安装CIA」之后，
                    //   仅 Switch 核心页显示。
                    if (displayGames.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (searching) "Nenhum jogo correspondente a \"$searchQuery\""
                                else "Ainda não há jogos nesta categoria",
                                color = Neon.TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (searching) "Tente outra palavra-chave ou toque no X para fechar a busca"
                                else "Toque em \"Importar ROM / Importar pasta\" no canto superior direito para adicionar jogos",
                                color = Neon.TextDim, fontSize = 12.sp
                            )
                        }
                    } else if (NeonUi.isGrid) {
                        // v8: grade de capas grandes — visão completa (todos os sistemas).
                        NeonLibraryGridView(
                            games = displayGames,
                            cache = coverCache,
                            onOpenGame = onOpenGame,
                            onLongPressGame = { longPressGame = it }
                        )
                    } else if (NeonUi.isCompact) {
                        // v8: lista compacta com detalhes — visão completa (todos os sistemas).
                        NeonLibraryCompactView(
                            games = displayGames,
                            cache = coverCache,
                            isPureBlack = isPureBlack,
                            onOpenGame = onOpenGame,
                            onLongPressGame = { longPressGame = it }
                        )
                    } else {
                        // ★ 封面流铺满整个右侧区域（原尺寸不缩小，仅下移避开顶栏）；
                        //   倒影可沉入底部信息条下方渐隐
                        NeonFlow(
                            count = displayGames.size,
                            selectedIndex = selIdx,
                            onIndexChange = { selectedIndex = it },
                            onItemClick = { idx -> displayGames.getOrNull(idx)?.let(onOpenGame) },
                            onItemLongClick = { idx ->
                                displayGames.getOrNull(idx)?.let { longPressGame = it }
                            },
                            grabFocusOnLaunch = true,
                            showReflection = true,
                            // ★ 下移不缩小：整体下沉避开上方文本，尺寸不变
                            verticalShift = if (isPortrait) 12.dp else 26.dp,
                            itemWidth = if (isPortrait) 150.dp else 178.dp,
                            itemHeight = if (isPortrait) 200.dp else 238.dp,
                            // v8: reserva o espaço da barra de informações embaixo —
                            // a parte de baixo do carrossel não fica coberta/cortada.
                            modifier = Modifier.fillMaxSize().padding(bottom = 48.dp)
                        ) { i ->
                            NeonCoverCard(
                                game = displayGames[i],
                                cache = coverCache,
                                glow = if (i == selIdx) 1f else 0f,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // ===== 信息条：叠加在封面流之上（后绘制 = 永远在前），
                        //   透明底 + 文字描影：不遮封面、无黑块 =====
                        currentGame?.let { game ->
                            NeonLibraryInfoBar(
                                game = game,
                                index = selIdx + 1,
                                total = displayGames.size,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            // ===== 底部按键提示 =====
            NeonHintsBar(
                hints = listOf(
                    Triple("A", context.getString(R.string.ui_launch), Neon.BtnA),
                    Triple("B", context.getString(R.string.ui_back), Neon.BtnB),
                    Triple("Y", context.getString(R.string.ui_options), Neon.BtnY),
                    Triple("X", context.getString(R.string.ui_search), Neon.BtnX)
                ),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 8.dp)
            )
        }
    }

    // ===== 对话框们 =====
    if (importing) {
        AlertDialog(
            onDismissRequest = { },
            confirmButton = { },
            title = { Text("Importando…", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = Neon.Accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text("Verificando/detectando a plataforma e gravando na biblioteca. Pastas grandes podem demorar.", fontSize = 13.sp)
                }
            }
        )
    }
    if (refreshing) {
        AlertDialog(
            onDismissRequest = { },
            confirmButton = { },
            title = { Text("Atualizando…", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = Neon.Accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text("Verificando novamente as pastas importadas", fontSize = 13.sp)
                }
            }
        )
    }
    // ★★ CIA 安装进度弹窗（本轮新增，与经典 UI 同款体验）
    ciaInstallMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { },
            confirmButton = { },
            title = { Text("Instalando CIA…", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = Neon.Accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(msg, fontSize = 13.sp)
                }
            }
        )
    }
    statusMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { statusMsg = null },
            confirmButton = {
                TextButton(onClick = { statusMsg = null }) { Text(context.getString(R.string.ui_ok)) }
            },
            text = { Text(msg) }
        )
    }

    // ★★ v8：Switch 小程序启动器对话框（Neon 游戏库）
    if (showAppletLauncher) {
        com.nesstation.app.ui.eden.EdenAppletLauncherDialog(
            onLaunch = { entry ->
                showAppletLauncher = false
                onOpenGame(entry)
            },
            onDismiss = { showAppletLauncher = false }
        )
    }

    // v8: prévia do sistema (long-press no nome do sistema na lateral) —
    // mesmo comportamento da biblioteca normal: miniatura do console/controle,
    // fixar o modo só para este sistema e editar o nome do emulador.
    // O nome editado é único por sistema e vale nos 4 estilos (SystemIconPrefs).
    previewPlatform?.let { platform ->
        val effectiveMode = platformIconModes[platform] ?: globalIconMode
        val platformName = platformCustomNames[platform]
            ?: SystemIconPrefs.fullName(platform)
        var previewKind by remember(platform) {
            mutableStateOf(
                if (effectiveMode == SystemIconMode.ABBREV) SystemIconMode.CONSOLE
                else effectiveMode
            )
        }
        Dialog(onDismissRequest = { previewPlatform = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Neon.BgPanel,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(0.88f)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = platformName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = Neon.TextHi,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                    Text(
                        text = platform.displayName,
                        fontSize = 12.sp,
                        color = Neon.TextDim,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Spacer(Modifier.size(12.dp))
                    // Miniatura do console / controle (fundo escuro Neon).
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Neon.BgPanelHi)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(
                                id = SystemIconPrefs.imageResId(platform, previewKind)
                            ),
                            contentDescription = platformName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(150.dp)
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    if (SystemIconPrefs.hasControllerImage(platform)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { previewKind = SystemIconMode.CONSOLE },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (previewKind == SystemIconMode.CONSOLE)
                                        Neon.Accent else Neon.BgPanelHi,
                                    contentColor = if (previewKind == SystemIconMode.CONSOLE)
                                        Color.Black else Neon.TextHi
                                )
                            ) { Text(context.getString(R.string.v7_mode_console), fontSize = 13.sp) }
                            Button(
                                onClick = { previewKind = SystemIconMode.CONTROLLER },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (previewKind == SystemIconMode.CONTROLLER)
                                        Neon.Accent else Neon.BgPanelHi,
                                    contentColor = if (previewKind == SystemIconMode.CONTROLLER)
                                        Color.Black else Neon.TextHi
                                )
                            ) { Text(context.getString(R.string.v7_mode_controller), fontSize = 13.sp) }
                        }
                    } else {
                        Text(
                            text = context.getString(R.string.v7_preview_no_controller),
                            fontSize = 12.sp,
                            color = Neon.TextDim,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Button(
                        onClick = {
                            SystemIconPrefs.setModeFor(context, platform, previewKind)
                            platformIconModes = platformIconModes + (platform to previewKind)
                            previewPlatform = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Neon.Accent, contentColor = Color.Black
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(context.getString(R.string.v7_preview_use_mode), fontSize = 13.sp) }
                    Spacer(Modifier.size(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = { previewPlatform = null }) {
                            Text(context.getString(R.string.ui_close), color = Neon.Text)
                        }
                        TextButton(onClick = {
                            previewPlatform = null
                            renamePlatform = platform
                        }) { Text(context.getString(R.string.v7_edit_name), color = Neon.Accent) }
                        if (platformIconModes.containsKey(platform)) {
                            TextButton(onClick = {
                                SystemIconPrefs.clearModeFor(context, platform)
                                platformIconModes = platformIconModes - platform
                                previewPlatform = null
                            }) { Text(context.getString(R.string.v7_preview_use_global), color = Neon.Text) }
                        }
                    }
                }
            }
        }
    }

    // v8: edição do nome do emulador — funciona em todos os estilos
    // (o nome é único por sistema e vale nos 4; vazio volta ao nome completo).
    renamePlatform?.let { platform ->
        Dialog(onDismissRequest = { renamePlatform = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Neon.BgPanel,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(0.85f)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        context.getString(R.string.v7_edit_name_title),
                        fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                        color = Neon.TextHi
                    )
                    Text(
                        context.getString(
                            R.string.v7_edit_name_current,
                            platformCustomNames[platform]
                                ?: SystemIconPrefs.fullName(platform)
                        ),
                        fontSize = 12.sp, color = Neon.TextDim
                    )
                    Spacer(Modifier.size(12.dp))
                    var name by remember {
                        mutableStateOf(
                            platformCustomNames[platform]
                                ?: SystemIconPrefs.fullName(platform)
                        )
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(context.getString(R.string.v7_edit_name_hint)) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Neon.TextHi),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = Neon.TextHi,
                            unfocusedTextColor = Neon.TextHi,
                            cursorColor = Neon.Accent,
                            focusedIndicatorColor = Neon.Accent,
                            unfocusedIndicatorColor = Neon.Line,
                            focusedLabelColor = Neon.TextDim,
                            unfocusedLabelColor = Neon.TextDim
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.size(12.dp))
                    Row {
                        TextButton(onClick = { renamePlatform = null }) {
                            Text(context.getString(R.string.ui_cancel), color = Neon.Text)
                        }
                        if (platformCustomNames.containsKey(platform)) {
                            TextButton(onClick = {
                                SystemIconPrefs.setCustomName(context, platform, null)
                                platformCustomNames = platformCustomNames - platform
                                renamePlatform = null
                            }) { Text(context.getString(R.string.v7_edit_name_reset), color = Neon.Text) }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val trimmed = name.trim()
                            SystemIconPrefs.setCustomName(
                                context, platform, trimmed.ifBlank { null }
                            )
                            platformCustomNames = if (trimmed.isBlank()) {
                                platformCustomNames - platform
                            } else {
                                platformCustomNames + (platform to trimmed)
                            }
                            renamePlatform = null
                        }) { Text(context.getString(R.string.ui_save), color = Neon.Accent) }
                    }
                }
            }
        }
    }

    // 长按选项菜单（Neon 深色弹窗）★ 与 FSD 游戏库长按菜单完全对齐（8 项）
    longPressGame?.let { game ->
        NeonGameOptionsMenu(
            game = game,
            onDismiss = { longPressGame = null },
            onPlay = { longPressGame = null; onOpenGame(game) },
            onGameSettings = {
                longPressGame = null
                if (game.platform == GamePlatform.JAVA) {
                    // Java 游戏：本游戏专属设置（分辨率/缩放/帧率/触摸/透明度等）
                    pendingJavaSettingsGame = game
                } else {
                    onOpenGame(game)
                }
            },
            onCustomIcon = {
                longPressGame = null
                pendingIconGame = game
                runCatching { iconPickerLauncher.launch(arrayOf("image/*")) }
            },
            onPickCover = {
                longPressGame = null
                pendingCoverGame = game
            },
            onToggleFavorite = {
                longPressGame = null
                try {
                    RomStore.toggleFavorite(context, game.id)
                    onGamesChanged()
                } catch (_: Exception) { }
            },
            onRename = {
                longPressGame = null
                pendingRenameGame = game
                renameText = game.customTitle?.takeIf { it.isNotBlank() } ?: game.title
            },
            onClear3dsSave = {
                longPressGame = null
                pendingClearSaveGame = game
            },
            onDelete = {
                longPressGame = null
                pendingDeleteGame = game
            }
        )
    }

    // Java 游戏专属设置弹窗（与 FSD 游戏库共用同一组件）
    pendingJavaSettingsGame?.let { game ->
        JavaGameSettingsDialog(
            game = game,
            onDismiss = { pendingJavaSettingsGame = null }
        )
    }

    // 封面候选选择弹窗（手动输入关键词搜索 + 模糊匹配，点选即设为正式封面）
    pendingCoverGame?.let { game ->
        CoverCandidateDialog(
            game = game,
            onDismiss = { pendingCoverGame = null },
            onPicked = {
                pendingCoverGame = null
                onGamesChanged()
                statusMsg = "Capa atualizada"
            },
            onError = { pendingCoverGame = null }
        )
    }

    // 3DS 存档清除确认弹窗（建档卡死急救，Azahar sdmc title 存档目录）
    pendingClearSaveGame?.let { game ->
        AlertDialog(
            onDismissRequest = { pendingClearSaveGame = null },
            title = { Text("Apagar save do 3DS", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Apagar os dados de save do 3DS de \"${game.customTitle?.takeIf { it.isNotBlank() } ?: game.title}\"?\n\n" +
                        "· Apaga apenas o save deste jogo no sdmc do Azahar (title/…/data)," +
                        "O jogo e os outros jogos não são afetados;\n" +
                        "· Na próxima vez que entrar no jogo, o save será criado novamente (resgate para jogos que travam ao criar o save);\n" +
                        "· Esta ação não pode ser desfeita e o progresso do save atual será perdido."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val g = game
                    pendingClearSaveGame = null
                    scope.launch(Dispatchers.IO) {
                        val repair = com.nesstation.app.core.storage.AzaharSaveDataRepair
                        // 先从 ROM（NCCH 头 / 已安装路径）解析 Title ID
                        val tid = repair.parseTitleId(context, g.romPath)
                        val ok = tid != null && repair.clearGameSaveData(context, tid)
                        withContext(Dispatchers.Main) {
                            statusMsg = if (tid == null) {
                                "Não foi possível determinar o Title ID deste jogo (${g.romPath?.substringAfterLast('/') ?: "?"}），" +
                                    "Não foi possível localizar o diretório do save."
                            } else if (ok) {
                                "Save do 3DS de \"${g.customTitle?.takeIf { it.isNotBlank() } ?: g.title}\" apagado" +
                                    "(Title ID $tid). O save será criado novamente na próxima entrada."
                            } else {
                                "Este jogo não tem dados de save para apagar no momento (Title ID $tid)."
                            }
                        }
                    }
                }) { Text("Limpar", color = Neon.Red) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearSaveGame = null }) { Text(context.getString(R.string.ui_cancel)) }
            }
        )
    }

    // 重命名
    pendingRenameGame?.let { game ->
        AlertDialog(
            onDismissRequest = { pendingRenameGame = null },
            title = { Text("Renomear jogo", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Só o nome de exibição será alterado; o arquivo ROM não será modificado.", fontSize = 12.sp, color = Color(0xFF666666))
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        label = { Text("Nome de exibição") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = renameText.trim()
                    try {
                        // 空白 = 恢复默认标题（与 FSD 游戏库行为一致）
                        RomStore.setCustomTitle(context, game.id, t.takeIf { it.isNotEmpty() })
                        onGamesChanged()
                    } catch (_: Exception) { }
                    pendingRenameGame = null
                }) { Text(context.getString(R.string.ui_save)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRenameGame = null }) { Text(context.getString(R.string.ui_cancel)) }
            }
        )
    }

    // 删除确认
    pendingDeleteGame?.let { game ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGame = null },
            title = { Text("Excluir o jogo?", fontWeight = FontWeight.Bold) },
            text = {
                Text("\"${game.customTitle?.takeIf { it.isNotBlank() } ?: game.title}\" será removido da biblioteca.\n(O arquivo ROM não será excluído e pode ser importado novamente a qualquer momento.)")
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        // Java 游戏走 JavaGameStore（连带删除 JAR/配置），
                        // 其余走 RomStore（只移库记录）
                        if (game.platform == GamePlatform.JAVA) {
                            JavaGameStore.deleteGame(context, game)
                        } else {
                            RomStore.remove(context, game.id)
                        }
                        onGamesChanged()
                    } catch (_: Exception) { }
                    pendingDeleteGame = null
                }) { Text(context.getString(R.string.ui_delete), color = Neon.Red) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteGame = null }) { Text(context.getString(R.string.ui_cancel)) }
            }
        )
    }
}

// =====================================================================
// 私有组件
// =====================================================================

/** 核心列表条目（platform=null 表示「全部」）。 */
private data class NeonCoreEntry(
    val platform: GamePlatform?,
    val label: String,
    val count: Int
)

/** 左侧核心列表：全部 + 各平台（图标 + 名称 + 数量徽标），选中青色辉光弹出。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NeonCoreSidebar(
    entries: List<NeonCoreEntry>,
    selected: GamePlatform?,
    searching: Boolean,
    onSelect: (GamePlatform?) -> Unit,
    onLongPress: (GamePlatform?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(entries, key = { it.label }) { entry ->
            val isSelected = searching || entry.platform == selected
            val interaction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        // v8: selecionado só destaca (antes o deslocamento
                        // de 5px + escala 1.04 cortava o nome na borda).
                        if (isSelected) {
                            scaleX = 1.02f
                            scaleY = 1.02f
                        }
                    }
                    .background(
                        if (isSelected) Neon.BgPanelHi else Neon.BgPanel.copy(alpha = 0.55f),
                        neonChamfer(0.20f)
                    )
                    .border(
                        1.dp,
                        if (isSelected) Neon.Accent else Neon.Line,
                        neonChamfer(0.20f)
                    )
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = !searching,
                        onClick = { onSelect(entry.platform) },
                        onLongClick = { entry.platform?.let(onLongPress) }
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 选中指示菱形
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer { rotationZ = 45f }
                        .background(if (isSelected) Neon.Accent else Color.Transparent)
                )
                Spacer(Modifier.width(9.dp))
                Icon(
                    entry.platform?.let { neonPlatformIcon(it) } ?: Icons.Rounded.Home,
                    null,
                    tint = if (isSelected) Neon.Accent else Neon.TextDim,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    // v8: nome completo do emulador, sem cortar com "..." —
                    // até 3 linhas (o nome cabe inteiro na lateral).
                    Text(
                        entry.label,
                        color = if (isSelected) Neon.TextHi else Neon.Text,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                    entry.platform?.let {
                        Text(
                            platformEra(it),
                            color = Neon.TextDim,
                            fontSize = 8.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    entry.count.toString(),
                    color = if (isSelected) Neon.Accent else Neon.TextDim,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** 封面流底部信息条（★ 透明底无黑块：文字描影直接叠在封面/倒影上，
 *  后绘制永远在封面之前；游戏名 13sp 小巧不拓场面）。 */
@Composable
private fun NeonLibraryInfoBar(
    game: GameEntry,
    index: Int,
    total: Int,
    modifier: Modifier = Modifier
) {
    val title = game.customTitle?.takeIf { it.isNotBlank() } ?: game.title
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 游戏名：透明底 + 描影（★ 不再包黑块横幅）
        Text(
            title,
            color = Neon.TextHi,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = neonShadowTextStyle(),
            modifier = Modifier.weight(1f, fill = false)
        )
        // 平台徽章（青色小标）
        Box(
            modifier = Modifier
                .background(Neon.Accent.copy(alpha = 0.16f), neonChamfer(0.5f))
                .border(1.dp, Neon.AccentDim, neonChamfer(0.5f))
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                game.platform.displayName,
                color = Neon.Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.weight(1f))
        // N of M 计数：透明底 + 描影（★ 去黑块）
        Text(
            "$index of $total",
            color = Neon.Accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = neonShadowTextStyle()
        )
    }
}

/** 长按游戏的操作菜单（Neon 深色切角弹窗）——与 FSD 游戏库长按菜单完全对齐（8 项）。 */
@Composable
private fun NeonGameOptionsMenu(
    game: GameEntry,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onGameSettings: () -> Unit,
    onCustomIcon: () -> Unit,
    onPickCover: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onClear3dsSave: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF2050712),
            modifier = Modifier.fillMaxWidth(0.86f)
        ) {
            Column(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .heightIn(max = 420.dp)
            ) {
                Text(
                    game.customTitle?.takeIf { it.isNotBlank() } ?: game.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Neon.TextHi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .weight(1f, fill = false)
                ) {
                    NeonMenuOption(context.getString(R.string.ui_start_game)) { onDismiss(); onPlay() }
                    NeonMenuOption(context.getString(R.string.ui_game_settings)) { onDismiss(); onGameSettings() }
                    NeonMenuOption(context.getString(R.string.ui_custom_icon)) { onDismiss(); onCustomIcon() }
                    // 封面候选选择：中文名/模糊命名搜不到满意封面时手动搜索指定
                    NeonMenuOption(context.getString(R.string.ui_pick_cover)) { onDismiss(); onPickCover() }
                    NeonMenuOption(if (game.isFavorite) context.getString(R.string.ui_unfavorite) else context.getString(R.string.ui_favorite)) { onDismiss(); onToggleFavorite() }
                    NeonMenuOption(context.getString(R.string.ui_rename)) { onDismiss(); onRename() }
                    // 3DS 存档急救（建档卡死兑底）：删除 Azahar sdmc 里该游戏的
                    // title 存档目录，下次进游戏重新完整建档
                    if (game.platform == GamePlatform.N3DS) {
                        NeonMenuOption("Apagar save do 3DS (resgate para travamento na criação do save)", danger = true) {
                            onDismiss(); onClear3dsSave()
                        }
                    }
                    NeonMenuOption(context.getString(R.string.ui_delete_game), danger = true) { onDismiss(); onDelete() }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    TextButton(onClick = onDismiss) { Text(context.getString(R.string.ui_close), color = Neon.TextDim) }
                }
            }
        }
    }
}

/** 菜单选项行（Neon 深色）。 */
@Composable
private fun NeonMenuOption(
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(
                    if (danger) Neon.Red else Neon.Accent,
                    androidx.compose.foundation.shape.CircleShape
                )
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = if (danger) Neon.Red else Neon.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

// =====================================================================
// SAF 小工具（本地私有版本）
// =====================================================================

/** 查询 content:// URI 的显示名。 */
private fun neonQueryDisplayName(uri: Uri): String? {
    return try {
        val context = com.nesstation.app.NesApp.get() ?: return null
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
        }
    } catch (_: Exception) {
        uri.lastPathSegment
    }
}

/** 从 tree URI 提取文件夹名（DOS 标题用）。 */
private fun neonFolderNameFromTreeUri(treeUri: Uri): String {
    return try {
        val paths = treeUri.pathSegments
        val treeIdx = paths.indexOf("tree")
        if (treeIdx < 0 || treeIdx + 1 >= paths.size) return ""
        val treeDocId = Uri.decode(paths[treeIdx + 1])
        val afterColon = treeDocId.substringAfter(':')
        val afterSlash = afterColon.substringAfterLast('/')
        afterSlash.ifBlank { treeDocId.substringAfterLast(':').ifBlank { treeDocId } }
    } catch (_: Exception) {
        ""
    }
}

// =====================================================================
// v8: visões novas da biblioteca — Grade e Lista compacta.
// São 2 jeitos COMPLETOS de ver o emulador (como FSD e Neon), não só
// variação de ícone: mostram todos os jogos de todos os sistemas, com
// toque para abrir e long-press para as opções do jogo. O nome do
// emulador (lateral) e o nome editável são os mesmos dos outros estilos
// (SystemIconPrefs, um único nome por sistema). No tema AMOLED o fundo
// é preto puro e os textos continuam claros.
// =====================================================================

/** Grade de capas grandes (capas 3:4 + título + sigla do sistema). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NeonLibraryGridView(
    games: List<GameEntry>,
    cache: android.util.LruCache<String, android.graphics.Bitmap>,
    onOpenGame: (GameEntry) -> Unit,
    onLongPressGame: (GameEntry) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        lazyGridItems(games, key = { it.id }) { game ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.combinedClickable(
                    onClick = { onOpenGame(game) },
                    onLongClick = { onLongPressGame(game) }
                )
            ) {
                NeonCoverCard(
                    game = game,
                    cache = cache,
                    glow = 0f,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.75f)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    game.customTitle?.takeIf { it.isNotBlank() } ?: game.title,
                    color = Neon.TextHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
                Text(
                    game.platform.displayName,
                    color = Neon.Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Lista compacta: capa pequena + título + sistema + última sessão/tempo. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NeonLibraryCompactView(
    games: List<GameEntry>,
    cache: android.util.LruCache<String, android.graphics.Bitmap>,
    isPureBlack: Boolean,
    onOpenGame: (GameEntry) -> Unit,
    onLongPressGame: (GameEntry) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(games, key = { it.id }) { game ->
            val title = game.customTitle?.takeIf { it.isNotBlank() } ?: game.title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isPureBlack) Color(0xFF0D0D0D) else Neon.BgPanel.copy(alpha = 0.55f),
                        neonChamfer(0.20f)
                    )
                    .border(1.dp, Neon.Line, neonChamfer(0.20f))
                    .combinedClickable(
                        onClick = { onOpenGame(game) },
                        onLongClick = { onLongPressGame(game) }
                    )
                    .padding(8.dp)
            ) {
                NeonCoverCard(
                    game = game,
                    cache = cache,
                    glow = 0f,
                    modifier = Modifier.size(52.dp, 70.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Neon.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(Neon.Accent.copy(alpha = 0.16f), neonChamfer(0.5f))
                                .border(1.dp, Neon.AccentDim, neonChamfer(0.5f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                game.platform.displayName,
                                color = Neon.Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Última sessão ${neonFormatLastPlayed(game.lastPlayedAt)}",
                            color = Neon.TextDim, fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Tempo de jogo ${neonFormatPlayTime(game.playTimeMs)}",
                        color = Neon.TextDim, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (game.isFavorite) {
                    Text("★", color = Neon.Gold, fontSize = 16.sp)
                }
            }
        }
    }
}
