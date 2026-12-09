package com.nesstation.app.ui.settings

// ★ v21: 核心设置可读性三阶段 —— 用户 NEON 主题截图反馈：安装驱动/选择密钥等
//   按钮行主体文本（TextButtonRow label）仍是灰字体"一直没有高亮"。根因 =
//   label 颜色分支只有 !enabled/dark/else 三支，Neon 深色主题下落入为浅色
//   面板设计的 0xFF1E2A3A 深灰蓝（深底上即灰暗看不清）。本轮补 Neon 分支
//   （Neon.TextHi），一次覆盖驱动列表/安装/删除/选择密钥/安装固件/
//   导入 Lossless.dll 等全部按钮行 label。

// ★ v19: 核心设置可读性二阶段 —— v17 只亮了各区介绍段落（用户反馈"高亮了个
//   寂寞"），本轮把剩余全部灰色说明文字统一亮黄化（0xFFFDD835）：
//   · 18 处 `if (Neon) Neon.TextDim else Color(0xFF4A5568)` 选项/提示行说明
//     → 直接 Color(0xFFFDD835)（Neon 分支一并替换，Neon 主题不再回落灰字）；
//   · 2 处 0xFF8899AA 说明行（Java 按键映射/滤镜提示）与 2 处 0xFF667788
//     10sp 提示（MMJ 说明）→ 同黄；
//   · 唯一保留灰 0xFF8899AA = TextButtonRow !enabled 禁用态（语义需要）。

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.core.storage.CemuDriverStore
import com.nesstation.app.core.storage.PadLayout
import com.nesstation.app.core.storage.JAVA_MAPPABLE_BUTTONS
import com.nesstation.app.core.storage.JAVA_PHONE_KEY_OPTIONS
import com.nesstation.app.core.storage.javaButtonKeyMapGet
import com.nesstation.app.core.storage.javaButtonKeyMapSet
import com.nesstation.app.ui.emulator.PspCoreOptions
import com.nesstation.app.ui.emulator.Psx2BiosImportSection
import com.nesstation.app.ui.emulator.PspSettingsStore

/**
 * 核心设置子页：进入后展示该核心专属的模拟器选项。
 * 每个 DropdownRow 修改后通过 updateLayout 保存到 PadLayoutStore，
 * 并在游戏启动/运行时应用到对应核心引擎。
 */
@Composable
fun CoreSettingsPanel(
    platform: GamePlatform,
    padLayout: PadLayout,
    updateLayout: (PadLayout) -> Unit,
    onOpenOverlayEditor: (() -> Unit)? = null
) {
    val context = LocalContext.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // ★★ v69 全核心金手指 —— 核心设置侧的入口指引。
        //   游戏内的功能入口在：游戏内菜单「金手指」按钮 / 游戏内
        //   「核心设置」面板顶部的金手指行（两者打开同一个金手指面板）。
        item {
            InfoRow(
                "Cheats (suporte em todos os núcleos): depois de iniciar o jogo, toque no botão «Cheats» do menu dentro do jogo, " +
                    "ou Menu dentro do jogo → Configurações (configurações do núcleo) → «Cheats».\n" +
                    "· NES/SFC/GB/GBA/MD/PCE/PSX/DC/NDS — importe .cht no formato RetroArch, com patch por quadro e efeito imediato\n" +
                    "· Arcade (FBN) — pacote oficial de cheats .ini\n" +
                    "· KOV3HD — cheats + cartão virtual (memory card)\n" +
                    "· Wii U (Cemu) — txt de regras do jogo\n" +
                    "· PSP / NDS (DraStic) — o interruptor de cheats do próprio núcleo fica nas configurações da plataforma abaixo"
            )
        }
        when (platform) {
            GamePlatform.NES -> item {
                SettingsSection("FC / NES (FCEUX)") {
                    // ★ FC 设置生效修复：FC 核心已换成 fceux 引擎（非 fceumm），
                    //   本页选项逐一映射到 fceux 原生 API（rom_loader.cpp
                    //   setCoreOption）。NTSC 滤镜/调色板选项值 = fceux 真实
                    //   能力：NTSC 色彩生成（FCEUI_SetNTSCTH）、灰度（黑白）、
                    //   内嵌 FirebrandX 权威色表（nes_palettes.h）。
                    DropdownRow("Filtro NTSC",
                        listOf("disabled" to "Desligado", "ntsc" to "Geração de cores NTSC", "monochrome" to "Preto e branco"),
                        padLayout.ntscFilter
                    ) { updateLayout(padLayout.copy {ntscFilter = it}) }

                    DropdownRow("Paleta",
                        listOf(
                            "default" to "Padrão",
                            "composite-direct-fbx" to "FBX composto direto",
                            "ntsc-hardware-fbx" to "FBX NTSC hardware",
                            "nes-classic-fbx" to "FBX NES Classic",
                            "wii-vc" to "Wii VC",
                            "restored-wii-vc" to "Wii VC (restaurado)",
                            "pal" to "PAL",
                            "smooth-fbx" to "FBX suave",
                            "digital-prime-fbx" to "FBX Digital Prime",
                            "magnum-fbx" to "FBX Magnum",
                            "pvm-style-d93-fbx" to "FBX PVM D93",
                            "royaltea" to "Royal Tea"
                        ),
                        padLayout.palette
                    ) { updateLayout(padLayout.copy {palette = it}) }

                    DropdownRow("Recortar overscan",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.cropOverscan
                    ) { updateLayout(padLayout.copy {cropOverscan = it}) }

                    DropdownRow("Região",
                        listOf("Auto" to "Automático", "NTSC" to "NTSC", "PAL" to "PAL", "Dendy" to "Dendy"),
                        padLayout.region
                    ) { updateLayout(padLayout.copy {region = it}) }

                    DropdownRow("Overclock (reduz slowdown)",
                        listOf("disabled" to "Desligado", "2x-Postrender" to "Pós-renderização (boa compatibilidade)", "2x-VBlank" to "VBlank (recomendado · Contra Force)"),
                        padLayout.overclocking
                    ) { updateLayout(padLayout.copy {overclocking = it}) }
                }
            }
            GamePlatform.SFC -> item {
                SettingsSection("SFC / SNES (Snes9x)") {
                    DropdownRow("Proporção",
                        listOf("4:3" to "4:3 (padrão)", "uncorrected" to "8:7 (proporção original de pixels)",
                               "auto" to "Automático", "ntsc" to "NTSC", "pal" to "PAL"),
                        padLayout.aspectRatio
                    ) { updateLayout(padLayout.copy {aspectRatio = it}) }

                    DropdownRow("Filtro NTSC",
                        listOf("disabled" to "Desligado", "monochrome" to "Preto e branco", "rf" to "RF",
                               "composite" to "Composto", "s-video" to "S-Video", "rgb" to "RGB"),
                        padLayout.ntscFilter
                    ) { updateLayout(padLayout.copy {ntscFilter = it}) }

                    DropdownRow("Recortar overscan",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado", "auto" to "Automático"),
                        padLayout.sfcOverscan
                    ) { updateLayout(padLayout.copy {sfcOverscan = it}) }

                    DropdownRow("Modo de alta resolução",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.sfcGfxHires
                    ) { updateLayout(padLayout.copy {sfcGfxHires = it}) }

                    DropdownRow("Efeito de transparência",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.sfcGfxTransparency
                    ) { updateLayout(padLayout.copy {sfcGfxTransparency = it}) }

                    DropdownRow("Recorte de gráficos",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.sfcGfxClip
                    ) { updateLayout(padLayout.copy {sfcGfxClip = it}) }

                    DropdownRow("Permitir acesso inválido à VRAM",
                        listOf("disabled" to "Ligado (permitido)", "enabled" to "Desligado (proibido)"),
                        padLayout.sfcBlockInvalidVram
                    ) { updateLayout(padLayout.copy {sfcBlockInvalidVram = it}) }

                    DropdownRow("Mistura em alta resolução",
                        listOf("disabled" to "Desligado", "merge" to "Mesclar", "blur" to "Desfocar"),
                        padLayout.sfcSideBySide
                    ) { updateLayout(padLayout.copy {sfcSideBySide = it}) }

                    DropdownRow("Overclock (SuperFX)",
                        listOf("100%" to "100% (padrão)", "150%" to "150%", "200%" to "200%",
                               "300%" to "300%", "400%" to "400%", "500%" to "500%"),
                        padLayout.sfcOverclock
                    ) { updateLayout(padLayout.copy {sfcOverclock = it}) }

                    DropdownRow("Reduzir cintilação de sprites",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.sfcReduceSpriteFlicker
                    ) { updateLayout(padLayout.copy {sfcReduceSpriteFlicker = it}) }

                    DropdownRow("Reduzir slowdown",
                        listOf("disabled" to "Desligado", "light" to "Leve",
                               "compatible" to "Compatível", "max" to "Máximo"),
                        padLayout.sfcReduceSlowdown
                    ) { updateLayout(padLayout.copy {sfcReduceSlowdown = it}) }

                    DropdownRow("Interpolação de áudio",
                        listOf("gaussian" to "Gaussiano (padrão)", "cubic" to "Cúbico", "sinc" to "Sinc",
                               "linear" to "Linear", "none" to "Nenhum"),
                        padLayout.sfcAudioInterpolation
                    ) { updateLayout(padLayout.copy {sfcAudioInterpolation = it}) }

                    DropdownRow("Hack de buffer de eco",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (Addmusic antigo)"),
                        padLayout.sfcSoundOutput
                    ) { updateLayout(padLayout.copy {sfcSoundOutput = it}) }

                    DropdownRow("Entrada simultânea de cima e baixo",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.sfcUpDownAllowed
                    ) { updateLayout(padLayout.copy {sfcUpDownAllowed = it}) }

                    DropdownRow("Memória aleatória (inseguro)",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.sfcSuperScope
                    ) { updateLayout(padLayout.copy {sfcSuperScope = it}) }

                    DropdownRow("Camada BG 1",
                        listOf("enabled" to "Mostrar", "disabled" to "Ocultar"),
                        padLayout.sfcLayer1
                    ) { updateLayout(padLayout.copy {sfcLayer1 = it}) }

                    DropdownRow("Camada BG 2",
                        listOf("enabled" to "Mostrar", "disabled" to "Ocultar"),
                        padLayout.sfcLayer2
                    ) { updateLayout(padLayout.copy {sfcLayer2 = it}) }

                    DropdownRow("Camada BG 3",
                        listOf("enabled" to "Mostrar", "disabled" to "Ocultar"),
                        padLayout.sfcLayer3
                    ) { updateLayout(padLayout.copy {sfcLayer3 = it}) }

                    DropdownRow("Camada BG 4",
                        listOf("enabled" to "Mostrar", "disabled" to "Ocultar"),
                        padLayout.sfcLayer4
                    ) { updateLayout(padLayout.copy {sfcLayer4 = it}) }

                    DropdownRow("Camada de sprites",
                        listOf("enabled" to "Mostrar", "disabled" to "Ocultar"),
                        padLayout.sfcLayer5
                    ) { updateLayout(padLayout.copy {sfcLayer5 = it}) }
                }
            }
            GamePlatform.GB, GamePlatform.GBA -> item {
                SettingsSection("GB / GBA (mGBA)") {
                    DropdownRow("Modelo do console",
                        listOf("Autodetect" to "Automático", "Game Boy" to "Game Boy (DMG)",
                               "Super Game Boy" to "Super Game Boy", "Game Boy Color" to "Game Boy Color",
                               "Game Boy Advance" to "Game Boy Advance"),
                        padLayout.gbModel
                    ) { updateLayout(padLayout.copy {gbModel = it}) }

                    DropdownRow("Moldura SGB",
                        listOf("ON" to "Mostrar", "OFF" to "Ocultar"),
                        padLayout.gbSgbBorders
                    ) { updateLayout(padLayout.copy {gbSgbBorders = it}) }

                    DropdownRow("Correção de cores GB",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.gbColorCorrection
                    ) { updateLayout(padLayout.copy {gbColorCorrection = it}) }

                    DropdownRow("Predefinição de cores GB",
                        listOf("default" to "Padrão", "AGB" to "Estilo GBA", "GB Pocket" to "Estilo Pocket",
                               "GB Light" to "Light", "GB Original" to "Original"),
                        padLayout.gbcColorPreset
                    ) { updateLayout(padLayout.copy {gbcColorPreset = it}) }

                    DropdownRow("Correção de cores GBA",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.gbaColorCorrection
                    ) { updateLayout(padLayout.copy {gbaColorCorrection = it}) }

                    DropdownRow("Predefinição de cores GBA",
                        listOf("default" to "Padrão", "AGB" to "GBA original", "GBA SP" to "Estilo GBA SP",
                               "GB Micro" to "Estilo GB Micro"),
                        padLayout.gbaColorPreset
                    ) { updateLayout(padLayout.copy {gbaColorPreset = it}) }

                    DropdownRow("Mistura de quadros",
                        listOf("OFF" to "Desligado", "ON" to "Ligado", "fast" to "Rápido"),
                        padLayout.gbaFrameBlending
                    ) { updateLayout(padLayout.copy {gbaFrameBlending = it}) }

                    DropdownRow("Reamostrador de áudio",
                        listOf("nearest" to "Vizinho mais próximo (rápido)", "sinc" to "Sinc (alta qualidade)",
                               "cosine" to "Cosseno (equilibrado)", "cubic" to "Cúbico (alta qualidade)"),
                        padLayout.gbaAudioResampler
                    ) { updateLayout(padLayout.copy {gbaAudioResampler = it}) }

                    DropdownRow("Filtro passa-baixa",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.gbaAudioLowPass
                    ) { updateLayout(padLayout.copy {gbaAudioLowPass = it}) }

                    DropdownRow("Alcance do filtro passa-baixa",
                        listOf("20" to "20", "40" to "40", "60" to "60 (padrão)",
                               "80" to "80", "100" to "100"),
                        padLayout.gbaAudioLowPassRange
                    ) { updateLayout(padLayout.copy {gbaAudioLowPassRange = it}) }

                    DropdownRow("Tipo de pulo de quadro",
                        listOf("disabled" to "Desligado", "auto" to "Pulo de quadro automático", "fixed" to "Pulo de quadro fixo"),
                        padLayout.gbaFrameskipType
                    ) { updateLayout(padLayout.copy {gbaFrameskipType = it}) }

                    DropdownRow("Quantidade de quadros pulados",
                        listOf("0" to "0", "1" to "1", "2" to "2", "3" to "3",
                               "4" to "4", "5" to "5", "6" to "6", "7" to "7",
                               "8" to "8", "9" to "9", "10" to "10"),
                        padLayout.gbaFrameskipCount
                    ) { updateLayout(padLayout.copy {gbaFrameskipCount = it}) }

                    DropdownRow("Limite de pulo de quadro (automático)",
                        listOf("10" to "10", "20" to "20", "33" to "33 (padrão)",
                               "50" to "50", "70" to "70", "90" to "90"),
                        padLayout.gbaFrameskipThreshold
                    ) { updateLayout(padLayout.copy {gbaFrameskipThreshold = it}) }

                    DropdownRow("Otimização de ociosidade",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.gbaIdleOptimization
                    ) { updateLayout(padLayout.copy {gbaIdleOptimization = it}) }

                    DropdownRow("Permitir direções opostas",
                        listOf("OFF" to "Desligado", "ON" to "Ligado"),
                        padLayout.gbaAllowOpposite
                    ) { updateLayout(padLayout.copy {gbaAllowOpposite = it}) }

                    DropdownRow("Sensor solar",
                        listOf("0" to "0 (escuro)", "1" to "1", "2" to "2", "3" to "3",
                               "4" to "4", "5" to "5 (médio)", "6" to "6", "7" to "7",
                               "8" to "8", "9" to "9", "10" to "10 (claro)"),
                        padLayout.gbaSolarSensor
                    ) { updateLayout(padLayout.copy {gbaSolarSensor = it}) }

                    DropdownRow("Forçar RTC",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.gbaForceRTC
                    ) { updateLayout(padLayout.copy {gbaForceRTC = it}) }
                }
            }
            GamePlatform.MD -> item {
                SettingsSection("MD / SEGA (Genesis-Plus-GX)") {
                    DropdownRow("Região",
                        listOf("auto" to "Automático", "ntsc-u" to "NTSC-U (EUA)",
                               "pal" to "PAL (Europa)", "ntsc-j" to "NTSC-J (Japão)"),
                        padLayout.mdRegion
                    ) { updateLayout(padLayout.copy {mdRegion = it}) }

                    DropdownRow("Modelo do sistema",
                        listOf("auto" to "Automático", "md" to "Mega Drive",
                               "sms" to "Master System", "gg" to "Game Gear", "sg" to "SG-1000"),
                        padLayout.mdSystem
                    ) { updateLayout(padLayout.copy {mdSystem = it}) }

                    DropdownRow("Proporção",
                        listOf("auto" to "Automático", "4:3" to "4:3 (padrão)",
                               "16:9" to "16:9", "stretch" to "Esticar para tela cheia"),
                        padLayout.mdAspect
                    ) { updateLayout(padLayout.copy {mdAspect = it}) }

                    DropdownRow("Modo de renderização",
                        listOf("normal" to "Normal", "double" to "Dobro",
                               "interlaced" to "Entrelaçado"),
                        padLayout.mdRender
                    ) { updateLayout(padLayout.copy {mdRender = it}) }

                    DropdownRow("Filtro NTSC",
                        listOf("disabled" to "Desligado", "monochrome" to "Preto e branco", "rf" to "RF",
                               "composite" to "Composto", "s-video" to "S-Video", "rgb" to "RGB"),
                        padLayout.mdNtscFilter
                    ) { updateLayout(padLayout.copy {mdNtscFilter = it}) }

                    DropdownRow("Filtro LCD",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.mdLcdFilter
                    ) { updateLayout(padLayout.copy {mdLcdFilter = it}) }

                    DropdownRow("Overscan",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.mdOverscan
                    ) { updateLayout(padLayout.copy {mdOverscan = it}) }

                    DropdownRow("Tela estendida GG",
                        listOf("disabled" to "Desligado (original 160x144)", "enabled" to "Ligado (estendido 256x144)"),
                        padLayout.mdGgExtra
                    ) { updateLayout(padLayout.copy {mdGgExtra = it}) }

                    DropdownRow("Esticamento de tela GG",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.mdGgStretch
                    ) { updateLayout(padLayout.copy {mdGgStretch = it}) }

                    DropdownRow("Moldura esquerda",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.mdLeftBorder
                    ) { updateLayout(padLayout.copy {mdLeftBorder = it}) }

                    DropdownRow("Tipo de controle",
                        listOf("3 button" to "Controle de 3 botões (clássico)", "6 button" to "Controle de 6 botões (arcade)"),
                        padLayout.mdInput
                    ) { updateLayout(padLayout.copy {mdInput = it}) }

                    DropdownRow("Permitir entrada simultânea de cima e baixo",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.mdAllowUpDown
                    ) { updateLayout(padLayout.copy {mdAllowUpDown = it}) }

                    DropdownRow("Overclock",
                        listOf("100%" to "100%", "125%" to "125%",
                               "150%" to "150%", "200%" to "200%"),
                        padLayout.mdOverclock
                    ) { updateLayout(padLayout.copy {mdOverclock = it}) }

                    DropdownRow("Pulo de quadro",
                        listOf("0" to "0", "1" to "1", "2" to "2", "3" to "3", "4" to "4", "5" to "5"),
                        padLayout.mdFrameskip
                    ) { updateLayout(padLayout.copy {mdFrameskip = it}) }

                    DropdownRow("Inicialização rápida de CD",
                        listOf("enabled" to "Ligado (pula a animação do BIOS)", "disabled" to "Desligado"),
                        padLayout.mdCdFastboot
                    ) { updateLayout(padLayout.copy {mdCdFastboot = it}) }

                    DropdownRow("Fonte FM",
                        listOf("auto" to "Automático", "on" to "Ligado", "off" to "Desligado"),
                        padLayout.mdSmsFm
                    ) { updateLayout(padLayout.copy {mdSmsFm = it}) }
                }
            }
            GamePlatform.PCE -> item {
                SettingsSection("PCE / TG16 (Geargrafx)") {
                    DropdownRow("Modelo do console",
                        listOf("Auto" to "Automático", "PC Engine (JAP)" to "PC-Engine (Japão)",
                               "SuperGrafx (JAP)" to "SuperGrafx (Japão)",
                               "TurboGrafx-16 (USA)" to "TurboGrafx-16 (EUA)"),
                        padLayout.pceConsoleType
                    ) { updateLayout(padLayout.copy {pceConsoleType = it}) }

                    DropdownRow("Proporção",
                        listOf("1:1 PAR" to "1:1 (pixels quadrados)",
                               "4:3 DAR" to "4:3 (padrão)",
                               "6:5 DAR" to "6:5",
                               "16:9 DAR" to "16:9", "16:10 DAR" to "16:10"),
                        padLayout.pceAspect
                    ) { updateLayout(padLayout.copy {pceAspect = it}) }

                    DropdownRow("Overscan",
                        listOf("Disabled" to "Desligado", "Enabled" to "Ligado"),
                        padLayout.pceOverscan
                    ) { updateLayout(padLayout.copy {pceOverscan = it}) }

                    DropdownRow("Limite de sprites",
                        listOf("Disabled" to "Desligado (original, pode cintilar)", "Enabled" to "Ligado (elimina cintilação)"),
                        padLayout.pceNoSpriteLimit
                    ) { updateLayout(padLayout.copy {pceNoSpriteLimit = it}) }

                    DropdownRow("Paleta",
                        listOf("Standard RGB" to "RGB padrão", "Turboxray" to "Turboxray", "Kitrinx" to "Kitrinx"),
                        padLayout.pcePalette
                    ) { updateLayout(padLayout.copy {pcePalette = it}) }

                    DropdownRow("Permitir entrada simultânea de cima e baixo",
                        listOf("Disabled" to "Desligado", "Enabled" to "Ligado"),
                        padLayout.pceAllowUpDown
                    ) { updateLayout(padLayout.copy {pceAllowUpDown = it}) }

                    DropdownRow("TurboTap (multiplayer p/ 5)",
                        listOf("Disabled" to "Desligado", "Enabled" to "Ligado"),
                        padLayout.pceTurbotap
                    ) { updateLayout(padLayout.copy {pceTurbotap = it}) }

                    DropdownRow("Memory Base 128",
                        listOf("Auto" to "Automático", "Enabled" to "Ligado", "Disabled" to "Desligado"),
                        padLayout.pceMb128
                    ) { updateLayout(padLayout.copy {pceMb128 = it}) }

                    DropdownRow("CD BIOS",
                        listOf("Auto" to "Automático",
                               "System Card 1" to "System Card 1",
                               "System Card 2" to "System Card 2",
                               "System Card 3" to "System Card 3 (recomendado)",
                               "Game Express" to "Games Express"),
                        padLayout.pceCdromBios
                    ) { updateLayout(padLayout.copy {pceCdromBios = it}) }
                }
            }
            GamePlatform.DOS -> item {
                // 键名/取值均已对照预编译 libdosbox_pure_libretro_android.so 与
                // 上游 dosbox-pure core_options.h 校验，无效旧项已移除。
                SettingsSection("DOS (DOSBox-Pure)") {
                    DropdownRow("Chip de vídeo",
                        listOf(
                            "svga_s3" to "SVGA (S3 Trio64, recomendado)",
                            "vesa_nolfb" to "S3 Trio64 VESA 1.3",
                            "vesa_oldvbe" to "S3 Trio64 VESA antigo",
                            "svga_et3000" to "Tseng ET3000",
                            "svga_et4000" to "Tseng ET4000",
                            "svga_paradise" to "Paradise PVGA1A",
                            "vgaonly" to "VGA Only",
                            "ega" to "EGA",
                            "cga" to "CGA",
                            "tandy" to "Tandy",
                            "pcjr" to "PCjr",
                            "hercules" to "Hercules"
                        ),
                        padLayout.dosMachine
                    ) { updateLayout(padLayout.copy {dosMachine = it}) }

                    DropdownRow("Núcleo da CPU (desempenho)",
                        listOf(
                            "auto" to "Automático (recomendado)",
                            "dynamic" to "Recompilação dinâmica (mais rápido)",
                            "normal" to "Interpretador normal",
                            "simple" to "Interpretador simples (jogos antigos)"
                        ),
                        padLayout.dosCpuCore
                    ) { updateLayout(padLayout.copy {dosCpuCore = it}) }

                    DropdownRow("Tipo de CPU",
                        listOf(
                            "auto" to "Automático (recomendado)",
                            "386" to "386 (rápido)",
                            "386_slow" to "386 (com verificação de privilégio)",
                            "386_prefetch" to "386 (fila de prefetch, compatível com jogos antigos)",
                            "486_slow" to "486 (lento)",
                            "pentium_slow" to "Pentium (lento)"
                        ),
                        padLayout.dosCpuType
                    ) { updateLayout(padLayout.copy {dosCpuType = it}) }

                    DropdownRow("Tamanho da memória (vale ao reiniciar)",
                        listOf(
                            "4" to "4 MB", "8" to "8 MB", "16" to "16 MB (recomendado)",
                            "24" to "24 MB", "32" to "32 MB"
                        ),
                        padLayout.dosMemorySize
                    ) { updateLayout(padLayout.copy {dosMemorySize = it}) }

                    DropdownRow("Ciclos de CPU",
                        listOf(
                            "auto" to "Automático (recomendado)",
                            "max" to "Máximo",
                            "6000" to "6000 (80386)",
                            "10000" to "10000 (80486)",
                            "20000" to "20000 (Pentium)",
                            "40000" to "40000 (Pentium II)",
                            "80000" to "80000 (Pentium III)",
                            "custom" to "Personalizado"
                        ),
                        padLayout.dosCycles
                    ) { updateLayout(padLayout.copy {dosCycles = it}) }

                    if (padLayout.dosCycles == "custom") {
                        DropdownRow("Ciclos personalizados",
                            listOf("10000" to "10000", "20000" to "20000",
                                   "30000" to "30000", "50000" to "50000",
                                   "80000" to "80000", "100000" to "100000"),
                            padLayout.dosCyclesMax
                        ) { updateLayout(padLayout.copy {dosCyclesMax = it}) }
                    }

                    DropdownRow("Tipo de Sound Blaster",
                        listOf(
                            "sb16" to "Sound Blaster 16 (recomendado · padrão)",
                            "sbpro2" to "Sound Blaster Pro 2",
                            "sbpro1" to "Sound Blaster Pro",
                            "sb2" to "Sound Blaster 2.0",
                            "none" to "Sem som"
                        ),
                        padLayout.dosSbType
                    ) { updateLayout(padLayout.copy {dosSbType = it}) }

                    DropdownRow("Taxa de amostragem do mixer (núcleo)",
                        listOf(
                            "48000" to "48000 Hz (recomendado)",
                            "44100" to "44100 Hz",
                            "32000" to "32000 Hz",
                            "22050" to "22050 Hz",
                            "11025" to "11025 Hz",
                            "8000" to "8000 Hz",
                            "49716" to "49716 Hz (reprodução perfeita do OPL)"
                        ),
                        padLayout.dosAudiorate
                    ) { updateLayout(padLayout.copy {dosAudiorate = it}) }

                    DropdownRow("Inversão de estéreo",
                        listOf("false" to "Desligado", "true" to "Ligado"),
                        padLayout.dosSwapStereo
                    ) { updateLayout(padLayout.copy {dosSwapStereo = it}) }

                    DropdownRow("Placa de som Tandy",
                        listOf("auto" to "Automático", "on" to "Ligado", "off" to "Desligado"),
                        padLayout.dosTandySound
                    ) { updateLayout(padLayout.copy {dosTandySound = it}) }

                    DropdownRow("Modo de entrada do mouse",
                        listOf(
                            "touchpad" to "Touchpad (recomendado · padrão)",
                            "auto" to "Automático",
                            "virtual" to "Mouse virtual",
                            "direct" to "Controle direto",
                            "off" to "Desligado"
                        ),
                        padLayout.dosMouseInput
                    ) { updateLayout(padLayout.copy {dosMouseInput = it}) }

                    DropdownRow("Layout do teclado",
                        listOf(
                            "us" to "US (americano)", "uk" to "UK (britânico)",
                            "de" to "Alemão", "fr" to "Francês", "it" to "Italiano",
                            "es" to "Espanhol", "br" to "Brasil", "ru" to "Russo",
                            "jp" to "Japonês"
                        ),
                        padLayout.dosKeyboardLayout
                    ) { updateLayout(padLayout.copy {dosKeyboardLayout = it}) }

                    DropdownRow("Correção de proporção (CRT)",
                        listOf("false" to "Desligado", "true" to "Ligado"),
                        padLayout.dosAspectCorrection
                    ) { updateLayout(padLayout.copy {dosAspectCorrection = it}) }

                    DropdownRow("Modo CGA",
                        listOf(
                            "early_auto" to "Modelo inicial · composto automático (padrão)",
                            "early_on" to "Modelo inicial · composto ligado",
                            "early_off" to "Modelo inicial · composto desligado",
                            "late_auto" to "Modelo posterior · composto automático",
                            "late_on" to "Modelo posterior · composto ligado",
                            "late_off" to "Modelo posterior · composto desligado"
                        ),
                        padLayout.dosCgaMode
                    ) { updateLayout(padLayout.copy {dosCgaMode = it}) }

                    DropdownRow("Mapeamento automático de teclas",
                        listOf("on" to "Ligado (recomendado)", "off" to "Desligado"),
                        padLayout.dosAutoMapping
                    ) { updateLayout(padLayout.copy {dosAutoMapping = it}) }

                    DropdownRow("Placa de vídeo Voodoo",
                        listOf("off" to "Desligado", "on" to "Ligado"),
                        padLayout.dosVoodoo
                    ) { updateLayout(padLayout.copy {dosVoodoo = it}) }

                    DropdownRow("Forçar 60 fps",
                        listOf("on" to "Ligado (recomendado)", "off" to "Desligado"),
                        padLayout.dosForce60fps
                    ) { updateLayout(padLayout.copy {dosForce60fps = it}) }

                    DropdownRow("Tamanho do save",
                        listOf("on" to "Padrão", "500" to "500MB", "1000" to "1GB",
                               "2000" to "2GB", "4000" to "4GB", "8000" to "8GB", "0" to "Desligado"),
                        padLayout.dosSavestate
                    ) { updateLayout(padLayout.copy {dosSavestate = it}) }

                    DropdownRow("Modo de botões virtuais",
                        listOf("gamepad" to "Controle (botões redondos)", "keyboard" to "Teclado completo (QWERTY)"),
                        padLayout.dosInputMode
                    ) { updateLayout(padLayout.copy {dosInputMode = it}) }
                }
            }
            GamePlatform.ARCADE -> item {
                SettingsSection("Arcade (FBNeo)") {
                    DropdownRow("Controle de direção",
                        listOf("dpad" to "D-Pad em cruz", "analog" to "Analógico (Analog Stick)"),
                        padLayout.arcadeInputMode
                    ) { updateLayout(padLayout.copy {arcadeInputMode = it}) }

                    DropdownRow("Mostrar botões L2/R2",
                        listOf("false" to "Desligado (4 botões, padrão)", "true" to "Ligado (6 botões, luta)"),
                        padLayout.arcadeShowL2R2.toString()
                    ) { updateLayout(padLayout.copy {arcadeShowL2R2 = it.toBoolean()}) }

                    DropdownRow("Proporção",
                        listOf("auto" to "Automático", "4:3" to "4:3 (padrão)",
                               "3:4" to "3:4 (vertical)", "16:9" to "16:9", "16:15" to "16:15"),
                        padLayout.arcadeAspect
                    ) { updateLayout(padLayout.copy {arcadeAspect = it}) }

                    DropdownRow("Rotação da tela",
                        listOf("norotate" to "Sem rotação", "cw" to "90° no sentido horário",
                               "ccw" to "90° no sentido anti-horário", "flip" to "Girar 180°"),
                        padLayout.arcadeRotate
                    ) { updateLayout(padLayout.copy {arcadeRotate = it}) }

                    DropdownRow("Modo vertical",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.arcadeVerticalMode
                    ) { updateLayout(padLayout.copy {arcadeVerticalMode = it}) }

                    DropdownRow("Recortar overscan",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.arcadeCropOverscan
                    ) { updateLayout(padLayout.copy {arcadeCropOverscan = it}) }

                    DropdownRow("Velocidade da CPU",
                        listOf("100" to "100%", "75" to "75%", "50" to "50%",
                               "150" to "150%", "200" to "200%", "250" to "250%"),
                        padLayout.arcadeCpuSpeed
                    ) { updateLayout(padLayout.copy {arcadeCpuSpeed = it}) }

                    DropdownRow("Pulo de quadro",
                        listOf("0" to "0", "1" to "1", "2" to "2", "3" to "3",
                               "4" to "4", "5" to "5", "6" to "6", "8" to "8", "10" to "10"),
                        padLayout.arcadeFrameskip
                    ) { updateLayout(padLayout.copy {arcadeFrameskip = it}) }

                    DropdownRow("Forçar 60 Hz",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.arcadeForce60hz
                    ) { updateLayout(padLayout.copy {arcadeForce60hz = it}) }

                    DropdownRow("Taxa de amostragem",
                        listOf("48000" to "48000 Hz", "44100" to "44100 Hz",
                               "22050" to "22050 Hz"),
                        padLayout.arcadeSampleRate
                    ) { updateLayout(padLayout.copy {arcadeSampleRate = it}) }

                    DropdownRow("Interpolação de áudio",
                        listOf("0" to "Desligado", "1" to "Vizinho mais próximo", "2" to "Linear (recomendado)", "3" to "Cúbico"),
                        padLayout.arcadeAudioInterp
                    ) { updateLayout(padLayout.copy {arcadeAudioInterp = it}) }

                    DropdownRow("Filtro passa-baixa",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.arcadeLowpass
                    ) { updateLayout(padLayout.copy {arcadeLowpass = it}) }

                    DropdownRow("Modo NeoGeo",
                        listOf("MVS" to "MVS (arcade)", "AES" to "AES (doméstico)"),
                        padLayout.arcadeNeogeomode
                    ) { updateLayout(padLayout.copy {arcadeNeogeomode = it}) }

                    DropdownRow("Memory card",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.arcadeMemcard
                    ) { updateLayout(padLayout.copy {arcadeMemcard = it}) }

                    // ★★ 改版 ROM 兼容（参考 aFBN：免CRC启动 + IPS 补丁）★★
                    DropdownRow("Suporte a ROM modificada (sem CRC)",
                        listOf("enabled" to "Ligado (recomendado)", "disabled" to "Desligado (verificação rigorosa)"),
                        padLayout.arcadeAllowPatched
                    ) { updateLayout(padLayout.copy {arcadeAllowPatched = it}) }
                    InfoRow("Como usar ROMs modificadas: coloque o zip modificado (nomes/tamanhos internos iguais aos do original) em " +
                        "o diretório Android/data/com.nesstation.app/files/fbneo/fbneo/patched/, " +
                        "com o nome do conjunto original (ex.: kof97.zip); ao iniciar o jogo de mesmo nome, ele substitui o original automaticamente (ignorando o CRC)." +
                        "Desligar este item restaura a verificação rigorosa de CRC. Em partidas online, este item é forçado a desligar automaticamente.")
                    DropdownRow("Recordes (hiscore)",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.arcadeHiscores
                    ) { updateLayout(padLayout.copy {arcadeHiscores = it}) }
                    InfoRow("Patch IPS: coloque o pacote .dat (com os arquivos .ips no mesmo diretório) em " +
                        "Android/data/com.nesstation.app/files/fbneo/fbneo/ips/<nome do conjunto do jogo>/ " +
                        "diretório (ex.: ips/kof97/); é aplicado automaticamente ao iniciar o jogo. Precisa ligar «Suporte a ROM modificada»." +
                        "Em partidas online o patch é pulado automaticamente (a consistência dos dois lados tem prioridade).")
                }
            }
            GamePlatform.JAVA -> item {
                SettingsSection("Java (J2ME)") {
                    DropdownRow("Modo de botões virtuais",
                        listOf("gamepad" to "Controle (D-pad + A/B/X/Y)", "phone" to "Teclado do celular (12 teclas)"),
                        padLayout.javaInputMode
                    ) { updateLayout(padLayout.copy { javaInputMode = it }) }
                    DropdownRow("Escala da tela",
                        listOf("stretch" to "Esticar (preencher a tela) 【padrão】", "fit" to "Ajustar (manter proporção)", "center" to "Centralizar na resolução original"),
                        padLayout.javaScaleType
                    ) { updateLayout(padLayout.copy { javaScaleType = it }) }
                    // ★ v4.1 渲染模式（对齐 JL-Mod graphicsMode）：3D 游戏（m3g/
                    //   micro3d）必须用 OpenGL 加速路径；老存档 config.json 里若
                    //   是软件模式会导致 3D 帧率极低。全局设置优先于旧 config。
                    DropdownRow("Modo de renderização",
                        listOf("gl" to "Aceleração OpenGL (padrão, obrigatória para 3D)",
                               "software" to "Renderização por software (compatibilidade garantida)",
                               "hardware" to "Canvas por hardware (Android 8+)"),
                        padLayout.javaGraphicsMode
                    ) { updateLayout(padLayout.copy { javaGraphicsMode = it }) }
                    DropdownRow("Redesenho paralelo no modo software",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (menos engasgos)"),
                        if (padLayout.javaParallelRedraw) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy { javaParallelRedraw = (it == "enabled") }) }
                    InfoRow("A troca do modo de renderização vale ao entrar novamente no jogo (a view Canvas dentro do jogo é criada com o modo da inicialização). Para jogos 3D, recomenda-se OpenGL + renderização imediata.")
                    // 游戏逻辑分辨率（MIDlet 看到的屏幕尺寸）
                    DropdownRow("Resolução do jogo",
                        listOf(
                            "default" to "Padrão (segue a configuração do jogo)",
                            "auto" to "Automático (segue a tela do aparelho)",
                            "128x128" to "128 × 128",
                            "176x208" to "176 × 208 (clássico S60)",
                            "176x220" to "176 × 220",
                            "208x208" to "208 × 208",
                            "240x320" to "240 × 320 (mais comum)",
                            "240x400" to "240 × 400",
                            "320x240" to "320 × 240 (horizontal)",
                            "360x640" to "360 × 640",
                            "480x800" to "480 × 800",
                            "640x360" to "640 × 360 (horizontal)"
                        ),
                        padLayout.javaResolution
                    ) { updateLayout(padLayout.copy { javaResolution = it }) }
                    // 画面缩放比例（百分比），center 模式下可放大/缩小
                    DropdownRow("Proporção de escala da tela",
                        listOf(
                            "25" to "25%", "50" to "50%", "75" to "75%",
                            "100" to "100% (padrão)", "125" to "125%", "150" to "150%",
                            "175" to "175%", "200" to "200%", "300" to "300%", "400" to "400%"
                        ),
                        padLayout.javaScaleRatio
                    ) { updateLayout(padLayout.copy { javaScaleRatio = it }) }
                    DropdownRow("Limite de taxa de quadros",
                        listOf(
                            "0" to "Sem limite (padrão)", "60" to "60 FPS", "50" to "50 FPS",
                            "40" to "40 FPS", "30" to "30 FPS", "25" to "25 FPS", "15" to "15 FPS"
                        ),
                        padLayout.javaFpsLimit
                    ) { updateLayout(padLayout.copy { javaFpsLimit = it }) }
                    DropdownRow("Mostrar FPS",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        if (padLayout.javaShowFps) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy { javaShowFps = (it == "enabled") }) }
                    DropdownRow("Modo de renderização imediata",
                        listOf("enabled" to "Ligado (menu mais fluido)", "disabled" to "Desligado (menos cintilação)"),
                        if (padLayout.javaImmediateMode) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy { javaImmediateMode = (it == "enabled") }) }
                    DropdownRow("Suporte a entrada por toque",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado (força operação por teclado)"),
                        if (padLayout.javaTouchInput) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy { javaTouchInput = (it == "enabled") }) }
                    DropdownRow("Teclas numéricas também como direcionais",
                        listOf("enabled" to "Ligado (comportamento do aparelho real, recomendado)", "disabled" to "Desligado (só envia números)"),
                        if (padLayout.javaNumDualDispatch) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy { javaNumDualDispatch = (it == "enabled") }) }
                    // 按键映射：虚拟手柄按键 → 手机任意按键
                    Text(
                        "Mapeamento de teclas (botões virtuais → teclas do celular): mapeie A/B/X/Y, START, SELECT e o direcional do controle para teclas numéricas, direcionais, softkeys ou qualquer outra tecla do celular.",
                        // ★ v19: 剩余说明/提示文字亮黄化（用户反馈"高亮了个寂寞，剩下还是灰色"）
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp
                    )
                    JAVA_MAPPABLE_BUTTONS.forEach { (buttonId, buttonLabel) ->
                        val currentCode = javaButtonKeyMapGet(padLayout.javaButtonKeyMap, buttonId)
                        DropdownRow("Mapear $buttonLabel", JAVA_PHONE_KEY_OPTIONS, currentCode.toString()) { code ->
                            val newMap = javaButtonKeyMapSet(padLayout.javaButtonKeyMap, buttonId, code.toIntOrNull() ?: 0)
                            updateLayout(padLayout.copy { javaButtonKeyMap = newMap })
                        }
                    }
                }
            }
            GamePlatform.NDS -> item {
                // === NDS 双核心设置分离（melonDS / DraStic 激烈互不掺杂） ===
                // 三个区域：双核心通用（视图层实现，选任一核心都生效）、
                // melonDS 专属（仅选 melonDS 运行时读取）、激烈专属（仅选
                // 激烈运行时读取）。applyCoreOptions 已按引擎类型分流，
                // 两个核心的选项绝不交叉下发。
                SettingsSection("NDS geral · compartilhado pelos dois núcleos") {
                    DropdownRow("Disposição das telas",
                        listOf("Top/Bottom" to "Uma em cima da outra", "Bottom/Top" to "Uma embaixo da outra",
                               "Left/Right" to "Lado a lado", "Right/Left" to "Direita/esquerda",
                               "Top Only" to "Só a tela superior", "Bottom Only" to "Só a tela inferior",
                               "Hybrid Top" to "Híbrido (tela superior grande)", "Hybrid Bottom" to "Híbrido (tela inferior grande)"),
                        padLayout.ndsScreenLayout
                    ) { updateLayout(padLayout.copy {ndsScreenLayout = it}) }
                    Text(
                        "Ao iniciar um jogo de NDS, primeiro escolha o núcleo (melonDS ou DraStic)." +
                        "A «disposição das telas» é feita pela camada de visualização do frontend e vale para os dois núcleos;" +
                        "escala, filtros, máscaras e outras configurações de imagem ficam em «Configurações → Imagem», na configuração global." +
                        "As configurações das duas áreas exclusivas abaixo são independentes: o núcleo escolhido para rodar é o único que lê os valores da sua área.",
                        color = Color(0xFFFDD835), fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    Text(
                        "O modo de save é uma configuração global (vale para todos os núcleos) e fica em «Configurações → Armazenamento → Modo de save»" +
                        "(o NDS grava .sav, compatível com o melonDS oficial; os outros núcleos gravam .srm).",
                        color = Color(0xFFFDD835), fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                SettingsSection("Exclusivo do melonDS") {
                    DropdownRow("Modo do console",
                        listOf("DS" to "DS", "DSi" to "DSi"),
                        padLayout.ndsConsoleMode
                    ) { updateLayout(padLayout.copy {ndsConsoleMode = it}) }
                    DropdownRow("Espaço entre telas",
                        (0..20).map { it.toString() to "${it}px" },
                        padLayout.ndsScreenGap
                    ) { updateLayout(padLayout.copy {ndsScreenGap = it}) }
                    DropdownRow("Modo de tela pequena híbrida",
                        listOf("Bottom" to "Embaixo", "Top" to "Em cima", "Duplicate" to "Duplicar as duas telas"),
                        padLayout.ndsHybridSmallScreen
                    ) { updateLayout(padLayout.copy {ndsHybridSmallScreen = it}) }
                    DropdownRow("Modo de toque",
                        listOf("Touch" to "Toque", "Mouse" to "Mouse", "Joystick" to "Analógico", "disabled" to "Desligado"),
                        padLayout.ndsTouchMode
                    ) { updateLayout(padLayout.copy {ndsTouchMode = it}) }
                    DropdownRow("Cartão SD do DSi",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.ndsDsiSdcard
                    ) { updateLayout(padLayout.copy {ndsDsiSdcard = it}) }
                    DropdownRow("Endereço MAC aleatório",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.ndsRandomizeMac
                    ) { updateLayout(padLayout.copy {ndsRandomizeMac = it}) }
                    DropdownRow("Modo de troca de tela",
                        listOf("Toggle" to "Alternar", "Hold" to "Segurar"),
                        padLayout.ndsSwapscreenMode
                    ) { updateLayout(padLayout.copy {ndsSwapscreenMode = it}) }
                    DropdownRow("Renderizador OpenGL",
                        listOf("enabled" to "Ligado (aceleração por hardware, recomendado)", "disabled" to "Desligado (renderização por software)"),
                        padLayout.ndsOpenGlRenderer
                    ) { updateLayout(padLayout.copy {ndsOpenGlRenderer = it}) }
                    // ★ v24: 诚实标注 —— 随包 libmelonds .so 无任何 melonds_opengl_*
                    //   变量（纯软件渲染构建），GL 选项选了不会被核心读取。
                    Text(
                        "Nota: o núcleo melonDS incluído no pacote atual é uma build de renderização por software; o renderizador OpenGL e as opções GL abaixo não têm efeito por enquanto" +
                            "(só ficam como predefinição; voltam a valer automaticamente ao trocar para uma build do núcleo com OpenGL).",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    // 仅当 OpenGL 渲染器启用时显示分辨率选项
                    if (padLayout.ndsOpenGlRenderer == "enabled") {
                        DropdownRow("Resolução de renderização 3D",
                            listOf(
                                "1x native (256x192)" to "1x (256x192, nativo)",
                                "2x native (512x384)" to "2x (512x384)",
                                "3x native (768x576)" to "3x (768x576)",
                                "4x native (1024x768)" to "4x (1024x768)",
                                "5x native (1280x960)" to "5x (1280x960)",
                                "6x native (1536x1152)" to "6x (1536x1152)",
                                "7x native (1792x1344)" to "7x (1792x1344)",
                                "8x native (2048x1536)" to "8x (2048x1536)"
                            ),
                            padLayout.ndsResolution
                        ) { updateLayout(padLayout.copy {ndsResolution = it}) }
                        Text(
                            "★ Ao escolher um filtro de ampliação xBR/HQx, a resolução interna roda automaticamente em 1x durante a sessão" +
                            "para o filtro funcionar (o filtro tem prioridade; esta configuração é mantida como está e volta ao normal quando o filtro é desligado);" +
                            "se a imagem não mudar na hora, entre novamente no jogo e valerá.",
                            color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        DropdownRow("Otimização de polígonos OpenGL",
                            listOf("disabled" to "Desligado", "enabled" to "Ligado (menos erros gráficos)"),
                            padLayout.ndsOpenGlBetterPolygons
                        ) { updateLayout(padLayout.copy {ndsOpenGlBetterPolygons = it}) }
                        DropdownRow("Filtragem de texturas OpenGL",
                            listOf("nearest" to "Vizinho mais próximo (nítido)", "linear" to "Linear (suave)"),
                            padLayout.ndsOpenGlFiltering
                        ) { updateLayout(padLayout.copy {ndsOpenGlFiltering = it}) }
                    }
                    DropdownRow("Compilador JIT",
                        listOf("enabled" to "Ligado (acelera)", "disabled" to "Desligado (interpretador)"),
                        padLayout.ndsJitEnable
                    ) { updateLayout(padLayout.copy {ndsJitEnable = it}) }
                    DropdownRow("Tamanho do bloco JIT",
                        (1..24).map { it.toString() to it.toString() },
                        padLayout.ndsJitBlockSize
                    ) { updateLayout(padLayout.copy {ndsJitBlockSize = it}) }
                    DropdownRow("Memória rápida JIT",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.ndsJitFastMemory
                    ) { updateLayout(padLayout.copy {ndsJitFastMemory = it}) }
                    DropdownRow("Otimização de desvios JIT",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.ndsJitBranchOptimisations
                    ) { updateLayout(padLayout.copy {ndsJitBranchOptimisations = it}) }
                    DropdownRow("Otimização de literais JIT",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.ndsJitLiteralOptimisations
                    ) { updateLayout(padLayout.copy {ndsJitLiteralOptimisations = it}) }
                    DropdownRow("Interpolação de áudio",
                        listOf("Cosine" to "Cosseno (alta qualidade)", "Linear" to "Linear (médio)",
                               "Cubic" to "Cúbico (qualidade máxima)", "None" to "Nenhum (baixa qualidade)"),
                        padLayout.ndsAudioInterpolation
                    ) { updateLayout(padLayout.copy {ndsAudioInterpolation = it}) }
                    DropdownRow("Taxa de bits de áudio",
                        listOf("Automatic" to "Automático", "10-bit" to "10-bit", "16-bit" to "16-bit"),
                        padLayout.ndsAudioBitrate
                    ) { updateLayout(padLayout.copy {ndsAudioBitrate = it}) }
                    DropdownRow("Entrada do microfone",
                        listOf("Blow Noise" to "Som de sopro", "White Noise" to "Ruído branco"),
                        padLayout.ndsMicInput
                    ) { updateLayout(padLayout.copy {ndsMicInput = it}) }
                    DropdownRow("Idioma",
                        listOf("Japanese" to "Japonês", "English" to "English",
                               "French" to "Français", "German" to "Deutsch",
                               "Italian" to "Italiano", "Spanish" to "Español"),
                        padLayout.ndsLanguage
                    ) { updateLayout(padLayout.copy {ndsLanguage = it}) }
                    DropdownRow("Usar configurações do firmware",
                        listOf("disabled" to "Desligado (recomendado)", "enabled" to "Ligado"),
                        padLayout.ndsUseFwSettings
                    ) { updateLayout(padLayout.copy {ndsUseFwSettings = it}) }
                }
                // DraStic（激烈）核心专属设置 —— 与 melonDS 完全独立。
                // 激烈核心为原生推模型（模拟主循环 + OpenSL 音频 + GL/Canvas 渲染），
                // 下方选项仅在选择激烈核心运行时生效；选 melonDS 时整区忽略。
                // 选项集合/默认值/位域全部对照原版 DraStic r2.6.0.4a APK：
                // jadx 反编译 f0.h（SharedPreferences ↔ config 位域打包 f0.h.n()）
                // + libdrastic_arm64.so 反汇编消费链路验证。
                SettingsSection("Exclusivo do DraStic · Renderização de imagem") {
                    // 高清渲染 = config bit41：原生以 512×384（2x）内部分辨率渲染。
                    // GL 显示路径按 2x 纹理上传 —— 3D 游戏画面细腻度提升最直观。
                    DropdownRow("Renderização em HD (resolução 2x)",
                        listOf("disabled" to "Desligado 256×192 (padrão, resolução nativa)",
                               "enabled" to "Ligado 512×384 (HD 2x)"),
                        padLayout.ndsDrasticHdRender
                    ) { updateLayout(padLayout.copy {ndsDrasticHdRender = it}) }
                    Text(
                        "Depois de ligar, a resolução interna dobra (256×192 → 512×384), com melhora visível nos detalhes da imagem e nas bordas dos modelos 3D." +
                        "Vale ao entrar novamente no jogo; o modo HD usa automaticamente o caminho de exibição GL. Em aparelhos fracos, desligue se a taxa de quadros cair." +
                        "★ Pode valer junto com os filtros de ampliação (série xBR/HQx): numa sessão em HD, o frame é reduzido de 2:1 a partir do original para o filtro usar," +
                        "não é preciso escolher um ou outro.",
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    DropdownRow("Modo de exibição",
                        listOf("gl" to "Aceleração GL (padrão, reproduz o caminho de exibição original)",
                               "canvas" to "Bitmap de canvas (modo de compatibilidade)"),
                        padLayout.ndsDrasticDisplayMode
                    ) { updateLayout(padLayout.copy {ndsDrasticDisplayMode = it}) }
                    Text(
                        "Aceleração GL: o renderFrame nativo envia o pool de quadros direto como textura da GPU para desenhar," +
                        "sem cópia de bitmap, com suporte a texturas em HD e escala bilinear; em caso de erro de EGL, volta ao canvas automaticamente." +
                        "Canvas: caminho tradicional por bitmap, fallback de compatibilidade.",
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    DropdownRow("Filtro de suavização de imagem",
                        listOf("enabled" to "Bilinear (suave)", "disabled" to "Vizinho mais próximo (pixels nítidos)"),
                        padLayout.ndsDrasticSmoothFilter
                    ) { updateLayout(padLayout.copy {ndsDrasticSmoothFilter = it}) }
                    // 跳帧类型 = config bits5-7（_FrameskipType）
                    DropdownRow("Pulo de quadro (Frameskip)",
                        listOf("none" to "Desligado (padrão, renderiza todos os quadros)",
                               "manual" to "Manual (segue o valor de pulo de quadro abaixo)",
                               "auto" to "Automático (pula quadros conforme o desempenho)"),
                        padLayout.ndsDrasticFrameskipType
                    ) { updateLayout(padLayout.copy {ndsDrasticFrameskipType = it}) }
                    // 跳帧值 = config bits0-3（_FrameskipValue，原版默认 4）
                    DropdownRow("Valor de pulo de quadro",
                        (0..9).map { it.toString() to (if (it == 4) "$it (padrão)" else it.toString()) },
                        padLayout.ndsDrasticFrameskipValue
                    ) { updateLayout(padLayout.copy {ndsDrasticFrameskipValue = it}) }
                    // 安全跳帧 = config bit47（_FrameskipSafe）
                    DropdownRow("Pulo de quadro seguro",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (não rasga as duas telas ao pular quadros)"),
                        padLayout.ndsDrasticFrameskipSafe
                    ) { updateLayout(padLayout.copy {ndsDrasticFrameskipSafe = it}) }
                    // 多线程 3D = config bit28（_Threaded3D，原版默认关）
                    DropdownRow("Renderização 3D multithread",
                        listOf("disabled" to "Desligado (padrão, melhor compatibilidade)",
                               "enabled" to "Ligado (acelera jogos 3D pesados; alguns jogos podem ter problemas de imagem)"),
                        padLayout.ndsDrasticThreaded3D
                    ) { updateLayout(padLayout.copy {ndsDrasticThreaded3D = it}) }
                    Text(
                        "Dica do original: melhora o desempenho em jogos 3D pesados, mas alguns jogos podem ter problemas de imagem" +
                        "(como as telas trocadas); se houver problema de renderização, desligue esta opção.",
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    // 16 位渲染 = config bit23（_GlUse16Bit）
                    DropdownRow("Renderização em 16 bits",
                        listOf("disabled" to "Desligado 32 bits (padrão, melhor qualidade de imagem)",
                               "enabled" to "Ligado 16 bits (acelera aparelhos antigos)"),
                        padLayout.ndsDrastic16Bit
                    ) { updateLayout(padLayout.copy {ndsDrastic16Bit = it}) }
                    // 禁用边缘标记 = config bit40（_DisableEdgeMarking）
                    DropdownRow("Desativar marcação de bordas (Edge-Marking)",
                        listOf("disabled" to "Manter contorno 3D (padrão)",
                               "enabled" to "Desativar (acelera; o contorno some em alguns jogos)"),
                        padLayout.ndsDrasticEdgeMarking
                    ) { updateLayout(padLayout.copy {ndsDrasticEdgeMarking = it}) }
                    // 主屏固定上屏 = config bit35（_FixMainEngineScreen）
                    DropdownRow("Tela principal fixa na tela superior",
                        listOf("disabled" to "Desligado (padrão, segue a saída do próprio jogo)",
                               "enabled" to "Ligado (corrige o desalinhamento da tela principal em poucos jogos)"),
                        padLayout.ndsDrasticFixMainScreen
                    ) { updateLayout(padLayout.copy {ndsDrasticFixMainScreen = it}) }
                }
                SettingsSection("Exclusivo do DraStic · Thread de emulação / Avanço rápido / Cheats") {
                    // 模拟线程数 = config bits16-19（原版按核数自动 1/2/3，threads.cfg 可 1-8）
                    DropdownRow("Número de threads de emulação",
                        listOf("0" to "Automático (padrão: ≥4 núcleos=3, ≥2 núcleos=2, demais=1)") +
                            (1..8).map { it.toString() to "Forçar $it thread(s)" },
                        padLayout.ndsDrasticThreads
                    ) { updateLayout(padLayout.copy {ndsDrasticThreads = it}) }
                    Text(
                        "Jogos 3D são rasterizados em segmentos de 16 linhas; o número de threads decide o paralelismo. Se a imagem 3D só mostrar" +
                        "uma faixa no topo (o resto preto), mantenha «Automático» ou aumente o número de threads — o original nunca inicia com " +
                        "0/thread único de baixo paralelismo. A mudança vale totalmente ao entrar novamente no jogo.",
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    // 快进速率 = config bits12-15（_FfwdSpeed，原版默认 200%）
                    DropdownRow("Velocidade de avanço rápido",
                        listOf("0" to "50% (lento)",
                               "1" to "150%",
                               "2" to "200% (padrão)",
                               "3" to "300%",
                               "4" to "400%",
                               "5" to "Sem limite"),
                        padLayout.ndsDrasticFfwdRate
                    ) { updateLayout(padLayout.copy {ndsDrasticFfwdRate = it}) }
                    // 连发速度 = config bits32-34（_AutoFireSpeed，原版默认 2）
                    DropdownRow("Velocidade de turbo (Rapid-Fire)",
                        listOf("0" to "Velocidade 1 (mais rápida)", "1" to "Velocidade 2", "2" to "Velocidade 3 (padrão)",
                               "3" to "Velocidade 4", "4" to "Velocidade 5 (mais lenta)"),
                        padLayout.ndsDrasticAutofireSpeed
                    ) { updateLayout(padLayout.copy {ndsDrasticAutofireSpeed = it}) }
                    // 金手指 = config bit27（_CheatsEnabled）
                    DropdownRow("Cheats",
                        listOf("enabled" to "Ativado (padrão, ACTION REPLAY vale)",
                               "disabled" to "Desativado"),
                        padLayout.ndsDrasticCheatsEnabled
                    ) { updateLayout(padLayout.copy {ndsDrasticCheatsEnabled = it}) }
                    // Lua = config bit42（_LuaEnabled）
                    DropdownRow("Scripts Lua",
                        listOf("enabled" to "Ativado (padrão)", "disabled" to "Desativado"),
                        padLayout.ndsDrasticLuaEnabled
                    ) { updateLayout(padLayout.copy {ndsDrasticLuaEnabled = it}) }
                }
                SettingsSection("Exclusivo do DraStic · Áudio / Microfone") {
                    DropdownRow("Volume",
                        (0..100).step(10)
                            .map { it.toString() to (if (it == 0) "Mudo" else "$it%") },
                        padLayout.ndsDrasticVolume
                    ) { updateLayout(padLayout.copy {ndsDrasticVolume = it}) }
                    // 声音开关 = config bit31（_SoundEnabled）
                    DropdownRow("Som",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.ndsDrasticSound
                    ) { updateLayout(padLayout.copy {ndsDrasticSound = it}) }
                    // 音频延迟 = config bits8-9（_AudioLatency，原版默认 3=极高）
                    DropdownRow("Latência de áudio",
                        listOf("0" to "Baixa (menor latência, pode estourar)",
                               "1" to "Média",
                               "2" to "Alta",
                               "3" to "Altíssima (padrão, mais estável)"),
                        padLayout.ndsDrasticAudioLatency
                    ) { updateLayout(padLayout.copy {ndsDrasticAudioLatency = it}) }
                    // 麦克风启用 = config bit26（_MicEnabled）
                    DropdownRow("Microfone do aparelho",
                        listOf("enabled" to "Ativado (padrão, sopro/fala no microfone funciona)",
                               "disabled" to "Desativado"),
                        padLayout.ndsDrasticMicEnabled
                    ) { updateLayout(padLayout.copy {ndsDrasticMicEnabled = it}) }
                    // 麦克风等级 = config bits37-38（_MicLevel，原版默认 1）
                    DropdownRow("Sensibilidade do microfone",
                        listOf("0" to "Nível 1 (mínimo)", "1" to "Nível 2 (padrão)",
                               "2" to "Nível 3", "3" to "Nível 4 (máximo)"),
                        padLayout.ndsDrasticMicLevel
                    ) { updateLayout(padLayout.copy {ndsDrasticMicLevel = it}) }
                }
                SettingsSection("Exclusivo do DraStic · Sistema / Avançado") {
                    // Slot2 卡带 = config bits43-46（_Slot2Type，原版默认 GBA 卡）
                    DropdownRow("Tipo de Slot2 (slot de GBA)",
                        listOf("none" to "Nenhum",
                               "gba" to "Cartão GBA (padrão, jogos com link GBA)",
                               "sram" to "Cartão de memória SRAM",
                               "rumble" to "Cartão de vibração",
                               "motion_official" to "Cartão de movimento (oficial)",
                               "motion_homebrew" to "Cartão de movimento (Homebrew)"),
                        padLayout.ndsDrasticSlot2Type
                    ) { updateLayout(padLayout.copy {ndsDrasticSlot2Type = it}) }
                    // RTC = config bit39（_RtcSystemTime）
                    DropdownRow("RTC usa o horário do sistema",
                        listOf("disabled" to "Desligado (padrão, o relógio dentro do jogo anda independente)",
                               "enabled" to "Ligado (segue o relógio do aparelho)"),
                        padLayout.ndsDrasticRtcSystemTime
                    ) { updateLayout(padLayout.copy {ndsDrasticRtcSystemTime = it}) }
                    // 原生 FPS = config bit30（_ShowFPS）
                    DropdownRow("Sobreposição de FPS nativa",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (canto superior esquerdo da tela)"),
                        padLayout.ndsDrasticShowFps
                    ) { updateLayout(padLayout.copy {ndsDrasticShowFps = it}) }
                    // 即时存档内含游戏存档 = config bit25（_BackupInSavestates）
                    DropdownRow("Save state inclui o save do jogo",
                        listOf("enabled" to "Incluir (padrão, carregar não perde o progresso)",
                               "disabled" to "Não incluir"),
                        padLayout.ndsDrasticBackupInSavestates
                    ) { updateLayout(padLayout.copy {ndsDrasticBackupInSavestates = it}) }
                    // 忽略卡带容量 = config bit24（_IgnoreGamecardLimit）
                    DropdownRow("Ignorar limite de tamanho do cartucho",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (compatível com ROMs gigantes)"),
                        padLayout.ndsDrasticIgnoreCardLimit
                    ) { updateLayout(padLayout.copy {ndsDrasticIgnoreCardLimit = it}) }
                    // ROM 自动裁边 = config bit36（_AutoTrim）
                    DropdownRow("Corte automático de ROM (Auto-Trim)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (economiza memória)"),
                        padLayout.ndsDrasticAutoTrim
                    ) { updateLayout(padLayout.copy {ndsDrasticAutoTrim = it}) }
                    // 预解压到内存 = config bit48（_PreloadRoms）
                    DropdownRow("Descompactar a ROM na memória",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera ROMs em zip, usa memória)"),
                        padLayout.ndsDrasticPreloadRoms
                    ) { updateLayout(padLayout.copy {ndsDrasticPreloadRoms = it}) }
                    // 自动存档间隔（setAutosaveInterval）
                    DropdownRow("Intervalo de autosave",
                        listOf("0" to "Desligado (padrão)", "300" to "5 minutos",
                               "900" to "15 minutos", "1800" to "30 minutos"),
                        padLayout.ndsDrasticAutosave
                    ) { updateLayout(padLayout.copy {ndsDrasticAutosave = it}) }
                    // 注：激烈核心的独立存档格式（sav/dsv）选项已移除 ——
                    // 电池存档恒为裸 .sav，位置与格式完全跟随全局存档方式
                    //（设置 → 存储 → 存档方式），与 melonDS 同一份文件互通。
                    Text(
                        "O save segue a configuração global: o save de bateria é sempre .sav puro, e o local é decidido por «Configurações → Armazenamento → Modo de save»" +
                        "(diretório unificado de saves = saves/<gameId>.sav; local próprio do núcleo = mesmo diretório e nome da ROM)." +
                        "Compartilha o mesmo save do jogo com o núcleo melonDS, então trocar de núcleo não perde o progresso (saves .dsv antigos migram automaticamente ao entrar no jogo).",
                        color = Color(0xFFFDD835), fontSize = 11.sp, lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    Text(
                        "As configurações acima só valem quando, ao iniciar um jogo de NDS, você escolhe o núcleo «DraStic»," +
                        "o núcleo melonDS ignora tudo (e vice-versa; os dois núcleos não leem as configurações um do outro)." +
                        "A maioria das opções vale na hora ao mudar durante o jogo; renderização em HD / número de threads / Slot2 precisam de reinício do jogo." +
                        "Todos os padrões = configurações de fábrica do DraStic original.",
                        color = Color(0xFFFDD835), fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
            GamePlatform.PSX -> item {
                // 键名/取值已对照预编译 libpcsx_rearmed_libretro_android.so
                // 与 notaz/pcsx_rearmed 上游 libretro_core_options.h 校验。
                // 说明: PCSX-ReARMed 的 libretro 核心只有软件 GPU 插件
                // (gpu_neon/gpu_unai/gpu_peops)，没有 Vulkan/OpenGL 硬件渲染；
                // 性能主要靠 动态重编译(DRC)、DRC/GPU 线程化、跳帧 与 CPU 频率。
                SettingsSection("PSX (PCSX-ReARMed) · Sistema") {
                    DropdownRow("BIOS",
                        listOf("auto" to "Automático", "HLE" to "HLE (sem BIOS)",
                               "scph1000" to "SCPH-1000 (Japão)", "scph1001" to "SCPH-1001 (EUA)",
                               "scph1002" to "SCPH-1002 (Europa)", "scph5500" to "SCPH-5500 (Japão)",
                               "scph5501" to "SCPH-5501 (EUA)", "scph5502" to "SCPH-5502 (Europa)",
                               "psxonpsp660" to "PSP-660"),
                        padLayout.pscxBios
                    ) { updateLayout(padLayout.copy {pscxBios = it}) }
                    DropdownRow("Região",
                        listOf("auto" to "Automático", "ntsc" to "NTSC", "pal" to "PAL"),
                        padLayout.pscxRegion
                    ) { updateLayout(padLayout.copy {pscxRegion = it}) }
                    DropdownRow("Mostrar tela de inicialização do BIOS",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.pscxShowBootlogo
                    ) { updateLayout(padLayout.copy {pscxShowBootlogo = it}) }
                    DropdownRow("Memory card 1",
                        listOf("libretro" to "Libretro (independente por jogo)", "serial" to "Slot serial",
                               "shared" to "Compartilhado (o mesmo para todos os jogos)", "none" to "Desligado"),
                        padLayout.pscxMemcard1
                    ) { updateLayout(padLayout.copy {pscxMemcard1 = it}) }
                    DropdownRow("Memory card 2",
                        listOf("shared" to "Compartilhado (padrão)", "libretro" to "Libretro",
                               "serial" to "Slot serial", "none" to "Desligado"),
                        padLayout.pscxMemcard2
                    ) { updateLayout(padLayout.copy {pscxMemcard2 = it}) }
                    DropdownRow("Setores de pré-leitura de CD",
                        listOf("0" to "0", "4" to "4", "8" to "8", "12" to "12 (padrão)",
                               "16" to "16", "20" to "20", "30" to "30"),
                        padLayout.pscxCdReadahead
                    ) { updateLayout(padLayout.copy {pscxCdReadahead = it}) }
                    DropdownRow("Centralizar tela",
                        listOf("auto" to "Automático (recomendado)", "game" to "Conteúdo do jogo",
                               "borderless" to "Sem bordas", "manual" to "Manual (junto com o deslocamento abaixo)"),
                        padLayout.pscxCentering
                    ) { updateLayout(padLayout.copy {pscxCentering = it}) }
                    // ★ v23: 上游 manual 居中 + 三个偏移微调项（仅 manual 时显示）
                    if (padLayout.pscxCentering == "manual") {
                        DropdownRow("Posição X manual",
                            (-16..16 step 2).map { v -> v.toString() to if (v == 0) "0 (padrão)" else v.toString() },
                            padLayout.pscxCenteringX
                        ) { updateLayout(padLayout.copy {pscxCenteringX = it}) }
                        DropdownRow("Posição Y manual",
                            (-16..16).map { v -> v.toString() to if (v == 0) "0 (padrão)" else v.toString() },
                            padLayout.pscxCenteringY
                        ) { updateLayout(padLayout.copy {pscxCenteringY = it}) }
                        DropdownRow("Ajuste manual de altura",
                            listOf(-64, -48, -40, -32, -24, -16, -8, -7, -6, -5,
                                   -4, -3, -2, -1, 0)
                                .map { v -> v.toString() to if (v == 0) "0 (padrão)" else v.toString() },
                            padLayout.pscxCenteringHAdj
                        ) { updateLayout(padLayout.copy {pscxCenteringHAdj = it}) }
                    }
                }

                SettingsSection("PSX · Desempenho") {
                    DropdownRow("Recompilação dinâmica DRC",
                        listOf("enabled" to "Ligado (recomendado · crítico para o desempenho)", "disabled" to "Desligado (interpretador lento)"),
                        padLayout.pscxDrc
                    ) { updateLayout(padLayout.copy {pscxDrc = it}) }
                    DropdownRow("DRC com threads",
                        listOf("auto" to "Automático (recomendado)", "enabled" to "Ligado",
                               "disabled" to "Desligado"),
                        padLayout.pscxDrcThread
                    ) { updateLayout(padLayout.copy {pscxDrcThread = it}) }
                    DropdownRow("Renderização de GPU com threads",
                        listOf("auto" to "Automático (recomendado · acelera muito em multicore)", "enabled" to "Ligado",
                               "disabled" to "Desligado"),
                        padLayout.pscxGpuThreadRendering
                    ) { updateLayout(padLayout.copy {pscxGpuThreadRendering = it}) }
                    DropdownRow("Frequência da CPU do PSX",
                        listOf(
                            "auto" to "Automático (recomendado)",
                            "50" to "50%", "57" to "57% (valor padrão medido)",
                            "60" to "60%", "70" to "70%", "80" to "80%",
                            "90" to "90%", "100" to "100%"
                        ),
                        padLayout.pscxClock
                    ) { updateLayout(padLayout.copy {pscxClock = it}) }
                    Text(
                        "O overclock pode reduzir o slowdown em alguns jogos, mas alto demais pode travar/falhar na imagem; geralmente mantenha em «Automático».",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Tipo de pulo de quadro",
                        listOf("disabled" to "Desligado", "auto" to "Automático",
                               "auto_threshold" to "Automático (por limite)", "fixed_interval" to "Intervalo fixo"),
                        padLayout.pscxFrameskipType
                    ) { updateLayout(padLayout.copy {pscxFrameskipType = it}) }
                    if (padLayout.pscxFrameskipType == "fixed_interval") {
                        DropdownRow("Número fixo de quadros pulados",
                            (1..10).map { it.toString() to it.toString() },
                            padLayout.pscxFrameskip
                        ) { updateLayout(padLayout.copy {pscxFrameskip = it}) }
                    }
                    if (padLayout.pscxFrameskipType == "auto_threshold") {
                        DropdownRow("Limite de pulo de quadro %",
                            listOf("15","18","21","24","27","30","33","36","39","42",
                                   "45","48","51","54","57","60","65","70","75","80")
                                .map {
                                    v -> v to if (v=="33") "33 (padrão)" else v },
                            padLayout.pscxFrameskipThreshold
                        ) { updateLayout(padLayout.copy {pscxFrameskipThreshold = it}) }
                    }
                    Text(
                        "O pulo de quadro pode garantir áudio fluido em aparelhos fracos (evitando estouros por buffer vazio), ao custo de imagem menos contínua.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Taxa de quadros fracionária (velocidade PAL precisa)",
                        listOf("auto" to "Automático", "enabled" to "Forçar ligado", "disabled" to "Desativado"),
                        padLayout.pscxFractionalFps
                    ) { updateLayout(padLayout.copy {pscxFractionalFps = it}) }
                    DropdownRow("Aceleração de CD (inseguro)",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (acelera · risco de compatibilidade)"),
                        padLayout.pscxCdTurbo
                    ) { updateLayout(padLayout.copy {pscxCdTurbo = it}) }

                    // ★ v23: 上游 speed_hack 目录补全（libretro_core_options.h +
                    //   预编译 .so strings 双实证；默认全关 —— 开启提速明显但
                    //   有兼容风险，逐个试、出问题立即关闭）
                    Text(
                        "Hacks de aceleração (speed_hack do upstream): todos desligados por padrão; ligados, aceleram bastante, mas podem causar imagem corrompida/travamento/save anormal.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Desativar verificação de memória SMC",
                        listOf("disabled" to "Desligado (padrão · estável)", "enabled" to "Ligado (acelera · pode travar ao carregar)"),
                        padLayout.pscxNoSmc
                    ) { updateLayout(padLayout.copy {pscxNoSmc = it}) }
                    DropdownRow("GTE sem atualização de registradores",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera · pode dar erro de renderização)"),
                        padLayout.pscxGteRegsUnneeded
                    ) { updateLayout(padLayout.copy {pscxGteRegsUnneeded = it}) }
                    DropdownRow("Desativar flags do GTE",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera · pode dar erro de renderização)"),
                        padLayout.pscxNoGteFlags
                    ) { updateLayout(padLayout.copy {pscxNoGteFlags = it}) }
                    DropdownRow("Desativar pausa de CPU/GTE",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera · alguns jogos ficam rápidos demais)"),
                        padLayout.pscxNoStalls
                    ) { updateLayout(padLayout.copy {pscxNoStalls = it}) }

                    // ★ v23: 一键恢复性能推荐（防旧存档残留关闭值 → 「JIT失效」感知）
                    TextButtonRow("Restaurar recomendações de desempenho (PSX) com um toque",
                        "DRC=ligado · thread DRC=automática · thread de renderização GPU=automática · pulo de quadro=desligado · hacks de aceleração=todos desligados",
                        onClick = {
                            updateLayout(padLayout.copy {
                                pscxDrc = "enabled"
                                pscxDrcThread = "auto"
                                pscxGpuThreadRendering = "auto"
                                pscxFrameskipType = "disabled"
                                pscxNoSmc = "disabled"
                                pscxGteRegsUnneeded = "disabled"
                                pscxNoGteFlags = "disabled"
                                pscxNoStalls = "disabled"
                            })
                        })
                }

                SettingsSection("PSX · Imagem") {
                    // ★ v24: 补上「分辨率倍数」—— 此前只在游戏内面板有，主设置页没有
                    //   （用户两处找不一致的根因之一）。与游戏内同款：前端整数放大，
                    //   热切换立即生效；选 >1 时自动关闭互斥的「高质量缩放」
                    //   （native 层二者互斥，同时开 = 倍数被无声跳过）。
                    DropdownRow("Multiplicador de resolução (vale na hora)",
                        listOf("1" to "1x (nativo · padrão)", "2" to "2x (nítido · recomendado)",
                               "3" to "3x (mais nítido)", "4" to "4x (mais nítido · só aparelhos potentes)"),
                        padLayout.pscxResScale
                    ) { v ->
                        updateLayout(padLayout.copy {
                            pscxResScale = v
                            if (v != "1") highQualityScaling = false
                        })
                    }
                    Text(
                        "O multiplicador de resolução = ampliação por vizinho mais próximo em múltiplos inteiros feita pelo frontend (troca a quente; vale para 2D/CG/FMV);" +
                            "se um filtro de ampliação do tipo XBR/HQx ou a «escala de alta qualidade» estiver ligado, o multiplicador é pulado automaticamente (são mutuamente exclusivos)." +
                            "Pode somar com o reforço NEON 2x abaixo (re-renderização interna do núcleo, só 3D, precisa entrar novamente no jogo).",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Dithering (transição de cores)",
                        listOf("enabled" to "Ligado (efeito original)", "disabled" to "Desligado",
                               "force" to "Forçado (liga mesmo quando o jogo desliga · terceiro valor do upstream)"),
                        padLayout.pscxDithering
                    ) { updateLayout(padLayout.copy {pscxDithering = it}) }
                    DropdownRow("Saída de cores em 32 bits",
                        listOf("disabled" to "Desligado (16 bits · mais rápido)", "enabled" to "Ligado (32 bits · mais preciso)"),
                        padLayout.pscxRgb32
                    ) { updateLayout(padLayout.copy {pscxRgb32 = it}) }
                    DropdownRow("Downsampling de alta resolução",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (480i→240p, acelera)"),
                        padLayout.pscxScaleHires
                    ) { updateLayout(padLayout.copy {pscxScaleHires = it}) }
                    DropdownRow("Área de overscan",
                        listOf("disabled" to "Ocultar", "enabled" to "Mostrar"),
                        padLayout.pscxShowOverscan
                    ) { updateLayout(padLayout.copy {pscxShowOverscan = it}) }
                    DropdownRow("Otimização de entrelaçamento NEON",
                        listOf("auto" to "Automático", "enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.pscxNeonInterlace
                    ) { updateLayout(padLayout.copy {pscxNeonInterlace = it}) }
                    DropdownRow("Reforço de resolução em HD (2x · precisa entrar novamente no jogo)",
                        listOf("disabled" to "Desligado (padrão · mais rápido)",
                               "enabled" to "Renderização 2x (só 3D · mais nítido · exige mais desempenho)"),
                        padLayout.pscxNeonEnhance
                    ) { updateLayout(padLayout.copy {pscxNeonEnhance = it}) }
                    DropdownRow("Reforço 2x · hack de aceleração (precisa entrar novamente no jogo)",
                        listOf("disabled" to "Desligado (padrão · estável)", "enabled" to "Ligado (acelera · risco de compatibilidade)"),
                        padLayout.pscxNeonEnhanceNoMain
                    ) { updateLayout(padLayout.copy {pscxNeonEnhanceNoMain = it}) }
                    DropdownRow("Reforço 2x · correção de textura",
                        listOf("enabled" to "Ligado (padrão do upstream · corrige texturas deslocadas)", "disabled" to "Desligado"),
                        padLayout.pscxNeonEnhanceTexAdj
                    ) { updateLayout(padLayout.copy {pscxNeonEnhanceTexAdj = it}) }
                    Text(
                        "Sobre o reforço NEON 2x (confirmado no upstream notaz/pcsx_rearmed): ① o reforço 2x = renderização interna NEON em 2x," +
                        "só vale para imagem 3D e quando o jogo está em modo de resolução padrão (≤512x256) (jogos em alta resolução 480i/512i e" +
                        " FMV não são reforçados, por decisão do upstream); ② depois de mudar, saia e entre novamente no jogo (o callback do plugin só lê ao abrir o plugin);" +
                        "③ não ligue junto com o «downsampling de alta resolução» (ele cortaria a saída 2x de volta ao tamanho original, anulando o reforço);" +
                        "④ 3x/4x e renderização por hardware Vulkan/OpenGL exigem trocar o .so do núcleo pré-compilado; o frontend não consegue injetar." +
                        "Para verificar: depois de ligar o 2x e entrar novamente no jogo, o painel dentro do jogo mostra a saída do núcleo dobrada (ex.: 640x480).",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Mostrar FPS interno",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (taxa de quadros na tela)"),
                        padLayout.pscxDisplayInternalFps
                    ) { updateLayout(padLayout.copy {pscxDisplayInternalFps = it}) }
                    DropdownRow("Dicas de informações de execução",
                        listOf("enabled" to "Ligado (padrão do upstream)", "disabled" to "Desligado"),
                        padLayout.pscxDisplayInfo
                    ) { updateLayout(padLayout.copy {pscxDisplayInfo = it}) }
                    DropdownRow("Modo de troca alternada",
                        listOf("auto" to "Automático", "early" to "Troca cedo", "late" to "Troca tarde"),
                        padLayout.pscxAltFlip
                    ) { updateLayout(padLayout.copy {pscxAltFlip = it}) }
                }

                SettingsSection("PSX · Áudio SPU") {
                    DropdownRow("Interpolação SPU",
                        listOf("simple" to "Simples (recomendado · mais rápido)", "gaussian" to "Gaussiano (mais próximo do original)",
                               "cubic" to "Cúbico (alta qualidade · mais lento)", "off" to "Desligado (mais rápido · qualidade de som ruim)"),
                        padLayout.pscxSpuInterp
                    ) { updateLayout(padLayout.copy {pscxSpuInterp = it}) }
                    DropdownRow("Reverb SPU",
                        listOf("enabled" to "Ligado (efeito do original)", "disabled" to "Desligado (acelera)"),
                        padLayout.pscxSpuReverb
                    ) { updateLayout(padLayout.copy {pscxSpuReverb = it}) }
                    DropdownRow("Trilhas de CD (CDDA)",
                        listOf("enabled" to "Tocar (padrão)", "disabled" to "Desligado (acelera)"),
                        padLayout.pscxCdAudio
                    ) { updateLayout(padLayout.copy {pscxCdAudio = it}) }
                    DropdownRow("Decodificação de áudio XA",
                        listOf("enabled" to "Tocar (padrão)", "disabled" to "Desligado (acelera)"),
                        padLayout.pscxXaAudio
                    ) { updateLayout(padLayout.copy {pscxXaAudio = it}) }
                    DropdownRow("SPU com threads",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.pscxSpuThread
                    ) { updateLayout(padLayout.copy {pscxSpuThread = it}) }
                }

                SettingsSection("PSX · Controle / Entrada") {
                    DropdownRow("Tipo de controle do P1",
                        listOf("standard" to "Controle digital padrão", "analog" to "Controle analógico DualShock",
                               "negcon" to "Volante neGcon", "gun" to "Pistola de luz G-Con"),
                        padLayout.pscxPad1Type
                    ) { updateLayout(padLayout.copy {pscxPad1Type = it}) }
                    DropdownRow("Tipo de controle do P2",
                        listOf("standard" to "Controle digital padrão", "analog" to "Controle analógico DualShock",
                               "negcon" to "Volante neGcon", "gun" to "Pistola de luz G-Con"),
                        padLayout.pscxPad2Type
                    ) { updateLayout(padLayout.copy {pscxPad2Type = it}) }
                    Text(
                        "O modo DualShock é para jogos que precisam do analógico (ex.: Ape Escape); depois de trocar, entre novamente no jogo.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Vibração",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.pscxVibration
                    ) { updateLayout(padLayout.copy {pscxVibration = it}) }
                    DropdownRow("Multitap",
                        listOf("disabled" to "Desligado", "port 1" to "Porta 1 (até 5 jogadores)",
                               "port 2" to "Porta 2 (até 5 jogadores)", "ports 1 and 2" to "Duas portas (até 8 jogadores)"),
                        padLayout.pscxMultitap
                    ) { updateLayout(padLayout.copy {pscxMultitap = it}) }
                    DropdownRow("Limite do analógico",
                        listOf("square" to "Quadrado (recomendado)", "circle" to "Redondo"),
                        padLayout.pscxAnalogAxis
                    ) { updateLayout(padLayout.copy {pscxAnalogAxis = it}) }
                    DropdownRow("Resposta de giro do neGcon",
                        listOf("linear" to "Linear", "quadratic" to "Quadrática (recomendada)",
                               "cubic" to "Cúbico"),
                        padLayout.pscxNegconResponse
                    ) { updateLayout(padLayout.copy {pscxNegconResponse = it}) }
                    DropdownRow("Zona morta do neGcon %",
                        listOf("0","3","5","7","10","13","15","17","20","23","25","27","30")
                            .map { v -> v to if (v=="0") "0 (padrão)" else v },
                        padLayout.pscxNegconDeadzone
                    ) { updateLayout(padLayout.copy {pscxNegconDeadzone = it}) }
                }

                SettingsSection("PSX · Correções de compatibilidade") {
                    // ★ v24: 移除「Peops 奇偶位 Hack」—— 随包 .so strings 实证无
                    //   pcsx_rearmed_gpu_peops_odd_even_bit 变量（只有展示开关
                    //   pcsx_rearmed_show_gpu_peops_settings），该设置永远无效，
                    //   与游戏内面板同步删除，两处不再各留一个死项。
                    DropdownRow("Emulação de iCache",
                        listOf("enabled" to "Ligado (a série F1 precisa)", "disabled" to "Desligado (um pouco mais rápido)"),
                        padLayout.pscxIcache
                    ) { updateLayout(padLayout.copy {pscxIcache = it}) }
                    DropdownRow("Emulação de exceção/ponto de interrupção",
                        listOf("disabled" to "Desligado (padrão · mais rápido)", "enabled" to "Ligado (só interpretador · depuração de homebrew)"),
                        padLayout.pscxExceptionEmu
                    ) { updateLayout(padLayout.copy {pscxExceptionEmu = it}) }
                }
            }
            GamePlatform.PS2 -> item {
                // PCEE2 核心 — 上游 PCSX2 (v2.7.523) 的 libretro 官方 Android 构建。
                // 键名/取值已对照 pcee2-libretro 源码 Libretro.cpp definitions[] 表验证
                // (WizzardSK/pcee2-libretro, 与预编译 libpcee2_libretro_android.so 同源)。
                SettingsSection("PS2 (PCSX2) · Imagem") {
                    // ARMSX2 核心已启用 Vulkan (USE_VULKAN=ON)。★ v22: 官方
                    // pcsx2_renderer 无 "auto" 值（默认 vulkan，上游选项表实证）
                    // —— applyCoreOptions 发送侧已归一 auto→vulkan；opengl 用
                    // OpenGL ES，vulkan 强制 Vulkan，software 用 CPU 软渲染。均可即时切换。
                    DropdownRow("Renderizador",
                        listOf("auto" to "Automático (Vulkan primeiro)",
                               "vulkan" to "Vulkan (aceleração por hardware)",
                               "opengl" to "OpenGL (aceleração por hardware)",
                               "software" to "Software (renderização por software)"),
                        padLayout.ps2Renderer
                    ) { updateLayout(padLayout.copy {ps2Renderer = it}) }
                    // 分辨率倍数 — 1x 原生 640x448，4x = 2560x1792。
                    DropdownRow("Multiplicador de resolução",
                        listOf("1" to "1x (nativo 640x448)", "2" to "2x (1280x896)",
                               "3" to "3x (1920x1344)", "4" to "4x (2560x1792, só aparelhos potentes)"),
                        padLayout.ps2ResMulti
                    ) { updateLayout(padLayout.copy {ps2ResMulti = it}) }
                    DropdownRow("Filtragem bilinear",
                        listOf("enabled" to "Ligado (suavização nativa do PS2)", "disabled" to "Desligado (estilo pixel)"),
                        padLayout.ps2Bilinear
                    ) { updateLayout(padLayout.copy {ps2Bilinear = it}) }
                    DropdownRow("Filtragem trilinear",
                        listOf("auto" to "Automático (padrão)", "off" to "Desligado",
                               "ps2" to "Nativo do PS2", "forced" to "Forçado"),
                        padLayout.ps2Trilinear
                    ) { updateLayout(padLayout.copy {ps2Trilinear = it}) }
                    DropdownRow("Filtragem anisotrópica",
                        listOf("0" to "Desligado", "2" to "2x", "4" to "4x", "8" to "8x", "16" to "16x"),
                        padLayout.ps2Anisotropic
                    ) { updateLayout(padLayout.copy {ps2Anisotropic = it}) }
                    DropdownRow("Dithering",
                        listOf("2" to "Sem escala (padrão do PS2)", "1" to "Escalar", "0" to "Desligado (remove banding)"),
                        padLayout.ps2Dithering
                    ) { updateLayout(padLayout.copy {ps2Dithering = it}) }
                    DropdownRow("Mipmapping por hardware",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado (acelera)"),
                        padLayout.ps2Mipmapping
                    ) { updateLayout(padLayout.copy {ps2Mipmapping = it}) }
                    DropdownRow("Modo de desentrelaçamento",
                        listOf("0" to "Automático (padrão)", "1" to "Desligado", "4" to "Bob (TFF)",
                               "5" to "Bob (BFF)", "8" to "Adaptive (TFF)", "9" to "Adaptive (BFF)"),
                        padLayout.ps2Deinterlace
                    ) { updateLayout(padLayout.copy {ps2Deinterlace = it}) }
                    // 以下为 ARMSX2 native 渲染增强设置 — TVShader/HalfPixelOffset/
                    // TexturePreloadingLevel 枚举值对照 ARMSX2 全屏设置 UI。
                    DropdownRow("Filtro de TV (TV Shader)",
                        listOf("0" to "Nenhum (padrão)", "1" to "Scanlines",
                               "2" to "Diagonal", "3" to "Triangular",
                               "4" to "Ondas (Wave)", "5" to "Lottes CRT",
                               "6" to "4xRGSS", "7" to "NxAGSS"),
                        padLayout.ps2TvShader
                    ) { updateLayout(padLayout.copy {ps2TvShader = it}) }
                    DropdownRow("Reforço de imagem (ShadeBoost)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (brilho, contraste, saturação e gama = 50)"),
                        padLayout.ps2ShadeBoost
                    ) { updateLayout(padLayout.copy {ps2ShadeBoost = it}) }
                    DropdownRow("Deslocamento de meio pixel (Half-pixel)",
                        listOf("0" to "Desligado (padrão)", "1" to "Normal",
                               "2" to "Especial", "3" to "Especial agressivo",
                               "4" to "Nativo", "5" to "Nativo + deslocamento de textura"),
                        padLayout.ps2HalfPixelOffset
                    ) { updateLayout(padLayout.copy {ps2HalfPixelOffset = it}) }
                    DropdownRow("Pré-carregamento de texturas",
                        listOf("0" to "Desligado", "1" to "Parcial (recomendado)",
                               "2" to "Completo (usa mais VRAM)"),
                        padLayout.ps2TexturePreloading
                    ) { updateLayout(padLayout.copy {ps2TexturePreloading = it}) }
                    DropdownRow("Proporção",
                        listOf("auto" to "Seguir a escala global de imagem", "4:3" to "4:3 (travado)", "16:9" to "16:9 (travado)"),
                        padLayout.ps2AspectRatio
                    ) { updateLayout(padLayout.copy {ps2AspectRatio = it}) }
                    // ★ v22: PCSX2/pcee2 核心无自定义 HD 贴图选项（上游
                    //   libretro_core_options.h 全表实证）—— 明示等效增强路径，
                    //   避免在不存在的能力上反复试错。
                    Text("O núcleo de PS2 não suporta pacotes de textura HD personalizados; o reforço de imagem equivalente = multiplicador de resolução / filtragem bilinear·trilinear·anisotrópica / pré-carregamento de texturas (alguns itens valem ao entrar novamente no jogo).",
                        color = Color(0xFFFDD835),
                        fontSize = 10.sp, lineHeight = 14.sp)
                }

                SettingsSection("PS2 · Desempenho (speedhacks)") {
                    DropdownRow("Modo de leitura da GPU",
                        // ★ v22: 移除 no_readbacks/async —— 官方 pcsx2_hw_download_mode
                        //   仅 accurate|unsynchronized|disabled 三值，旧选项是无效值
                        //   （选了被核心静默忽略 = "没有正确生效"）；apply 侧已归一存量脏值
                        listOf("accurate" to "Preciso (lento, efeitos completos)",
                               "unsynchronized" to "Não sincronizado (rápido)",
                               "disabled" to "Desativado/ignorado (mais rápido, alguns efeitos com problema)"),
                        padLayout.ps2HwDownloadMode
                    ) { updateLayout(padLayout.copy {ps2HwDownloadMode = it}) }
                    DropdownRow("Precisão de mistura de cores",
                        listOf("minimum" to "Mínima (mais rápida)", "basic" to "Básica (recomendada)",
                               "medium" to "Média", "high" to "Alta", "full" to "Total (lenta)",
                               "maximum" to "Máxima (muito lenta)"),
                        padLayout.ps2BlendingAccuracy
                    ) { updateLayout(padLayout.copy {ps2BlendingAccuracy = it}) }
                    DropdownRow("MTVU (VU1 multithread)",
                        listOf("enabled" to "Ligado (recomendado)", "disabled" to "Desligado (alguns jogos)"),
                        padLayout.ps2Mtvu
                    ) { updateLayout(padLayout.copy {ps2Mtvu = it}) }
                    DropdownRow("Instant VU1",
                        listOf("enabled" to "Ligado (recomendado)", "disabled" to "Desligado"),
                        padLayout.ps2InstantVu1
                    ) { updateLayout(padLayout.copy {ps2InstantVu1 = it}) }
                    DropdownRow("Taxa de ciclos EE",
                        listOf("-3" to "50% (underclock)", "-2" to "60% (underclock)", "-1" to "75% (underclock)",
                               "0" to "100% (padrão)", "1" to "130% (overclock)", "2" to "180% (overclock)",
                               "3" to "300% (overclock)"),
                        padLayout.ps2EeCycleRate
                    ) { updateLayout(padLayout.copy {ps2EeCycleRate = it}) }
                    DropdownRow("Pulo de ciclos EE",
                        listOf("0" to "Desligado (padrão)", "1" to "Leve", "2" to "Moderado", "3" to "Máximo"),
                        padLayout.ps2EeCycleSkip
                    ) { updateLayout(padLayout.copy {ps2EeCycleSkip = it}) }
                }

                SettingsSection("PS2 · Sistema / Patches") {
                    DropdownRow("Inicialização rápida (pula a animação do BIOS)",
                        listOf("enabled" to "Ligado (recomendado)", "disabled" to "Desligado (mostra a tela do BIOS)"),
                        padLayout.ps2FastBoot
                    ) { updateLayout(padLayout.copy {ps2FastBoot = it}) }
                    DropdownRow("Vibração do controle",
                        listOf("enabled" to "Ligado", "disabled" to "Desligado"),
                        padLayout.ps2Rumble
                    ) { updateLayout(padLayout.copy {ps2Rumble = it}) }
                    DropdownRow("Patch widescreen",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (16:9)"),
                        padLayout.ps2Widescreen
                    ) { updateLayout(padLayout.copy {ps2Widescreen = it}) }
                    DropdownRow("Patch de desentrelaçamento (saída progressiva)",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.ps2NoInterlace
                    ) { updateLayout(padLayout.copy {ps2NoInterlace = it}) }
                }

                SettingsSection("PS2 · Gerenciamento de BIOS") {
                    Text(
                        "O PCSX2 precisa de um BIOS real de PS2 para iniciar os jogos. Abaixo dá para importar arquivos de BIOS para o " +
                        "diretório ps2/pcsx2/bios/ (arquivos do antigo ps2/bios/ migram automaticamente).\n" +
                        "Imagens suportadas: .iso / .chd / .cso / .zso / .cue+bin / .gz / .mdf / .mds / " +
                        ".nrg / .elf; imagens combinadas MDF/MDS são reconhecidas automaticamente ao importar na página de PS2.",
                        // ★ v17: 安装区提示改亮色（用户反馈“灰色看不清”）
                        color = if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent else Color(0xFF27AE60), fontSize = 10.sp, lineHeight = 14.sp)
                    Psx2BiosImportSection()
                }
            }
            GamePlatform.DC -> item {
                // libretro Flycast 核心选项（reicast_*）。与 PSX/PS2 面板同一
                // 模式：设置存 PadLayout，启动/运行时经 applyCoreOptions →
                // DcEngine.setCoreOption 下发。键名/取值已对照预编译
                // libflycast_libretro_android.so 字符串提取校验。
                SettingsSection("DC (Flycast) · Imagem") {
                    DropdownRow("Resolução interna",
                        listOf(
                            "320x240 (Half)" to "0.5x (320x240, acelera)",
                            "640x480 (Native)" to "1x (640x480 nativo, padrão)",
                            "1280x960 (x2)" to "2x (1280x960)",
                            "1600x1200 (x2.5)" to "2.5x (1600x1200)",
                            "1920x1440 (x3)" to "3x (1920x1440)",
                            "2560x1920 (x4)" to "4x (2560x1920)",
                            "3840x2880 (x6)" to "6x (3840x2880, só aparelhos potentes)"
                        ),
                        padLayout.dcResolution
                    ) { updateLayout(padLayout.copy {dcResolution = it}) }
                    DropdownRow("Precisão da ordenação de transparência",
                        listOf(
                            "per-strip (fast, least accurate)" to "Por faixa (mais rápido, pode cintilar)",
                            "per-triangle (normal)" to "Por triângulo (padrão, recomendado)",
                            "per-pixel (accurate)" to "Por pixel (preciso, mais lento)"
                        ),
                        padLayout.dcAlphaSorting
                    ) { updateLayout(padLayout.copy {dcAlphaSorting = it}) }
                    DropdownRow("Renderização com threads",
                        listOf("enabled" to "Ligado (recomendado · acelera muito em multicore)", "disabled" to "Desligado"),
                        padLayout.dcThreadedRendering
                    ) { updateLayout(padLayout.copy {dcThreadedRendering = it}) }
                    DropdownRow("Esticamento de frustum widescreen 16:9",
                        listOf("disabled" to "Desligado (4:3 nativo)", "enabled" to "Ligado (16:9)"),
                        padLayout.dcWidescreenHack
                    ) { updateLayout(padLayout.copy {dcWidescreenHack = it}) }
                    DropdownRow("Patch de compatibilidade widescreen",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (alguns jogos em 16:9 sem esticar)"),
                        padLayout.dcWidescreenCheats
                    ) { updateLayout(padLayout.copy {dcWidescreenCheats = it}) }
                    DropdownRow("Troca de quadro atrasada (anti-tearing)",
                        listOf("enabled" to "Ligado (recomendado)", "disabled" to "Desligado (baixa latência)"),
                        padLayout.dcDelayFrameSwapping
                    ) { updateLayout(padLayout.copy {dcDelayFrameSwapping = it}) }
                    DropdownRow("Pulo de quadro",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (mantém a taxa de quadros)"),
                        padLayout.dcFrameSkipping
                    ) { updateLayout(padLayout.copy {dcFrameSkipping = it}) }
                    DropdownRow("Limite de quadros",
                        listOf(
                            "0" to "Sem limite (segue o padrão do jogo, padrão)",
                            "60" to "60 FPS",
                            "50" to "50 FPS (padrão PAL)",
                            "30" to "30 FPS (velocidade original de alguns jogos)"
                        ),
                        padLayout.dcFrameLimit
                    ) { updateLayout(padLayout.copy {dcFrameLimit = it}) }
                }

                SettingsSection("DC (Flycast) · Sistema") {
                    DropdownRow("Região do console",
                        listOf(
                            "Default" to "Padrão (segue o jogo)",
                            "Japan" to "Japão",
                            "USA" to "EUA",
                            "Europe" to "Europa"
                        ),
                        padLayout.dcRegion
                    ) { updateLayout(padLayout.copy {dcRegion = it}) }
                    DropdownRow("Idioma do console",
                        listOf(
                            "Default" to "Padrão", "Japanese" to "Japonês", "English" to "Inglês (padrão)",
                            "German" to "Alemão", "French" to "Francês", "Spanish" to "Espanhol",
                            "Italian" to "Italiano"
                        ),
                        padLayout.dcLanguage
                    ) { updateLayout(padLayout.copy {dcLanguage = it}) }
                    DropdownRow("Padrão de TV",
                        listOf(
                            "Default" to "Padrão", "NTSC" to "NTSC (padrão)",
                            "PAL" to "PAL", "PAL-M" to "PAL-M", "PAL-N" to "PAL-N"
                        ),
                        padLayout.dcBroadcast
                    ) { updateLayout(padLayout.copy {dcBroadcast = it}) }
                    DropdownRow("Saída de vídeo",
                        listOf(
                            "TV (Composite)" to "TV composto (padrão)",
                            "VGA" to "VGA"
                        ),
                        padLayout.dcCableType
                    ) { updateLayout(padLayout.copy {dcCableType = it}) }
                    DropdownRow("BIOS HLE (sem BIOS real)",
                        listOf("disabled" to "Desligado (BIOS real já embutido, recomendado)", "enabled" to "Ligado"),
                        padLayout.dcHleBios
                    ) { updateLayout(padLayout.copy {dcHleBios = it}) }
                    DropdownRow("Mod de memória de 32 MB",
                        listOf("disabled" to "Desligado (16 MB nativo)", "enabled" to "Ligado (alguns jogos/patches precisam)"),
                        padLayout.dcRam32mb
                    ) { updateLayout(padLayout.copy {dcRam32mb = it}) }
                    DropdownRow("Forçar modo WinCE",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (alguns jogos WinCE precisam)"),
                        padLayout.dcForceWince
                    ) { updateLayout(padLayout.copy {dcForceWince = it}) }
                }

                SettingsSection("DC (Flycast) · Desempenho / Áudio") {
                    DropdownRow("Leitura rápida de GD-ROM",
                        listOf("enabled" to "Ligado (recomendado, encurta o tempo de leitura)", "disabled" to "Desligado (velocidade original)"),
                        padLayout.dcGdromFastLoading
                    ) { updateLayout(padLayout.copy {dcGdromFastLoading = it}) }
                    DropdownRow("Efeitos de áudio AICA DSP",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (alguns jogos precisam dos efeitos, mais lento)"),
                        padLayout.dcEnableDsp
                    ) { updateLayout(padLayout.copy {dcEnableDsp = it}) }
                    Text(
                        "O BIOS e os pacotes de BIOS de arcade (dc_boot.bin / dc_flash.bin / naomi.zip / " +
                        "awbios.zip ...) já vêm embutidos em assets/dc/ e são implantados automaticamente em " +
                        "filesDir/dc/ na primeira inicialização. Jogos NAOMI / AtomisWave (.zip) e jogos de CD do DC" +
                        " (.gdi/.cdi/.cue/.chd/.iso) não precisam de importação manual de BIOS.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                }
            }
            GamePlatform.N3DS -> item {
                // Azahar 核心选项 —— 引擎以 "段/键" 复合键直写用户目录
                // config/config.ini 后 reloadSettings()。键名/取值对照
                // azahar-emu/azahar src/android jni/config.cpp（2125.x）。
                SettingsSection("3DS (Azahar) · Driver GPU") {
                    // ★★ GPU 驱动安装与选择（本轮新增，对齐上游 Azahar）★★：
                    //   本地导入 adrenotools 驱动 zip（Turnip 等）+ 列表选择 +
                    //   删除；AzaharEngine 启动时把选中驱动的 libraryName 传给
                    //   initializeGpuDriver（空 = 系统驱动）。
                    com.nesstation.app.ui.emulator.AzaharDriverSection()
                }
                SettingsSection("3DS (Azahar) · Imagem / Desempenho") {
                    DropdownRow("Backend gráfico",
                        // ★ VK 标签修正：缺失 adrenotools 钩子链时选 VK 会闪退，
                        //   钩子链由 CMake 从 ARMSX2 vendored adrenotools 源码构建
                        //   （勿放 jniLibs——会与 CMake 输出同名冲突）；仍按实测
                        //   性能中性标注。
                        listOf("opengl" to "OpenGL (compatível, recomendado)", "vulkan" to "Vulkan (precisa da biblioteca hook, já embutida)", "software" to "Renderização por software (lenta)"),
                        padLayout.azGraphicsApi
                    ) { updateLayout(padLayout.copy {azGraphicsApi = it}) }
                    DropdownRow("Resolução interna",
                        listOf("0" to "Automático (ajusta à janela)", "1" to "1x (400x240 nativo)", "2" to "2x (800x480)",
                               "3" to "3x (1200x720)", "4" to "4x (1600x960)", "5" to "5x (2000x1200)"),
                        padLayout.azResolution
                    ) { updateLayout(padLayout.copy {azResolution = it}) }
                    DropdownRow("Shaders por hardware",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado"),
                        padLayout.azUseHwShader
                    ) { updateLayout(padLayout.copy {azUseHwShader = it}) }
                    DropdownRow("Shader JIT",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado"),
                        padLayout.azUseShaderJit
                    ) { updateLayout(padLayout.copy {azUseShaderJit = it}) }
                    DropdownRow("Sincronização vertical",
                        // ★★ 标注对齐核心推荐（libazahar.so 配置模板原文：
                        //   "Can cause input delay, so only turn this on if you have
                        //    screen tearing, which is unusual on Android. 0 (default): Off"）。
                        //   VSync 开启时渲染帧率与刷新率不匹配会周期性丢帧
                        //   （"时不时卡顿"元凶），默认关闭。
                        listOf("disabled" to "Desligado (padrão · baixa latência, sem engasgos)", "enabled" to "Ligado (só anti-tearing · pode engasgar)"),
                        padLayout.azUseVsync
                    ) { updateLayout(padLayout.copy {azUseVsync = it}) }
                    DropdownRow("Cache de shaders em disco",
                        listOf("enabled" to "Ligado (recomendado, evita engasgos)", "disabled" to "Desligado"),
                        padLayout.azUseDiskShaderCache
                    ) { updateLayout(padLayout.copy {azUseDiskShaderCache = it}) }
                    DropdownRow("Apresentação assíncrona",
                        listOf("enabled" to "Ligado (menos latência, padrão)", "disabled" to "Desligado"),
                        padLayout.azAsyncPresentation
                    ) { updateLayout(padLayout.copy {azAsyncPresentation = it}) }
                    DropdownRow("Compilação assíncrona de shaders",
                        listOf("enabled" to "Ligado (compila em segundo plano, padrão)", "disabled" to "Desligado"),
                        padLayout.azAsyncShaderCompilation
                    ) { updateLayout(padLayout.copy {azAsyncShaderCompilation = it}) }
                    DropdownRow("Multiplicação precisa",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (alguns jogos precisam)"),
                        padLayout.azAccurateMultiplication
                    ) { updateLayout(padLayout.copy {azAccurateMultiplication = it}) }
                    // ★★ 阴影渲染开关已删除（本轮需求："阴影渲染关闭也不起作用"根治）：
                    //   strings 扫描 libazahar.so 实证 150 个配置键中不存在
                    //   shadow_rendering —— 阴影由 GLSL/SPIRV 着色器管线无条件渲染
                    //   （DefineShadowHelpers/WriteShadow 为固定代码路径），写入
                    //   config.ini 无任何效果。保留开关只会误导用户，已移除；
                    //   PadLayoutStore.azShadowRendering 字段保留用于存量数据兼容。
                    DropdownRow("Filtragem de texturas",
                        listOf("0" to "Nenhum", "1" to "Anime4K", "2" to "Bicúbico", "3" to "ScaleForce", "4" to "xBRZ", "5" to "MMPX"),
                        padLayout.azTextureFilter
                    ) { updateLayout(padLayout.copy {azTextureFilter = it}) }
                    DropdownRow("Amostragem de texturas",
                        listOf("0" to "Nativa do jogo", "1" to "Vizinho mais próximo", "2" to "Linear"),
                        padLayout.azTextureSampling
                    ) { updateLayout(padLayout.copy {azTextureSampling = it}) }
                    DropdownRow("Escala inteira",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (estilo pixel sem distorção)"),
                        padLayout.azIntegerScaling
                    ) { updateLayout(padLayout.copy {azIntegerScaling = it}) }
                    DropdownRow("Limite de taxa de quadros",
                        listOf("50" to "50%", "100" to "100% (padrão)", "200" to "200%", "300" to "300%", "400" to "400%"),
                        padLayout.azFrameLimit
                    ) { updateLayout(padLayout.copy {azFrameLimit = it}) }
                }
                SettingsSection("3DS (Azahar) · 3D / Layout") {
                    DropdownRow("3D estereoscópico",
                        listOf("0" to "Desligado", "1" to "Lado a lado", "2" to "Lado a lado (largura total)", "3" to "Vermelho/azul", "4" to "Entrelaçado", "5" to "Entrelaçado invertido", "6" to "Cardboard VR"),
                        padLayout.azRender3d
                    ) { updateLayout(padLayout.copy {azRender3d = it}) }
                    DropdownRow("Profundidade estéreo", (0..100 step 10).map { it.toString() to "$it%" },
                        padLayout.azFactor3d
                    ) { updateLayout(padLayout.copy {azFactor3d = it}) }
                    DropdownRow("Layout de telas",
                        listOf("0" to "Padrão (superior/inferior)", "1" to "Tela única", "2" to "Tela grande", "3" to "Esquerda/direita", "4" to "Híbrido", "5" to "Personalizado"),
                        padLayout.azLayoutOption
                    ) { updateLayout(padLayout.copy {azLayoutOption = it}) }
                    DropdownRow("Espaço entre telas", (0..500 step 100).map { it.toString() to "${it}px" },
                        padLayout.azScreenGap
                    ) { updateLayout(padLayout.copy {azScreenGap = it}) }
                    DropdownRow("Proporção da tela grande",
                        listOf("1.25" to "1.25 : 1", "1.5" to "1.5 : 1", "1.75" to "1.75 : 1", "2.0" to "2 : 1", "2.25" to "2.25 : 1 (padrão)", "2.5" to "2.5 : 1", "3.0" to "3 : 1", "4.0" to "4 : 1"),
                        padLayout.azLargeScreenProportion
                    ) { updateLayout(padLayout.copy {azLargeScreenProportion = it}) }
                    DropdownRow("Troca de telas superior/inferior",
                        listOf("disabled" to "Sem troca (padrão)", "enabled" to "Trocar"),
                        padLayout.azSwapScreens
                    ) { updateLayout(padLayout.copy {azSwapScreens = it}) }
                    DropdownRow("Texturas personalizadas (pacote HD)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.azCustomTextures
                    ) { updateLayout(padLayout.copy {azCustomTextures = it}) }
                    DropdownRow("Pré-carregamento de texturas",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.azPreloadTextures
                    ) { updateLayout(padLayout.copy {azPreloadTextures = it}) }
                    // ★ v22: 自定义纹理包目录指引 —— 无包时开启无任何画面变化
                    //   （用户反馈 HD 类选项"没有正确生效"的同类主因）
                    Text("«Texturas personalizadas (pacote HD)» precisa de um pacote de texturas: descompacte no diretório de dados do Azahar, em load/textures/<TitleID do jogo>/; sem pacote, ligar não muda nada na imagem.",
                        color = Color(0xFFFDD835),
                        fontSize = 10.sp, lineHeight = 14.sp)
                }
                SettingsSection("3DS (Azahar) · Sistema / Áudio") {
                    DropdownRow("Clock da CPU",
                        listOf("50" to "50%", "100" to "100% (padrão)", "200" to "200%", "300" to "300%", "400" to "400% (overclock)"),
                        padLayout.azCpuClock
                    ) { updateLayout(padLayout.copy {azCpuClock = it}) }
                    DropdownRow("CPU JIT",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado"),
                        padLayout.azUseCpuJit
                    ) { updateLayout(padLayout.copy {azUseCpuJit = it}) }
                    DropdownRow("Modo New 3DS",
                        listOf("enabled" to "Ligado (CPU mais rápida, padrão)", "disabled" to "Desligado (compatível com jogos antigos)"),
                        padLayout.azIsNew3ds
                    ) { updateLayout(padLayout.copy {azIsNew3ds = it}) }
                    DropdownRow("Applets de sistema LLE",
                        listOf("disabled" to "Desligado (padrão, save estável)", "enabled" to "Ligado (precisa dos arquivos completos de sistema NAND)"),
                        padLayout.azLleApplets
                    ) { updateLayout(padLayout.copy {azLleApplets = it}) }
                    DropdownRow("Região do console",
                        listOf("-1" to "Automático", "0" to "Japão", "1" to "EUA", "2" to "Europa", "3" to "Austrália", "4" to "China", "5" to "Coreia", "6" to "Taiwan"),
                        padLayout.azRegion
                    ) { updateLayout(padLayout.copy {azRegion = it}) }
                    DropdownRow("Emulação de áudio",
                        listOf("0" to "HLE (rápido, recomendado)", "1" to "LLE", "2" to "LLE multithread"),
                        padLayout.azAudioEmulation
                    ) { updateLayout(padLayout.copy {azAudioEmulation = it}) }
                    DropdownRow("Volume", (0..100 step 10).map { it.toString() to "$it%" },
                        padLayout.azVolume
                    ) { updateLayout(padLayout.copy {azVolume = it}) }
                    DropdownRow("Esticamento de áudio",
                        listOf("enabled" to "Ligado (evita estouros, padrão)", "disabled" to "Desligado"),
                        padLayout.azAudioStretching
                    ) { updateLayout(padLayout.copy {azAudioStretching = it}) }
                    DropdownRow("Áudio em tempo real",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (baixa latência, pode engasgar)"),
                        padLayout.azRealtimeAudio
                    ) { updateLayout(padLayout.copy {azRealtimeAudio = it}) }
                }

                // ★★ Citra MMJ 专属设置（本轮新增，需求原话"全部设置加入
                //    进去，包括所有设置哦"）—— 48 个 MMJ 配置键全量接入。
                //    键名 = libmain.so 配置系统真实键（strings 提取）；启动
                //    3DS 游戏选 "Citra MMJ" 核心时生效（CitraMmjEngine 经
                //    setConfig* 直写核心配置）。
                SettingsSection("3DS (Citra MMJ) · Imagem / Desempenho") {
                    DropdownRow("Resolução de renderização",
                        listOf("1" to "1x (nativo, padrão)", "2" to "2x", "3" to "3x", "4" to "4x (máximo; o original não tem 5x)"),
                        padLayout.mmjResolution
                    ) { updateLayout(padLayout.copy {mmjResolution = it}) }
                    DropdownRow("Shaders por hardware",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado"),
                        padLayout.mmjUseHwShader
                    ) { updateLayout(padLayout.copy {mmjUseHwShader = it}) }
                    DropdownRow("Shader JIT",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado"),
                        padLayout.mmjUseShaderJit
                    ) { updateLayout(padLayout.copy {mmjUseShaderJit = it}) }
                    DropdownRow("Compilação assíncrona de shaders",
                        listOf("enabled" to "Ligado (compila em segundo plano, padrão)", "disabled" to "Desligado"),
                        padLayout.mmjAsyncShaderCompile
                    ) { updateLayout(padLayout.copy {mmjAsyncShaderCompile = it}) }
                    DropdownRow("Tipo de shader",
                        listOf("0" to "GL padrão", "1" to "GL padrão + cache (padrão, recomendado)", "2" to "GL separado (compatível)"),
                        padLayout.mmjShaderType
                    ) { updateLayout(padLayout.copy {mmjShaderType = it}) }
                    // ★ 说明（回应用户"gl和vk咋没了"）：反编译实证 MMJ 核心
                    //   【没有 GL/VK 渲染器切换】—— so 内无 graphics_api 键、
                    //   原版 MMJ 设置也没有该选项（shader_type 是着色器缓存/
                    //   分离模式开关，旧 UI 把它错标成 "GL/Vulkan" 才造成
                    //   有渲染器切换的错觉）。核心固定 GL(ES) 渲染。
                    Text("O núcleo MMJ é fixo em renderização GL, sem troca para Vulkan (nem o núcleo nem o MMJ original têm essa opção; este item só controla o modo de cache/separação de shaders)",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Shader de geometria (hw_gs_mode)",
                        listOf("0" to "0 desligado (padrão)", "1" to "1 compatível", "2" to "2 completo"),
                        padLayout.mmjHwGsMode
                    ) { updateLayout(padLayout.copy {mmjHwGsMode = it}) }
                    DropdownRow("Multiplicação precisa",
                        listOf("0" to "Desligado (padrão, mais rápido)", "1" to "Rápido", "2" to "Preciso (alguns jogos precisam para texturas)"),
                        padLayout.mmjAccurateMulType
                    ) { updateLayout(padLayout.copy {mmjAccurateMulType = it}) }
                    DropdownRow("Renderização de sombras (geometria)",
                        listOf("disabled" to "Desligado (padrão, compatível)", "enabled" to "Ligado (precisa de shader de geometria)"),
                        padLayout.mmjShadowRendering
                    ) { updateLayout(padLayout.copy {mmjShadowRendering = it}) }
                    DropdownRow("Filtragem forçada de texturas",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.mmjForceTextureFilter
                    ) { updateLayout(padLayout.copy {mmjForceTextureFilter = it}) }
                    DropdownRow("Filtro de ampliação de texturas",
                        listOf("0" to "Vizinho mais próximo (estilo pixel)", "1" to "Linear (suave, padrão)"),
                        padLayout.mmjMagFilter
                    ) { updateLayout(padLayout.copy {mmjMagFilter = it}) }
                    DropdownRow("Filtro de redução de texturas",
                        listOf("0" to "Vizinho mais próximo", "1" to "Linear (padrão)"),
                        padLayout.mmjMinFilter
                    ) { updateLayout(padLayout.copy {mmjMinFilter = it}) }
                    // ★★★ 闪退根治（本轮）：列表必须与 <userDir>/shaders/ 实际
                    //   存在的 .glsl 一一对应 —— 原生核心对不存在的着色器名
                    //   打开 .glsl 失败会直接空指针崩溃（旧列表里的 Anime4K
                    //   并无对应文件，选了必炸）。已增补 FXAA_natural。
                    // ★ 本轮新增 xBR / 4xBR（Hyllian 原版移植，与全局滤镜
                    //   xbr/4xbr 同款效果；也可单独选用）。
                    DropdownRow("Shader de pós-processamento",
                        listOf("(off)" to "Desligado (padrão)", "bloom" to "Bloom",
                               "brighten" to "Clarear", "cartoon" to "Cartoon", "film" to "Filme",
                               "spline36" to "Escala por spline", "FXAA" to "Antisserrilhamento FXAA",
                               "FXAA_natural" to "FXAA com nitidez natural",
                               "Cel" to "Cel shading", "Dot" to "Matriz de pontos", "SEDI" to "SEDI guiado por bordas",
                               "xBR" to "Suavização de pixels xBR (2x)",
                               "4xBR" to "Suavização de pixels 4xBR (4x reforçado)",
                               // ★ fix5 补齐：HQ2X/HQ4X 文件已随 assets/mmj/shaders
                               //   打包（688e75da），但下拉缺失 —— 全局滤镜 hq2x/hq4x
                               //   映射（mmjShaderForGlobalFilter）依赖同名文件，
                               //   核心专属选择也应可选。
                               "HQ2X" to "Suavização de pixels HQ2X (2x)",
                               "HQ4X" to "Suavização de pixels HQ4X (4x)"),
                        padLayout.mmjPpShaderName
                    ) { updateLayout(padLayout.copy {mmjPpShaderName = it}) }
                    // ★ V12：滤镜由前端 MmjFilterView 消费（SurfaceTexture 中转 +
                    //   我们自己的 GLES 上下文编译 .glsl），不再依赖核心内链。
                    //   游戏中切换滤镜即时生效（开关切换重建滤镜视图；同视图内
                    //   换滤镜名热重建 program），无需重进游戏。
                    Text(
                        "Dica: os filtros são aplicados pela camada GL do frontend (o mapeamento global de filtros xbr/hqx compartilha a mesma cadeia desta lista).\n" +
                            "Trocar o filtro durante o jogo vale na hora, sem entrar novamente no jogo; aparências de sobreposição (scanlines/matriz de pontos/TV simulada)" +
                            "continuam desenhadas pela camada de sobreposição de imagem e podem valer junto com este filtro.",
                        // ★ v19: 剩余说明文字亮黄化
                        color = Color(0xFFFDD835),
                        fontSize = 10.sp, lineHeight = 13.sp)
                    DropdownRow("Modo de apresentação da tela",
                        listOf("0" to "0 compatível (padrão)", "1" to "1 contexto compartilhado", "2" to "2 buffer de hardware"),
                        padLayout.mmjScreenPresentationMode
                    ) { updateLayout(padLayout.copy {mmjScreenPresentationMode = it}) }
                    DropdownRow("Texturas personalizadas",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (carrega pacote de texturas HD)"),
                        padLayout.mmjCustomTextures
                    ) { updateLayout(padLayout.copy {mmjCustomTextures = it}) }
                }

                SettingsSection("3DS (Citra MMJ) · Hacks de desempenho") {
                    DropdownRow("Modo de compatibilidade",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (aparelhos antigos/quando a imagem falha)"),
                        padLayout.mmjUseCompatibleMode
                    ) { updateLayout(padLayout.copy {mmjUseCompatibleMode = it}) }
                    DropdownRow("Hack de vídeo FMV",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (jogos com vídeos travando)"),
                        padLayout.mmjUseFmvHack
                    ) { updateLayout(padLayout.copy {mmjUseFmvHack = it}) }
                    DropdownRow("Pular escrita de CPU (skip_cpu_write)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera, risco de compatibilidade)"),
                        padLayout.mmjSkipCpuWrite
                    ) { updateLayout(padLayout.copy {mmjSkipCpuWrite = it}) }
                    DropdownRow("Pular desenho lento (skip_slow_draw)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera, risco de compatibilidade)"),
                        padLayout.mmjSkipSlowDraw
                    ) { updateLayout(padLayout.copy {mmjSkipSlowDraw = it}) }
                    DropdownRow("Pular cópia de textura (skip_texture_copy)",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (acelera, risco de compatibilidade)"),
                        padLayout.mmjSkipTextureCopy
                    ) { updateLayout(padLayout.copy {mmjSkipTextureCopy = it}) }
                    DropdownRow("Sincronização Fence",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado (experimental)"),
                        padLayout.mmjUseFenceSync
                    ) { updateLayout(padLayout.copy {mmjUseFenceSync = it}) }
                    DropdownRow("Thread de apresentação",
                        listOf("enabled" to "Ligado (padrão, menos latência)", "disabled" to "Desligado"),
                        padLayout.mmjUsePresentThread
                    ) { updateLayout(padLayout.copy {mmjUsePresentThread = it}) }
                    DropdownRow("Limite de taxa de quadros",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado (sem limite de velocidade, sensação de avanço rápido)"),
                        padLayout.mmjUseFrameLimit
                    ) { updateLayout(padLayout.copy {mmjUseFrameLimit = it}) }
                    DropdownRow("Limite de taxa de quadros",
                        listOf("50" to "50%", "60" to "60%", "100" to "100% (padrão)", "200" to "200%", "300" to "300%", "400" to "400%"),
                        padLayout.mmjFrameLimit
                    ) { updateLayout(padLayout.copy {mmjFrameLimit = it}) }
                    DropdownRow("Limite de uso de CPU",
                        listOf("0" to "Sem limite (padrão)", "25" to "25%", "50" to "50%", "75" to "75%"),
                        padLayout.mmjCpuUsageLimit
                    ) { updateLayout(padLayout.copy {mmjCpuUsageLimit = it}) }
                }

                SettingsSection("3DS (Citra MMJ) · 3D / Layout") {
                    // ★ 本轮按需求移除 MMJ 独立布局选项（竖屏/横屏布局、
                    //   独立自定义布局开关）：3DS 双屏布局统一跟随全局
                    //   「画面缩放」(videoScale) —— "自定义"时进双屏编辑器。
                    DropdownRow("Profundidade do 3D estereoscópico",
                        listOf("0" to "0 desligado (padrão)", "2" to "2", "4" to "4", "6" to "6", "8" to "8", "10" to "10 (mais profundo)"),
                        padLayout.mmjFactor3d
                    ) { updateLayout(padLayout.copy {mmjFactor3d = it}) }
                    Text("O layout de duas telas segue a configuração global de «escala de imagem» (dentro do jogo, em Escala de imagem → Personalizado dá para dispor as telas superior/inferior livremente; não há mais opção independente de layout aqui)",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                    DropdownRow("Trocar telas superior/inferior na horizontal",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.mmjLandscapeSwapScreen
                    ) { updateLayout(padLayout.copy {mmjLandscapeSwapScreen = it}) }
                    DropdownRow("Trocar telas superior/inferior na vertical",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.mmjPortraitSwapScreen
                    ) { updateLayout(padLayout.copy {mmjPortraitSwapScreen = it}) }
                }

                SettingsSection("3DS (Citra MMJ) · Sistema / Áudio") {
                    DropdownRow("CPU JIT",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado (lento)"),
                        padLayout.mmjUseCpuJit
                    ) { updateLayout(padLayout.copy {mmjUseCpuJit = it}) }
                    DropdownRow("Modo New 3DS",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado (compatível com jogos antigos)"),
                        padLayout.mmjIsNew3ds
                    ) { updateLayout(padLayout.copy {mmjIsNew3ds = it}) }
                    DropdownRow("Região do console",
                        listOf("-1" to "Automático (padrão)", "0" to "Japão", "1" to "América do Norte", "2" to "Europa", "3" to "Austrália", "4" to "China", "5" to "Coreia", "6" to "Taiwan"),
                        padLayout.mmjRegion
                    ) { updateLayout(padLayout.copy {mmjRegion = it}) }
                    DropdownRow("Emulação de áudio DSP",
                        listOf("disabled" to "HLE (padrão, rápido)", "enabled" to "LLE (experimental, precisa de firmware DSP)"),
                        padLayout.mmjEnableDspLle
                    ) { updateLayout(padLayout.copy {mmjEnableDspLle = it}) }
                    DropdownRow("DSP LLE multithread",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.mmjDspLleMultithread
                    ) { updateLayout(padLayout.copy {mmjDspLleMultithread = it}) }
                    DropdownRow("Volume", (0..100 step 10).map { it.toString() to "$it%" },
                        padLayout.mmjAudioVolume
                    ) { updateLayout(padLayout.copy {mmjAudioVolume = it}) }
                    DropdownRow("Esticamento de áudio",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (esticamento de tempo evita estouros)"),
                        padLayout.mmjAudioStretching
                    ) { updateLayout(padLayout.copy {mmjAudioStretching = it}) }
                    // ★ 音频输出：原版仅 1=关闭 / 2=Cubeb（默认）两个合法值
                    //   （arrays.xml audioOuputValues 实证）；旧 "0 自动"/"3 兼容"
                    //   是非法值 → 核心输出白噪声（滋滋滋），已迁移到 2。
                    DropdownRow("Saída de áudio",
                        listOf("2" to "Cubeb (padrão)", "1" to "Desligado (sem som)"),
                        padLayout.mmjAudioOutputType
                    ) { updateLayout(padLayout.copy {mmjAudioOutputType = it}) }
                    DropdownRow("Entrada de áudio",
                        listOf("1" to "Desligado (padrão)", "2" to "Ruído estático", "3" to "Aparelho real (microfone)"),
                        padLayout.mmjAudioInputType
                    ) { updateLayout(padLayout.copy {mmjAudioInputType = it}) }
                    DropdownRow("Volume do microfone", (0..100 step 10).map { it.toString() to "$it%" },
                        padLayout.mmjMicVolume
                    ) { updateLayout(padLayout.copy {mmjMicVolume = it}) }
                    DropdownRow("Fonte compartilhada",
                        listOf("-1" to "Automático (padrão)", "0" to "shared_font.bin", "1" to "Japonês", "2" to "Chinês simplificado", "3" to "Coreano", "4" to "Chinês tradicional"),
                        padLayout.mmjSharedFontType
                    ) { updateLayout(padLayout.copy {mmjSharedFontType = it}) }
                    DropdownRow("Cartão SD virtual",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado"),
                        padLayout.mmjUseVirtualSd
                    ) { updateLayout(padLayout.copy {mmjUseVirtualSd = it}) }
                    DropdownRow("Por configuração do jogo",
                        listOf("enabled" to "Ligado (padrão, patch de compatibilidade com config-games.ini)", "disabled" to "Desligado"),
                        padLayout.mmjUseGameConfig
                    ) { updateLayout(padLayout.copy {mmjUseGameConfig = it}) }
                    DropdownRow("Câmera",
                        listOf("blank" to "Nenhum (padrão)", "image" to "Imagem estática", "camera" to "Câmera do aparelho"),
                        padLayout.mmjCameraType
                    ) { updateLayout(padLayout.copy {mmjCameraType = it}) }
                }
                // ★★ "3DS (Citra MMJ) · 虚拟按键覆盖层" 区块已删除（本轮需求：
                //   "独立设置里多余的虚拟按键覆盖层去掉，总设置有"）——
                //   覆盖层缩放/透明度/隐藏/摇杆灵敏度 4 项与总设置的
                //   「输入 → 屏幕手柄」+「遮罩/按钮主题（所有核心统一入口）」
                //   完全重复；且 NesStation 自带 Compose 遮罩，MMJ 原生 overlay
                //   被引擎强制关闭（调起会触发 UNREACHABLE 闪退），这些开关
                //   从未真正生效。虚拟按键外观请到 总设置 → 输入 / 遮罩主题 调整。
            }
            GamePlatform.NGCWII -> item {
                // Ishiiruka 核心选项 —— 引擎经 SetConfig(file, section, key, value)
                // 热写 Dolphin.ini / GFX.ini。键名/取值对照上游 SettingsFile.java。
                SettingsSection("NGC/WII (Ishiiruka) · Controles") {
                    DropdownRow("Modo de controle",
                        listOf("auto" to "Automático (decide pelo jogo)", "ngc" to "Controle de GameCube", "wii" to "Wii Remote"),
                        padLayout.irControlMode
                    ) { updateLayout(padLayout.copy {irControlMode = it}) }
                    DropdownRow("Expansão do Wii",
                        listOf("nunchuk" to "Nunchuk (recomendado)", "classic" to "Controle clássico", "none" to "Nenhum"),
                        padLayout.irWiiExtension
                    ) { updateLayout(padLayout.copy {irWiiExtension = it}) }
                    DropdownRow("Orientação do controle Wii",
                        listOf("vertical" to "Vertical (nunchuk/jogos de apontar)", "horizontal" to "Horizontal (estilo NES)"),
                        padLayout.irWiiOrientation
                    ) { updateLayout(padLayout.copy {irWiiOrientation = it}) }
                    // ★★ 手机体感模拟 Wii 体感（V8 固定锚点模型）：重力方向
                    //    → 六方向持续输出（左右倾斜=方向盘，顶端推离/拉近=
                    //    前后倾，保持姿态=持续输出）；回正慢慢回原位（滚球式）。
                    //    零点固定 = 手机竖直横持屏幕正对自己，与进游戏时姿态无关，
                    //    永不校准。上下/左右/前后快速挥动=Swing；抖动=Shake。
                    //    无传感器的设备自动退化。默认开启。
                    DropdownRow("Simulação de movimento pelo celular",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado (padrão · movimento por sensor de gravidade)"),
                        if (padLayout.wiiMotionSensor) "enabled" else "disabled"
                    ) { updateLayout(padLayout.copy {wiiMotionSensor = it == "enabled"}) }
                    // ★ V8 固定锚点模型：以【手机竖直横持、屏幕正对自己】为
                    //   固定中心（方向盘位，无需校准）：往哪倾斜就持续向哪输出
                    //   （角度比例，保持姿态=保持输出）；回正后约 0.3s 平滑归零
                    //   （滚球式）。满程角度随增益缩小：1.0=30° / 1.6≈19°(默认) /
                    //   2.2≈14°。快速挥动/抖动另行触发 Swing/Shake。
                    DropdownRow("Sensibilidade de movimento",
                        listOf(
                            "1.0" to "Padrão (curso total 30°)",
                            "1.6" to "Alta (padrão, curso total ≈19°, inclinar levemente já chega ao máximo)",
                            "2.2" to "Altíssima (curso total ≈14°, uma leve inclinação já responde)"),
                        padLayout.wiiMotionSensitivity
                    ) { updateLayout(padLayout.copy {wiiMotionSensitivity = it}) }
                    Text(
                        "Os botões virtuais mudam com o controle escolhido: controle de GameCube → conjunto de teclas GC;" +
                        "controle clássico → ABXY + ZL/ZR + dois analógicos; nunchuk → Wiimote vertical + C/Z + analógico;" +
                        "sem expansão + horizontal → D-pad estilo NES + A/B/1/2 + balanço L/R + HOME + IR± (movimento/infravermelho completos)." +
                        "Quatro teclas de movimento: L2=inclinar à esquerda / R2=inclinar à direita / L3=inclinar para frente / R3=inclinar para trás (as teclas físicas podem ser personalizadas na página de mapeamento de teclas)." +
                        "Movimento pelo celular (âncora fixa V8): com o celular vertical, na horizontal e com a tela virada para você como centro, inclinar para um lado emite saída contínua para aquele lado" +
                        "(proporcional ao ângulo); ao voltar, zera devagar; balançar/sacudir rápido dispara Swing/Shake, somando com os botões.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                }
                SettingsSection("NGC/WII (Ishiiruka) · Desempenho / Gráficos") {
                    DropdownRow("Núcleo da CPU",
                        listOf("4" to "JIT ARM64 (recomendado)", "1" to "JIT64", "0" to "Interpretador (lento)"),
                        padLayout.irCpuCore
                    ) { updateLayout(padLayout.copy {irCpuCore = it}) }
                    // ★ JIT 分支优化（用户反馈缺失项）：Dolphin.ini [Core] JITFollowBranch。
                    DropdownRow("Otimização de desvios JIT",
                        listOf("disabled" to "Desligado (padrão, mais rápido)", "enabled" to "Ligado (melhora a compatibilidade)"),
                        padLayout.irJitFollowBranch
                    ) { updateLayout(padLayout.copy {irJitFollowBranch = it}) }
                    DropdownRow("Emulação dual-core",
                        listOf("enabled" to "Ligado (CPU/GPU em threads separadas, padrão)", "disabled" to "Desligado"),
                        padLayout.irDualCore
                    ) { updateLayout(padLayout.copy {irDualCore = it}) }
                    DropdownRow("Interruptor de overclock da CPU",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.irOverclockEnable
                    ) { updateLayout(padLayout.copy {irOverclockEnable = it}) }
                    DropdownRow("Overclock da CPU",
                        listOf("100" to "100% (padrão)", "150" to "150%", "200" to "200%", "300" to "300%", "400" to "400%"),
                        padLayout.irOverclock
                    ) { updateLayout(padLayout.copy {irOverclock = it}) }
                    DropdownRow("Backend de renderização",
                        listOf("OGL" to "OpenGL (compatível)", "Vulkan" to "Vulkan (desempenho)", "Software Renderer" to "Renderização por software"),
                        padLayout.irBackend
                    ) { updateLayout(padLayout.copy {irBackend = it}) }
                    // ★ 取值对齐参考 APK（InternalResolution = 百分比标度，
                    //   资源数组 array0018/0019 实测 100/200/300/400）；
                    //   旧值 2/4/6/7 由 normalizeIrResolution 自动迁移。
                    DropdownRow("Resolução interna (EFB)",
                        listOf("100" to "1x nativo", "200" to "2x", "300" to "3x", "400" to "4x"),
                        padLayout.irResolution
                    ) { updateLayout(padLayout.copy {irResolution = it}) }
                    DropdownRow("Multiamostragem (MSAA)",
                        listOf("1" to "Desligado", "2" to "2x", "4" to "4x", "8" to "8x"),
                        padLayout.irMsaa
                    ) { updateLayout(padLayout.copy {irMsaa = it}) }
                    DropdownRow("Filtragem anisotrópica",
                        listOf("0" to "1x (desligado)", "1" to "2x", "2" to "4x", "3" to "8x", "4" to "16x"),
                        padLayout.irAnisotropy
                    ) { updateLayout(padLayout.copy {irAnisotropy = it}) }
                    DropdownRow("Mostrar FPS",
                        listOf("disabled" to "Desligado", "enabled" to "Ligado"),
                        padLayout.irShowFps
                    ) { updateLayout(padLayout.copy {irShowFps = it}) }
                    DropdownRow("Compilar shaders na inicialização",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (evita engasgos durante o jogo)"),
                        padLayout.irWaitForShaders
                    ) { updateLayout(padLayout.copy {irWaitForShaders = it}) }
                    // ★★★ 画面比例（irAspect）设置项已删除（本轮）★★★
                    //   需求原话："ngcwii核心设置取消屏幕比例，要根据全局
                    //   屏幕缩放来，保证正常自定义布局"。核心现在恒按
                    //   AspectRatio=拉伸渲染（见 EmulatorScreen.applyCoreOptions），
                    //   画面形状完全由全局「屏幕缩放」决定（拉伸/4:3/16:9/
                    //   自由布局矩形）—— 自定义布局所见即所得，不再有核心
                    //   侧二次黑边/变形。
                    DropdownRow("Cópia de textura EFB",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado"),
                        padLayout.irEfbToTexture
                    ) { updateLayout(padLayout.copy {irEfbToTexture = it}) }
                    DropdownRow("Cópia com escala EFB",
                        listOf("enabled" to "Ligado (HD mais nítido, padrão)", "disabled" to "Desligado"),
                        padLayout.irEfbScaledCopy
                    ) { updateLayout(padLayout.copy {irEfbScaledCopy = it}) }
                    DropdownRow("Acesso EFB",
                        listOf("enabled" to "Ligado (padrão)", "disabled" to "Desligado"),
                        padLayout.irEfbAccess
                    ) { updateLayout(padLayout.copy {irEfbAccess = it}) }
                    DropdownRow("Sincronização vertical (VSync)",
                        listOf("disabled" to "Desligado (padrão, desempenho primeiro)", "enabled" to "Ligado (evita tearing)"),
                        padLayout.irVsync
                    ) { updateLayout(padLayout.copy {irVsync = it}) }
                    DropdownRow("Fastmem (memória rápida)",
                        listOf("enabled" to "Ligado (crítico para o desempenho, padrão)", "disabled" to "Desligado (compatível com alguns jogos)"),
                        padLayout.irFastmem
                    ) { updateLayout(padLayout.copy {irFastmem = it}) }
                    DropdownRow("Exibição imediata XFB",
                        listOf("enabled" to "Ligado (texto/transições do Wii aparecem, padrão)", "disabled" to "Desligado"),
                        padLayout.irXfbImmediate
                    ) { updateLayout(padLayout.copy {irXfbImmediate = it}) }
                    DropdownRow("XFB para textura",
                        listOf("enabled" to "Ligado (desempenho, padrão)", "disabled" to "Desligado"),
                        padLayout.irXfbToTexture
                    ) { updateLayout(padLayout.copy {irXfbToTexture = it}) }
                    // ★★ 本轮补全（用户反馈缺失项）★★
                    DropdownRow("Correção widescreen (16:9)",
                        listOf("disabled" to "Desligado (padrão, mantém a proporção original)", "enabled" to "Ligado (força 16:9)"),
                        padLayout.irWidescreenHack
                    ) { updateLayout(padLayout.copy {irWidescreenHack = it}) }
                    DropdownRow("Idioma do console NGC",
                        listOf("0" to "Inglês", "1" to "Alemão", "2" to "Francês",
                               "3" to "Espanhol", "4" to "Italiano", "5" to "Holandês"),
                        padLayout.irGcLanguage
                    ) { updateLayout(padLayout.copy {irGcLanguage = it}) }
                    DropdownRow("Idioma do console Wii",
                        listOf("0" to "Japonês", "1" to "Inglês", "2" to "Alemão", "3" to "Francês",
                               "4" to "Espanhol", "5" to "Italiano", "6" to "Holandês"),
                        padLayout.irWiiLanguage
                    ) { updateLayout(padLayout.copy {irWiiLanguage = it}) }
                }
                SettingsSection("NGC/WII (Ishiiruka) · Áudio / Wii") {
                    DropdownRow("Volume",
                        listOf("100" to "100%", "80" to "80%", "60" to "60%", "40" to "40%", "20" to "20%", "0" to "Mudo"),
                        padLayout.irAudioVolume
                    ) { updateLayout(padLayout.copy {irAudioVolume = it}) }
                    DropdownRow("Latência de áudio",
                        listOf("0" to "Mínimo", "1" to "Baixo", "2" to "Médio (padrão)", "3" to "Alto (evita estouros)"),
                        padLayout.irAudioLatency
                    ) { updateLayout(padLayout.copy {irAudioLatency = it}) }
                    DropdownRow("Esticamento de áudio",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (evita estouros)"),
                        padLayout.irAudioStretch
                    ) { updateLayout(padLayout.copy {irAudioStretch = it}) }
                    DropdownRow("DSP HLE",
                        listOf("enabled" to "Ligado (rápido, padrão)", "disabled" to "Desligado (LLE preciso, mas lento)"),
                        padLayout.irDspHle
                    ) { updateLayout(padLayout.copy {irDspHle = it}) }
                    DropdownRow("Simulação de alto-falante do Wii",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado"),
                        padLayout.irWiimoteSpeaker
                    ) { updateLayout(padLayout.copy {irWiimoteSpeaker = it}) }
                    DropdownRow("Busca contínua do Wiimote",
                        listOf("disabled" to "Desligado (padrão)", "enabled" to "Ligado (Wiimote físico)"),
                        padLayout.irWiimoteScan
                    ) { updateLayout(padLayout.copy {irWiimoteScan = it}) }
                    Text(
                        "Dica: o ponteiro IR de jogos de Wii = tocar na tela do jogo (apontamento absoluto); IR−/IR+ ajustam a profundidade;" +
                        "balanço = teclas L/R (modo wii). Jogos de GameCube usam automaticamente o layout do controle GC.",
                        color = Color(0xFFFDD835), fontSize = 10.sp, lineHeight = 14.sp)
                }
            }

            // ================================================================
            // ★★ PSP（libretro PPSSPP）核心选项 —— 全量设置 ★★
            //
            // 设置通道与 RetroArch 的核心选项同构：ppsspp_* 键/值与官方
            // libretro.cpp check_variables() 逐字节对齐（大小写敏感），
            // 持久化到 <filesDir>/psp_core_options.ini，loadRom 前整表灌入
            // 核心；会话中修改即时热应用（核心经 GET_VARIABLE_UPDATE 感知）。
            // 旧版直写 ppsspp.ini 的键（图形后端/垂直同步/后处理着色器/
            // 游戏音量等）libretro 核心完全不读取 —— 已全部移除。
            GamePlatform.PSP -> item {
                SettingsSection("PSP · Imagem") {
                    PspCoreOptions.group(PspCoreOptions.G_GFX).forEach { def -> PspCoreOptionRow(def) }
                }
                SettingsSection("PSP · Texturas") {
                    PspCoreOptions.group(PspCoreOptions.G_TEX).forEach { def -> PspCoreOptionRow(def) }
                    // ★ v22: 高清纹理替换需纹理包 —— 状态检测 + 目录指引
                    PspTexturePackStatus()
                }
                SettingsSection("PSP · Desempenho / CPU (velocidade máxima = JIT + memória rápida + 1x)") {
                    PspCoreOptions.group(PspCoreOptions.G_PERF).forEach { def -> PspCoreOptionRow(def) }
                }
                SettingsSection("PSP · Sistema") {
                    PspCoreOptions.group(PspCoreOptions.G_SYS).forEach { def -> PspCoreOptionRow(def) }
                }
                SettingsSection("PSP · Analógico") {
                    PspCoreOptions.group(PspCoreOptions.G_PAD).forEach { def -> PspCoreOptionRow(def) }
                }
                SettingsSection("PSP · Multiplayer (Ad-hoc / servidor PRO)") {
                    PspCoreOptions.group(PspCoreOptions.G_NET).forEach { def -> PspCoreOptionRow(def) }
                    PspAdhocServerRow()
                }
                SettingsSection("PSP · Sobre") {
                    Text(
                        "★ Para velocidade máxima: núcleo da CPU = JIT (sensível a maiúsculas/minúsculas; antes era enviado \"jit\" em minúsculas e o núcleo ignorava," +
                        "sempre rodou no interpretador e travou muito); memória rápida ligada; resolução de renderização começando em 1x; ampliação de texturas desligada." +
                        "Todas as configurações são salvas na hora e aplicadas a quente (reaplicadas automaticamente na próxima inicialização)\n\n" +
                        "Botões virtuais: o PSP já tem o conjunto completo ✕○□△ + L/R + Start/Select + analógico esquerdo (dá para ajustar posição/tamanho/visibilidade em Toque → Editor de layout; o analógico emite eixo analógico real)." +
                        "\n\nO idioma do sistema dentro do jogo é chinês simplificado por padrão (precisa dos recursos de idioma do PPSSPP; o PspSupport instala automaticamente).",
                        color = Color(0xFFFDD835),
                        fontSize = 10.sp, lineHeight = 15.sp)
                }
            }
            // ★★ Wii U（Cemu-AZ 源码核心）核心选项 —— cw* 字段经
            //   "CemuEngine/<name>" 门面键直调 NativeSettings（上游 Cemu-AZ
            //   Android 设置接口），游戏启动与运行中热生效。键名/取值对照
            //   上游 info/cemu/cemu/nativeinterface/NativeSettings.kt。
            GamePlatform.WIIU -> item {
                SettingsSection("Wii U · Imagem / Desempenho") {
                    DropdownRow("Resolução de renderização",
                        // ★ R13: >1x 恢复真实生效 —— 与 0.75x 同一条呈现侧缩放路径的
                        //   超采样方向：最终画面（含所选缩放滤镜）画进"屏幕分辨率×倍率"
                        //   的离屏目标后缩小回全尺寸上屏。高分屏上边缘更干净、
                        //   摩尔纹更少；游戏内部渲染恒 1x 原生（光照/阴影零改动）。
                        //   <1x 输出降采样省电。热生效。
                        listOf("2" to "2x (supersampling · melhora a imagem)",
                               "1.5" to "1.5x (supersampling · melhora a imagem)",
                               "1" to "1x (padrão · nativo)",
                               "0.75" to "0.75x (downsampling de saída · economiza bateria)",
                               "0.5" to "0.5x (downsampling de saída · economiza muita bateria)",
                               "0.4" to "0.4x (downsampling de saída · modo ultra-rápido)",
                               "0.3" to "0.3x (downsampling de saída · economia extrema de bateria)"),
                        padLayout.cwRenderScale
                    ) { updateLayout(padLayout.copy {cwRenderScale = it}) }
                    DropdownRow("Frequência de atualização do GamePad",
                        // ★ R5: 纯呈现侧节流（不触碰游戏渲染管线）。悬浮 GamePad
                        //   画面以较低频率刷新即可看清地图/物品栏，GPU/功耗显著
                        //   下降；被跳过的帧由合成器保持上一帧画面。
                        listOf("1" to "A cada quadro (mais fluido · gasta mais bateria)",
                               "2" to "A cada 2 quadros (padrão · economiza bateria)",
                               "3" to "A cada 3 quadros (economia forte de bateria)"),
                        padLayout.cwPadPresentRate
                    ) { updateLayout(padLayout.copy {cwPadPresentRate = it}) }
                    DropdownRow("Limite de taxa de quadros",
                        // ★ R4: 省电利器 —— 锁步游戏按目标帧率节流，功耗随
                        //   帧率线性下降（30 帧 ≈ 一半 GPU/CPU 占用）。
                        listOf("off" to "Sem limite (padrão · taxa de quadros nativa)",
                               "60" to "60 quadros (limite)",
                               "45" to "45 quadros (equilíbrio e economia de bateria)",
                               "30" to "30 quadros (economia forte de bateria)"),
                        padLayout.cwFrameLimit
                    ) { updateLayout(padLayout.copy {cwFrameLimit = it}) }
                    DropdownRow("Sincronização vertical",
                        listOf("0" to "Desligado (padrão · baixa latência, sem engasgos)", "1" to "Buffer duplo (anti-tearing)",
                               "2" to "Buffer triplo (mais estável · mais latência)"),
                        padLayout.cwVsyncMode
                    ) { updateLayout(padLayout.copy {cwVsyncMode = it}) }
                    DropdownRow("Filtro de escala",
                        listOf("0" to "Bilinear (padrão · suave)", "1" to "Bicúbico (nítido)",
                               "2" to "Hermite (equilibrado)", "3" to "Vizinho mais próximo (estilo pixel)"),
                        padLayout.cwUpscaleFilter
                    ) { updateLayout(padLayout.copy {cwUpscaleFilter = it}) }
                    DropdownRow("Filtro de downsampling",
                        listOf("0" to "Bilinear (padrão)", "1" to "Bicúbico", "2" to "Hermite", "3" to "Vizinho mais próximo"),
                        padLayout.cwDownscaleFilter
                    ) { updateLayout(padLayout.copy {cwDownscaleFilter = it}) }
                    DropdownRow("Escala da tela",
                        // 全局「屏幕缩放 stretch」会联动此项为拉伸（见 applyCoreOptions）
                        listOf("0" to "Manter proporção (padrão)", "1" to "Esticar para tela cheia"),
                        padLayout.cwFullscreenScaling
                    ) { updateLayout(padLayout.copy {cwFullscreenScaling = it}) }
                    DropdownRow("Compilação assíncrona de shaders",
                        listOf("true" to "Ligado (padrão · evita engasgos)", "false" to "Desligado"),
                        padLayout.cwAsyncShaderCompile
                    ) { updateLayout(padLayout.copy {cwAsyncShaderCompile = it}) }
                    DropdownRow("Barreira precisa",
                        listOf("false" to "Desligado (padrão · rápido)", "true" to "Ligado (corrige imagem corrompida em alguns jogos)"),
                        padLayout.cwAccurateBarriers
                    ) { updateLayout(padLayout.copy {cwAccurateBarriers = it}) }
                    DropdownRow("Escalonamento de núcleos da CPU",
                        // ★★★ R11: 移植参考「风之杖HD 重编译版」CPU 核心调度 ——
                        //   游戏与渲染线程运行核心。大核优先：渲染最快，发热更高；
                        //   小核优先：发热更低运行稳定。运行中切换热生效。
                        listOf("0" to "Padrão (sem interferência)",
                               "1" to "Núcleos grandes primeiro (mais rápido · esquenta mais)",
                               "2" to "Núcleos pequenos primeiro (economiza bateria · estável)"),
                        padLayout.cwCoreSched
                    ) { updateLayout(padLayout.copy {cwCoreSched = it}) }
                    DropdownRow("Modo de CPU",
                        // ★★★ R11: 核心调用重编译配置。多核重编译最快，
                        //   解释器最兼容。切换后重启游戏完全生效。
                        listOf("auto" to "Padrão (automático · recompilação multicore)",
                               "3" to "Forçar recompilação multicore",
                               "1" to "Recompilação de núcleo único",
                               "0" to "Interpretador de núcleo único (mais compatível)"),
                        padLayout.cwCpuMode
                    ) { updateLayout(padLayout.copy {cwCpuMode = it}) }
                    DropdownRow("Fatia de tempo das threads",
                        // ★★★ R15: 上游 Cemu GameProfile::threadQuantum 同款设置 ——
                        //   每个调度时间片授予的 PPC 周期数（上游默认 45000）。值越大
                        //   线程切换越少 = 提速关键（移动端帧率提升明显）；过小调度
                        //   频繁（个别老游戏可用 20000 保兼容）。运行中热生效，无需
                        //   重启游戏；选「跟随默认」则尊重游戏自带档案。
                        listOf("0" to "Seguir o padrão (perfil do jogo · 45000)",
                               "20000" to "20000 (compatível · fatia curta)",
                               "45000" to "45000 (travar no padrão)",
                               "60000" to "60000 (acelera · menos trocas)",
                               "80000" to "80000 (acelera↑)",
                               "100000" to "100000 (acelera↑↑)"),
                        padLayout.cwThreadQuantum
                    ) { updateLayout(padLayout.copy {cwThreadQuantum = it}) }
                    DropdownRow("Modo rápido GX2DrawDone",
                        // ★★★ R11/R13: drawdone 快速路径（提速关键，默认开）。
                        //   R13 增加有界滞后自适应等待：游戏线程至多领先 GPU
                        //   若干次提交，超出即等一次排空 —— 既保留 CPU/GPU
                        //   重叠提速，又彻底解决"总要开关一次帧数才稳定"的问题。
                        listOf("true" to "Modo rápido (padrão · acelera · taxa de quadros estável)",
                               "false" to "Espera rigorosa (compatibilidade primeiro)"),
                        padLayout.cwDrawdoneFast
                    ) { updateLayout(padLayout.copy {cwDrawdoneFast = it}) }
                    DropdownRow("Dica de desempenho dinâmico ADPF",
                        // ★★★ R12: 移植参考「风之杖HD 重编译版」的 Android 动态性能
                        //   框架语义 —— 游戏运行期间持续向系统调度器上报帧工作时长，
                        //   抑制温控/调度降频抖动（帧率稳定性的系统级手段）。
                        //   Android 12 (API 31+) 生效，老系统静默无感。运行中热切换。
                        listOf("true" to "Ligado (padrão · recomendado)", "false" to "Desligado"),
                        padLayout.cwAdpf
                    ) { updateLayout(padLayout.copy {cwAdpf = it}) }
                    DropdownRow("Geração de quadros (LSFG)",
                        // ★★★ R12/R13: LSFG 3 帧生成（Lossless.dll 光流神经网络）——
                        //   真实帧之间 GPU 插帧，30 帧游戏在 60Hz 屏上观感接近 60fps。
                        //   需要 Lossless.dll（下方导入，或 APK assets 内置自动读取）。
                        //   垂直同步=关闭时自动不生效。运行中热切换。
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado (interpolação de quadros LSFG)"),
                        padLayout.cwFrameGen
                    ) { updateLayout(padLayout.copy {cwFrameGen = it}) }
                    DropdownRow("Multiplicador de geração de quadros",
                        // ★★★ R13: 每两个真实帧间插入 倍率-1 帧。倍率越高越流畅
                        //   但 GPU 负载越大（改后自动重建帧生成上下文）。
                        listOf("2" to "2x (30→60 percebidos · recomendado)",
                               "3" to "3x (30→90 percebidos · precisa de GPU forte)",
                               "4" to "4x (30→120 percebidos · só para telas de alta taxa de atualização)"),
                        padLayout.cwFrameGenMultiplier
                    ) { updateLayout(padLayout.copy {cwFrameGenMultiplier = it}) }
                    DropdownRow("Proporção de fluxo óptico da geração de quadros",
                        // ★★★ R13: LSFG 光流估计分辨率 —— 越低越快，越高越准。
                        listOf("0.25" to "0.25 (ultra-rápido)",
                               "0.5" to "0.5 (equilibrado · padrão)",
                               "0.75" to "0.75 (alta qualidade)",
                               "1.0" to "1.0 (qualidade máxima · mais lento)"),
                        padLayout.cwFrameGenFlowScale
                    ) { updateLayout(padLayout.copy {cwFrameGenFlowScale = it}) }
                    DropdownRow("Qualidade da geração de quadros",
                        listOf("performance" to "Desempenho (padrão · rápido)",
                               "quality" to "Qualidade (lento · melhor)"),
                        padLayout.cwFrameGenQuality
                    ) { updateLayout(padLayout.copy {cwFrameGenQuality = it}) }
                    // ★★ v7: nota honesta — LSFG exige o Lossless.dll do usuário
                    //   (licença proprietária, não acompanha o app); sem a DLL
                    //   a geração fica desligada (ver seção do Lossless.dll abaixo).
                    InfoRow(context.getString(R.string.v7_fg_cemu_note))
                    DropdownRow("Cancelar renderização de sombras",
                        // ★★★ R7: 阴影比较采样全部替换为“完全受光”—— 阴影消失、
                        //   画面正常亮度（不是变黑）。非原生分辨率阴影发黑的
                        //   替代方案；运行中热切换（短暂重编着色器）。
                        listOf("false" to "Sombras normais (padrão)", "true" to "Cancelar renderização de sombras"),
                        padLayout.cwDisableShadows
                    ) { updateLayout(padLayout.copy {cwDisableShadows = it}) }
                    DropdownRow("Exibição de FPS do núcleo",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado (LatteOverlay)"),
                        padLayout.cwOverlayFPS
                    ) { updateLayout(padLayout.copy {cwOverlayFPS = it}) }
                    DropdownRow("Posição da sobreposição",
                        listOf("0" to "Desligado (padrão)", "1" to "Superior esquerdo", "2" to "Superior central", "3" to "Superior direito",
                               "4" to "Inferior esquerdo", "5" to "Inferior central", "6" to "Inferior direito"),
                        padLayout.cwOverlayPos
                    ) { updateLayout(padLayout.copy {cwOverlayPos = it}) }
                    DropdownRow("Escala do texto da sobreposição",
                        listOf("50" to "50%", "75" to "75%", "100" to "100% (padrão)",
                               "150" to "150%", "200" to "200%", "300" to "300%"),
                        padLayout.cwOverlayTextScale
                    ) { updateLayout(padLayout.copy {cwOverlayTextScale = it}) }
                    DropdownRow("Exibição do número de draw calls",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado (draw calls por quadro)"),
                        padLayout.cwOverlayDrawCalls
                    ) { updateLayout(padLayout.copy {cwOverlayDrawCalls = it}) }
                    DropdownRow("Exibição de uso de CPU",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado (uso de CPU)"),
                        padLayout.cwOverlayCPU
                    ) { updateLayout(padLayout.copy {cwOverlayCPU = it}) }
                    DropdownRow("Exibição de uso de memória",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado (uso de RAM)"),
                        padLayout.cwOverlayRAM
                    ) { updateLayout(padLayout.copy {cwOverlayRAM = it}) }
                }
                SettingsSection("Wii U · Tela flutuante do GamePad") {
                    DropdownRow("Tela flutuante do GamePad",
                        listOf("overlay" to "Ligado (padrão · janelinha flutuante no canto da TV)", "off" to "Desligado (só a tela da TV)"),
                        padLayout.cwGamePadView
                    ) { updateLayout(padLayout.copy {cwGamePadView = it}) }
                    // ★ R3: 大小/模糊/角落设置已移除 —— 小窗支持自由拖动摆放
                    //   （画面缩放 → 自定义 双屏编辑器 + 历史拖动坐标），
                    //   固定大小/角落选择与模糊强度不再暴露（存档字段保留兼容）。
                    DropdownRow("Opacidade da tela flutuante",
                        listOf("20" to "20%", "40" to "40%", "60" to "60% (padrão)", "80" to "80%",
                               "90" to "90%", "100" to "100% (opaco)"),
                        padLayout.cwPadOverlayOpacity
                    ) { updateLayout(padLayout.copy {cwPadOverlayOpacity = it}) }
                }
                SettingsSection("Wii U · Áudio") {
                    DropdownRow("Saída de áudio da TV",
                        listOf("true" to "Ligado (padrão)", "false" to "Desligado"),
                        padLayout.cwTvAudioEnabled
                    ) { updateLayout(padLayout.copy {cwTvAudioEnabled = it}) }
                    DropdownRow("Saída de áudio do GamePad",
                        listOf("true" to "Ligado (padrão)", "false" to "Desligado"),
                        padLayout.cwPadAudioEnabled
                    ) { updateLayout(padLayout.copy {cwPadAudioEnabled = it}) }
                    DropdownRow("Canais da TV",
                        listOf("0" to "Mono", "1" to "Estéreo (padrão)", "2" to "Surround"),
                        padLayout.cwTvChannels
                    ) { updateLayout(padLayout.copy {cwTvChannels = it}) }
                    DropdownRow("Canais do GamePad",
                        listOf("0" to "Mono", "1" to "Estéreo (padrão)", "2" to "Surround"),
                        padLayout.cwPadChannels
                    ) { updateLayout(padLayout.copy {cwPadChannels = it}) }
                    DropdownRow("Volume da TV",
                        listOf("0" to "0%", "20" to "20%", "40" to "40%", "60" to "60%",
                               "80" to "80%", "100" to "100% (padrão)"),
                        padLayout.cwTvVolume
                    ) { updateLayout(padLayout.copy {cwTvVolume = it}) }
                    DropdownRow("Volume do GamePad",
                        listOf("0" to "0%", "20" to "20%", "40" to "40%", "60" to "60%",
                               "80" to "80%", "100" to "100% (padrão)"),
                        padLayout.cwPadVolume
                    ) { updateLayout(padLayout.copy {cwPadVolume = it}) }
                    DropdownRow("Latência de áudio",
                        listOf("20" to "20 ms (baixa latência)", "40" to "40ms", "60" to "60 ms (padrão)",
                               "100" to "100ms", "160" to "160ms", "276" to "276 ms (estável)"),
                        padLayout.cwAudioLatency
                    ) { updateLayout(padLayout.copy {cwAudioLatency = it}) }
                }
                SettingsSection("Wii U · Sistema") {
                    DropdownRow("Idioma do console",
                        listOf("0" to "Japonês", "1" to "Inglês (padrão)", "2" to "Francês", "3" to "Alemão",
                               "4" to "Italiano", "5" to "Espanhol", "6" to "Chinês",
                               "7" to "Coreano", "8" to "Holandês", "9" to "Português",
                               "10" to "Russo", "11" to "Taiwanês"),
                        padLayout.cwConsoleLanguage
                    ) { updateLayout(padLayout.copy {cwConsoleLanguage = it}) }
                    DropdownRow("Velocidade do jogo",
                        listOf("0" to "0.5x (câmera lenta)", "1" to "1x (normal · padrão)", "2" to "2x",
                               "3" to "4x", "4" to "8x (avanço rápido · ligado ao botão de avanço rápido)"),
                        padLayout.cwGameSpeed
                    ) { updateLayout(padLayout.copy {cwGameSpeed = it}) }
                    DropdownRow("Serviço de rede",
                        listOf("0" to "Offline (padrão)", "1" to "Rede Nintendo",
                               "2" to "Pretendo", "3" to "Personalizado"),
                        padLayout.cwNetworkService
                    ) { updateLayout(padLayout.copy {cwNetworkService = it}) }
                }
                SettingsSection("Wii U · Dispositivos USB simulados") {
                    DropdownRow("Portal Skylanders",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado"),
                        padLayout.cwSkylanderPortal
                    ) { updateLayout(padLayout.copy {cwSkylanderPortal = it}) }
                    DropdownRow("Base Disney Infinity",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado"),
                        padLayout.cwInfinityBase
                    ) { updateLayout(padLayout.copy {cwInfinityBase = it}) }
                    DropdownRow("LEGO Dimensions Toypad",
                        listOf("false" to "Desligado (padrão)", "true" to "Ligado"),
                        padLayout.cwDimensionsToypad
                    ) { updateLayout(padLayout.copy {cwDimensionsToypad = it}) }
                }
                CemuDriverSection(padLayout, updateLayout)
                LsfgDllSection(padLayout, updateLayout)
                SettingsSection("Wii U · Sobre") {
                    Text(
                        "Núcleo de código-fonte Cemu-AZ (core/cemu/ compilado pelo módulo :cemu-core com vcpkg+CMake," +
                        "não é um .so pré-compilado), só arm64-v8a + Android 11 (API 30)+, renderização Vulkan 1.1." +
                        "\n\nBotões virtuais: conjunto completo do GamePad (dois analógicos + ABXY + L/R/ZL/ZR + ⧉/−/HOME + troca de TV + " +
                        "microfone + pressionar o analógico); o toque na área do jogo vai direto para a tela de toque do GamePad (o único ecrã táctil do Wii U);" +
                        "a janelinha flutuante do GamePad (ligada por padrão) aceita toque direto, e o botão TV alterna a tela principal entre TV/GamePad." +
                        "Tudo pode ser ajustado em Toque → Editor de layout (posição/tamanho/visibilidade)." +
                        "\n\nSave states usam os slots nativos do núcleo (1..6, com miniaturas e backup automático; carregar suporta modo seguro," +
                        "o processo sobrevive a reinícios); os recursos (gameProfiles/resources/pacotes gráficos embutidos) são instalados" +
                        "automaticamente de assets para <filesDir>/cemu/ na inicialização do app." +
                        "\n\nArquivos avançados (otp.bin e outros arquivos online, pacotes gráficos instalados por você) vão nos diretórios correspondentes em <filesDir>/cemu/.",
                        color = Color(0xFFFDD835),
                        fontSize = 10.sp, lineHeight = 15.sp)
                }
            }

        // ★★ Switch（Eden 源码核心）：ed* 设置字段 → "EdenEngine/<name>" 门面键
        //   → EdenEngine.setCoreOption 直调 NativeConfig（上游 settings.h 序列化键）
        //   热生效；密钥（assets 自动识别 / 手动选择）、固件安装、自定义 GPU
        //   驱动管理为独立分区。
            GamePlatform.NSWITCH -> item {
            SettingsSection("Switch · Chaves e firmware") {
                EdenKeysFirmwareSection()
            }
            // ★★ v8 新增：存档数据管理（导出/导入全部存档 zip）
            SettingsSection("Switch · Gerenciamento de dados de save") {
                EdenSaveDataSection()
            }
            // ★★ v8 新增：安装游戏附加内容（升级包 / DLC → NAND）
            SettingsSection("Switch · Instalar pacotes de atualização / DLC") {
                EdenContentInstallSection()
            }
            SettingsSection("Switch · Imagem / Desempenho") {
                DropdownRow("Resolução de renderização",
                    // ResolutionSetup 序数（上游 ENUM 顺序）：3=1x 默认。
                    // >3 提升内部渲染分辨率（GPU 填充率按平方增长），
                    // <3 降分辨率提速省电。
                    listOf("0" to "0.25x (economiza bateria · borrado)",
                           "1" to "0.5x (economiza bateria)",
                           "2" to "0.75x (economiza bateria)",
                           "3" to "1x (padrão · 720p nativo)",
                           "4" to "1.25x",
                           "5" to "1.5x",
                           "6" to "2x (nítido · gasta bateria)",
                           "7" to "3x (telas de alta resolução)",
                           "8" to "4x (tablet/TV)",
                           "9" to "5x", "10" to "6x", "11" to "7x", "12" to "8x (limite)"),
                    padLayout.edResolution
                ) { updateLayout(padLayout.copy {edResolution = it}) }
                DropdownRow("Precisão da GPU",
                    listOf("0" to "Baixa (rápida · padrão)", "1" to "Alta (precisa · lenta)"),
                    padLayout.edGpuAccuracy
                ) { updateLayout(padLayout.copy {edGpuAccuracy = it}) }
                DropdownRow("Precisão da CPU",
                    listOf("0" to "Automático (padrão)", "1" to "Precisa (lenta · compatível)",
                           "2" to "Insegura (rápida · alguns jogos com problema)",
                           "3" to "Paranoica (mais lenta · para depuração)"),
                    padLayout.edCpuAccuracy
                ) { updateLayout(padLayout.copy {edCpuAccuracy = it}) }
                DropdownRow("Backend da CPU",
                    // NCE = ARM 原生代码执行（性能最佳，arm64 专属）；
                    // Dynarmic = JIT 重编译（兼容性兜底）。
                    listOf("1" to "NCE execução nativa (padrão · mais rápida)",
                           "0" to "Recompilação Dynarmic (compatibilidade primeiro)"),
                    padLayout.edCpuBackend
                ) { updateLayout(padLayout.copy {edCpuBackend = it}) }
                DropdownRow("Filtragem anisotrópica",
                    listOf("0" to "Automático (segue o jogo)", "1" to "Padrão",
                           "2" to "2x", "3" to "4x", "4" to "8x", "5" to "16x"),
                    padLayout.edAnisotropy
                ) { updateLayout(padLayout.copy {edAnisotropy = it}) }
                DropdownRow("Filtro de escala",
                    listOf("0" to "Vizinho mais próximo (padrão · nítido)", "1" to "Bilinear",
                           "2" to "Bicúbico", "3" to "Gaussiano", "4" to "Lanczos",
                           "5" to "ScaleForce", "6" to "FSR (recomendado)",
                           "7" to "Area", "8" to "ZeroTangent", "9" to "BSpline",
                           "10" to "Mitchell", "11" to "Spline", "12" to "Mmpx",
                           "13" to "SGSR", "14" to "SGSR Edge"),
                    padLayout.edScalingFilter
                ) { updateLayout(padLayout.copy {edScalingFilter = it}) }
                DropdownRow("Antisserrilhamento",
                    listOf("0" to "Desligado (padrão · rápido)", "1" to "FXAA", "2" to "SMAA"),
                    padLayout.edAntiAliasing
                ) { updateLayout(padLayout.copy {edAntiAliasing = it}) }
                // ★★★ v8：画面比例（edAspectRatio）设置项已删除 ★★★
                //   需求原话：“取消switch核心自带的屏幕比例”。核心现在恒按
                //   AspectRatio=Stretch 拉伸渲染（见 EmulatorScreen.applyCoreOptions，
                //   恒写 "4"），画面形状完全由全局「屏幕缩放」决定
                //   （拉伸/4:3/16:9/自定义布局矩形）—— 与 NGC/WII 同款处理。
                //   edAspectRatio 字段保留仅为存量存档兼容，不再被任何 UI 写入。
                DropdownRow("Sincronização vertical",
                    // VSyncMode 序数：0=Immediate 低延迟、1=Mailbox 兼容低撕裂、
                    // 2=FIFO 稳定（默认）、3=FIFO 宽松。
                    listOf("0" to "Desligado (menor latência · pode rasgar)",
                           "1" to "Mailbox (baixa latência · anti-tearing)",
                           "2" to "FIFO (padrão · mais estável)",
                           "3" to "FIFO relaxado (economiza bateria)"),
                    padLayout.edVsync
                ) { updateLayout(padLayout.copy {edVsync = it}) }
                DropdownRow("Ritmo da geração de quadros",
                    listOf("0" to "Automático (padrão)", "1" to "Travar em 30",
                           "2" to "Travar em 60", "3" to "Travar em 90", "4" to "Travar em 120"),
                    padLayout.edFramePacing
                ) { updateLayout(padLayout.copy {edFramePacing = it}) }
                DropdownRow("Comportamento da barreira da GPU",
                    listOf("0" to "Padrão (padrão)", "1" to "Imediato (rápido · cintilação ocasional)",
                           "2" to "Equilibrado", "3" to "Preciso (lento · estável)"),
                    padLayout.edGpuFence
                ) { updateLayout(padLayout.copy {edGpuFence = it}) }
                DropdownRow("Decodificação de vídeo NVDEC",
                    listOf("0" to "Desligado", "1" to "CPU (padrão · compatível)",
                           "2" to "GPU (decodificação de vídeo por hardware)"),
                    padLayout.edNvdec
                ) { updateLayout(padLayout.copy {edNvdec = it}) }
                DropdownRow("Decodificação de texturas ASTC",
                    listOf("0" to "CPU (lenta · mais compatível)", "1" to "GPU (padrão · rápida)",
                           "2" to "CPU assíncrona (equilibrada)"),
                    padLayout.edAstc
                ) { updateLayout(padLayout.copy {edAstc = it}) }
                DropdownRow("Modo de uso de VRAM",
                    listOf("0" to "Conservador (padrão)", "1" to "Agressivo (aparelhos com muita VRAM)"),
                    padLayout.edVramUsage
                ) { updateLayout(padLayout.copy {edVramUsage = it}) }
                DropdownRow("Compilação assíncrona de shaders",
                    // 上游代码默认 false；Android 上开启可显著减少
                    // 首次游玩卡顿（代价：新着色器短暂缺几何）。
                    listOf("true" to "Ligado (padrão · evita engasgos)", "false" to "Desligado"),
                    padLayout.edAsyncShaders
                ) { updateLayout(padLayout.copy {edAsyncShaders = it}) }
                DropdownRow("Cache de shaders em disco",
                    listOf("true" to "Ligado (padrão · na segunda jogada não engasga)", "false" to "Desligado"),
                    padLayout.edDiskShaderCache
                ) { updateLayout(padLayout.copy {edDiskShaderCache = it}) }
                DropdownRow("GPU assíncrona",
                    listOf("true" to "Ligado (padrão · rápido)", "false" to "Desligado (lento · compatível)"),
                    padLayout.edAsyncGpu
                ) { updateLayout(padLayout.copy {edAsyncGpu = it}) }
                DropdownRow("Writeback reativo",
                    listOf("false" to "Desligado (padrão · rápido)", "true" to "Ligado (lento · corrige alguns jogos)"),
                    padLayout.edReactiveFlush
                ) { updateLayout(padLayout.copy {edReactiveFlush = it}) }
                DropdownRow("Trava de frequência máxima da GPU",
                    listOf("false" to "Desligado (padrão)", "true" to "Travar na frequência máxima (troca aquecimento por desempenho)"),
                    padLayout.edForceMaxClock
                ) { updateLayout(padLayout.copy {edForceMaxClock = it}) }
                // ===== v4 补全：上游 settings.h 暴露的性能项（此前无入口） =====
                DropdownRow("Clock da CPU",
                    // "fast_cpu_time" CpuClock：0=Normal 1=Boost 2=Overclock
                    listOf("0" to "Padrão (padrão · não esquenta)", "1" to "Boost (acelera)",
                           "2" to "Overclock (mais rápido · esquenta · alguns jogos com problema)"),
                    padLayout.edCpuClock
                ) { updateLayout(padLayout.copy {edCpuClock = it}) }
                DropdownRow("Clock da GPU",
                    // "fast_gpu_time" GpuClock：上游 Android 默认 Boost
                    listOf("0" to "Padrão (economiza bateria)", "1" to "Boost (padrão)",
                           "2" to "Overclock (mais rápido · esquenta)"),
                    padLayout.edGpuClock
                ) { updateLayout(padLayout.copy {edGpuClock = it}) }
                DropdownRow("Interruptor de limite de velocidade",
                    listOf("true" to "Ligado (padrão)", "false" to "Desligado (velocidade total · áudio e vídeo podem ficar rápidos demais)"),
                    padLayout.edSpeedLimitOn
                ) { updateLayout(padLayout.copy {edSpeedLimitOn = it}) }
                DropdownRow("Limite de velocidade",
                    listOf("100" to "100% (padrão)", "50" to "50%", "75" to "75%",
                           "150" to "150%", "200" to "200%", "300" to "300%", "9999" to "Sem limite"),
                    padLayout.edSpeedLimit
                ) { updateLayout(padLayout.copy {edSpeedLimit = it}) }
                DropdownRow("Sincronização de velocidade dos núcleos",
                    listOf("false" to "Desligado (padrão · rápido)", "true" to "Ligado (sincroniza a velocidade dos núcleos)"),
                    padLayout.edSyncCoreSpeed
                ) { updateLayout(padLayout.copy {edSyncCoreSpeed = it}) }
                DropdownRow("Nitidez FSR",
                    // "fsr_sharpening_slider" 0..200%，缩放滤镜=FSR 时生效
                    listOf("0" to "0% (padrão)", "25" to "25%", "50" to "50%",
                           "75" to "75%", "100" to "100%", "150" to "150%", "200" to "200%"),
                    padLayout.edFsrSharpening
                ) { updateLayout(padLayout.copy {edFsrSharpening = it}) }
                DropdownRow("Recompressão ASTC",
                    // "astc_recompression"：省显存换画质（大显存设备保持不压缩）
                    listOf("0" to "Sem compressão (padrão · melhor qualidade de imagem)", "1" to "BC1 (economiza metade da VRAM)",
                           "2" to "BC3 (economiza VRAM)"),
                    padLayout.edAstcRecompression
                ) { updateLayout(padLayout.copy {edAstcRecompression = it}) }
                DropdownRow("Sombreamento por amostragem",
                    // "sample_shading_fraction" 0..100%：额外抗锯齿（GTA/极潜龙类爬纹改善）
                    listOf("0" to "Desligado (padrão)", "25" to "25%", "50" to "50%", "100" to "100%"),
                    padLayout.edSampleShading
                ) { updateLayout(padLayout.copy {edSampleShading = it}) }
                DropdownRow("Interpolação de quadros (experimental)",
                    // "frame_gen"：需要较强 GPU；中端机建议锁定 60 后开
                    listOf("false" to "Desligado (padrão)", "true" to "Ligado"),
                    padLayout.edFrameGen
                ) { updateLayout(padLayout.copy {edFrameGen = it}) }
                DropdownRow("Taxa de quadros alvo da interpolação",
                    // "frame_gen_target_rate"：0=自动
                    listOf("0" to "Automático (padrão)", "60" to "60", "90" to "90", "120" to "120"),
                    padLayout.edFrameGenTarget
                ) { updateLayout(padLayout.copy {edFrameGenTarget = it}) }
                // ★★ v7: multiplicador da geração de quadros (frame_gen_multiplier
                //   2..4, settings.h) — aplicado pelo EdenEngine junto com
                //   frameGen/frameGenTarget a cada início de jogo.
                DropdownRow(context.getString(R.string.v7_fg_multiplier),
                    listOf("2" to "2x (padrão · 30→60 percebidos)",
                           "3" to "3x (30→90 percebidos · precisa de GPU forte)",
                           "4" to "4x (30→120 percebidos · só para telas de 120 Hz)"),
                    padLayout.edFrameGenMultiplier
                ) { updateLayout(padLayout.copy {edFrameGenMultiplier = it}) }
                // ★★ v7: gate de suporte + nota honesta (latência, FPS real não
                //   muda, FIFO forçado com FG ligado — ver EdenEngine).
                var fgSupported by remember { mutableStateOf<Boolean?>(null) }
                LaunchedEffect(Unit) {
                    fgSupported = withContext(Dispatchers.IO) {
                        try {
                            if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) null
                            else org.yuzu.yuzu_emu.NativeLibrary.supportsFrameGeneration()
                        } catch (_: Throwable) { null }
                    }
                }
                val fgGate = when (fgSupported) {
                    true -> context.getString(R.string.v7_fg_eden_supported)
                    false -> context.getString(R.string.v7_fg_eden_unsupported)
                    null -> null
                }
                val fgNote = context.getString(R.string.v7_fg_eden_note)
                InfoRow(if (fgGate != null) fgGate + "\n" + fgNote else fgNote)
                DropdownRow("Patch para drivers Qualcomm antigos",
                    // "patch_old_qcom_drivers"：老 Adreno 驱动纹理花屏修复
                    listOf("false" to "Desligado (padrão)", "true" to "Ligado (experimente se a imagem falhar em drivers antigos)"),
                    padLayout.edPatchOldQcom
                ) { updateLayout(padLayout.copy {edPatchOldQcom = it}) }
                DropdownRow("Precisão de DMA",
                    listOf("0" to "Padrão (padrão)", "1" to "Insegura (rápida)", "2" to "Segura (lenta)"),
                    padLayout.edDmaAccuracy
                ) { updateLayout(padLayout.copy {edDmaAccuracy = it}) }
                DropdownRow("Layout de memória",
                    // 个别大型模组游戏需要 >4GB 内存布局。
                    listOf("0" to "4 GB (padrão)", "1" to "6GB", "2" to "8GB",
                           "3" to "10GB", "4" to "12GB"),
                    padLayout.edMemoryLayout
                ) { updateLayout(padLayout.copy {edMemoryLayout = it}) }
            }
            SettingsSection("Switch · Sistema") {
                DropdownRow("Modo do console",
                    // 掌机 = 720p 性能档（默认·Android），底座 = 高性能档
                    //（部分游戏帧率更高，发热更大）。
                    // ★ v4 修复：旧版 "1".toBoolean() 恒为 false，选底座实际写入
                    //   掌机（永远开不了底座）；现已修正为显式比较，选择即生效
                    //   （运行形态属运行中可切换项，重启游戏完全生效）。
                    listOf("0" to "Portátil (padrão · Android)", "1" to "Dock (alto desempenho · esquenta)"),
                    padLayout.edDocked
                ) { updateLayout(padLayout.copy {edDocked = it}) }
                DropdownRow("Idioma do console",
                    // Language 枚举序数（★ v5：默认改为 15=简体中文；6=中文(汉)、16=繁中）。
                    listOf("15" to "Chinês simplificado (padrão)", "0" to "Japonês", "6" to "Chinês",
                           "16" to "Chinês tradicional", "1" to "Inglês (EUA)",
                           "2" to "Francês", "3" to "Alemão", "4" to "Italiano",
                           "5" to "Espanhol", "7" to "Coreano", "8" to "Holandês",
                           "9" to "Português", "10" to "Russo"),
                    padLayout.edLanguage
                ) { updateLayout(padLayout.copy {edLanguage = it}) }
                DropdownRow("Região do console",
                    listOf("1" to "EUA (padrão)", "0" to "Japão", "2" to "Europa",
                           "3" to "Austrália", "4" to "China", "5" to "Coreia", "6" to "Taiwan"),
                    padLayout.edRegion
                ) { updateLayout(padLayout.copy {edRegion = it}) }
                // ★★ v4：体感（陀螺仪）—— 设备传感器直通 Switch 六轴
                //   （上游 EmulationActivity 同款数据流；无陀螺仪设备自动跳过）
                DropdownRow("Movimento (giroscópio)",
                    listOf("true" to "Ligado (padrão · corrida/mira por movimento)",
                           "false" to "Desligado"),
                    padLayout.edMotion
                ) { updateLayout(padLayout.copy {edMotion = it}) }
                DropdownRow("Velocidade do jogo",
                    listOf("1" to "1x (normal · padrão)", "0" to "0.5x (câmera lenta)",
                           "2" to "2x", "3" to "4x", "4" to "8x (ligado ao avanço rápido)"),
                    padLayout.edGameSpeed
                ) { updateLayout(padLayout.copy {edGameSpeed = it}) }
            }
            SettingsSection("Switch · Áudio") {
                DropdownRow("Volume",
                    listOf("0" to "0%", "20" to "20%", "40" to "40%", "60" to "60%",
                           "80" to "80%", "100" to "100% (padrão)"),
                    padLayout.edAudioVolume
                ) { updateLayout(padLayout.copy {edAudioVolume = it}) }
                // ★★ v4：音频引擎（"output_engine"，上游音频页同款入口）——
                //   无声/破音时可切换引擎重试（Android 构建未编 Cubeb）
                DropdownRow("Motor de áudio",
                    listOf("2" to "SDL3 (padrão · recomendado)", "0" to "Automático", "3" to "Null (sem som · depuração)"),
                    padLayout.edOutputEngine
                ) { updateLayout(padLayout.copy {edOutputEngine = it}) }
                DropdownRow("Mudo",
                    listOf("false" to "Desligado (padrão)", "true" to "Ligado (mudo)"),
                    padLayout.edAudioMuted
                ) { updateLayout(padLayout.copy {edAudioMuted = it}) }
            }
            EdenDriverSection(padLayout, updateLayout)
            SettingsSection("Switch · Sobre") {
                Text(
                    "Núcleo de código-fonte Eden (core/eden/ compilado pelo módulo :eden-core com CPM+CMake," +
                        "não é um .so pré-compilado), só arm64-v8a + Android 9 (API 28)+, renderização Vulkan 1.1." +
                        "\n\nChaves: coloque prod.keys/title.keys em APK assets/eden/keys/ para reconhecimento automático" +
                        "(sem precisar de ação do jogador), ou escolha o arquivo manualmente acima; o firmware é instalado acima (zip oficial de firmware," +
                        "com fontes do sistema — alguns jogos e a exibição em chinês precisam)." +
                        "\n\nBotões virtuais: conjunto completo do controle Pro já incluído (dois analógicos + ABXY + L/R/ZL/ZR + +/−/HOME + captura de tela + pressionar o analógico L3/R3)," +
                        "o toque na área do jogo vai direto para o toque da janela (modo portátil = tela de toque do Switch); o movimento (giroscópio) vem ligado por padrão (corrida/mira por movimento)," +
                        "combos suportam quaisquer 2-4 teclas entre A/B/X/Y/L/R/ZL/ZR/L3/R3/HOME/captura de tela/direcional;" +
                        "Tudo pode ser ajustado em Toque → Editor de layout (posição/tamanho/visibilidade)." +
                        "\n\nOs saves usam o save do jogo (NAND, <filesDir>/eden/nand/); o núcleo não tem save states." +
                        "O gerenciamento de drivers fica na seção acima (drivers personalizados carregados via adrenotools; depois de trocar, reinicie o jogo).",
                    color = Color(0xFFFDD835),
                    fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
        } // when (platform)

        // ★ v6: formato de tela + filtro de imagem + ocultar botões virtuais
        //   — comum a todos os núcleos; valores por plataforma em PadLayoutStore
        //   (videoFilter agora é por plataforma, com fallback p/ o valor global
        //   antigo). Ocultar/mostrar é UM ÚNICO liga/desliga: esconder só o
        //   desenho do botão — função e vínculo com o gamepad continuam ativos.
        item {
            SettingsSection(context.getString(R.string.v6_screen_fit_section)) {
                DropdownRow(context.getString(R.string.v6_screen_fit_mode),
                    listOf("fit" to context.getString(R.string.v6_screen_fit_fit),
                           "fill" to context.getString(R.string.v6_screen_fit_fill),
                           "stretch" to context.getString(R.string.v6_screen_fit_stretch),
                           "original" to context.getString(R.string.v6_screen_fit_original),
                           "4:3" to context.getString(R.string.v6_screen_fit_4_3),
                           "16:9" to context.getString(R.string.v6_screen_fit_16_9),
                           "full_cut" to context.getString(R.string.v6_screen_fit_full_cut)),
                    padLayout.screenFitMode
                ) { updateLayout(padLayout.copy {screenFitMode = it}) }

                DropdownRow(context.getString(R.string.v6_video_filter),
                    listOf("none" to context.getString(R.string.v6_filter_off),
                           "scanline" to context.getString(R.string.v6_filter_scanlines),
                           "crt" to context.getString(R.string.v6_filter_crt),
                           "lcd" to context.getString(R.string.v6_filter_lcd),
                           "grid" to context.getString(R.string.v6_filter_grid),
                           "vignette" to context.getString(R.string.v6_filter_vignette),
                           "ntsc" to context.getString(R.string.v6_filter_ntsc),
                           "dot" to context.getString(R.string.v6_filter_dot),
                           "tv" to context.getString(R.string.v6_filter_tv),
                           "bilinear" to context.getString(R.string.v6_filter_bilinear),
                           "pixel" to context.getString(R.string.v6_filter_pixel),
                           "hq2x" to context.getString(R.string.v6_filter_hq2x),
                           "xbr" to context.getString(R.string.v6_filter_xbr),
                           "hq4x" to context.getString(R.string.v6_filter_hq4x),
                           "4xbr" to context.getString(R.string.v6_filter_4xbr)),
                    padLayout.videoFilter
                ) { updateLayout(padLayout.copy {videoFilter = it}) }

                SettingsRow(
                    context.getString(R.string.v6_hide_all_virtual_buttons),
                    if (padLayout.hideAllVirtualButtons) context.getString(R.string.v6_show_virtual_buttons) else context.getString(R.string.v6_hide_virtual_buttons),
                    showSubtitle = true,
                    trailing = {
                        Switch(checked = padLayout.hideAllVirtualButtons, onCheckedChange = {
                            updateLayout(padLayout.copy {hideAllVirtualButtons = it})
                        }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Color(0xFFE74C3C)))
                    }
                )
                // Editor de overlay (Octopus): DOS tem editor próprio e J2ME é
                // do agente J2ME — a linha só aparece quando há callback.
                if (onOpenOverlayEditor != null && platform != GamePlatform.DOS && platform != GamePlatform.JAVA) {
                    SettingsRow(
                        context.getString(R.string.v6_overlay_editor_open),
                        context.getString(R.string.v6_overlay_editor_hint),
                        showSubtitle = true,
                        onClick = onOpenOverlayEditor
                    )
                }
            }
        }

        // === 遮罩 / 按钮主题（所有核心统一入口，配置按核心独立存储在
        // PadLayout.overlayThemeJson，见 OverlayTheme.kt） ===
        item { OverlayThemeSection(platform, padLayout, updateLayout) }
    }
}

// ---------------------------------------------------------------------------
// PSP（libretro PPSSPP）核心选项行 —— 与 PspCoreOptions 目录联动
//   · 读取：<filesDir>/psp_core_options.ini（PspSettingsStore）
//   · 写入：PspEngine.setCoreOption = 持久化 + PspNative.setCoreOption 直推
//     （游戏会话中改即时热应用；下次启动 applyStoredCoreOptions 整表重放）
// ---------------------------------------------------------------------------
@Composable
private fun PspCoreOptionRow(def: PspCoreOptions.Def) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state = remember(def.key) {
        androidx.compose.runtime.mutableStateOf(
            PspSettingsStore.readCoreOption(ctx, def.key) ?: def.default
        )
    }
    DropdownRow(
        label = def.label,
        options = def.choices,
        selected = state.value,
        onSelect = { v ->
            state.value = v
            com.nesstation.app.core.engine.PspEngine.get().setCoreOption(def.key, v)
            // ★ v22: 「高清纹理替换」开启时的纹理包状态反馈 —— 该选项是
            //   官方核心选项（PPSSPP v1.20.4 libretro_core_options.h 实证），
            //   但无包时开启不会产生任何画面变化（v23 已实证正确目录，见下方说明），
            //   此前零提示 = 用户反馈"没有正确生效"的主因。
            if (def.key == "ppsspp_texture_replacement" && v == "enabled") {
                val (packCount, packPath, legacyCount) = scanPspTexturePacks(ctx)
                if (packCount > 0) {
                    android.widget.Toast.makeText(ctx,
                        "Substituição de texturas em HD ligada: ${packCount} pacote(s) de textura detectado(s) (${packPath}); vale ao entrar novamente no jogo",
                        android.widget.Toast.LENGTH_SHORT).show()
                } else if (legacyCount > 0) {
                    android.widget.Toast.makeText(ctx,
                        "Ligada, mas os pacotes de textura ainda estão no diretório antigo errado — vá em Página principal de configurações → Configurações do núcleo → PSP e toque em «Migrar diretório antigo de texturas»",
                        android.widget.Toast.LENGTH_LONG).show()
                } else {
                    android.widget.Toast.makeText(ctx,
                        "Ligada, mas nenhum pacote de textura HD detectado — o diretório fica em Android/data/…/files/PSP/TEXTURES/<ID do jogo>/ (gerado automaticamente ao entrar uma vez em um jogo de PSP); importe com o botão «Importar pacote de texturas HD» e entre novamente no jogo",
                        android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    )
}

/** ★ v23→v24: PSP HD 纹理包扫描 —— 实证路径（PPSSPP 上游 TextureReplacer）：
 *  memstick 根 = libretro save 目录（★ v24 起 = <外置files>/PSP，用户可见，
 *  由 PspSettingsStore.ensureMemstick 预建目录树），核心只读
 *  <memstick>/PSP/TEXTURES/<游戏ID>/（TEXTURES 大写、游戏ID无连字符）。
 *  返回 (正确目录包数, 正确目录, 旧错误位置包数)。 */
private fun scanPspTexturePacks(ctx: android.content.Context): Triple<Int, String, Int> =
    PspSettingsStore.scanTexturePacks(ctx)

/** ★ v23: 状态行升级 —— 正确路径状态 + 旧目录迁移 + zip 导入按钮。 */
@Composable
private fun PspTexturePackStatus() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scanTick = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val (packCount, packPath, legacyCount) = remember(scanTick.intValue) { scanPspTexturePacks(ctx) }
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val res = PspSettingsStore.importTexturePackZip(ctx, uri)
                val moved = PspSettingsStore.migrateLegacyTexturePacks(ctx)
                withContext(Dispatchers.Main) {
                    scanTick.intValue++
                    Toast.makeText(ctx,
                        res.message + (if (res.ok) " — vale ao entrar novamente no jogo" else "") +
                            (if (moved > 0) "; ${moved} pacote(s) do diretório antigo também migrado(s)" else ""),
                        Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    Text(
        if (packCount > 0)
            "${packCount} pacote(s) de textura HD detectado(s) (${packPath}) — ligue «Substituição de texturas em HD» e entre novamente no jogo para valer."
        else if (legacyCount > 0)
            "${legacyCount} pacote(s) detectado(s) no diretório antigo errado — toque em «Migrar diretório antigo de texturas» abaixo para mover automaticamente."
        else
            "«Substituição de texturas em HD» só vale com pacote de texturas HD. O núcleo só lê Android/data/…/files/PSP/TEXTURES/<ID do jogo>/ (TEXTURES em maiúsculas, ID do jogo sem hífen, ex.: NPJH50505; a árvore de diretórios é gerada automaticamente ao entrar em um jogo de PSP e pode ser vista no gerenciador de arquivos/computador) — recomenda-se usar o botão de importação abaixo para colocar automaticamente.",
        color = Color(0xFFFDD835),
        fontSize = 10.sp, lineHeight = 14.sp)
    TextButtonRow("Importar pacote de texturas HD (zip)",
        "Escolha o zip do pacote de texturas para descompactar automaticamente no diretório real que o núcleo lê (nome do zip = ID do jogo, ou o pacote contém uma pasta com o ID do jogo)",
        onClick = { importLauncher.launch(arrayOf("*/*")) })
    if (legacyCount > 0) {
        TextButtonRow("Migrar diretório antigo de texturas",
            "Move os pacotes do local antigo errado para o local correto (se já existir um pacote com o mesmo nome no destino, pula)",
            onClick = {
                scope.launch(Dispatchers.IO) {
                    val moved = PspSettingsStore.migrateLegacyTexturePacks(ctx)
                    withContext(Dispatchers.Main) {
                        scanTick.intValue++
                        Toast.makeText(ctx,
                            if (moved > 0) "${moved} pacote(s) de textura migrado(s) — ligue «Substituição de texturas em HD» e entre novamente no jogo para valer"
                            else "Nenhum pacote para migrar (se já existir um pacote com o mesmo nome no diretório de destino, pula)",
                            Toast.LENGTH_LONG).show()
                    }
                }
            })
    }
}

/** PRO ad-hoc 服务器地址（自由文本 —— 接受主机名或 IP；留空 = 不下发）。 */
@Composable
private fun PspAdhocServerRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state = remember {
        androidx.compose.runtime.mutableStateOf(
            PspSettingsStore.readCoreOption(ctx, "ppsspp_change_pro_ad_hoc_server_address") ?: ""
        )
    }
    val neon = com.nesstation.app.ui.neon.NeonUi.isNeon
    androidx.compose.foundation.layout.Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text("Endereço do servidor PRO ad-hoc", color = if (neon) com.nesstation.app.ui.neon.Neon.TextHi else Color(0xFF1E2A3A),
             fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.material3.OutlinedTextField(
            value = state.value,
            onValueChange = { state.value = it },
            placeholder = { Text("Ex.: 192.168.1.100 ou myserver.com (vazio = desativado)", fontSize = 11.sp) },
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                androidx.compose.material3.TextButton(onClick = {
                    val v = state.value.trim()
                    // 空串也写入：覆盖旧地址 = 禁用自定义服务器（核心默认）
                    com.nesstation.app.core.engine.PspEngine.get()
                        .setCoreOption("ppsspp_change_pro_ad_hoc_server_address", v)
                }) { Text("Salvar") }
            }
        )
    }
}


// ===========================================================================
// ★★ Wii U（Cemu-AZ）自定义 Vulkan 驱动管理 —— 上游 CustomDriversScreen 移植 ★★
//   · 安装：SAF 选 zip → 校验 meta.json（schemaVersion/minApi/libraryName）
//     → 移入 <filesDir>/cemu/customDrivers/<uuid>/
//   · 选择：系统驱动 / 已装驱动单选 → NativeSettings.setCustomDriverPath
//     （写入 settings.xml，adrenotools 在渲染器初始化时加载 → 重启游戏生效）
//   · 删除：卸下驱动目录（当前选中被删时自动回退系统驱动）
// ===========================================================================
@Composable
fun CemuDriverSection(
    padLayout: PadLayout,
    updateLayout: (PadLayout) -> Unit,
    // ★ 游戏内深色面板（EmulatorScreen 核心设置）：不用浅色 SettingsSection
    //   卡片包裹，文字换深色背景可读配色；主设置页保持原样。
    dark: Boolean = false
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var installed by remember { mutableStateOf<List<com.nesstation.app.core.storage.CemuDriverStore.CemuDriver>>(emptyList()) }
    var installing by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var coreAvailable by remember { mutableStateOf(false) }
    var driverSupported by remember { mutableStateOf(false) }
    // 当前选中：核心 settings.xml 里的值优先（selectDriver 即时写入），
    // 核心不可用时回落 PadLayout 记录（cwDriverPath，仅 UI 展示）
    var selectedPath by remember { mutableStateOf<String?>(null) }

    // 初始化：核心可用性 + 驱动列表 + 当前选中（后台线程，避免 IO 卡 UI）；
    // refreshKey 变化（安装/删除后）重新扫描
    androidx.compose.runtime.LaunchedEffect(installing, refreshKey) {
        coreAvailable = com.nesstation.app.core.jni.CemuNative.ensureLoaded()
        installed = if (coreAvailable) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.nesstation.app.core.storage.CemuDriverStore.parseInstalledDrivers(ctx)
            }
        } else emptyList()
        driverSupported = com.nesstation.app.core.storage.CemuDriverStore.supportsLoadingCustomDriver()
        selectedPath = com.nesstation.app.core.storage.CemuDriverStore.getCurrentDriverPath()
            ?: padLayout.cwDriverPath.ifBlank { null }
    }

    val installLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        installing = true
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val (status, driver) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.nesstation.app.core.storage.CemuDriverStore.installDriverFromZip(ctx, uri)
            }
            installing = false
            refreshKey++
            val msg = when (status) {
                com.nesstation.app.core.storage.CemuDriverStore.InstallStatus.ALREADY_INSTALLED -> "Este driver já está instalado"
                com.nesstation.app.core.storage.CemuDriverStore.InstallStatus.ERROR_INSTALLING ->
                    "Falha na instalação (zip sem meta.json / versão incompatível / arquivos de biblioteca faltando)"
                com.nesstation.app.core.storage.CemuDriverStore.InstallStatus.INSTALLED -> "Driver instalado com sucesso: ${driver?.metadata?.name ?: ""}"
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    // 驱动区内容（主设置页 SettingsSection 卡片 / 游戏内深色面板共用）
    val driverContent: @Composable () -> Unit = {
        if (!coreAvailable) {
            Text("Núcleo Cemu não carregado (precisa de arm64-v8a + Android 11+); gerenciamento de drivers indisponível.",
                color = Color(0xFFB00020), fontSize = 11.sp, lineHeight = 15.sp)
        } else {
            Text(
                "Drivers personalizados são carregados via adrenotools quando o renderizador do núcleo é inicializado — " +
                "depois de trocar o driver, reinicie o jogo para valer. O zip do driver precisa ter meta.json (schemaVersion=1) e as bibliotecas .so correspondentes." +
                (if (!driverSupported) "\nO ambiente atual não suporta carregar drivers personalizados." else ""),
                // ★ v17: 安装区提示改亮色（用户反馈“灰色看不清”）
                color = if (dark) Color(0xFF6FCF97)
                        else if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent
                        else Color(0xFF27AE60),
                fontSize = 10.sp, lineHeight = 15.sp)

            // 系统驱动（默认项）
            val systemSelected = (selectedPath ?: "") == ""
            TextButtonRow(
                label = "Driver do sistema${if (systemSelected) " ✓" else ""}",
                sub = "Usar o driver Vulkan do próprio aparelho (padrão)",
                enabled = !installing,
                dark = dark
            ) {
                com.nesstation.app.core.storage.CemuDriverStore.selectSystemDriver()
                selectedPath = null
                updateLayout(padLayout.copy { cwDriverPath = "" })
            }

            // 已安装驱动列表
            for (driver in installed) {
                val isSel = selectedPath == driver.path
                TextButtonRow(
                    label = "${driver.metadata.name}${if (isSel) " ✓" else ""}",
                    sub = "v${driver.metadata.driverVersion} · ${driver.metadata.vendor} · API ${driver.metadata.minApi}+",
                    enabled = !installing,
                    dark = dark
                ) {
                    if (!isSel) {
                        val ok = com.nesstation.app.core.storage.CemuDriverStore.selectDriver(driver)
                        if (ok) {
                            selectedPath = driver.path
                            updateLayout(padLayout.copy { cwDriverPath = driver.path })
                        } else {
                            Toast.makeText(ctx, "Falha ao escolher (núcleo indisponível)", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                if (isSel) {
                    Text(
                        "Selecionado no momento (vale ao reiniciar o jogo)",
                        color = Color(0xFF27AE60), fontSize = 10.sp,
                        modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                    )
                }
            }

            // 删除按钮行（对选中项）
            val selDriver = installed.firstOrNull { it.path == selectedPath }
            if (selDriver != null) {
                TextButtonRow(
                    label = "Excluir «${selDriver.metadata.name}»",
                    sub = "Remove o arquivo do driver (volta ao driver do sistema)",
                    enabled = !installing,
                    dark = dark
                ) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.nesstation.app.core.storage.CemuDriverStore.deleteDriver(ctx, selDriver)
                        }
                        selectedPath = null
                        updateLayout(padLayout.copy { cwDriverPath = "" })
                        refreshKey++
                    }
                }
            }

            // 安装按钮
            TextButtonRow(
                label = if (installing) "Instalando…" else "＋ Instalar driver a partir de zip",
                sub = "Escolha o pacote do driver com meta.json + .so (ex.: builds Turnip/Mesa)",
                enabled = !installing,
                dark = dark
            ) {
                installLauncher.launch(arrayOf("application/zip"))
            }
        }
    }

    if (dark) {
        // 游戏内深色面板：无卡片包裹，直接排布（外层已提供分区标题）
        driverContent()
    } else {
        SettingsSection("Wii U · Gerenciamento de drivers (Vulkan)") {
            driverContent()
        }
    }
}

/** 简单文字按钮行（驱动管理用；主面板无 Icon 可用，纯文本最简）。 */
@Composable
private fun TextButtonRow(
    label: String,
    sub: String,
    enabled: Boolean = true,
    trailing: String? = null,
    dark: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                label,
                color = when {
                    !enabled -> Color(0xFF8899AA)
                    dark -> Color.White
                    // ★ v21: Neon 主题下 label 不再落入浅色面板的深灰蓝
                    //   （深底上灰暗看不清 = 用户反馈安装驱动/选择密钥都是灰字体
                    //   的根因），改用主题高亮文本色（与 PSP 区 PRO 地址行同款）。
                    com.nesstation.app.ui.neon.NeonUi.isNeon -> com.nesstation.app.ui.neon.Neon.TextHi
                    else -> Color(0xFF1E2A3A)
                },
                fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            if (trailing != null) {
                Text(trailing, color = Color(0xFFB00020), fontSize = 12.sp)
            }
        }
        Text(sub,
            // ★ v17: 安装/管理按钮说明改亮色（用户反馈“灰色看不清”）
            color = when {
                dark -> Color(0xFF6FCF97)
                com.nesstation.app.ui.neon.NeonUi.isNeon -> com.nesstation.app.ui.neon.Neon.Accent
                else -> Color(0xFF27AE60)
            },
            fontSize = 10.sp, lineHeight = 13.sp)
    }
}

/**
 * ★★★ R13: LSFG Lossless.dll 管理区（帧生成着色器容器导入）。
 * - 「导入 DLL」：SAF 选择用户自备的 Lossless.dll → 拷贝到
 *   <filesDir>/cemu/lsfg/Lossless.dll → 核心已加载时即时校验（PE 资源结构
 *   + SPIR-V 魔数 + 必需资源齐全性）。
 * - APK assets 内置：重打包把 Lossless.dll 放进 assets（cemu/lsfg/、
 *   cemu/、lsfg/ 或根目录均可），应用启动时自动解包到同一位置 ——
 *   无需用户任何操作。
 * - 「移除 DLL」：删除文件并清空路径（帧生成自动禁用）。
 */
@Composable
private fun LsfgDllSection(
    padLayout: com.nesstation.app.core.storage.PadLayout,
    updateLayout: (com.nesstation.app.core.storage.PadLayout) -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var importing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    // DLL 落盘位置（用户导入与 assets 播种共用，导入即覆盖）
    fun dllFile(): java.io.File {
        val dir = java.io.File(ctx.filesDir, "cemu/lsfg")
        if (!dir.exists()) dir.mkdirs()
        return java.io.File(dir, "Lossless.dll")
    }

    // 状态刷新：文件存在性 + 核心校验结果（核心未加载时仅显示文件状态）
    androidx.compose.runtime.LaunchedEffect(refreshKey) {
        val f = dllFile()
        val coreLoaded = try {
            com.nesstation.app.core.jni.CemuNative.ensureLoaded()
        } catch (_: Throwable) { false }
        if (!f.isFile) {
            statusText = if (padLayout.cwFrameGenDllPath.isNotBlank()) "Já limpo (o caminho de importação original expirou)" else null
        } else if (coreLoaded) {
            statusText = try {
                when (info.cemu.cemu.nativeinterface.NativeEmulation.setFrameGenDll(f.absolutePath)) {
                    0 -> "DLL pronta e validada (${f.length() / 1024} KB)"
                    else -> {
                        val err = info.cemu.cemu.nativeinterface.NativeEmulation.getFrameGenDllError()
                        "Falha na validação: $err"
                    }
                }
            } catch (t: Throwable) { "Núcleo não pronto (arquivo no lugar; validado automaticamente ao entrar no jogo)" }
        } else {
            statusText = "Arquivo no lugar (${f.length() / 1024} KB; validado automaticamente ao entrar no jogo)"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val f = dllFile()
                    val tmp = java.io.File(f.parentFile, "Lossless.dll.tmp")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withContext "Falha ao ler o arquivo selecionado"
                    if (tmp.length() < 4096) {
                        tmp.delete()
                        return@withContext "Arquivo muito pequeno (não é um Lossless.dll válido)"
                    }
                    if (f.exists()) f.delete()
                    if (!tmp.renameTo(f)) return@withContext "Falha ao gravar (espaço de armazenamento insuficiente?)"
                    // 核心已加载时即时校验
                    val coreLoaded = try {
                        com.nesstation.app.core.jni.CemuNative.ensureLoaded()
                    } catch (_: Throwable) { false }
                    if (coreLoaded) {
                        try {
                            when (info.cemu.cemu.nativeinterface.NativeEmulation.setFrameGenDll(f.absolutePath)) {
                                0 -> null // 成功（状态由 LaunchedEffect 刷新）
                                else -> "Falha na validação após importar: " +
                                    info.cemu.cemu.nativeinterface.NativeEmulation.getFrameGenDllError()
                            }
                        } catch (t: Throwable) { null }
                    } else null
                } catch (e: Exception) { "Falha na importação: ${e.message}" }
            }
            importing = false
            refreshKey++
            updateLayout(padLayout.copy { cwFrameGenDllPath = dllFile().absolutePath })
            result?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
        }
    }

    SettingsSection("Wii U · DLL de geração de quadros (Lossless.dll)") {
        Text(
            "A geração de quadros LSFG 3 precisa do Lossless.dll (contêiner de shaders do Lossless Scaling," +
            "usado só para leitura de dados — o código dentro dele não é executado).\n\n" +
            "· Importar: toque no botão abaixo e escolha o seu Lossless.dll;\n" +
            "· Embutido: coloque o Lossless.dll nos assets do APK (cemu/lsfg/ ou na raiz)," +
            "o app lê automaticamente na inicialização;\n" +
            "· A DLL importada substitui a versão embutida; ao remover, a geração de quadros desliga sozinha.",
            // ★ v17: 安装区提示改亮色（用户反馈“灰色看不清”）
            color = if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent else Color(0xFF27AE60),
            fontSize = 10.sp, lineHeight = 15.sp)

        TextButtonRow(
            label = "Importar Lossless.dll",
            sub = "Escolha o arquivo DLL no armazenamento do aparelho (substitui o atual)",
            enabled = !importing,
            dark = false
        ) {
            importLauncher.launch(arrayOf("*/*"))
        }

        val f = dllFile()
        if (f.isFile) {
            TextButtonRow(
                label = "Remover Lossless.dll",
                sub = "Exclui a DLL importada/embutida (a geração de quadros ficará indisponível)",
                enabled = !importing,
                dark = false
            ) {
                try { f.delete() } catch (_: Exception) {}
                try {
                    info.cemu.cemu.nativeinterface.NativeEmulation.setFrameGenDll("")
                } catch (_: Throwable) {}
                updateLayout(padLayout.copy { cwFrameGenDllPath = "" })
                refreshKey++
                Toast.makeText(ctx, "Lossless.dll removido", Toast.LENGTH_SHORT).show()
            }
        }

        statusText?.let {
            Text(it,
                color = when {
                    it.contains("pront") -> Color(0xFF27AE60)
                    it.contains("Falha") || it.contains("limpo") -> Color(0xFFB00020)
                    else -> Color(0xFFFFB300)   // ★ v17: 中性/待校验状态改亮琥珀色（原灰 0xFF667788）
                },
                fontSize = 10.sp, lineHeight = 14.sp,
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
        }
    }
}

// ===========================================================================
// ★★ Switch（Eden）密钥与固件管理 ★★
//   · 密钥：assets 自动识别（构建者放 assets/eden/keys/，引擎启动时复制到
//     <filesDir>/eden/keys/，无玩家操作）或玩家手动选择（SAF 按钮）；
//     状态实时显示（areKeysPresent）。
//   · 固件：SAF 选官方固件 zip → 解包校验全 .nca →
//     <filesDir>/eden/nand/system/Contents/registered/ → initializeSystem(true)。
// ===========================================================================
@Composable
fun EdenKeysFirmwareSection(dark: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val engine = remember { com.nesstation.app.core.engine.EdenEngine.get() }
    var keysPresent by remember { mutableStateOf<Boolean?>(null) }
    var fwAvailable by remember { mutableStateOf(false) }
    var fwVersion by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(-1) }

    fun refresh() {
        if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { engine.coreInitOnce() } catch (_: Throwable) {}
                try {
                    keysPresent = engine.let {
                        if (com.nesstation.app.core.jni.EdenNative.loaded)
                            org.yuzu.yuzu_emu.NativeLibrary.areKeysPresent()
                        else null
                    }
                } catch (_: Throwable) {}
                try { fwAvailable = org.yuzu.yuzu_emu.NativeLibrary.isFirmwareAvailable() } catch (_: Throwable) {}
                try { fwVersion = org.yuzu.yuzu_emu.NativeLibrary.firmwareVersion() ?: "" } catch (_: Throwable) {}
            }
        }
    }
    LaunchedEffect(Unit) { refresh() }

    // ★ v17: 安装/管理区提示改亮色（用户反馈“灰色看不清”）：深色面板 = 亮薄荷绿、
    //   Neon 主题 = 主题强调色（与选项同款）、浅色 = 选项绿（与“已安装/就绪”同色）。
    val dimColor = if (dark) Color(0xFF6FCF97)
        else if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent
        else Color(0xFF27AE60)

    if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) {
        Text("Núcleo Eden não carregado (precisa de arm64-v8a + Android 9+); gerenciamento de chaves/firmware indisponível.",
            color = Color(0xFFB00020), fontSize = 11.sp, lineHeight = 15.sp)
        return
    }

    // ---- 密钥状态 + 手动加载 ----
    Text(
        if (keysPresent == true) "Chaves: instaladas (jogos criptografados podem rodar)"
        else if (keysPresent == null) "Chaves: núcleo inicializando…"
        else "Chaves: não instaladas (jogos criptografados não iniciam/não descriptografam)",
        color = when (keysPresent) {
            true -> Color(0xFF27AE60); null -> dimColor; else -> Color(0xFFB00020)
        },
        fontSize = 11.sp, lineHeight = 15.sp)
    Text(
        "Fonte: escolha uma das duas — quem compila coloca prod.keys / title.keys em APK assets/eden/keys/ (reconhecimento automático);" +
            "ou toque no botão abaixo para escolher o arquivo .keys manualmente.",
        color = dimColor, fontSize = 10.sp, lineHeight = 14.sp)

    val keyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                engine.installKeysFromUri(ctx, uri)
            }
            busy = false
            refresh()
            Toast.makeText(
                ctx,
                err ?: "Chave instalada com sucesso (${if (keysPresent == true) "já em vigor" else "a verificar"})",
                if (err == null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
            ).show()
        }
    }
    TextButtonRow(
        label = "Escolher arquivo de chaves (prod.keys / title.keys)",
        sub = "Escolha .keys via SAF → copia para <filesDir>/eden/keys/ e recarrega na hora",
        enabled = !busy,
        dark = dark
    ) { keyLauncher.launch(arrayOf("*/*")) }

    // ---- 固件状态 + 安装/卸载 ----
    Text(
        if (fwAvailable) "Firmware: instalado${if (fwVersion.isNotBlank()) "（$fwVersion）" else ""}"
        else "Firmware: não instalado (alguns jogos e fontes do sistema precisam)",
        color = if (fwAvailable) Color(0xFF27AE60) else Color(0xFFFFB300),   // ★ v17: 未安装提示改亮琥珀色（原灰 0xFF667788 看不清）
        fontSize = 11.sp, lineHeight = 15.sp)

    val fwLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; progress = 0
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                engine.installFirmwareFromUri(ctx, uri) { p ->
                    // 进度回调发生在 IO 线程的非挂起 lambda 里 ——
                    // 用 Handler 投递到主线程（withContext 是挂起函数，此处不可用）
                    android.os.Handler(android.os.Looper.getMainLooper()).post { progress = p }
                    false
                }
            }
            busy = false; progress = -1
            refresh()
            Toast.makeText(
                ctx, err ?: "Firmware instalado com sucesso (vale ao reiniciar o jogo)",
                if (err == null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
            ).show()
        }
    }
    TextButtonRow(
        label = "Instalar firmware (zip oficial de firmware)",
        sub = "Descompacta e valida os .nca → <filesDir>/eden/nand/system/Contents/registered/",
        enabled = !busy,
        dark = dark
    ) { fwLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }

    if (busy && progress >= 0) {
        Text("Instalando firmware… $progress%", color = dimColor, fontSize = 10.sp)
    }

    if (fwAvailable) {
        TextButtonRow(
            label = "Desinstalar firmware",
            sub = "Limpa registered/ e recarrega o sistema (vale ao reiniciar o jogo)",
            enabled = !busy,
            dark = dark
        ) {
            busy = true
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    engine.uninstallFirmware()
                }
                busy = false
                refresh()
                Toast.makeText(ctx, err ?: "Firmware desinstalado", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

// ===========================================================================
// ★★ v8：Switch 存档数据管理（导出 / 导入）★★
//   Switch 存档位于 <filesDir>/eden/nand/user/save/（标准 yuzu NAND 布局，
//   游戏在内存档）。导出 = 该目录打包 zip（条目带 save/ 前缀，可反复
//   导入）；导入 = 校验备份格式 → 覆盖式恢复 → 下次进游戏生效。
//   纯文件操作，不触碰核心/System 状态；有游戏在跑（isLoaded）时按钮禁用。
// ===========================================================================
@Composable
fun EdenSaveDataSection(dark: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val engine = remember { com.nesstation.app.core.engine.EdenEngine.get() }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(-1) }
    var resultMsg by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var saveSummary by remember { mutableStateOf("") }

    // ★ v17: 存档管理区提示改亮色（同 EdenKeysFirmwareSection）
    val dimColor = if (dark) Color(0xFF6FCF97)
        else if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent
        else Color(0xFF27AE60)

    // 存档概览（纯文件扫描；busy 变化后刷新）
    LaunchedEffect(busy) {
        val s = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val dir = engine.nandUserSaveDir()
            if (!dir.isDirectory) "Diretório de saves ainda não criado (gerado automaticamente ao entrar no jogo)"
            else {
                val fs = dir.walkTopDown().filter { it.isFile }.toList()
                if (fs.isEmpty()) "Diretório de saves vazio (gerado automaticamente ao entrar no jogo)"
                else "Saves atuais: ${fs.size} arquivo(s), ${fs.sumOf { it.length() } / 1024} KB no total"
            }
        }
        saveSummary = s
    }
    if (saveSummary.isNotBlank()) {
        Text(saveSummary, color = dimColor, fontSize = 10.sp, lineHeight = 14.sp)
    }

    // ---- 导出（SAF CreateDocument → zip 全部存档）----
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; progress = 0
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.let { os ->
                        edenZipSaveDirToStream(engine.nandUserSaveDir(), os) { p ->
                            android.os.Handler(android.os.Looper.getMainLooper()).post { progress = p }
                        }
                    } ?: "Não foi possível abrir o arquivo de destino para escrita"
                } catch (e: Exception) { "Falha na exportação: ${e.message ?: e.javaClass.simpleName}" }
            }
            busy = false; progress = -1
            resultMsg = err ?: "Save exportado com sucesso (o zip contém o diretório save/; dá para restaurar a qualquer momento com «Importar save»)"
        }
    }
    TextButtonRow(
        label = "Exportar todos os saves (zip)",
        sub = "Backup compactado dos saves de usuário NAND (<filesDir>/eden/nand/user/save/)",
        enabled = !busy && !engine.isLoaded,
        dark = dark
    ) { exportLauncher.launch("switch-saves-backup.zip") }

    // ---- 导入（SAF 选 zip → 确认覆盖 → 恢复）----
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingImportUri = uri
    }
    TextButtonRow(
        label = "Importar save (restaurar zip)",
        sub = "Restaura a partir de um backup exportado por esta função — substitui todos os saves atuais e não pode ser desfeito",
        enabled = !busy && !engine.isLoaded,
        dark = dark
    ) { importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }

    if (busy && progress >= 0) {
        Text(if (progress >= 100) "Processando…" else "Processando… $progress%",
            color = dimColor, fontSize = 10.sp)
    }

    // 导入确认（覆盖不可逆）
    pendingImportUri?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("Importar save?") },
            text = { Text("Isto apagará e substituirá todos os saves atuais do Switch. Esta operação não pode ser desfeita.\n\nConfirmar?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    pendingImportUri = null
                    busy = true; progress = 0
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                edenRestoreSaveDirFromZip(engine.nandUserSaveDir(), {
                                    ctx.contentResolver.openInputStream(uri)
                                        ?: throw java.io.IOException("Não foi possível ler o arquivo selecionado")
                                }) { p ->
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { progress = p }
                                }
                            } catch (e: Exception) { "Falha na importação: ${e.message ?: e.javaClass.simpleName}" }
                        }
                        busy = false; progress = -1
                        resultMsg = err ?: "Save importado com sucesso (vale ao entrar no jogo da próxima vez)"
                    }
                }) { Text("Importar por cima") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingImportUri = null }) { Text("Cancelar") }
            }
        )
    }

    // 结果弹窗
    resultMsg?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { resultMsg = null },
            title = { Text("Gerenciamento de dados de save") },
            text = { Text(msg) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { resultMsg = null }) { Text("OK") }
            }
        )
    }
}

/** 把存档目录打包进 zip 输出流（条目名带 save/ 前缀）；返回错误文案或 null=成功。 */
private fun edenZipSaveDirToStream(saveDir: java.io.File, out: java.io.OutputStream,
                                   onProgress: (Int) -> Unit): String? {
    val files = if (saveDir.isDirectory)
        saveDir.walkTopDown().filter { it.isFile }.toList() else emptyList()
    if (files.isEmpty()) return "Não há saves para exportar (entre no jogo primeiro para gerar saves)"
    return try {
        java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(out)).use { zos ->
            files.forEachIndexed { i, f ->
                val rel = f.relativeTo(saveDir).invariantSeparatorsPath
                zos.putNextEntry(java.util.zip.ZipEntry("save/$rel"))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                onProgress((i + 1) * 100 / files.size)
            }
        }
        null
    } catch (e: Exception) { "Falha na exportação: ${e.message ?: e.javaClass.simpleName}" }
}

/**
 * 从导出 zip 恢复存档（校验 save/ 前缀 → 清空目录 → 解包，带 Zip Slip 防护）。
 * @param openStream 每次调用打开一个新的输入流（校验/解包各读一遍）。
 */
private fun edenRestoreSaveDirFromZip(saveDir: java.io.File,
                                      openStream: () -> java.io.InputStream,
                                      onProgress: (Int) -> Unit): String? {
    fun norm(name: String) = name.trim().removePrefix("./").removePrefix("/")
    // 第一遍：校验是本功能导出的备份
    val total = try {
        var count = 0
        java.util.zip.ZipInputStream(java.io.BufferedInputStream(openStream())).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory && norm(e.name).startsWith("save/")) count++
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        count
    } catch (e: Exception) { return "Falha ao ler o backup: ${e.message ?: e.javaClass.simpleName}" }
    if (total == 0) return "Não é um backup válido de saves do Switch (o zip deve conter o diretório save/)"
    // 覆盖式恢复
    saveDir.deleteRecursively()
    saveDir.mkdirs()
    // 第二遍：解包
    val rootCanon = saveDir.canonicalFile.path
    try {
        var done = 0
        java.util.zip.ZipInputStream(java.io.BufferedInputStream(openStream())).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    val rel = norm(e.name).removePrefix("save/")
                    if (rel.isNotBlank()) {
                        val target = java.io.File(saveDir, rel)
                        // Zip Slip 防护：目标必须落在存档目录内
                        if (target.canonicalFile.path.startsWith(rootCanon + java.io.File.separator)) {
                            target.parentFile?.mkdirs()
                            java.io.FileOutputStream(target).use { fos -> zis.copyTo(fos) }
                        }
                    }
                }
                zis.closeEntry()
                done++
                onProgress(done * 100 / (total * 2))
                e = zis.nextEntry
            }
        }
    } catch (e: Exception) { return "Falha ao descompactar: ${e.message ?: e.javaClass.simpleName}" }
    return null
}

// ===========================================================================
// ★★ v8：安装游戏附加内容（升级包 / DLC）★★
//   上游 InstallableActions.installContent 同构：SAF 选 .nsp/.xci →
//   先拷到 cacheDir 真实路径（与 installKeysFromUri 同款中转，native 只认
//   文件系统路径）→ NativeLibrary.installFileToNand → 删除临时文件。
//   结果码对照 ContentManager InstallResult（0=成功 1=覆盖 2=失败
//   3=拒绝安装基础包/游戏本体）。安装进 NAND 后，下次启动对应游戏自动
//   启用升级/DLC。前置：密钥已安装（解密需要）；无游戏在跑（isLoaded）。
// ===========================================================================
@Composable
fun EdenContentInstallSection(dark: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val engine = remember { com.nesstation.app.core.engine.EdenEngine.get() }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(-1) }
    var resultMsg by remember { mutableStateOf<String?>(null) }
    var keysPresent by remember { mutableStateOf<Boolean?>(null) }

    // ★ v17: 升级包/DLC 安装区提示改亮色（同 EdenKeysFirmwareSection）
    val dimColor = if (dark) Color(0xFF6FCF97)
        else if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent
        else Color(0xFF27AE60)

    if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) {
        Text("Núcleo Eden não carregado (precisa de arm64-v8a + Android 9+); instalação de conteúdo indisponível.",
            color = Color(0xFFB00020), fontSize = 11.sp, lineHeight = 15.sp)
        return
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try { engine.coreInitOnce() } catch (_: Throwable) {}
            keysPresent = try { org.yuzu.yuzu_emu.NativeLibrary.areKeysPresent() } catch (_: Throwable) { null }
        }
    }

    Text(
        "Escolha o arquivo de pacote de atualização (Update) ou DLC (.nsp / .xci) do jogo para instalar no armazenamento do console;" +
            "vale automaticamente na próxima inicialização do jogo correspondente; instalar o mesmo conteúdo de novo substitui. O jogo base deve ser" +
            "importado e executado pela biblioteca de jogos; aqui só se instala conteúdo adicional.",
        color = dimColor, fontSize = 10.sp, lineHeight = 14.sp)
    if (keysPresent == false) {
        Text("Nenhuma chave detectada — pacotes de atualização / DLC são conteúdo criptografado; instale o prod.keys em «Chaves e firmware» acima.",
            color = Color(0xFFB00020), fontSize = 10.sp, lineHeight = 14.sp)
    }
    if (engine.isLoaded) {
        Text("Há um jogo de Switch em execução — saia do jogo antes de instalar conteúdo.",
            color = Color(0xFFB00020), fontSize = 10.sp, lineHeight = 14.sp)
    }

    val installLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true; progress = 0
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val sb = StringBuilder()
                var success = 0; var overwrite = 0; var fail = 0; var baseGame = 0
                uris.forEach { u ->
                    val name = edenSafDisplayName(ctx, u) ?: "Arquivo selecionado"
                    val tmp = java.io.File(ctx.cacheDir,
                        "eden_install_${System.identityHashCode(u)}_${name}")
                    try {
                        // 空间预检：cacheDir 剩余空间（留 64MB 余量）
                        val size = edenSafSize(ctx, u)
                        if (size > 0 && size > ctx.cacheDir.usableSpace - (64L shl 20)) {
                            fail++
                            sb.append("Falha ").append(name)
                                .append(": espaço interno insuficiente (precisa de ${size / (1024L * 1024)} MB)\n")
                            return@forEach
                        }
                        // SAF → 真实路径中转（installKeysFromUri 同款）
                        ctx.contentResolver.openInputStream(u)?.use { ins ->
                            tmp.outputStream().use { ins.copyTo(it) }
                        } ?: throw java.io.IOException("Não foi possível ler o arquivo selecionado")
                        val code = org.yuzu.yuzu_emu.NativeLibrary
                            .installFileToNand(tmp.absolutePath) { max, p ->
                                if (max > 0) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        progress = (p * 100 / max).toInt().coerceIn(0, 100)
                                    }
                                }
                                false
                            }
                        when (code) {
                            0 -> { success++; sb.append("Sucesso ").append(name).append(": instalação concluída\n") }
                            1 -> { overwrite++; sb.append("Sucesso ").append(name).append(": instalação por cima\n") }
                            3 -> { baseGame++; sb.append("Falha ").append(name)
                                .append(": este é o jogo base (pacote base); aqui só se instalam pacotes de atualização/DLC\n") }
                            else -> { fail++; sb.append("Falha ").append(name)
                                .append(": falha na instalação (arquivo corrompido/não é pacote de atualização ou DLC/falta a chave)\n") }
                        }
                    } catch (t: Throwable) {
                        fail++
                        sb.append("Falha ").append(name).append("：")
                            .append(t.message ?: t.javaClass.simpleName).append("\n")
                    } finally {
                        try { tmp.delete() } catch (_: Throwable) {}
                    }
                }
                "Instalação concluída: $success com sucesso, $overwrite por cima, ${fail + baseGame} com falha.\n\n$sb".trim()
            }
            busy = false; progress = -1
            resultMsg = report
        }
    }
    TextButtonRow(
        label = "Escolher e instalar pacote de atualização / DLC",
        sub = "Seleção múltipla SAF de .nsp / .xci → copia para diretório temporário, instala na NAND → limpa automaticamente",
        enabled = !busy && keysPresent == true && !engine.isLoaded,
        dark = dark
    ) { installLauncher.launch(arrayOf("*/*")) }

    if (busy && progress >= 0) {
        Text("Instalando… $progress%", color = dimColor, fontSize = 10.sp)
    }

    resultMsg?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { resultMsg = null },
            title = { Text("Resultado da instalação") },
            text = { Text(msg) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { resultMsg = null }) { Text("OK") }
            }
        )
    }
}

/** SAF 文件显示名（OpenableColumns.DISPLAY_NAME）。 */
private fun edenSafDisplayName(ctx: android.content.Context, uri: android.net.Uri): String? = try {
    ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
    }
} catch (_: Exception) { null }

/** SAF 文件大小（字节；未知返回 -1）。 */
private fun edenSafSize(ctx: android.content.Context, uri: android.net.Uri): Long = try {
    ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getLong(idx) else -1L
    } ?: -1L
} catch (_: Exception) { -1L }

// ===========================================================================
// ★★ Switch（Eden）自定义 GPU 驱动管理 —— 上游 GpuDriverHelper 同构 ★★
//   · 安装：SAF 选 zip → 校验 meta.json（name/libraryName/minApi）
//     → 解包 <filesDir>/eden/gpu_driver/（adrenotools 即时加载）
//   · 切换：系统驱动（清空解包目录）/ 已导入 zip 重装
//   · 删除：移除归档（启用中的解包不受影响，禁用走系统驱动）
// ===========================================================================
@Composable
fun EdenDriverSection(
    padLayout: PadLayout,
    updateLayout: (PadLayout) -> Unit,
    dark: Boolean = false
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val engine = remember { com.nesstation.app.core.engine.EdenEngine.get() }
    var installed by remember { mutableStateOf<List<Pair<String, org.yuzu.yuzu_emu.utils.GpuDriverMetadata>>>(emptyList()) }
    var activeName by remember { mutableStateOf<String?>(null) }
    var driverSupported by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    var infoLine by remember { mutableStateOf("") }

    LaunchedEffect(installing, refreshKey) {
        if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try { engine.coreInitOnce() } catch (_: Throwable) {}
            try {
                installed = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getDrivers()
                activeName = org.yuzu.yuzu_emu.utils.GpuDriverHelper
                    .installedCustomDriverData.name
                driverSupported = try {
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.supportsCustomDriverLoading()
                } catch (_: Throwable) { false }
                // ★★ v7 (Turnip tem que funcionar de verdade): mostra qual driver
                //   o adrenotools CARREGOU de fato — o fallback para o sistema é
                //   silencioso no native, e sem isto um driver instalado que
                //   falhou ao carregar pareceria ativo.
                val activeLib = try { engine.activeCustomDriverName() } catch (_: Throwable) { null }
                val installedName = try {
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.installedCustomDriverData.name
                } catch (_: Throwable) { null }
                // null = lib nativa antiga sem a verificação (some na próxima
                // build); nesse caso não afirma nada sobre o driver ativo.
                val driverVerdict = when {
                    activeLib == null -> null
                    activeLib.isNotBlank() -> ctx.getString(R.string.v7_driver_loaded, activeLib)
                    installedName != null -> ctx.getString(R.string.v7_driver_fallback, installedName)
                    else -> ctx.getString(R.string.v7_driver_system)
                }
                infoLine = "Driver atual: ${engine.currentGpuDriver()}\n" +
                    engine.vulkanInfo() + "\nBackend da CPU: " + engine.cpuBackend() +
                    (if (driverVerdict != null) "\n" + driverVerdict else "")
            } catch (_: Throwable) {}
        }
    }

    SettingsSection("Switch · Gerenciamento de drivers (Vulkan)") {
        if (!com.nesstation.app.core.jni.EdenNative.ensureLoaded()) {
            Text("Núcleo Eden não carregado (precisa de arm64-v8a + Android 9+); gerenciamento de drivers indisponível.",
                color = Color(0xFFB00020), fontSize = 11.sp, lineHeight = 15.sp)
            return@SettingsSection
        }

        val dimColor = if (dark) Color(0xFF6FCF97)
            else if (com.nesstation.app.ui.neon.NeonUi.isNeon) com.nesstation.app.ui.neon.Neon.Accent
            else Color(0xFF27AE60)   // ★ v17: 亮色化（同上）

        if (infoLine.isNotBlank()) {
            Text(infoLine, color = dimColor, fontSize = 10.sp, lineHeight = 15.sp)
        }
        Text(
            "Drivers personalizados são carregados via adrenotools na inicialização do núcleo — depois de trocar, reinicie o jogo para valer." +
                "O zip do driver precisa ter meta.json (name/library/minApi) e o .so correspondente (zips Turnip sem meta.json são aceitos: o app gera os metadados a partir do .so)." +
                "\nSem um driver? Em Configurações → Buscar drivers Turnip, pesquise um compatível com seu aparelho no GitHub." +
                (if (!driverSupported) "\nO aparelho atual não suporta carregar drivers personalizados (não Adreno/sem KGSL)." else ""),
            color = dimColor, fontSize = 10.sp, lineHeight = 15.sp)

        // 系统驱动（默认）
        val systemSelected = activeName == null
        TextButtonRow(
            label = "Driver do sistema${if (systemSelected) " ✓" else ""}",
            sub = "Usar o driver Vulkan do próprio aparelho (padrão)",
            enabled = !installing,
            dark = dark
        ) {
            installing = true
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.installDefaultDriver(
                        ctx, ctx.applicationInfo.nativeLibraryDir
                    )
                }
                installing = false; refreshKey++
                Toast.makeText(ctx, "Voltou ao driver do sistema (vale ao reiniciar o jogo)", Toast.LENGTH_SHORT).show()
            }
        }

        // 已导入驱动 zip 列表（点击=重装启用）
        for ((path, meta) in installed) {
            val isSel = activeName == meta.name
            TextButtonRow(
                label = "${meta.name ?: "Desconhecido"}${if (isSel) " ✓" else ""}",
                sub = "v${meta.version ?: "?"} · ${meta.vendor ?: "?"} · API ${meta.minApi}+",
                enabled = !installing,
                dark = dark
            ) {
                installing = true
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(
                            ctx, ctx.applicationInfo.nativeLibraryDir, android.net.Uri.fromFile(java.io.File(path))
                        ) == org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.INSTALLED
                    }
                    installing = false; refreshKey++
                    Toast.makeText(
                        ctx,
                        if (ok) "Driver ativado (vale ao reiniciar o jogo)" else "Falha ao ativar (meta.json/arquivos de biblioteca incompletos)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            if (isSel) {
                Text("Ativo no momento (vale ao reiniciar o jogo)",
                    color = Color(0xFF27AE60), fontSize = 10.sp,
                    modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
            }
            TextButtonRow(
                label = "Excluir «${meta.name ?: path}»",
                sub = "Remove o arquivo zip do driver",
                enabled = !installing,
                dark = dark
            ) {
                installing = true
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        org.yuzu.yuzu_emu.utils.GpuDriverHelper.deleteDriver(path)
                    }
                    installing = false; refreshKey++
                    Toast.makeText(ctx, "Arquivo do driver excluído", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // 从 zip 导入
        val driverLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            installing = true
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(
                        ctx, ctx.applicationInfo.nativeLibraryDir, uri
                    )
                }
                installing = false; refreshKey++
                val msg = when (res) {
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.INSTALLED ->
                        "Driver instalado com sucesso: ${org.yuzu.yuzu_emu.utils.GpuDriverHelper.installedCustomDriverData.name ?: ""}"
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.INVALID_ZIP ->
                        "Falha na instalação (zip sem meta.json / arquivos de biblioteca incompletos)"
                    org.yuzu.yuzu_emu.utils.GpuDriverHelper.InstallResult.MIN_API ->
                        "Falha na instalação (o driver exige uma versão do Android maior que a do sistema atual)"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            }
        }
        TextButtonRow(
            label = "Importar driver a partir de zip",
            sub = "Drivers personalizados para Adreno (Turnip/Mesa etc.; zip com meta.json)",
            enabled = !installing,
            dark = dark
        ) { driverLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }
}

/**
 * ★ 改版 ROM / IPS 补丁帮助说明行（街机设置面板用）。
 * 与 DropdownRow 同款视觉密度的多行说明文字（弱化色 + 小字号）。
 */
@Composable
private fun InfoRow(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = androidx.compose.ui.graphics.Color(0xFF8FA2B8),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp)
    )
}
