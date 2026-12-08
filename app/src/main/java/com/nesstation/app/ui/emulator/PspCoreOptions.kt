package com.nesstation.app.ui.emulator

/**
 * ★★ PPSSPP（libretro 核心）完整核心选项目录 —— NesStation 集成 ★★
 *
 * 与 PPSSPP 官方 libretro/libretro.cpp 的 check_variables()（buildbot
 * nightly 同源）逐一核对：每个键的合法取值字符串必须与核心里
 * strcmp() 比较的字符串【逐字节一致】（大小写敏感！），否则核心
 * 静默忽略 —— 历史教训：
 *   · "jit" ≠ "JIT"（小写被忽略 → 核心退回解释器 → 严重卡顿）；
 *   · 纯数字 "1" 不在 texture_scaling_level 的枚举里（应为 "disabled"）；
 *   · "ppsspp_rendering_mode" / "ppsspp_audio_latency" 键根本不存在
 *     （渲染模式对应 skip_buffer_effects；音频延迟由前端 AudioTrack 控制）。
 *
 * 设置通道（与 RetroArch 同构）：
 *   设置面板 → PspSettingsStore.writeCoreOption（<filesDir>/psp_core_options.ini）
 *            → PspEngine.loadRom 前 applyCoreOptions() 整表灌入核心；
 *   会话中修改 → PspEngine.setCoreOption（持久化 + PspNative.setCoreOption
 *   直推，核心经 GET_VARIABLE_UPDATE 每帧感知，图形选项即时生效）。
 *
 * 分组（group）用于设置面板分节展示：
 *   GFX 画面 / TEX 纹理 / PERF 性能 / SYS 系统 / PAD 摇杆 / NET 联机
 */
object PspCoreOptions {

    /** 单个核心选项定义。 */
    data class Def(
        val key: String,                    // ppsspp_* 核心选项键
        val label: String,                  // 设置面板显示名
        val group: String,                  // 分组（GFX/TEX/PERF/SYS/PAD/NET）
        val default: String,                // 默认值（空串 = 不下发，用核心默认）
        val choices: List<Pair<String, String>>, // (值, 显示文案)
        val note: String = ""               // 可选说明（面板副标题）
    )

    // ---- 分组名 ----
    const val G_GFX = "GFX"
    const val G_TEX = "TEX"
    const val G_PERF = "PERF"
    const val G_SYS = "SYS"
    const val G_PAD = "PAD"
    const val G_NET = "NET"

    // ---- 常用布尔枚举 ----
    private val EN = listOf("enabled" to "Ligado", "disabled" to "Desligado")
    private val DE = listOf("disabled" to "Desligado", "enabled" to "Ligado")

    /** 完整目录（顺序 = 面板展示顺序）。 */
    val CATALOG: List<Def> = listOf(

        // ─────────────── 画面 ───────────────
        Def("ppsspp_internal_resolution", "Resolução de renderização", G_GFX, "480x272",
            listOf(
                "480x272" to "1x (480x272 · padrão oficial)", "960x544" to "2x (960x544)",
                "1440x816" to "3x (1440x816)", "1920x1088" to "4x (1920x1088)",
                "2400x1360" to "5x (2400x1360)", "2880x1632" to "6x (2880x1632)",
                "3360x1904" to "7x (3360x1904)", "3840x2176" to "8x (3840x2176)",
                "4320x2448" to "9x (4320x2448)", "4800x2720" to "10x (4800x2720)"
            ),
            "O padrão oficial do núcleo é 1x (480x272); maior = mais nítido, mas exige mais GPU — escolha conforme necessário"),
        Def("ppsspp_skip_buffer_effects", "Modo de renderização", G_GFX, "disabled",
            listOf(
                "disabled" to "Renderização com buffer (padrão · melhor compatibilidade)",
                "enabled" to "Pular efeitos de framebuffer (mais rápido · alguns jogos com problemas)"
            ),
            "É o Non-Buffered Rendering oficial; se busca velocidade, experimente — se a imagem falhar, volte"),
        Def("ppsspp_skip_gpu_readbacks", "Pular leitura de GPU", G_GFX, "disabled",
            DE, "Ativar pode acelerar; efeitos/imagem de alguns jogos podem falhar"),
        Def("ppsspp_frameskip", "Pular quadros", G_GFX, "0",
            (0..10).map { it.toString() to if (it == 0) "0 (sem pular quadros · padrão)" else "$it" }),
        Def("ppsspp_auto_frameskip", "Pular quadros automaticamente", G_GFX, "disabled", DE),
        Def("ppsspp_frame_duplication", "Duplicação de quadros", G_GFX, "enabled",
            DE, "Jogos de 30 fps completam 60 quadros; padrão oficial ligado (reduz tearing, com pequeno aumento de carga na GPU)"),
        Def("ppsspp_lower_resolution_for_effects", "Reduzir resolução dos efeitos", G_GFX, "disabled",
            listOf(
                "disabled" to "Desligado (padrão)", "Safe" to "Safe (conservador)",
                "Balanced" to "Balanced (equilibrado)", "Aggressive" to "Aggressive (agressivo · mais rápido)"
            ),
            "Efeitos de tela cheia como Bloom são calculados em baixa resolução (Bloom Hack oficial)"),
        Def("ppsspp_spline_quality", "Qualidade de curvas/superfícies", G_GFX, "Low",
            listOf("Low" to "Low (mais rápido · padrão)", "Medium" to "Medium", "High" to "High (mais suave)")),
        Def("ppsspp_cropto16x9", "Recortar imagem para 16:9", G_GFX, "disabled", DE),
        Def("ppsspp_gpu_hardware_transform", "Transformação de vértices por hardware", G_GFX, "enabled",
            DE, "Item crítico de desempenho; mantenha ligado salvo problema de compatibilidade"),
        Def("ppsspp_mulitsample_level", "Multiamostragem (MSAA)", G_GFX, "Disabled",
            listOf(
                "Disabled" to "Disabled (padrão · mais rápido)", "x2" to "x2",
                "x4" to "x4", "x8" to "x8"
            ),
            "★ O nome oficial da chave é mesmo mulitsample (typo oficial); antisserrilhamento, exige GPU"),
        Def("ppsspp_detect_vsync_swap_interval", "Detectar mudança de taxa de quadros", G_GFX, "disabled",
            DE, "Acompanha mudanças de taxa de atualização automaticamente; o núcleo oculta este item quando pular quadros/duplicação está ligado"),
        Def("ppsspp_backend", "Backend gráfico (avançado)", G_GFX, "auto",
            listOf(
                "auto" to "auto (segue o frontend · recomendado)",
                "opengl" to "opengl (único suportado por este frontend)"
            ),
            "Este frontend só implementou o caminho de renderização por hardware OpenGL ES; deixe em auto"),
        Def("ppsspp_software_rendering", "Renderização por software", G_GFX, "disabled",
            DE, "Para diagnóstico: ignora totalmente a GPU (muito lento, força 1x)"),

        // ─────────────── 纹理 ───────────────
        Def("ppsspp_texture_scaling_level", "Ampliação de texturas", G_TEX, "disabled",
            listOf(
                "disabled" to "Desligado (padrão · mais rápido)", "2x" to "2x", "3x" to "3x",
                "4x" to "4x", "5x" to "5x"
            ),
            "Algoritmos como xBRZ ampliam texturas e exigem muito CPU/GPU — se travar, mantenha desligado"),
        Def("ppsspp_texture_scaling_type", "Algoritmo de ampliação de texturas", G_TEX, "xbrz",
            listOf(
                "xbrz" to "xBRZ (padrão)", "hybrid" to "Hybrid",
                "bicubic" to "Bicubic", "hybrid_bicubic" to "Hybrid + Bicubic"
            )),
        Def("ppsspp_texture_deposterize", "Remover banding de texturas", G_TEX, "disabled", DE,
            "Só faz sentido com a ampliação de texturas ligada"),
        Def("ppsspp_texture_filtering", "Filtragem de texturas", G_TEX, "Auto",
            listOf(
                "Auto" to "Auto (automático · padrão)", "Nearest" to "Nearest (vizinho mais próximo · estilo pixel)",
                "Linear" to "Linear (linear)", "Auto max quality" to "Auto max quality (qualidade máxima)"
            )),
        Def("ppsspp_smart_2d_texture_filtering", "Filtragem 2D inteligente", G_TEX, "disabled", DE,
            "Texto da UI 2D mais nítido"),
        Def("ppsspp_texture_anisotropic_filtering", "Filtragem anisotrópica", G_TEX, "disabled",
            listOf(
                "disabled" to "Desligado (padrão)", "2x" to "2x", "4x" to "4x",
                "8x" to "8x", "16x" to "16x"
            )),
        Def("ppsspp_texture_shader", "Shader de textura (ampliação por hardware)", G_TEX, "disabled",
            listOf(
                "disabled" to "Desligado (padrão)", "2xBRZ" to "2xBRZ",
                "4xBRZ" to "4xBRZ", "MMPX" to "MMPX"
            ),
            "Amplia texturas na GPU (escolha entre esta e a ampliação por CPU acima)"),
        Def("ppsspp_texture_replacement", "Substituição de texturas em HD", G_TEX, "disabled", DE,
            "★ Só funciona com pacote de texturas HD: o núcleo só lê Android/data/…/files/PSP/TEXTURES/<ID do jogo>/ (TEXTURES em maiúsculas, ID do jogo sem hífen, ex.: NPJH50505; a árvore de pastas é criada automaticamente ao entrar em um jogo de PSP e fica visível no gerenciador de arquivos) — use o botão «Importar pacote de texturas HD» na seção PSP da página principal de configurações para colocar automaticamente"),

        // ─────────────── 性能 / CPU ───────────────
        Def("ppsspp_cpu_core", "Núcleo da CPU", G_PERF, "JIT",
            listOf(
                "JIT" to "JIT (padrão · mais rápido · recompilação dinâmica)",
                "IR JIT" to "IR JIT (camada intermediária · um pouco mais lento)",
                "Interpreter" to "Interpreter (interpretador · muito lento · só para diagnóstico)"
            ),
            "★ É preciso JIT para rodar em velocidade máxima; a mudança vale ao reiniciar o jogo"),
        Def("ppsspp_fast_memory", "Acesso rápido à memória", G_PERF, "enabled",
            DE, "Item-chave de aceleração do JIT; mantenha ligado"),
        Def("ppsspp_ignore_bad_memory_access", "Ignorar acessos inválidos à memória", G_PERF, "enabled", DE),
        Def("ppsspp_locked_cpu_speed", "Travar clock da CPU do PSP", G_PERF, "0",
            listOf(
                "0" to "Sem trava (padrão · segue o jogo)", "111" to "111 MHz (economia de energia)",
                "222" to "222 MHz (padrão do PSP)", "266" to "266MHz", "333" to "333 MHz (máximo)"
            )),
        Def("ppsspp_io_timing_method", "Simulação de temporização de I/O", G_PERF, "Fast",
            listOf(
                "Fast" to "Fast (mais rápido · padrão)", "Host" to "Host (segue o host)",
                "Simulate UMD delays" to "Simular atrasos de UMD",
                "Simulate UMD slow reading speed" to "Simular leitura lenta de UMD"
            )),
        Def("ppsspp_inflight_frames", "Profundidade do buffer de quadros da GPU", G_PERF, "No buffer",
            listOf(
                "No buffer" to "Sem buffer (padrão oficial · menor latência)", "Up to 1" to "No máximo 1 quadro (meio-termo)"
            ),
            "Para reduzir o atraso de entrada, experimente \"no máximo 1 quadro\"; se travar ou a imagem falhar, volte ao padrão oficial"),
        Def("ppsspp_cache_iso", "Guardar imagem do disco inteira na memória", G_PERF, "disabled",
            DE, "Acelera muito a leitura do disco, mas precisa de 1 GB+ de memória livre"),
        Def("ppsspp_force_lag_sync", "Forçar sincronização de atraso no multiplayer", G_PERF, "disabled", DE),

        // ─────────────── 系统 ───────────────
        Def("ppsspp_language", "Idioma do sistema dentro do jogo", G_SYS, "Chinese Simplified",
            listOf(
                "Chinese Simplified" to "Chinês simplificado (padrão)",
                "Chinese Traditional" to "Chinês tradicional",
                "Automatic" to "Automático (segue o frontend · atualmente em inglês)",
                "English" to "English", "Japanese" to "Japonês",
                "French" to "Français", "Spanish" to "Español",
                "German" to "Deutsch", "Italian" to "Italiano",
                "Dutch" to "Nederlands", "Portuguese" to "Português",
                "Russian" to "Русский", "Korean" to "한국어"
            ),
            "Texto de diálogos/menus do sistema dentro do jogo (requer os recursos de idioma do PPSSPP já instalados)"),
        Def("ppsspp_psp_model", "Modelo de PSP", G_SYS, "",
            listOf(
                "" to "Padrão do núcleo",
                "psp_1000" to "PSP-1000 (Fat · 32 MB de memória)",
                "psp_2000_3000" to "PSP-2000/3000 (Slim · 64 MB de memória)"
            ),
            "Alguns jogos precisam dos 64 MB de memória do Slim"),
        Def("ppsspp_memstick_inserted", "Status de inserção do Memory Stick", G_SYS, "enabled",
            EN, "Pouquíssimos jogos precisam do Memory Stick removido (mantenha o padrão)"),
        Def("ppsspp_button_preference", "Preferência de botão de confirmação", G_SYS, "Cross",
            listOf("Cross" to "✕ confirma (japonês · padrão)", "Circle" to "○ confirma (americano)"),
            "Afeta a posição de \"confirmar/cancelar\" dentro do jogo"),
        Def("ppsspp_cheats", "Cheats", G_SYS, "disabled", DE,
            "Depois de ligar, dá para usar cheats CFGLDR/.db (coloque em PSP/Cheats/)"),

        // ─────────────── 摇杆 ───────────────
        Def("ppsspp_analog_deadzone", "Zona morta do analógico", G_PAD, "0.15",
            listOf(
                "0.00" to "0 (sem zona morta)", "0.05" to "0.05", "0.10" to "0.10",
                "0.15" to "0.15 (padrão)", "0.20" to "0.20", "0.30" to "0.30", "0.40" to "0.40"
            ),
            "Se o analógico vagar sozinho, aumente"),
        Def("ppsspp_analog_sensitivity", "Sensibilidade do analógico", G_PAD, "1.00",
            listOf(
                "0.80" to "0.80x", "0.90" to "0.90x", "1.00" to "1.00x (padrão)",
                "1.10" to "1.10x", "1.20" to "1.20x", "1.30" to "1.30x"
            )),
        Def("ppsspp_analog_is_circular", "Limite circular do analógico", G_PAD, "disabled", DE,
            "Curso quadrado → curso circular, sensação de disco mais natural"),

        // ─────────────── 联机 (Ad-hoc / 基础设施) ───────────────
        Def("ppsspp_enable_wlan", "WLAN (multiplayer ad-hoc)", G_NET, "disabled", DE,
            "Depois de ligar, o multiplayer fica disponível dentro do jogo"),
        Def("ppsspp_wlan_channel", "Canal WLAN", G_NET, "0",
            listOf("0" to "Automático (padrão)", "1" to "1", "6" to "6", "11" to "11")),
        Def("ppsspp_enable_builtin_pro_ad_hoc_server", "Servidor ad-hoc PRO integrado", G_NET, "disabled", DE,
            "Este aparelho vira servidor ad-hoc (multiplayer em LAN com vários aparelhos)"),
        Def("ppsspp_enable_upnp", "Mapeamento de porta UPnP", G_NET, "disabled", DE),
        Def("ppsspp_upnp_use_original_port", "UPnP usa a porta original", G_NET, "disabled", DE),
        Def("ppsspp_forced_first_connect", "Forçar primeira conexão", G_NET, "disabled", DE,
            "Se o multiplayer travar em \"aguardando entrada\", tente ativar esta opção"),
        Def("ppsspp_port_offset", "Deslocamento de porta", G_NET, "0",
            (0..9).map { it.toString() to "$it" },
            "Ao abrir o multiplayer várias vezes no mesmo aparelho, desloque as portas"),
        Def("ppsspp_minimum_timeout", "Tempo mínimo de espera (s)", G_NET, "0",
            listOf("0" to "Padrão do núcleo", "1" to "1", "2" to "2", "5" to "5", "10" to "10"))
    )

    /** 按分组名取该组选项（保持目录顺序）。 */
    fun group(group: String): List<Def> = CATALOG.filter { it.group == group }

    /** 键 → Def 索引。 */
    private val byKey: Map<String, Def> = CATALOG.associateBy { it.key }

    fun def(key: String): Def? = byKey[key]

    /**
     * 会话启动时应下发的完整键值表：
     * 存储值优先，缺省用目录默认值；空串 = 不下发（留给核心默认）。
     */
    fun effectiveValues(stored: Map<String, String>): List<Pair<String, String>> =
        CATALOG.mapNotNull { def ->
            val v = stored[def.key] ?: def.default
            if (v.isEmpty()) null else def.key to v
        }
}
