package com.nesstation.app.ui.neon

import android.Manifest
import com.nesstation.app.R
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.PadLayout
import com.nesstation.app.core.storage.PadLayoutStore
import com.nesstation.app.core.engine.NesEngine
import com.nesstation.app.core.engine.SnesEngine
import com.nesstation.app.core.engine.GbaEngine
import com.nesstation.app.ui.components.AppBackgroundState
import com.nesstation.app.ui.settings.CoreSettingsPanel

/**
 * ★★ Neon 3D 总设置（完全重制版）★★
 *
 * 结构：左侧分类导航（外观/视频/显示/性能/输入/存储/核心设置/关于）+
 * 右侧设置面板（Neon 深色切角卡片）。核心子页复用 [CoreSettingsPanel]
 * （共享行组件已 Neon 风格化，视觉统一）。
 *
 * 功能与 FSD 设置页一一对应，零缺失：主界面风格切换（FSD ↔ Neon）、
 * 全局背景、视频缩放/滤镜、横竖屏、高质量缩放/帧率、屏幕手柄/玩家切换/
 * 按键映射、存档方式/存储权限/应用详情、14 核心设置入口、关于。
 */
@Composable
fun NeonSettingsScreen(
    onBack: () -> Unit,
    onOpenKeyMap: () -> Unit,
    onOpenTurnipSearch: () -> Unit = {}
) {
    val context = LocalContext.current
    var padLayout by remember { mutableStateOf(PadLayoutStore.load(context)) }
    var dialogText by remember { mutableStateOf<String?>(null) }
    NeonUi.ensureLoaded(context)

    // 当前分类（null=主页概览）；核心子页由「核心设置」分类内的条目进入
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedCore by remember { mutableStateOf<GamePlatform?>(null) }

    val isTv = remember {
        !context.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_TOUCHSCREEN
        )
    }

    fun applyOrientation(orientation: String) {
        val activity = context as? android.app.Activity ?: return
        activity.requestedOrientation = when (orientation) {
            "landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
    }
    LaunchedEffect(Unit) { applyOrientation(padLayout.screenOrientation) }

    /** 应用设置到已加载引擎（与 FSD 设置页同一套逻辑）。 */
    fun updateLayout(new: PadLayout) {
        if (new.homeBackgroundUri != padLayout.homeBackgroundUri ||
            new.homeBackgroundIsVideo != padLayout.homeBackgroundIsVideo
        ) {
            AppBackgroundState.update(new.homeBackgroundUri, new.homeBackgroundIsVideo)
        }
        padLayout = new
        PadLayoutStore.save(context, new)
        val nesEngine = NesEngine.get()
        if (nesEngine.isLoaded) {
            nesEngine.setCoreOption("fceumm_ntsc_filter", new.ntscFilter)
            nesEngine.setCoreOption("fceumm_palette", new.palette)
            nesEngine.setCoreOption("fceumm_region", new.region)
            nesEngine.setCoreOption("fceumm_overclocking", new.overclocking)
            val cropVal = if (new.cropOverscan == "enabled") "8" else "0"
            nesEngine.setCoreOption("fceumm_overscan_h_left", cropVal)
            nesEngine.setCoreOption("fceumm_overscan_h_right", cropVal)
            nesEngine.setCoreOption("fceumm_overscan_v_top", cropVal)
            nesEngine.setCoreOption("fceumm_overscan_v_bottom", cropVal)
            nesEngine.setVideoFilter(neonFilterValue(new.videoFilter))
        }
        val snesEngine = SnesEngine.get()
        if (snesEngine.isLoaded) {
            snesEngine.setVideoFilter(neonFilterValue(new.videoFilter))
        }
        val gbaEngine = GbaEngine.get()
        if (gbaEngine.isLoaded) {
            gbaEngine.setVideoFilter(neonFilterValue(new.videoFilter))
        }
    }

    // ---- 权限 / 选择器 ----
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        dialogText = if (result.values.any { it }) context.getString(R.string.ui_storage_granted)
        else "Permissão negada. Você pode usar o botão \"Importar ROM\" da biblioteca para importar pelo seletor de arquivos do sistema, sem precisar da permissão de armazenamento."
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    val intent = Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    context.startActivity(intent)
                }
            } else {
                dialogText = context.getString(R.string.ui_all_files_granted)
            }
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
    }

    val bgImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        updateLayout(padLayout.copy {
            homeBackgroundUri = uri.toString()
            homeBackgroundIsVideo = false
        })
        dialogText = context.getString(R.string.ui_bg_updated_image)
    }
    val bgVideoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) { }
        updateLayout(padLayout.copy {
            homeBackgroundUri = uri.toString()
            homeBackgroundIsVideo = true
        })
        dialogText = context.getString(R.string.ui_bg_updated_video)
    }

    fun openAppSettings() {
        val intent = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        context.startActivity(intent)
    }

    // ---- 分类定义 ----
    data class SettingsCat(val key: String, val label: String, val icon: ImageVector, val accent: Color)
    val categories = listOf(
        SettingsCat("appearance", context.getString(R.string.ui_appearance), Icons.Rounded.Palette, Neon.Accent),
        SettingsCat("video", context.getString(R.string.ui_video), Icons.Rounded.Tune, Neon.Blue),
        SettingsCat("display", "Exibir", Icons.Rounded.Speed, Neon.Green),
        SettingsCat("performance", context.getString(R.string.ui_performance), Icons.Rounded.Percent, Neon.Gold),
        SettingsCat("input", context.getString(R.string.ui_input), Icons.Rounded.Gamepad, Neon.BtnX),
        SettingsCat("storage", context.getString(R.string.ui_storage), Icons.Rounded.Dns, Neon.Purple),
        SettingsCat("cores", context.getString(R.string.ui_core_settings), Icons.Rounded.Memory, Neon.Red),
        SettingsCat("about", context.getString(R.string.ui_about), Icons.Rounded.Info, Neon.Text)
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (!AppBackgroundState.active) NeonBackdrop()

        Column(modifier = Modifier.fillMaxSize()) {
            // ===== 顶栏 =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack, null,
                    tint = Neon.TextHi,
                    modifier = Modifier
                        .size(38.dp)
                        .clickable {
                            if (selectedCore != null) selectedCore = null
                            else if (selectedCategory != null) selectedCategory = null
                            else onBack()
                        }
                        .padding(8.dp)
                )
                Column {
                    Text(
                        when {
                            selectedCore != null -> "Configurações do núcleo ${selectedCore!!.displayName}"
                            selectedCategory != null -> categories.firstOrNull { it.key == selectedCategory }?.label ?: context.getString(R.string.ui_settings)
                            else -> context.getString(R.string.ui_settings)
                        },
                        color = Neon.TextHi, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "SETTINGS · NEON",
                        color = Neon.Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp
                    )
                }
            }

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // ===== 左侧分类导航 =====
                LazyColumn(
                    modifier = Modifier
                        .width(158.dp)
                        .fillMaxHeight()
                        .padding(start = 12.dp, top = 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(categories, key = { it.key }) { cat ->
                        val isSelected = selectedCategory == cat.key && selectedCore == null
                        val interaction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { if (isSelected) { scaleX = 1.03f; scaleY = 1.03f; translationX = 4f } }
                                .background(
                                    if (isSelected) Neon.BgPanelHi else Neon.BgPanel.copy(alpha = 0.55f),
                                    neonChamfer(0.22f)
                                )
                                .border(
                                    1.dp, if (isSelected) cat.accent else Neon.Line, neonChamfer(0.22f)
                                )
                                .clickable(interactionSource = interaction, indication = null) {
                                    selectedCategory = if (isSelected) null else cat.key
                                    selectedCore = null
                                }
                                .padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(cat.icon, cat.label, tint = if (isSelected) cat.accent else Neon.TextDim,
                                modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(9.dp))
                            Text(
                                cat.label,
                                color = if (isSelected) Neon.TextHi else Neon.Text,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // ===== 右侧内容面板 =====
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    // ★★★ 闪退根治（本轮，回应用户"总设置里所有核心设置都进不去，
                    //   都会闪退"）★★★
                    // CoreSettingsPanel 内部是 LazyColumn —— 绝不能放进带
                    // verticalScroll 的 Column（子项以无穷高度约束测量，
                    // Compose 运行时直接抛 IllegalStateException：
                    // "Vertically scrollable component was measured with an
                    // infinity maximum height constraints"）。旧结构把核心
                    // 子页也包进了下面的滚动 Column → Neon 模式下点任何一个
                    // 核心设置都闪退（FSD 设置页没包，所以只有 Neon 崩）。
                    // 现在核心子页直接铺在 Box 里（自滚动），分类内容才用
                    // 滚动 Column。
                    if (selectedCore != null) {
                        CoreSettingsPanel(
                            platform = selectedCore!!,
                            padLayout = padLayout,
                            updateLayout = ::updateLayout
                        )
                    } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        when {
                            // --- 分类内容 ---
                            selectedCategory == "appearance" -> NeonSettingsSection(context.getString(R.string.ui_appearance)) {
                                NeonDropdownRow(
                                    context.getString(R.string.ui_home_style),
                                    listOf(
                                        "fsd" to context.getString(R.string.ui_style_fsd),
                                        "neon" to context.getString(R.string.ui_style_neon)
                                    ),
                                    NeonUi.style
                                ) {
                                    NeonUi.set(context, it)
                                    padLayout = PadLayoutStore.load(context)
                                }
                                NeonSettingsRow(
                                    context.getString(R.string.ui_app_background),
                                    when {
                                        padLayout.homeBackgroundUri.isEmpty() -> "Fundo padrão do espaço profundo"
                                        padLayout.homeBackgroundIsVideo -> context.getString(R.string.ui_bg_custom_video)
                                        else -> context.getString(R.string.ui_bg_custom_image)
                                    }
                                ) { }
                                NeonSettingsRow(context.getString(R.string.ui_set_bg_image), context.getString(R.string.ui_set_bg_image_hint)) {
                                    runCatching { bgImagePicker.launch(arrayOf("image/*")) }
                                        .onFailure { dialogText = "Não foi possível abrir o seletor: ${it.message}" }
                                }
                                NeonSettingsRow(context.getString(R.string.ui_set_bg_video), context.getString(R.string.ui_set_bg_video_hint)) {
                                    runCatching { bgVideoPicker.launch(arrayOf("video/*")) }
                                        .onFailure { dialogText = "Não foi possível abrir o seletor: ${it.message}" }
                                }
                                NeonSettingsRow(context.getString(R.string.ui_restore_bg), "Restaurar o fundo Neon do espaço profundo") {
                                    if (padLayout.homeBackgroundUri.isNotEmpty()) {
                                        updateLayout(padLayout.copy {
                                            homeBackgroundUri = ""
                                            homeBackgroundIsVideo = false
                                        })
                                        dialogText = context.getString(R.string.ui_bg_restored)
                                    } else {
                                        dialogText = context.getString(R.string.ui_bg_already_default)
                                    }
                                }
                            }
                            selectedCategory == "video" -> NeonSettingsSection(context.getString(R.string.ui_video)) {
                                NeonDropdownRow(context.getString(R.string.ui_video_scale),
                                    listOf(
                                        "stretch" to context.getString(R.string.ui_scale_stretch),
                                        "4:3" to "4:3",
                                        "3:2" to context.getString(R.string.ui_scale_3_2),
                                        "8:7" to context.getString(R.string.ui_scale_8_7),
                                        "16:9" to "16:9",
                                        "custom" to context.getString(R.string.ui_scale_custom)
                                    ),
                                    padLayout.videoScale
                                ) { updateLayout(padLayout.copy { videoScale = it }) }
                                NeonDropdownRow(context.getString(R.string.ui_video_filter),
                                    listOf(
                                        "none" to context.getString(R.string.ui_off), "scanline" to context.getString(R.string.ui_filter_scanline), "crt" to "CRT",
                                        "dot" to context.getString(R.string.ui_filter_dot), "xbr" to "XBR", "hq2x" to "HQ2X",
                                        "hq4x" to "HQ4X", "xbr_dot" to context.getString(R.string.ui_filter_xbr_dot), "4xbr" to "4XBR",
                                        "4xbr_dot" to context.getString(R.string.ui_filter_4xbr_dot), "hq4x_dot" to context.getString(R.string.ui_filter_hq4x_dot)
                                    ),
                                    padLayout.videoFilter
                                ) { updateLayout(padLayout.copy { videoFilter = it }) }
                            }
                            selectedCategory == "display" -> NeonSettingsSection("Exibir") {
                                NeonDropdownRow(context.getString(R.string.ui_orientation),
                                    listOf(
                                        "sensor" to context.getString(R.string.ui_orientation_auto),
                                        "landscape" to context.getString(R.string.ui_orientation_landscape),
                                        "portrait" to context.getString(R.string.ui_orientation_portrait)
                                    ),
                                    padLayout.screenOrientation
                                ) {
                                    updateLayout(padLayout.copy { screenOrientation = it })
                                    applyOrientation(it)
                                }
                            }
                            selectedCategory == "performance" -> NeonSettingsSection(context.getString(R.string.ui_performance)) {
                                NeonSwitchRow(
                                    context.getString(R.string.ui_hq_scaling),
                                    if (padLayout.highQualityScaling) context.getString(R.string.ui_hq_on) else context.getString(R.string.ui_hq_off),
                                    padLayout.highQualityScaling
                                ) { updateLayout(padLayout.copy { highQualityScaling = it }) }
                                NeonSwitchRow(
                                    context.getString(R.string.ui_show_fps),
                                    if (padLayout.showFps) context.getString(R.string.ui_on) else context.getString(R.string.ui_off),
                                    padLayout.showFps
                                ) { updateLayout(padLayout.copy { showFps = it }) }
                            }
                            selectedCategory == "input" -> NeonSettingsSection(context.getString(R.string.ui_input)) {
                                if (!isTv) {
                                    NeonSwitchRow(
                                        context.getString(R.string.ui_onscreen_pad),
                                        if (padLayout.showPad) "Exibir" else context.getString(R.string.ui_hide),
                                        padLayout.showPad
                                    ) { updateLayout(padLayout.copy { showPad = it }) }
                                    NeonSwitchRow(
                                        context.getString(R.string.ui_player_switch),
                                        if (padLayout.showPlayerSwitch) "Exibir" else context.getString(R.string.ui_hide),
                                        padLayout.showPlayerSwitch
                                    ) { updateLayout(padLayout.copy { showPlayerSwitch = it }) }
                                } else {
                                    NeonSettingsRow(context.getString(R.string.ui_onscreen_pad), context.getString(R.string.ui_tv_autohide)) { }
                                }
                                NeonSettingsRow(
                                    context.getString(R.string.ui_keymap),
                                    if (isTv) context.getString(R.string.ui_keymap_tv) else context.getString(R.string.ui_keymap_sub),
                                    showArrow = true
                                ) { onOpenKeyMap() }
                            }
                            selectedCategory == "storage" -> NeonSettingsSection(context.getString(R.string.ui_storage)) {
                                NeonDropdownRow(context.getString(R.string.ui_save_mode),
                                    listOf(
                                        "nesstation" to context.getString(R.string.ui_save_unified),
                                        "core_builtin" to context.getString(R.string.ui_save_romdir)
                                    ),
                                    padLayout.globalSaveMode
                                ) { updateLayout(padLayout.copy { globalSaveMode = it }) }
                                Text(
                                    "\"Diretório de saves unificado\" concentra os saves na pasta saves interna do aplicativo (NDS: <ID do jogo>.sav; outros núcleos: .srm)." +
                                        context.getString(R.string.ui_save_romdir_hint),
                                    color = Neon.TextDim,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                                NeonSettingsRow(context.getString(R.string.ui_storage_perm), context.getString(R.string.ui_tap_to_grant), showArrow = true) { requestStoragePermission() }
                                NeonSettingsRow(context.getString(R.string.ui_app_details), context.getString(R.string.ui_system_settings), showArrow = true) { openAppSettings() }
                                NeonSettingsRow(context.getString(R.string.ui_scan_rom), context.getString(R.string.ui_go_library_import)) {
                                    dialogText = context.getString(R.string.ui_go_library_hint)
                                }
                                // v7: busca de drivers Turnip no GitHub.
                                NeonSettingsRow(context.getString(R.string.v7_turnip_search_button), context.getString(R.string.v7_turnip_subtitle), showArrow = true) { onOpenTurnipSearch() }
                            }
                            selectedCategory == "cores" -> NeonSettingsSection(context.getString(R.string.ui_core_settings)) {
                                NeonSettingsRow("FC / NES", context.getString(R.string.ui_core_nes), showArrow = true) { selectedCore = GamePlatform.NES }
                                NeonSettingsRow("SFC / SNES", context.getString(R.string.ui_core_sfc), showArrow = true) { selectedCore = GamePlatform.SFC }
                                NeonSettingsRow("GB / GBA", context.getString(R.string.ui_core_gb), showArrow = true) { selectedCore = GamePlatform.GB }
                                NeonSettingsRow("MD / SEGA", context.getString(R.string.ui_core_md), showArrow = true) { selectedCore = GamePlatform.MD }
                                NeonSettingsRow("PCE / TG16", context.getString(R.string.ui_core_pce), showArrow = true) { selectedCore = GamePlatform.PCE }
                                NeonSettingsRow("DOS", context.getString(R.string.ui_core_dos), showArrow = true) { selectedCore = GamePlatform.DOS }
                                NeonSettingsRow("Arcade", "Núcleo FBNeo · rotação/pulo de quadros/NeoGeo", showArrow = true) { selectedCore = GamePlatform.ARCADE }
                                NeonSettingsRow("NDS / DSi", context.getString(R.string.ui_core_nds), showArrow = true) { selectedCore = GamePlatform.NDS }
                                NeonSettingsRow("PSX", context.getString(R.string.ui_core_psx), showArrow = true) { selectedCore = GamePlatform.PSX }
                                NeonSettingsRow("PS2", context.getString(R.string.ui_core_ps2), showArrow = true) { selectedCore = GamePlatform.PS2 }
                                NeonSettingsRow("Java / J2ME", context.getString(R.string.ui_core_java), showArrow = true) { selectedCore = GamePlatform.JAVA }
                                NeonSettingsRow("DC / Dreamcast", context.getString(R.string.ui_core_dc), showArrow = true) { selectedCore = GamePlatform.DC }
                                NeonSettingsRow("3DS", context.getString(R.string.ui_core_n3ds), showArrow = true) { selectedCore = GamePlatform.N3DS }
                                NeonSettingsRow("NGC / Wii", context.getString(R.string.ui_core_ngc), showArrow = true) { selectedCore = GamePlatform.NGCWII }
                                // ★★ Wii U（v7 补全）：与当年 PSP 同样的漏法 —— 子页
                                //   CoreSettingsPanel 本身就有完整 Wii U 分区（画面/性能、
                                //   音频、系统，cw* 门面键直调 NativeSettings），但入口
                                //   列表没加 → “核心设置没有加入wiiu设置”。现在补上
                                //   入口行（回应“核心设置没有加入wiiu设置”）。
                                NeonSettingsRow("Wii U", context.getString(R.string.ui_core_wiiu), showArrow = true) { selectedCore = GamePlatform.WIIU }
                                // ★★ PSP（v5 补全）：Neon UI 的核心设置入口此前漏了 PSP
                                //   （子页 CoreSettingsPanel 本身有 PSP 分区，但列表没有
                                //   入口 → “neon的ui核心设置缺少psp的”）。
                                NeonSettingsRow("PSP", "Núcleo PPSSPP · resolução/JIT/ampliação de texturas/analógico/online", showArrow = true) { selectedCore = GamePlatform.PSP }
                                // ★★ Switch（Eden）：密钥（assets 自动识别/手动选择）/
                                //   固件安装 / 自定义 GPU 驱动 / 画面性能 / 主机模式。
                                NeonSettingsRow("Switch", context.getString(R.string.ui_core_switch), showArrow = true) { selectedCore = GamePlatform.NSWITCH }
                            }
                            selectedCategory == "about" -> NeonSettingsSection(context.getString(R.string.ui_about)) {
                                NeonSettingsRow(context.getString(R.string.ui_version), "4.3") { }
                                NeonSettingsRow(
                                    context.getString(R.string.ui_cores),
                                    "FCEUmm · Snes9x · mGBA · Genesis-Plus-GX · Geargrafx · DOSBox-Pure · FBNeo · melonDS · PCSX-ReARMed · PCEE2 (PCSX2) · Flycast (DC/NAOMI) · PPSSPP (PSP) · Azahar (3DS) · Ishiiruka (NGC/WII) · Cemu-AZ (Wii U)"
                                ) { }
                                NeonSettingsRow(context.getString(R.string.ui_license), "MIT License", showArrow = true) {
                                    dialogText = "O NesStation é construído com os núcleos FCEUmm (NES), Snes9x (SFC), mGBA (GB/GBC/GBA), Genesis-Plus-GX (MD), Geargrafx (PCE), DOSBox-Pure (DOS), FBNeo (Arcade), melonDS (NDS), PCSX-ReARMed (PSX), PCEE2 / PCSX2 (PS2), Flycast (DC/NAOMI), Azahar / AzaharPlus (3DS), Ishiiruka / Dolphin (NGC/WII) e Cemu-AZ (Wii U), seguindo as respectivas licenças de código aberto."
                                }
                            }
                            // --- 默认概览：全部分类的快捷入口说明 ---
                            else -> {
                                NeonSettingsSection(context.getString(R.string.ui_settings)) {
                                    Text(
                                        "Escolha uma categoria à esquerda ou toque nas configurações frequentes abaixo:",
                                        color = Neon.TextDim, fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                    NeonSettingsRow(context.getString(R.string.ui_home_style), "Alternar entre FSD clássico ↔ nova interface Neon 3D", showArrow = true) {
                                        selectedCategory = "appearance"
                                    }
                                    NeonSettingsRow(context.getString(R.string.ui_keymap), "Personalizar botões por núcleo", showArrow = true) { onOpenKeyMap() }
                                    NeonSettingsRow(context.getString(R.string.ui_core_settings), "Opções exclusivas dos 16 núcleos de emulação", showArrow = true) {
                                        selectedCategory = "cores"
                                    }
                                }
                            }
                        }
                    }
                    } // else（非核心子页）分类内容滚动容器
                }
            }
        }
    }

    dialogText?.let { text ->
        AlertDialog(
            onDismissRequest = { dialogText = null },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { dialogText = null }) { Text(context.getString(R.string.ui_ok)) }
            }
        )
    }
}

// =====================================================================
// Neon 设置行组件
// =====================================================================

/** 设置分组面板（深色切角卡）。 */
@Composable
private fun NeonSettingsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            title,
            color = Neon.Text,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 10.dp, bottom = 3.dp)
        )
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xE60A1020))
                .border(1.dp, Neon.Line.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .padding(vertical = 2.dp)
        ) {
            content()
        }
    }
}

/** 设置行：标题 + 副标题 + 尾部（箭头），可点击。 */
@Composable
private fun NeonSettingsRow(
    title: String,
    subtitle: String? = null,
    showArrow: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = onClick != null
            ) { onClick?.invoke() }
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Neon.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(subtitle, color = Neon.TextDim, fontSize = 11.sp, maxLines = 2)
            }
        }
        if (showArrow) {
            // 注：icons 1.6.8 的 ChevronRight 无 AutoMirrored 变体（ArrowBack 才有），
            // 直接用 Rounded.ChevronRight。
            Icon(
                Icons.Rounded.ChevronRight, null,
                tint = Neon.TextDim, modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 开关设置行。 */
@Composable
private fun NeonSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Neon.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, color = Neon.TextDim, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Neon.AccentDim,
                uncheckedTrackColor = Color(0xFF1C3350)
            )
        )
    }
}

/** 下拉选择设置行。 */
@Composable
private fun NeonDropdownRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.find { it.first == selected }?.second ?: selected
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = Neon.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Box {
            Text(selectedLabel, color = Neon.Accent, fontSize = 13.sp)
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                // material3 1.2.1 的 DropdownMenu 尚无 containerColor 参数（1.3.0 才加），
                // 用内容层深色底实现同效果（系统浅色主题下也保持 Neon 深色菜单）。
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xF20A1020))
                ) {
                    options.forEach { (value, text) ->
                        DropdownMenuItem(
                            text = { Text(text, fontSize = 13.sp, color = Neon.Text) },
                            onClick = { onSelect(value); expanded = false }
                        )
                    }
                }
            }
        }
    }
}

/** 视频滤镜名 → 引擎数值（与 FSD 设置页同一映射）。 */
private fun neonFilterValue(filter: String): Int = when (filter) {
    "scanline" -> 1
    "crt" -> 2
    "dot" -> 3
    "xbr" -> 4
    "hq2x" -> 5
    "hq4x" -> 6
    "xbr_dot" -> 7
    "4xbr" -> 8
    "4xbr_dot" -> 9
    "hq4x_dot" -> 10
    else -> 0
}
