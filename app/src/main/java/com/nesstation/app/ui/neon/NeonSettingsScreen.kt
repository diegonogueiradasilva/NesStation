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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.LocaleHelper
import com.nesstation.app.core.storage.SettingsRepository
import com.nesstation.app.core.storage.SystemIconMode
import com.nesstation.app.core.storage.SystemIconPrefs
import com.nesstation.app.ui.settings.GamepadStatus
import com.nesstation.app.ui.settings.SettingsSections
import com.nesstation.app.ui.settings.settingsMatches
import com.nesstation.app.ui.theme.AppThemeMode
import com.nesstation.app.core.storage.PadLayout
import com.nesstation.app.core.storage.PadLayoutStore
import com.nesstation.app.core.engine.NesEngine
import com.nesstation.app.core.engine.SnesEngine
import com.nesstation.app.core.engine.GbaEngine
import com.nesstation.app.ui.components.AppBackgroundState
import com.nesstation.app.ui.settings.CoreSettingsPanel
import kotlinx.coroutines.launch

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
/**
 * v8: uma categoria da tela Neon = chave + rótulo + ícone + acento + conteúdo.
 * As 9 categorias são as mesmas do FSD ([com.nesstation.app.ui.settings.SettingsSections]).
 */
private data class NeonCat(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val content: @Composable () -> Unit
)

fun NeonSettingsScreen(
    onBack: () -> Unit,
    onOpenKeyMap: () -> Unit,
    onOpenTurnipSearch: () -> Unit = {},
    onOpenManual: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenBiosManager: () -> Unit = {},
    onOpenGameProfiles: () -> Unit = {},
    onOpenAchievements: () -> Unit = {}
) {
    val context = LocalContext.current
    var padLayout by remember { mutableStateOf(PadLayoutStore.load(context)) }
    var dialogText by remember { mutableStateOf<String?>(null) }
    NeonUi.ensureLoaded(context)

    // 当前分类（null=主页概览）；核心子页由「核心设置」分类内的条目进入
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedCore by remember { mutableStateOf<GamePlatform?>(null) }
    // v8: tema do app, ícones dos sistemas, busca e hub de áudio.
    val scope = rememberCoroutineScope()
    val themeMode by SettingsRepository.themeSafe.collectAsState(initial = "system")
    var iconMode by remember { mutableStateOf(SystemIconPrefs.getGlobalMode(context).name) }
    var searchQuery by remember { mutableStateOf("") }
    var showAudioCores by remember { mutableStateOf(false) }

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

    // ---- v8: categorias (as mesmas 9 do FSD — mesmos nomes, mesma busca) ----
    // Cada categoria carrega seu conteúdo; a busca mostra só as categorias
    // que combinam, e o menu lateral navega entre elas.
    val categories = listOf(
        NeonCat(SettingsSections.LIBRARY, context.getString(SettingsSections.titleRes(SettingsSections.LIBRARY)), Icons.Rounded.Folder, Neon.Green) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.LIBRARY))) {
                NeonDropdownRow(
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
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                NeonSettingsRow(context.getString(R.string.ui_scan_rom), context.getString(R.string.ui_go_library_import)) {
                    dialogText = context.getString(R.string.ui_go_library_hint)
                }
                // v7: busca de drivers Turnip no GitHub.
            }
        },
        NeonCat(SettingsSections.CONTROLS, context.getString(SettingsSections.titleRes(SettingsSections.CONTROLS)), Icons.Rounded.Gamepad, Neon.BtnX) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.CONTROLS))) {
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
                // v8: controles físicos conectados (USB-C/OTG e Bluetooth).
                val gamepads = GamepadStatus.connectedGamepads()
                NeonSettingsRow(
                    context.getString(R.string.gamepad_title),
                    if (gamepads.isEmpty()) context.getString(R.string.gamepad_none)
                    else context.getString(R.string.gamepad_connected, gamepads.joinToString(", "))
                ) { dialogText = context.getString(R.string.gamepad_hint) }
            }
        },
        NeonCat(SettingsSections.VIDEO, context.getString(SettingsSections.titleRes(SettingsSections.VIDEO)), Icons.Rounded.Tune, Neon.Accent) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.VIDEO))) {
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
                // v8: geração de quadros — só Switch (Eden) e Wii U (Cemu) têm FG real.
                NeonSettingsRow(
                    context.getString(R.string.v7_fg_title),
                    "Switch: " + (if (padLayout.edFrameGen == "true") context.getString(R.string.v7_fg_on) else context.getString(R.string.v7_fg_off)) +
                        " · Wii U: " + (if (padLayout.cwFrameGen == "true") context.getString(R.string.v7_fg_on) else context.getString(R.string.v7_fg_off)),
                    showArrow = true
                ) { selectedCore = GamePlatform.NSWITCH }
                Text(
                    context.getString(R.string.v7_fg_note_2d),
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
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
        },
        NeonCat(SettingsSections.AUDIO, context.getString(SettingsSections.titleRes(SettingsSections.AUDIO)), Icons.Rounded.Audiotrack, Neon.Purple) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.AUDIO))) {
                // v8: som é por núcleo (não há volume global) — a lista abre o
                // painel do núcleo, onde ficam as opções de áudio dele.
                NeonSettingsRow(
                    context.getString(R.string.v8_audio_hub_title),
                    context.getString(R.string.v8_audio_hub_sub),
                    showArrow = true
                ) { showAudioCores = !showAudioCores }
                if (showAudioCores || searchQuery.isNotEmpty()) {
                    NeonSettingsRow("SFC / SNES", context.getString(R.string.ui_core_sfc), showArrow = true) { selectedCore = GamePlatform.SFC }
                    NeonSettingsRow("GB / GBA", context.getString(R.string.ui_core_gb), showArrow = true) { selectedCore = GamePlatform.GB }
                    NeonSettingsRow("MD / SEGA", context.getString(R.string.ui_core_md), showArrow = true) { selectedCore = GamePlatform.MD }
                    NeonSettingsRow("DOS", context.getString(R.string.ui_core_dos), showArrow = true) { selectedCore = GamePlatform.DOS }
                    NeonSettingsRow("Arcade", context.getString(R.string.ui_core_arcade), showArrow = true) { selectedCore = GamePlatform.ARCADE }
                    NeonSettingsRow("NDS / DSi", context.getString(R.string.ui_core_nds), showArrow = true) { selectedCore = GamePlatform.NDS }
                    NeonSettingsRow("PSX", context.getString(R.string.ui_core_psx), showArrow = true) { selectedCore = GamePlatform.PSX }
                    NeonSettingsRow("DC / Dreamcast", context.getString(R.string.ui_core_dc), showArrow = true) { selectedCore = GamePlatform.DC }
                    NeonSettingsRow("3DS", context.getString(R.string.ui_core_n3ds), showArrow = true) { selectedCore = GamePlatform.N3DS }
                    NeonSettingsRow("NGC / Wii", context.getString(R.string.ui_core_ngc), showArrow = true) { selectedCore = GamePlatform.NGCWII }
                    NeonSettingsRow("Wii U", context.getString(R.string.ui_core_wiiu), showArrow = true) { selectedCore = GamePlatform.WIIU }
                    NeonSettingsRow("Switch", context.getString(R.string.ui_core_switch), showArrow = true) { selectedCore = GamePlatform.NSWITCH }
                }
            }
        },
        NeonCat(SettingsSections.GAMES, context.getString(SettingsSections.titleRes(SettingsSections.GAMES)), Icons.Rounded.SportsEsports, Neon.Gold) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.GAMES))) {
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
                NeonSettingsRow(context.getString(R.string.v7_backup_settings_title), context.getString(R.string.v7_backup_settings_sub), showArrow = true) { onOpenBackup() }
                NeonSettingsRow(context.getString(R.string.v7_bios_settings_title), context.getString(R.string.v7_bios_settings_sub), showArrow = true) { onOpenBiosManager() }
                NeonSettingsRow(context.getString(R.string.v7_profile_settings_title), context.getString(R.string.v7_profile_settings_sub), showArrow = true) { onOpenGameProfiles() }
                NeonSettingsRow(context.getString(R.string.v7_ach_settings_title), context.getString(R.string.v7_ach_settings_sub), showArrow = true) { onOpenAchievements() }
            }
        },
        NeonCat(SettingsSections.SYSTEM, context.getString(SettingsSections.titleRes(SettingsSections.SYSTEM)), Icons.Rounded.Settings, Neon.Text) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.SYSTEM))) {
                NeonDropdownRow(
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
                    (context as? android.app.Activity)?.recreate()
                }
                Text(
                    context.getString(R.string.language_note),
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                NeonSettingsRow(context.getString(R.string.v7_turnip_search_button), context.getString(R.string.v7_turnip_subtitle), showArrow = true) { onOpenTurnipSearch() }
                NeonSettingsRow(context.getString(R.string.ui_storage_perm), context.getString(R.string.ui_tap_to_grant), showArrow = true) { requestStoragePermission() }
                NeonSettingsRow(context.getString(R.string.ui_app_details), context.getString(R.string.ui_system_settings), showArrow = true) { openAppSettings() }
            }
        },
        NeonCat(SettingsSections.THEMES, context.getString(SettingsSections.titleRes(SettingsSections.THEMES)), Icons.Rounded.Palette, Neon.AccentDim) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.THEMES))) {
                NeonDropdownRow(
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
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                Text(
                    context.getString(R.string.v7_theme_note),
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                // v8: estilo da interface — 4 modos, um toque em cada chip.
                Text(
                    context.getString(R.string.v8_view_style_title),
                    color = Neon.TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
                NeonViewStyleChips(
                    selected = NeonUi.style,
                    onSelect = {
                        NeonUi.set(context, it)
                        padLayout = PadLayoutStore.load(context)
                    }
                )
                Text(
                    context.getString(R.string.v8_view_style_sub),
                    color = Neon.TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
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
        },
        NeonCat(SettingsSections.CORES, context.getString(SettingsSections.titleRes(SettingsSections.CORES)), Icons.Rounded.Memory, Neon.Red) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.CORES))) {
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
        },
        NeonCat(SettingsSections.HELP, context.getString(SettingsSections.titleRes(SettingsSections.HELP)), Icons.Rounded.Help, Neon.TextHi) {
            NeonSettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.HELP))) {
                NeonSettingsRow(context.getString(R.string.v7_manual_title), context.getString(R.string.v7_manual_sub), showArrow = true) { onOpenManual() }
                NeonSettingsRow(context.getString(R.string.ui_version), "4.3") { }
                NeonSettingsRow(
                    context.getString(R.string.ui_cores),
                    "FCEUmm · Snes9x · mGBA · Genesis-Plus-GX · Geargrafx · DOSBox-Pure · FBNeo · melonDS · PCSX-ReARMed · PCEE2 (PCSX2) · Flycast (DC/NAOMI) · PPSSPP (PSP) · Azahar (3DS) · Ishiiruka (NGC/WII) · Cemu-AZ (Wii U)"
                ) { }
                NeonSettingsRow(context.getString(R.string.ui_license), "MIT License", showArrow = true) {
                    dialogText = "O NesStation é construído com os núcleos FCEUmm (NES), Snes9x (SFC), mGBA (GB/GBC/GBA), Genesis-Plus-GX (MD), Geargrafx (PCE), DOSBox-Pure (DOS), FBNeo (Arcade), melonDS (NDS), PCSX-ReARMed (PSX), PCEE2 / PCSX2 (PS2), Flycast (DC/NAOMI), Azahar / AzaharPlus (3DS), Ishiiruka / Dolphin (NGC/WII) e Cemu-AZ (Wii U), seguindo as respectivas licenças de código aberto."
                }
                NeonSettingsRow(context.getString(R.string.v7_image_credits_title), context.getString(R.string.v7_image_credits_sub), showArrow = true) {
                    dialogText = context.getString(R.string.v7_image_credits_text)
                }
            }
        },
    )

    // v8: textos de busca por categoria (título + linhas + opções).
    val q = searchQuery
    fun neonCatMatch(key: String): Boolean = when (key) {
        SettingsSections.LIBRARY -> settingsMatches(q,
            context.getString(R.string.v8_section_library),
            context.getString(R.string.v7_system_icons_title),
            context.getString(R.string.v7_mode_console),
            context.getString(R.string.v7_mode_controller),
            context.getString(R.string.v7_mode_abbrev),
            context.getString(R.string.ui_scan_rom),
            context.getString(R.string.ui_go_library_import))
        SettingsSections.CONTROLS -> settingsMatches(q,
            context.getString(R.string.v8_section_controls),
            context.getString(R.string.ui_keymap),
            context.getString(R.string.ui_keymap_sub),
            context.getString(R.string.ui_keymap_tv),
            context.getString(R.string.gamepad_title),
            context.getString(R.string.gamepad_none),
            context.getString(R.string.ui_onscreen_pad),
            context.getString(R.string.ui_player_switch),
            context.getString(R.string.ui_show),
            context.getString(R.string.ui_hide),
            context.getString(R.string.ui_tv_autohide))
        SettingsSections.VIDEO -> settingsMatches(q,
            context.getString(R.string.ui_video),
            context.getString(R.string.ui_video_scale),
            context.getString(R.string.ui_scale_stretch),
            context.getString(R.string.ui_scale_3_2),
            context.getString(R.string.ui_scale_8_7),
            context.getString(R.string.ui_scale_custom),
            context.getString(R.string.ui_video_filter),
            context.getString(R.string.ui_filter_scanline),
            context.getString(R.string.ui_filter_dot),
            context.getString(R.string.ui_filter_xbr_dot),
            context.getString(R.string.ui_filter_4xbr_dot),
            context.getString(R.string.ui_filter_hq4x_dot),
            context.getString(R.string.v7_fg_title),
            context.getString(R.string.ui_orientation),
            context.getString(R.string.ui_orientation_auto),
            context.getString(R.string.ui_orientation_landscape),
            context.getString(R.string.ui_orientation_portrait),
            context.getString(R.string.ui_hq_scaling),
            context.getString(R.string.ui_hq_on),
            context.getString(R.string.ui_hq_off),
            context.getString(R.string.ui_show_fps),
            context.getString(R.string.ui_on),
            context.getString(R.string.ui_off),
            "CRT", "FPS", "scanline", "LCD")
        SettingsSections.AUDIO -> settingsMatches(q,
            context.getString(R.string.v8_section_audio),
            context.getString(R.string.v8_audio_hub_title),
            context.getString(R.string.v8_audio_hub_sub),
            "SFC / SNES", "GB / GBA", "MD / SEGA", "DOS", "Arcade",
            "NDS / DSi", "PSX", "DC / Dreamcast", "3DS", "NGC / Wii",
            "Wii U", "Switch", "volume", "som", "sound")
        SettingsSections.GAMES -> settingsMatches(q,
            context.getString(R.string.v8_section_games),
            context.getString(R.string.ui_save_mode),
            context.getString(R.string.ui_save_unified),
            context.getString(R.string.ui_save_romdir),
            context.getString(R.string.v7_backup_settings_title),
            context.getString(R.string.v7_backup_settings_sub),
            context.getString(R.string.v7_bios_settings_title),
            context.getString(R.string.v7_bios_settings_sub),
            context.getString(R.string.v7_profile_settings_title),
            context.getString(R.string.v7_profile_settings_sub),
            context.getString(R.string.v7_ach_settings_title),
            context.getString(R.string.v7_ach_settings_sub))
        SettingsSections.SYSTEM -> settingsMatches(q,
            context.getString(R.string.v8_section_system),
            context.getString(R.string.language_title),
            context.getString(R.string.language_auto),
            context.getString(R.string.language_portuguese),
            context.getString(R.string.language_english),
            context.getString(R.string.language_spanish),
            context.getString(R.string.v7_turnip_title),
            context.getString(R.string.v7_turnip_subtitle),
            context.getString(R.string.v7_turnip_search_button),
            context.getString(R.string.ui_storage_perm),
            context.getString(R.string.ui_app_details),
            context.getString(R.string.ui_system_settings))
        SettingsSections.THEMES -> settingsMatches(q,
            context.getString(R.string.v8_section_themes),
            context.getString(R.string.v6_theme_title),
            context.getString(R.string.v6_theme_system),
            context.getString(R.string.v6_theme_light),
            context.getString(R.string.v6_theme_dark),
            context.getString(R.string.v6_theme_amoled),
            context.getString(R.string.v7_theme_modern),
            context.getString(R.string.v7_theme_modern_amoled),
            context.getString(R.string.v8_view_style_title),
            context.getString(R.string.ui_style_fsd),
            context.getString(R.string.ui_style_neon),
            context.getString(R.string.v8_view_grid),
            context.getString(R.string.v8_view_compact),
            context.getString(R.string.ui_app_background),
            context.getString(R.string.ui_bg_default),
            context.getString(R.string.ui_bg_custom_video),
            context.getString(R.string.ui_bg_custom_image),
            context.getString(R.string.ui_set_bg_image),
            context.getString(R.string.ui_set_bg_video),
            context.getString(R.string.ui_restore_bg))
        SettingsSections.CORES -> settingsMatches(q,
            context.getString(R.string.ui_core_settings),
            "FC / NES", "SFC / SNES", "GB / GBA", "MD / SEGA", "PCE / TG16",
            "DOS", "Arcade", "NDS / DSi", "PSX", "PS2", "Java / J2ME",
            "DC / Dreamcast", "3DS", "NGC / Wii", "Wii U", "PSP", "Switch",
            context.getString(R.string.ui_core_nes),
            context.getString(R.string.ui_core_sfc),
            context.getString(R.string.ui_core_gb),
            context.getString(R.string.ui_core_md),
            context.getString(R.string.ui_core_pce),
            context.getString(R.string.ui_core_dos),
            context.getString(R.string.ui_core_arcade),
            context.getString(R.string.ui_core_nds),
            context.getString(R.string.ui_core_psx),
            context.getString(R.string.ui_core_ps2),
            context.getString(R.string.ui_core_java),
            context.getString(R.string.ui_core_dc),
            context.getString(R.string.ui_core_n3ds),
            context.getString(R.string.ui_core_ngc),
            context.getString(R.string.ui_core_wiiu),
            context.getString(R.string.ui_core_psp),
            context.getString(R.string.ui_core_switch))
        SettingsSections.HELP -> settingsMatches(q,
            context.getString(R.string.v7_manual_section),
            context.getString(R.string.v7_manual_title),
            context.getString(R.string.v7_manual_sub),
            context.getString(R.string.ui_version),
            context.getString(R.string.ui_cores),
            context.getString(R.string.ui_license),
            context.getString(R.string.v7_image_credits_title),
            context.getString(R.string.v7_image_credits_sub))
        else -> true
    }

    // v8: visão geral (nenhuma categoria selecionada e sem busca).
    val overviewContent: @Composable () -> Unit = {
        NeonSettingsSection(context.getString(R.string.ui_settings)) {
            Text(
                "Escolha uma categoria à esquerda ou toque nas configurações frequentes abaixo:",
                color = Neon.TextDim, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
            NeonSettingsRow(context.getString(R.string.ui_home_style), "Alternar entre FSD clássico ↔ nova interface Neon 3D", showArrow = true) {
                selectedCategory = "themes"
            }
            NeonSettingsRow(context.getString(R.string.ui_keymap), "Personalizar botões por núcleo", showArrow = true) { onOpenKeyMap() }
            NeonSettingsRow(context.getString(R.string.ui_core_settings), "Opções exclusivas dos 16 núcleos de emulação", showArrow = true) {
                selectedCategory = "cores"
            }
        }
    }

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
                            else if (searchQuery.isNotEmpty()) searchQuery = ""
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

            // v8: busca — filtra as categorias (título, linhas e opções).
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(context.getString(R.string.v8_search_hint), color = Neon.TextDim) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Neon.TextDim) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = null, tint = Neon.TextDim)
                        }
                    }
                },
                singleLine = true,
                textStyle = TextStyle(color = Neon.TextHi, fontSize = 14.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = Neon.TextHi,
                    unfocusedTextColor = Neon.TextHi,
                    cursorColor = Neon.Accent,
                    focusedIndicatorColor = Neon.Accent,
                    unfocusedIndicatorColor = Neon.Line
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            )

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // ===== 左侧分类导航 =====
                LazyColumn(
                    modifier = Modifier
                        .width(172.dp)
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
                                    searchQuery = ""
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(cat.icon, cat.label, tint = if (isSelected) cat.accent else Neon.TextDim,
                                modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                cat.label,
                                color = if (isSelected) Neon.TextHi else Neon.Text,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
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
                            // v8: busca ativa mostra todas as categorias que
                            // combinam, empilhadas; sem busca, mostra a
                            // categoria selecionada (ou a visão geral).
                            if (searchQuery.isNotEmpty()) {
                                var anyFound = false
                                categories.forEach { cat ->
                                    if (neonCatMatch(cat.key)) {
                                        anyFound = true
                                        cat.content()
                                    }
                                }
                                if (!anyFound) {
                                    Text(
                                        context.getString(R.string.v8_search_no_results, searchQuery),
                                        color = Neon.TextDim, fontSize = 14.sp,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 24.dp)
                                    )
                                }
                            } else if (selectedCategory != null) {
                                categories.firstOrNull { it.key == selectedCategory }?.content?.invoke()
                                    ?: overviewContent()
                            } else {
                                overviewContent()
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

/**
 * v8: seletor de estilo da interface — 4 chips (FSD / Neon / Grade /
 * Compacta), um toque em cada chip troca o estilo (vale para todos os
 * sistemas, salvo em NeonUi.style). O chip selecionado leva borda e
 * texto em ciano. O seletor aparece também na barra da biblioteca e
 * nas Configurações do FSD, nos dois sentidos (ir e voltar).
 */
@Composable
private fun NeonViewStyleChips(
    selected: String,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val options = listOf(
        "fsd" to "FSD",
        "neon" to "Neon",
        "grid" to context.getString(R.string.v8_view_grid_short),
        "compact" to context.getString(R.string.v8_view_compact_short)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            ) {
                row.forEach { (value, label) ->
                    val isSel = selected == value
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (isSel) Neon.Accent.copy(alpha = 0.18f) else Color(0xE60A1020),
                                RoundedCornerShape(10.dp)
                            )
                            .border(
                                1.dp,
                                if (isSel) Neon.Accent else Neon.Line,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelect(value) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            label,
                            color = if (isSel) Neon.Accent else Neon.TextHi,
                            fontSize = 13.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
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
