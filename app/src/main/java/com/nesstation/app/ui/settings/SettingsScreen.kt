package com.nesstation.app.ui.settings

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import android.content.pm.ActivityInfo
import com.nesstation.app.core.engine.EmulatorEngine
import com.nesstation.app.core.engine.NesEngine
import com.nesstation.app.core.engine.SnesEngine
import com.nesstation.app.core.engine.GbaEngine
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.PadLayoutStore
import com.nesstation.app.core.storage.LocaleHelper
import com.nesstation.app.core.storage.SettingsRepository
import com.nesstation.app.core.storage.SystemIconMode
import com.nesstation.app.core.storage.SystemIconPrefs
import com.nesstation.app.ui.components.AppBackgroundState
import com.nesstation.app.ui.components.PixelBackdrop
import com.nesstation.app.ui.neon.Neon
import com.nesstation.app.ui.neon.NeonUi
import com.nesstation.app.ui.theme.AppThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenKeyMap: () -> Unit,
    onOpenManual: () -> Unit = {},
    onOpenTurnipSearch: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenBiosManager: () -> Unit = {},
    onOpenGameProfiles: () -> Unit = {},
    onOpenAchievements: () -> Unit = {}
) {
    val context = LocalContext.current
    var padLayout by remember { mutableStateOf(PadLayoutStore.load(context)) }
    var dialogText by remember { mutableStateOf<String?>(null) }
    // 主界面风格全局状态（主页分发器共用；设置页读取前确保已从持久化载入）
    NeonUi.ensureLoaded(context)

    // v6: tema do app (system/light/dark/amoled) — DataStore, aplica na hora.
    val scope = rememberCoroutineScope()
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    val isAmoled = themeMode == AppThemeMode.AMOLED
    // v7: temas novos — Moderno (escuro, ciano + violeta) e Moderno AMOLED
    // (preto puro com os mesmos acentos). Os dois seguem o padrao da v6:
    // texto claro sobre fundo escuro/preto, nunca cinza escuro sobre preto.
    val isModern = themeMode == AppThemeMode.MODERN
    val isModernAmoled = themeMode == AppThemeMode.MODERN_AMOLED
    val isPureBlack = isAmoled || isModernAmoled
    // Cor de destaque dos interruptores no tema Moderno (ciano, no lugar
    // do vermelho NES do tema atual).
    val switchTrack = if (isModern || isModernAmoled) Color(0xFF0284C7) else Color(0xFFE74C3C)
    // v7: padrão global dos ícones de sistema na Biblioteca (console /
    // controle / sigla) — salvo em SharedPreferences (SystemIconPrefs).
    var iconMode by remember { mutableStateOf(SystemIconPrefs.getGlobalMode(context).name) }
    // Cor das notas de rodape: cinza escuro some no preto do AMOLED e no
    // ardosia escuro do Moderno.
    val noteColor = if (isPureBlack || isModern || AppBackgroundState.active) Color.White.copy(alpha = 0.72f) else Color(0xFF4A5568)

    // 当前打开的核心设置页（null = 设置主页）。点击「核心设置」里的某个
    // 核心后进入该核心的独立设置页，展示该核心专属的选项。
    var selectedCore by remember { mutableStateOf<GamePlatform?>(null) }

    // Detect TV mode — on TV the "屏幕手柄" toggle is hidden (the on-screen
    // pad is auto-hidden because there's no touchscreen).
    val isTv = remember {
        !context.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_TOUCHSCREEN
        )
    }

    // Apply orientation setting immediately
    fun applyOrientation(orientation: String) {
        val activity = context as? Activity ?: return
        activity.requestedOrientation = when (orientation) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR  // auto (sensor)
        }
    }

    // Apply orientation on first load
    LaunchedEffect(Unit) { applyOrientation(padLayout.screenOrientation) }

    fun updateLayout(new: com.nesstation.app.core.storage.PadLayout) {
        // 背景变更时立即同步全局背景状态（根布局 + 各页面无需等待 ON_RESUME）
        if (new.homeBackgroundUri != padLayout.homeBackgroundUri ||
            new.homeBackgroundIsVideo != padLayout.homeBackgroundIsVideo
        ) {
            AppBackgroundState.update(new.homeBackgroundUri, new.homeBackgroundIsVideo)
        }
        padLayout = new
        PadLayoutStore.save(context, new)
        // Apply core options to whichever engine(s) are currently loaded.
        // Previously this hard-coded NesEngine.get() which silently dropped
        // options when the user was playing a SNES or GBA game.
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
            // Apply video filter (frontend post-processing)
            val filterInt = when (new.videoFilter) {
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
            nesEngine.setVideoFilter(filterInt)
        }
        // SNES engine: apply video filter if loaded
        val snesEngine = SnesEngine.get()
        if (snesEngine.isLoaded) {
            val filterInt = when (new.videoFilter) {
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
            snesEngine.setVideoFilter(filterInt)
        }
        // GBA engine: apply video filter if loaded
        val gbaEngine = GbaEngine.get()
        if (gbaEngine.isLoaded) {
            val filterInt = when (new.videoFilter) {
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
            gbaEngine.setVideoFilter(filterInt)
        }
    }

    // Permission launcher for Android <= 10
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        dialogText = if (result.values.any { it }) {
            context.getString(R.string.ui_storage_granted)
        } else {
            context.getString(R.string.ui_permission_denied)
        }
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
            val permissions = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            permissionLauncher.launch(permissions)
        }
    }

    // SAF：主页背景图片/视频选择器（OpenDocument 支持持久化 URI 权限，
    // MediaPlayer / BitmapFactory 后续随时可读）。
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

    Box(modifier = Modifier.fillMaxSize().background(if (isPureBlack) Color.Black else Color.Transparent)) {
        // v7: no tema Moderno o fundo ardosia do MaterialTheme fica visivel
        // (sem o PixelBackdrop claro por cima); no preto puro tambem nao.
        if (!AppBackgroundState.active && !isPureBlack && !isModern) PixelBackdrop()
        // 自定义背景激活时，顶部标题/返回箭头改亮色，避免深色字盖在背景上看不清。
        val headerTint = if (AppBackgroundState.active || isPureBlack || isModern) Color.White else Color(0xFF1E2A3A)
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (selectedCore != null) selectedCore = null else onBack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = headerTint)
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    if (selectedCore == null) context.getString(R.string.ui_settings) else context.getString(R.string.ui_core_settings_of, selectedCore!!.displayName),
                    color = headerTint, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold
                )
            }

            if (selectedCore == null) {
                // === 设置主页 ===
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // === 语言 / Language / Idioma ===
                    // Troca de idioma do app (Português / English / Español).
                    // A escolha é salva e prevalece sobre a detecção automática
                    // do idioma do celular; aplicar recria a tela na hora.
                    item {
                        SettingsSection("Idioma / Language") {
                            DropdownRow(
                                context.getString(R.string.language_title),
                                listOf(
                                    LocaleHelper.LANG_AUTO to context.getString(R.string.language_auto),
                                    LocaleHelper.LANG_PT_BR to context.getString(R.string.language_portuguese),
                                    LocaleHelper.LANG_EN to context.getString(R.string.language_english),
                                    LocaleHelper.LANG_ES to context.getString(R.string.language_spanish)
                                ),
                                LocaleHelper.getSavedLanguage(context)
                            ) { code ->
                                LocaleHelper.saveLanguage(context, code)
                                (context as? Activity)?.recreate()
                            }
                            Text(
                                context.getString(R.string.language_note),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // === Tema (claro / escuro / AMOLED preto puro) ===
                    // v6: a escolha persiste em SettingsRepository.theme e
                    // aplica no app inteiro na hora (MainActivity coleta o
                    // flow); sem recriar a Activity.
                    item {
                        SettingsSection(context.getString(R.string.v6_theme_title)) {
                            DropdownRow(
                                context.getString(R.string.v6_theme_title),
                                listOf(
                                    AppThemeMode.SYSTEM to context.getString(R.string.v6_theme_system),
                                    AppThemeMode.LIGHT to context.getString(R.string.v6_theme_light),
                                    AppThemeMode.DARK to context.getString(R.string.v6_theme_dark),
                                    AppThemeMode.AMOLED to context.getString(R.string.v6_theme_amoled),
                                    AppThemeMode.MODERN to context.getString(R.string.v7_theme_modern),
                                    AppThemeMode.MODERN_AMOLED to context.getString(R.string.v7_theme_modern_amoled)
                                ),
                                themeMode
                            ) { code ->
                                scope.launch {
                                    try { SettingsRepository.setTheme(code) } catch (_: Exception) { }
                                }
                            }
                            Text(
                                context.getString(R.string.v6_theme_note),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            Text(
                                context.getString(R.string.v7_theme_note),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // === v7: ícones dos sistemas na Biblioteca ===
                    // Padrão global (console / controle / sigla). A Biblioteca
                    // lê o padrão ao abrir; o botão da Biblioteca alterna o
                    // mesmo padrão. O modo próprio de um sistema (long-press
                    // no ícone) prevalece sobre este padrão.
                    item {
                        SettingsSection(context.getString(R.string.v7_system_icons_title)) {
                            DropdownRow(
                                context.getString(R.string.v7_system_icons_title),
                                listOf(
                                    SystemIconMode.CONSOLE.name to context.getString(R.string.v7_mode_console),
                                    SystemIconMode.CONTROLLER.name to context.getString(R.string.v7_mode_controller),
                                    SystemIconMode.ABBREV.name to context.getString(R.string.v7_mode_abbrev)
                                ),
                                iconMode
                            ) { code ->
                                val mode = try {
                                    SystemIconMode.valueOf(code)
                                } catch (_: IllegalArgumentException) {
                                    SystemIconMode.CONSOLE
                                }
                                iconMode = mode.name
                                SystemIconPrefs.setGlobalMode(context, mode)
                            }
                            Text(
                                context.getString(R.string.v7_system_icons_note),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // === 通用视频 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_video)) {
                            DropdownRow(context.getString(R.string.ui_video_scale),
                                listOf(
                                    "stretch" to context.getString(R.string.ui_scale_stretch),
                                    "4:3" to "4:3",
                                    "3:2" to context.getString(R.string.ui_scale_3_2),
                                    "8:7" to context.getString(R.string.ui_scale_8_7),
                                    "16:9" to "16:9",
                                    "custom" to context.getString(R.string.ui_scale_custom)
                                ),
                                padLayout.videoScale
                            ) { updateLayout(padLayout.copy {videoScale = it}) }

                            DropdownRow(context.getString(R.string.ui_video_filter),
                                listOf("none" to context.getString(R.string.ui_off), "scanline" to context.getString(R.string.ui_filter_scanline), "crt" to "CRT", "dot" to context.getString(R.string.ui_filter_dot),
                                       "xbr" to "XBR", "hq2x" to "HQ2X", "hq4x" to "HQ4X", "xbr_dot" to context.getString(R.string.ui_filter_xbr_dot),
                                       "4xbr" to "4XBR", "4xbr_dot" to context.getString(R.string.ui_filter_4xbr_dot), "hq4x_dot" to context.getString(R.string.ui_filter_hq4x_dot)),
                                padLayout.videoFilter
                            ) { updateLayout(padLayout.copy {videoFilter = it}) }

                            // ★★ v7: geração de quadros — SÓ Switch (Eden, fluxo
                            //   óptico no Vulkan) e Wii U (Cemu, LSFG + Lossless.dll)
                            //   têm FG real. Nos núcleos 2D não há textura
                            //   acessível para interpolar (ver nota abaixo) — não
                            //   existe botão falso aqui: o toque abre as opções
                            //   do Switch, onde fica o controle real do Eden.
                            SettingsRow(
                                context.getString(R.string.v7_fg_title),
                                "Switch: " + (if (padLayout.edFrameGen == "true") context.getString(R.string.v7_fg_on) else context.getString(R.string.v7_fg_off)) +
                                    " · Wii U: " + (if (padLayout.cwFrameGen == "true") context.getString(R.string.v7_fg_on) else context.getString(R.string.v7_fg_off))
                            ) { selectedCore = GamePlatform.NSWITCH }
                            Text(
                                context.getString(R.string.v7_fg_note_2d),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // === Drivers Turnip (v7: busca no GitHub) ===
                    item {
                        SettingsSection(context.getString(R.string.v7_turnip_title)) {
                            SettingsRow(
                                context.getString(R.string.v7_turnip_search_button),
                                context.getString(R.string.v7_turnip_subtitle)
                            ) { onOpenTurnipSearch() }
                        }
                    }
                    // === v7: backup, BIOS, perfis por jogo e conquistas ===
                    item {
                        SettingsSection(context.getString(R.string.v7_backup_settings_title)) {
                            SettingsRow(context.getString(R.string.v7_backup_settings_title), context.getString(R.string.v7_backup_settings_sub), trailing = { Arrow() }) { onOpenBackup() }
                            SettingsRow(context.getString(R.string.v7_bios_settings_title), context.getString(R.string.v7_bios_settings_sub), trailing = { Arrow() }) { onOpenBiosManager() }
                            SettingsRow(context.getString(R.string.v7_profile_settings_title), context.getString(R.string.v7_profile_settings_sub), trailing = { Arrow() }) { onOpenGameProfiles() }
                            SettingsRow(context.getString(R.string.v7_ach_settings_title), context.getString(R.string.v7_ach_settings_sub), trailing = { Arrow() }) { onOpenAchievements() }
                        }
                    }

                    // === 核心设置入口 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_core_settings)) {
                            SettingsRow("FC / NES", context.getString(R.string.ui_core_nes), trailing = { Arrow() }) { selectedCore = GamePlatform.NES }
                            SettingsRow("SFC / SNES", context.getString(R.string.ui_core_sfc), trailing = { Arrow() }) { selectedCore = GamePlatform.SFC }
                            SettingsRow("GB / GBA", context.getString(R.string.ui_core_gb), trailing = { Arrow() }) { selectedCore = GamePlatform.GB }
                            SettingsRow("MD / SEGA", context.getString(R.string.ui_core_md), trailing = { Arrow() }) { selectedCore = GamePlatform.MD }
                            SettingsRow("PCE / TG16", context.getString(R.string.ui_core_pce), trailing = { Arrow() }) { selectedCore = GamePlatform.PCE }
                            SettingsRow("DOS", context.getString(R.string.ui_core_dos), trailing = { Arrow() }) { selectedCore = GamePlatform.DOS }
                            SettingsRow("Arcade", context.getString(R.string.ui_core_arcade), trailing = { Arrow() }) { selectedCore = GamePlatform.ARCADE }
                            SettingsRow("NDS / DSi", context.getString(R.string.ui_core_nds), trailing = { Arrow() }) { selectedCore = GamePlatform.NDS }
                            SettingsRow("PSX", context.getString(R.string.ui_core_psx), trailing = { Arrow() }) { selectedCore = GamePlatform.PSX }
                            SettingsRow("PS2", context.getString(R.string.ui_core_ps2), trailing = { Arrow() }) { selectedCore = GamePlatform.PS2 }
                            SettingsRow("Java / J2ME", context.getString(R.string.ui_core_java), trailing = { Arrow() }) { selectedCore = GamePlatform.JAVA }
                            SettingsRow("DC / Dreamcast", context.getString(R.string.ui_core_dc), trailing = { Arrow() }) { selectedCore = GamePlatform.DC }
                            SettingsRow("3DS", context.getString(R.string.ui_core_n3ds), trailing = { Arrow() }) { selectedCore = GamePlatform.N3DS }
                            SettingsRow("NGC / Wii", context.getString(R.string.ui_core_ngc), trailing = { Arrow() }) { selectedCore = GamePlatform.NGCWII }
                            // ★★ Wii U（v7 补全）：FSD 经典设置页的核心设置入口漏了
                            //   Wii U（子页 CoreSettingsPanel 本身有完整 Wii U 分区）
                            //   —— 与 Neon 设置页同批修复。
                            SettingsRow("Wii U", context.getString(R.string.ui_core_wiiu), trailing = { Arrow() }) { selectedCore = GamePlatform.WIIU }
                            SettingsRow("PSP", context.getString(R.string.ui_core_psp), trailing = { Arrow() }) { selectedCore = GamePlatform.PSP }
                            // ★★ Switch（Eden 源码核心）：密钥/固件/驱动管理 +
                            //   画面性能全套（ed* 门面键 → NativeConfig）。
                            SettingsRow("Switch", context.getString(R.string.ui_core_switch), trailing = { Arrow() }) { selectedCore = GamePlatform.NSWITCH }
                        }
                    }

                    // === 显示 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_display)) {
                            DropdownRow(context.getString(R.string.ui_orientation),
                                listOf("sensor" to context.getString(R.string.ui_orientation_auto), "landscape" to context.getString(R.string.ui_orientation_landscape), "portrait" to context.getString(R.string.ui_orientation_portrait)),
                                padLayout.screenOrientation
                            ) {
                                updateLayout(padLayout.copy {screenOrientation = it})
                                applyOrientation(it)
                            }
                        }
                    }

                    // === 性能(缩放) ===
                    item {
                        SettingsSection(context.getString(R.string.ui_performance)) {
                            // High-quality scaling toggle — controls native surface buffer geometry.
                            // false (default): source-res buffer + GPU upscale = fast (recommended for TV)
                            // true: display-res buffer + CPU scale = sharp (recommended for phones)
                            SettingsRow(
                                context.getString(R.string.ui_hq_scaling),
                                if (padLayout.highQualityScaling) context.getString(R.string.ui_hq_on) else context.getString(R.string.ui_hq_off),
                                showSubtitle = true,
                                trailing = {
                                    Switch(checked = padLayout.highQualityScaling, onCheckedChange = {
                                        updateLayout(padLayout.copy {highQualityScaling = it})
                                    }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = switchTrack))
                                }
                            )
                            // 全局 FPS 显示 —— 游戏画面左上角实时显示模拟帧率
                            SettingsRow(
                                context.getString(R.string.ui_show_fps),
                                if (padLayout.showFps) context.getString(R.string.ui_on) else context.getString(R.string.ui_off),
                                showSubtitle = true,
                                trailing = {
                                    Switch(checked = padLayout.showFps, onCheckedChange = {
                                        updateLayout(padLayout.copy {showFps = it})
                                    }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = switchTrack))
                                }
                            )
                        }
                    }

                    // === 输入 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_input)) {
                            // On TV the on-screen gamepad is useless (no touchscreen)
                            // and auto-hidden in EmulatorScreen — hide the toggle too
                            // so the user isn't confused about why it has no effect.
                            if (!isTv) {
                                SettingsRow(context.getString(R.string.ui_onscreen_pad), if (padLayout.showPad) context.getString(R.string.ui_show) else context.getString(R.string.ui_hide),
                                    showSubtitle = false,
                                    trailing = {
                                        Switch(checked = padLayout.showPad, onCheckedChange = {
                                            updateLayout(padLayout.copy {showPad = it})
                                        }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = switchTrack))
                                    }
                                )
                                // 1P/2P/3P/4P 玩家切换悬浮球（小圆形、可拖动）
                                SettingsRow(context.getString(R.string.ui_player_switch), if (padLayout.showPlayerSwitch) context.getString(R.string.ui_show) else context.getString(R.string.ui_hide),
                                    showSubtitle = false,
                                    trailing = {
                                        Switch(checked = padLayout.showPlayerSwitch, onCheckedChange = {
                                            updateLayout(padLayout.copy {showPlayerSwitch = it})
                                        }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = switchTrack))
                                    }
                                )
                            } else {
                                SettingsRow(context.getString(R.string.ui_onscreen_pad), context.getString(R.string.ui_tv_autohide),
                                    showSubtitle = false,
                                    trailing = { ValueText("TV") }
                                )
                            }
                            SettingsRow(context.getString(R.string.ui_keymap), if (isTv) context.getString(R.string.ui_keymap_tv) else context.getString(R.string.ui_keymap_sub), trailing = { Arrow() }) { onOpenKeyMap() }
                            // Controles físicos conectados (USB-C/OTG e Bluetooth).
                            // O Android entrega os dois transportes como KeyEvent,
                            // então o mapeamento em "按键映射" vale para ambos.
                            val gamepads = GamepadStatus.connectedGamepads()
                            SettingsRow(
                                context.getString(R.string.gamepad_title),
                                if (gamepads.isEmpty()) context.getString(R.string.gamepad_none)
                                else context.getString(R.string.gamepad_connected, gamepads.joinToString(", ")),
                                trailing = { ValueText(if (gamepads.isEmpty()) "—" else "${gamepads.size}") }
                            ) { dialogText = context.getString(R.string.gamepad_hint) }
                        }
                    }

                    // === 存储 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_storage)) {
                            // 全局存档方式：所有核心通用（不再只是 NDS 独有）。
                            // NES/SFC/GB/GBA/PCE/DOS/街机/MD/PSX 写 .srm，NDS 写 .sav。
                            DropdownRow(context.getString(R.string.ui_save_mode),
                                listOf(
                                    "nesstation" to context.getString(R.string.ui_save_unified),
                                    "core_builtin" to context.getString(R.string.ui_save_romdir)
                                ),
                                padLayout.globalSaveMode
                            ) { updateLayout(padLayout.copy {globalSaveMode = it}) }
                            Text(
                                context.getString(R.string.ui_save_unified_hint) +
                                context.getString(R.string.ui_save_romdir_hint),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            SettingsRow(context.getString(R.string.ui_storage_perm), context.getString(R.string.ui_tap_to_grant), trailing = { Arrow() }) { requestStoragePermission() }
                            SettingsRow(context.getString(R.string.ui_app_details), context.getString(R.string.ui_system_settings), trailing = { Arrow() }) { openAppSettings() }
                            SettingsRow(context.getString(R.string.ui_scan_rom), context.getString(R.string.ui_go_library_import), trailing = { Arrow() }) {
                                dialogText = context.getString(R.string.ui_go_library_hint)
                            }
                        }
                    }

                    // === 外观（全局背景 + 主界面风格） ===
                    item {
                        SettingsSection(context.getString(R.string.ui_appearance)) {
                            // ★★ 主界面风格切换：FSD 经典 ↔ Neon 3D 新UI。
                            //   Neon：主页（无核心列表）+ 游戏库（核心列表+
                            //   3D 封面滚动）+ 总设置 全套重制新UI；
                            //   FSD：Xbox 360 Freestyle Dash 磁贴桌面（原风格不变）。
                            //   选择后立即生效（NeonUi 全局可观察状态），返回主页即见。
                            DropdownRow(context.getString(R.string.ui_home_style),
                                listOf(
                                    "fsd" to context.getString(R.string.ui_style_fsd),
                                    "neon" to context.getString(R.string.ui_style_neon)
                                ),
                                NeonUi.style
                            ) {
                                NeonUi.set(context, it)
                                // 同步进本地 padLayout 快照（保持设置页状态一致）
                                padLayout = PadLayoutStore.load(context)
                            }
                            SettingsRow(context.getString(R.string.ui_app_background),
                                if (padLayout.homeBackgroundUri.isEmpty()) context.getString(R.string.ui_bg_default)
                                else if (padLayout.homeBackgroundIsVideo) context.getString(R.string.ui_bg_custom_video)
                                else context.getString(R.string.ui_bg_custom_image),
                                trailing = { ValueText(if (padLayout.homeBackgroundUri.isEmpty()) context.getString(R.string.ui_default)
                                                       else if (padLayout.homeBackgroundIsVideo) context.getString(R.string.ui_video) else context.getString(R.string.ui_image)) }
                            )
                            SettingsRow(context.getString(R.string.ui_set_bg_image), context.getString(R.string.ui_set_bg_image_hint)) {
                                try {
                                    bgImagePicker.launch(arrayOf("image/*"))
                                } catch (e: Exception) {
                                    dialogText = context.getString(R.string.ui_open_picker_failed, e.message ?: "")
                                }
                            }
                            SettingsRow(context.getString(R.string.ui_set_bg_video), context.getString(R.string.ui_set_bg_video_hint)) {
                                try {
                                    bgVideoPicker.launch(arrayOf("video/*"))
                                } catch (e: Exception) {
                                    dialogText = context.getString(R.string.ui_open_picker_failed, e.message ?: "")
                                }
                            }
                            SettingsRow(context.getString(R.string.ui_restore_bg), context.getString(R.string.ui_restore_bg_hint)) {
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
                            Text(
                                context.getString(R.string.ui_tile_icon_hint),
                                color = noteColor,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // === v7: manual do usuario (em portugues) ===
                    // Abre a tela do manual (ManualScreen): biblioteca,
                    // importar ROMs, mapear controles, overlay, filtros,
                    // formatos de tela, temas, save states, cheats e netplay.
                    item {
                        SettingsSection(context.getString(R.string.v7_manual_section)) {
                            SettingsRow(context.getString(R.string.v7_manual_title), context.getString(R.string.v7_manual_sub), trailing = { Arrow() }) { onOpenManual() }
                        }
                    }

                    // === 关于 ===
                    item {
                        SettingsSection(context.getString(R.string.ui_about)) {
                            SettingsRow(context.getString(R.string.ui_version), "4.3", trailing = { ValueText("4.3") })
                            SettingsRow(context.getString(R.string.ui_cores), "FCEUmm · Snes9x · mGBA · Genesis-Plus-GX · Geargrafx · DOSBox-Pure · FBNeo · melonDS · PCSX-ReARMed · PCEE2 (PCSX2) · Flycast (DC/NAOMI) · PPSSPP (PSP) · Azahar (3DS) · Ishiiruka (NGC/WII) · Cemu-AZ (Wii U)",
                                trailing = { ValueText(context.getString(R.string.ui_cores_count)) })
                            SettingsRow(context.getString(R.string.ui_license), "MIT License", trailing = { Arrow() }) {
                                dialogText = context.getString(R.string.ui_license_text)
                            }
                            SettingsRow(context.getString(R.string.v7_image_credits_title), context.getString(R.string.v7_image_credits_sub), trailing = { Arrow() }) {
                                dialogText = context.getString(R.string.v7_image_credits_text)
                            }
                        }
                    }
                }
            } else {
                // === 核心设置子页 ===
                CoreSettingsPanel(
                    platform = selectedCore!!,
                    padLayout = padLayout,
                    updateLayout = ::updateLayout
                )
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

@Composable
private fun isAmoledTheme(): Boolean {
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    return themeMode == AppThemeMode.AMOLED
}

// v7: true no tema Moderno e no Moderno AMOLED (acentos ciano + violeta).
@Composable
private fun isModernTheme(): Boolean {
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    return themeMode == AppThemeMode.MODERN || themeMode == AppThemeMode.MODERN_AMOLED
}

// v7: true nos temas de preto puro (AMOLED da v6 e Moderno AMOLED).
@Composable
private fun isPureBlackTheme(): Boolean {
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    return themeMode == AppThemeMode.AMOLED || themeMode == AppThemeMode.MODERN_AMOLED
}

@Composable
internal fun SettingsSection(title: String, content: @Composable () -> Unit) {
    // 自定义背景(图片/视频)激活时改用半透明深色玻璃卡片；★ Neon 新UI 模式下
    // 同样使用 Neon 深色玻璃卡（核心设置子页经此自动统一 Neon 风格）。
    val onCustomBg = AppBackgroundState.active
    val neon = NeonUi.isNeon
    val amoled = isAmoledTheme()
    // v7: temas novos — preto puro usa cartao quase preto; Moderno usa
    // cartao ardosia; nos dois o titulo e branco para continuar legivel.
    val pureBlack = isPureBlackTheme()
    val modern = isModernTheme()
    val cardBg = when {
        neon -> Color(0xE60A1020)
        pureBlack -> Color(0xFF0D0D0D)
        modern -> Color(0xFF1A2436)
        onCustomBg -> Color.Black.copy(alpha = 0.42f)
        else -> Color.White.copy(alpha = 0.65f)
    }
    val titleColor = when {
        neon -> Neon.Text
        pureBlack -> Color.White
        modern -> Color.White
        onCustomBg -> Color.White
        else -> Color(0xFF1E2A3A)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = titleColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
        Column(
            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .padding(vertical = 2.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun SettingsRow(
    title: String,
    subtitle: String? = null,
    showSubtitle: Boolean = true,
    trailing: @Composable () -> Unit = { Arrow() },
    onClick: (() -> Unit)? = null
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val onCustomBg = AppBackgroundState.active
    val neon = NeonUi.isNeon
    val amoled = isAmoledTheme()
    val modern = isModernTheme()
    val rowBg = when {
        focused && neon -> Neon.BgPanelHi
        focused && amoled -> Color.White.copy(alpha = 0.08f)
        focused && modern -> Color.White.copy(alpha = 0.08f)
        focused && onCustomBg -> Color.White.copy(alpha = 0.14f)
        focused -> Color.White.copy(alpha = 0.85f)
        else -> Color.Transparent
    }
    val titleColor = when {
        neon -> Neon.TextHi
        amoled -> Color(0xFFF2F2F2)
        modern -> Color(0xFFF1F5F9)
        onCustomBg -> Color.White
        else -> Color(0xFF1E2A3A)
    }
    val subtitleColor = when {
        neon -> Neon.TextDim
        amoled -> Color(0xFFC9C9C9)
        modern -> Color(0xFFCBD5E1)
        onCustomBg -> Color.White.copy(alpha = 0.72f)
        else -> Color(0xFF4A5568)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(interactionSource = interaction, indication = null) { onClick?.invoke() }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null && showSubtitle) {
                Text(subtitle, color = subtitleColor, fontSize = 11.sp)
            }
        }
        trailing()
    }
}

@Composable
internal fun DropdownRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.find { it.first == selected }?.second ?: selected
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val onCustomBg = AppBackgroundState.active
    val neon = NeonUi.isNeon
    val amoled = isAmoledTheme()
    val modern = isModernTheme()
    val rowBg = when {
        focused && neon -> Neon.BgPanelHi
        focused && amoled -> Color.White.copy(alpha = 0.08f)
        focused && modern -> Color.White.copy(alpha = 0.08f)
        focused && onCustomBg -> Color.White.copy(alpha = 0.14f)
        focused -> Color.White.copy(alpha = 0.85f)
        else -> Color.Transparent
    }
    val labelColor = when {
        neon -> Neon.TextHi
        amoled -> Color(0xFFF2F2F2)
        modern -> Color(0xFFF1F5F9)
        onCustomBg -> Color.White
        else -> Color(0xFF1E2A3A)
    }
    val valueColor = when {
        neon -> Neon.Accent
        modern -> Color(0xFF7DD3FC)
        amoled -> Color(0xFFFF8A7A)
        else -> Color(0xFFE74C3C)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(interactionSource = interaction, indication = null) { expanded = true }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = labelColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box {
            Text(selectedLabel, color = valueColor, fontSize = 13.sp)
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(text = { Text(text, fontSize = 13.sp) }, onClick = { onSelect(value); expanded = false })
                }
            }
        }
    }
}

@Composable internal fun Arrow() {
    val amoled = isAmoledTheme()
    val modern = isModernTheme()
    Icon(Icons.Rounded.ChevronRight, contentDescription = null,
        tint = when {
            NeonUi.isNeon -> Neon.TextDim
            amoled -> Color(0xFFC9C9C9)
            modern -> Color(0xFFCBD5E1)
            AppBackgroundState.active -> Color.White.copy(alpha = 0.72f)
            else -> Color(0xFF4A5568)
        },
        modifier = Modifier.size(18.dp))
}
@Composable internal fun ValueText(v: String) {
    val amoled = isAmoledTheme()
    val modern = isModernTheme()
    Text(v,
        color = when {
            NeonUi.isNeon -> Neon.Text
            amoled -> Color(0xFFC9C9C9)
            modern -> Color(0xFFCBD5E1)
            AppBackgroundState.active -> Color.White.copy(alpha = 0.72f)
            else -> Color(0xFF4A5568)
        },
        fontSize = 12.sp)
}
