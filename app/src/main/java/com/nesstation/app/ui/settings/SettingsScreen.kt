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
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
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
    // ★ v8: diálogo de escolha do estilo do controle.
    var showGamepadStyleDialog by remember { mutableStateOf(false) }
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
    // v8: busca no menu de configurações + lista de núcleos com áudio.
    var searchQuery by remember { mutableStateOf("") }
    var showAudioCores by remember { mutableStateOf(false) }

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
                    val q = searchQuery
                    // v8: textos de busca por seção (título + linhas + opções).
                    // A seção some da lista quando nada nela combina com a busca.
                    val libraryMatch = settingsMatches(q,
                        context.getString(R.string.v8_section_library),
                        context.getString(R.string.v7_system_icons_title),
                        context.getString(R.string.v7_mode_console),
                        context.getString(R.string.v7_mode_controller),
                        context.getString(R.string.v7_mode_abbrev),
                        context.getString(R.string.ui_scan_rom),
                        context.getString(R.string.ui_go_library_import))
                    val controlsMatch = settingsMatches(q,
                        context.getString(R.string.v8_section_controls),
                        context.getString(R.string.ui_keymap),
                        context.getString(R.string.ui_keymap_sub),
                        context.getString(R.string.ui_keymap_tv),
                        context.getString(R.string.gamepad_title),
                        context.getString(R.string.gamepad_none),
                        context.getString(R.string.v8_gamepad_style_title),
                        context.getString(R.string.ui_onscreen_pad),
                        context.getString(R.string.ui_player_switch),
                        context.getString(R.string.ui_show),
                        context.getString(R.string.ui_hide),
                        context.getString(R.string.ui_tv_autohide))
                    val videoMatch = settingsMatches(q,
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
                    val audioMatch = settingsMatches(q,
                        context.getString(R.string.v8_section_audio),
                        context.getString(R.string.v8_audio_hub_title),
                        context.getString(R.string.v8_audio_hub_sub),
                        "SFC / SNES", "GB / GBA", "MD / SEGA", "DOS", "Arcade",
                        "NDS / DSi", "PSX", "DC / Dreamcast", "3DS", "NGC / Wii",
                        "Wii U", "Switch", "volume", "som", "sound")
                    val gamesMatch = settingsMatches(q,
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
                    val systemMatch = settingsMatches(q,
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
                    val themesMatch = settingsMatches(q,
                        context.getString(R.string.v8_section_themes),
                        context.getString(R.string.v6_theme_title),
                        context.getString(R.string.v6_theme_system),
                        context.getString(R.string.v6_theme_light),
                        context.getString(R.string.v6_theme_dark),
                        context.getString(R.string.v6_theme_amoled),
                        context.getString(R.string.v7_theme_modern),
                        context.getString(R.string.v7_theme_modern_amoled),
                        context.getString(R.string.ui_home_style),
                        context.getString(R.string.ui_style_fsd),
                        context.getString(R.string.ui_style_neon),
                        context.getString(R.string.ui_app_background),
                        context.getString(R.string.ui_bg_default),
                        context.getString(R.string.ui_bg_custom_video),
                        context.getString(R.string.ui_bg_custom_image),
                        context.getString(R.string.ui_set_bg_image),
                        context.getString(R.string.ui_set_bg_video),
                        context.getString(R.string.ui_restore_bg))
                    val coresMatch = settingsMatches(q,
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
                    val helpMatch = settingsMatches(q,
                        context.getString(R.string.v7_manual_section),
                        context.getString(R.string.v7_manual_title),
                        context.getString(R.string.v7_manual_sub),
                        context.getString(R.string.ui_version),
                        context.getString(R.string.ui_cores),
                        context.getString(R.string.ui_license),
                        context.getString(R.string.v7_image_credits_title),
                        context.getString(R.string.v7_image_credits_sub))
                    val anyMatch = libraryMatch || controlsMatch || videoMatch || audioMatch ||
                        gamesMatch || systemMatch || themesMatch || coresMatch || helpMatch
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // v8: busca — filtra as seções (título, linhas e opções).
                    // A busca ignora maiúsculas e acentos ("video" acha "Vídeo").
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(context.getString(R.string.v8_search_hint), color = noteColor) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = noteColor) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = null, tint = noteColor)
                                    }
                                }
                            },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = headerTint, fontSize = 14.sp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedTextColor = headerTint,
                                unfocusedTextColor = headerTint,
                                cursorColor = headerTint,
                                focusedIndicatorColor = noteColor,
                                unfocusedIndicatorColor = noteColor
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    // v8: Biblioteca — ícones dos sistemas + escanear ROMs
                    if (libraryMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.LIBRARY))) {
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
                                SettingsRow(context.getString(R.string.ui_scan_rom), context.getString(R.string.ui_go_library_import), trailing = { Arrow() }) {
                                    dialogText = context.getString(R.string.ui_go_library_hint)
                                }
                            }
                        }
                    }
                    // v8: Controles — mapeamento, gamepad, botões na tela
                    if (controlsMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.CONTROLS))) {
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
                                // ★ v8: estilo do controle (Xbox / PlayStation / SNES /
                                //   GameCube / Switch / genérico) — troca A/B/X/Y e o
                                //   desenho dos botões virtuais. Perguntado na primeira
                                //   conexão; aqui troca depois.
                                val currentGamepadStyle = GamepadStyleStore.get(context)
                                SettingsRow(
                                    context.getString(R.string.v8_gamepad_style_title),
                                    currentGamepadStyle?.let { context.getString(GamepadStyleStore.nameRes(it)) }
                                        ?: context.getString(R.string.v8_gamepad_style_not_chosen),
                                    trailing = { Arrow() }
                                ) { showGamepadStyleDialog = true }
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
                            }
                        }
                    }
                    // v8: Vídeo — escala, filtro, geração de quadros, orientação, FPS
                    if (videoMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.VIDEO))) {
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
                                DropdownRow(context.getString(R.string.ui_orientation),
                                    listOf("sensor" to context.getString(R.string.ui_orientation_auto), "landscape" to context.getString(R.string.ui_orientation_landscape), "portrait" to context.getString(R.string.ui_orientation_portrait)),
                                    padLayout.screenOrientation
                                ) {
                                    updateLayout(padLayout.copy {screenOrientation = it})
                                    applyOrientation(it)
                                }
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
                    }
                    // v8: Áudio — som de cada núcleo (hub para os painéis)
                    if (audioMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.AUDIO))) {
                                // v8: som é por núcleo (não há volume global) — a lista abre o
                                // painel do núcleo, onde ficam as opções de áudio dele.
                                SettingsRow(
                                    context.getString(R.string.v8_audio_hub_title),
                                    context.getString(R.string.v8_audio_hub_sub),
                                    trailing = { Arrow() }
                                ) { showAudioCores = !showAudioCores }
                                if (showAudioCores || q.isNotEmpty()) {
                                    SettingsRow("SFC / SNES", context.getString(R.string.ui_core_sfc), trailing = { Arrow() }) { selectedCore = GamePlatform.SFC }
                                    SettingsRow("GB / GBA", context.getString(R.string.ui_core_gb), trailing = { Arrow() }) { selectedCore = GamePlatform.GB }
                                    SettingsRow("MD / SEGA", context.getString(R.string.ui_core_md), trailing = { Arrow() }) { selectedCore = GamePlatform.MD }
                                    SettingsRow("DOS", context.getString(R.string.ui_core_dos), trailing = { Arrow() }) { selectedCore = GamePlatform.DOS }
                                    SettingsRow("Arcade", context.getString(R.string.ui_core_arcade), trailing = { Arrow() }) { selectedCore = GamePlatform.ARCADE }
                                    SettingsRow("NDS / DSi", context.getString(R.string.ui_core_nds), trailing = { Arrow() }) { selectedCore = GamePlatform.NDS }
                                    SettingsRow("PSX", context.getString(R.string.ui_core_psx), trailing = { Arrow() }) { selectedCore = GamePlatform.PSX }
                                    SettingsRow("DC / Dreamcast", context.getString(R.string.ui_core_dc), trailing = { Arrow() }) { selectedCore = GamePlatform.DC }
                                    SettingsRow("3DS", context.getString(R.string.ui_core_n3ds), trailing = { Arrow() }) { selectedCore = GamePlatform.N3DS }
                                    SettingsRow("NGC / Wii", context.getString(R.string.ui_core_ngc), trailing = { Arrow() }) { selectedCore = GamePlatform.NGCWII }
                                    SettingsRow("Wii U", context.getString(R.string.ui_core_wiiu), trailing = { Arrow() }) { selectedCore = GamePlatform.WIIU }
                                    SettingsRow("Switch", context.getString(R.string.ui_core_switch), trailing = { Arrow() }) { selectedCore = GamePlatform.NSWITCH }
                                }
                            }
                        }
                    }
                    // v8: Jogos — modo de save, backup, BIOS, perfis, conquistas
                    if (gamesMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.GAMES))) {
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
                                SettingsRow(context.getString(R.string.v7_backup_settings_title), context.getString(R.string.v7_backup_settings_sub), trailing = { Arrow() }) { onOpenBackup() }
                                SettingsRow(context.getString(R.string.v7_bios_settings_title), context.getString(R.string.v7_bios_settings_sub), trailing = { Arrow() }) { onOpenBiosManager() }
                                SettingsRow(context.getString(R.string.v7_profile_settings_title), context.getString(R.string.v7_profile_settings_sub), trailing = { Arrow() }) { onOpenGameProfiles() }
                                SettingsRow(context.getString(R.string.v7_ach_settings_title), context.getString(R.string.v7_ach_settings_sub), trailing = { Arrow() }) { onOpenAchievements() }
                            }
                        }
                    }
                    // v8: Sistema — idioma, Turnip, armazenamento
                    if (systemMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.SYSTEM))) {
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
                                SettingsRow(
                                    context.getString(R.string.v7_turnip_search_button),
                                    context.getString(R.string.v7_turnip_subtitle)
                                ) { onOpenTurnipSearch() }
                                SettingsRow(context.getString(R.string.ui_storage_perm), context.getString(R.string.ui_tap_to_grant), trailing = { Arrow() }) { requestStoragePermission() }
                                SettingsRow(context.getString(R.string.ui_app_details), context.getString(R.string.ui_system_settings), trailing = { Arrow() }) { openAppSettings() }
                            }
                        }
                    }
                    // v8: Temas — tema do app, estilo da tela inicial, fundo
                    if (themesMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.THEMES))) {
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
                                // v8: estilo da interface — 4 modos, um toque em cada chip.
                                //   FSD = biblioteca clássica (lista); Neon = carrossel 3D;
                                //   Grade = capas grandes; Compacta = lista com detalhes.
                                //   A escolha vale para todos os sistemas e é salva na hora.
                                Text(
                                    context.getString(R.string.v8_view_style_title),
                                    color = if (NeonUi.isNeon) Neon.TextHi else Color(0xFF1E2A3A),
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                FsdViewStyleChips(
                                    selected = NeonUi.style,
                                    onSelect = {
                                        NeonUi.set(context, it)
                                        // 同步进本地 padLayout 快照（保持设置页状态一致）
                                        padLayout = PadLayoutStore.load(context)
                                    }
                                )
                                Text(
                                    context.getString(R.string.v8_view_style_sub),
                                    color = noteColor,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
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
                    }
                    // v8: Núcleos — configurações de cada emulador
                    if (coresMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.CORES))) {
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
                    }
                    // v8: Ajuda — manual, versão, núcleos, licença, créditos
                    if (helpMatch) {
                        item {
                            SettingsSection(context.getString(SettingsSections.titleRes(SettingsSections.HELP))) {
                                SettingsRow(context.getString(R.string.v7_manual_title), context.getString(R.string.v7_manual_sub), trailing = { Arrow() }) { onOpenManual() }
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
                    // v8: busca sem resultado.
                    if (q.isNotEmpty() && !anyMatch) {
                        item {
                            Text(
                                context.getString(R.string.v8_search_no_results, q),
                                color = noteColor,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp)
                            )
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

    // ★ v8: troca do estilo do controle.
    if (showGamepadStyleDialog) {
        GamepadStyleDialog(
            onStyleChosen = { style ->
                GamepadStyleStore.set(context, style)
                showGamepadStyleDialog = false
            },
            onDismiss = { showGamepadStyleDialog = false }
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

/**
 * v8: seletor de estilo da interface — 4 chips (FSD / Neon / Grade /
 * Compacta), um toque em cada chip troca o estilo (vale para todos os
 * sistemas, salvo em NeonUi.style). Cores seguem o tema atual (Neon,
 * AMOLED/Moderno, fundo personalizado ou claro), como as outras linhas.
 */
@Composable
internal fun FsdViewStyleChips(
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
    // Cores do chip selecionado (mesma lógica de destaque das outras linhas).
    val neon = NeonUi.isNeon
    val amoled = isAmoledTheme()
    val modern = isModernTheme()
    val onCustomBg = AppBackgroundState.active
    val selBorder = when {
        neon -> Neon.Accent
        modern -> Color(0xFF7DD3FC)
        amoled -> Color(0xFFFF8A7A)
        onCustomBg -> Color.White
        else -> Color(0xFFE74C3C)
    }
    val selBg = selBorder.copy(alpha = 0.14f)
    val selText = selBorder
    val unselText = when {
        neon -> Neon.TextHi
        amoled -> Color(0xFFF2F2F2)
        modern -> Color(0xFFF1F5F9)
        onCustomBg -> Color.White
        else -> Color(0xFF1E2A3A)
    }
    val unselBorder = when {
        neon -> Neon.Line
        amoled -> Color(0xFF3A3A3A)
        modern -> Color(0xFF334155)
        onCustomBg -> Color.White.copy(alpha = 0.4f)
        else -> Color(0xFFCBD5E1)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                row.forEach { (value, label) ->
                    val isSel = selected == value
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) selBg else Color.Transparent)
                            .border(1.dp, if (isSel) selBorder else unselBorder, RoundedCornerShape(10.dp))
                            .clickable { onSelect(value) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            label,
                            color = if (isSel) selText else unselText,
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
