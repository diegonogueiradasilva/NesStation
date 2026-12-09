package com.nesstation.app.ui.settings

/**
 * Registro dos núcleos do NesStation — inventário v6 (2026-12-08).
 *
 * Dois grupos:
 *  - UPDATABLE_CORES: núcleos libretro pré-compilados em
 *    app/src/main/jniLibs/<abi>/, carregados em runtime por dlopen() a partir
 *    de core/jni/xxx_loader.cpp. O Kotlin resolve o caminho em
 *    *Native.findCoreLibPath() e passa o caminho absoluto via setCoreLibPath().
 *    Esses aceitam override: um .so baixado (buildbot do libretro) salvo em
 *    filesDir/core-updates/ é usado no lugar do embutido.
 *  - STATIC_CORES: núcleos compilados junto com o app (fonte vendada em
 *    core/ ou .so pré-compilado sem ponto de dlopen). NÃO podem ser trocados
 *    por download — só com uma nova compilação do app.
 *
 * Versões "embutidas" levantadas do código-fonte em 2026-12-08 (ver relatório
 * da v6). Os .so do buildbot não trazem carimbo de versão no repo — a data de
 * referência é a importação original (commit 8ff0a97e, 20/11/2026).
 */
data class CoreUpdateEntry(
    /** id estável — usado como chave de metadados e nome do arquivo override. */
    val id: String,
    /** Nome de exibição do núcleo. */
    val displayName: String,
    /** Plataforma que o núcleo atende (NES, Arcade, DC...). */
    val platformLabel: String,
    /** Versão embutida no APK, conforme inventário v6. */
    val bundledVersion: String,
    /** Nome do .so embutido em jniLibs ("" quando o núcleo é estático). */
    val bundledFileName: String,
    /** Nome do zip no buildbot do libretro ("" quando não há fonte). */
    val buildbotZipName: String,
    /** true = aceita override por download; false = só com nova compilação. */
    val updatable: Boolean,
    /** Motivo, quando não atualizável por download. */
    val updateNote: String = ""
)

object CoreRegistry {

    /** Base dos nightlies Android arm64-v8a do buildbot do libretro. */
    const val BUILDBOT_BASE =
        "https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/"

    /** Núcleos com ponto de dlopen + setCoreLibPath — aceitam override. */
    val UPDATABLE_CORES: List<CoreUpdateEntry> = listOf(
        CoreUpdateEntry(
            id = "fbneo",
            displayName = "FBNeo",
            platformLabel = "Arcade",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libfbneo_libretro_android.so",
            buildbotZipName = "fbneo_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "flycast",
            displayName = "Flycast",
            platformLabel = "Dreamcast / NAOMI",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libflycast_libretro_android.so",
            buildbotZipName = "flycast_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "genesis_plus_gx",
            displayName = "Genesis Plus GX",
            platformLabel = "Mega Drive",
            bundledVersion = "1.7.6 (nightly, importado em 20/11/2026)",
            bundledFileName = "libgenesis_plus_gx_libretro_android.so",
            buildbotZipName = "genesis_plus_gx_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "geargrafx",
            displayName = "Geargrafx",
            platformLabel = "PC-Engine",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libgeargrafx_libretro_android.so",
            buildbotZipName = "geargrafx_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "dosbox_pure",
            displayName = "DOSBox-Pure",
            platformLabel = "DOS",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libdosbox_pure_libretro_android.so",
            buildbotZipName = "dosbox_pure_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "pcsx_rearmed",
            displayName = "PCSX-ReARMed",
            platformLabel = "PlayStation 1",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libpcsx_rearmed_libretro_android.so",
            buildbotZipName = "pcsx_rearmed_libretro_android.so.zip",
            updatable = true
        ),
        CoreUpdateEntry(
            id = "ppsspp",
            displayName = "PPSSPP",
            platformLabel = "PSP",
            bundledVersion = "nightly (importado em 20/11/2026)",
            bundledFileName = "libppsspp_libretro_android.so",
            buildbotZipName = "ppsspp_libretro_android.so.zip",
            updatable = true
        )
    )

    /** Núcleos estáticos — sem ponto de dlopen; só com nova compilação. */
    val STATIC_CORES: List<CoreUpdateEntry> = listOf(
        CoreUpdateEntry(
            id = "fceux",
            displayName = "FCEUX",
            platformLabel = "NES",
            bundledVersion = "2.2.3",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_nes"
        ),
        CoreUpdateEntry(
            id = "snes9x",
            displayName = "Snes9x",
            platformLabel = "Super Nintendo",
            bundledVersion = "1.63",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_snes"
        ),
        CoreUpdateEntry(
            id = "mgba",
            displayName = "mGBA",
            platformLabel = "GB / GBA",
            bundledVersion = "0.11.0",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_gba"
        ),
        CoreUpdateEntry(
            id = "melonds",
            displayName = "melonDS",
            platformLabel = "Nintendo DS",
            bundledVersion = "1.1",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_nds"
        ),
        CoreUpdateEntry(
            id = "cemu",
            displayName = "Cemu",
            platformLabel = "Wii U",
            bundledVersion = "2.0.0",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_cemu"
        ),
        CoreUpdateEntry(
            id = "eden",
            displayName = "Eden",
            platformLabel = "Nintendo Switch",
            bundledVersion = "snapshot 2026-10",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_eden"
        ),
        CoreUpdateEntry(
            id = "azahar",
            displayName = "Azahar",
            platformLabel = "Nintendo 3DS",
            bundledVersion = "APK AzaharPlus (sem versao registrada)",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_3ds"
        ),
        CoreUpdateEntry(
            id = "ishiiruka",
            displayName = "Ishiiruka",
            platformLabel = "GameCube / Wii",
            bundledVersion = "APK Ishiiruka (sem versao registrada)",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_ngc"
        ),
        CoreUpdateEntry(
            id = "armsx2",
            displayName = "ARMSX2",
            platformLabel = "PlayStation 2",
            bundledVersion = "master (sem versao registrada)",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_ps2"
        ),
        CoreUpdateEntry(
            id = "j2me",
            displayName = "J2ME-Loader",
            platformLabel = "Java (J2ME)",
            bundledVersion = "embutido (sem versao registrada)",
            bundledFileName = "",
            buildbotZipName = "",
            updatable = false,
            updateNote = "static_j2me"
        )
    )

    val ALL_CORES: List<CoreUpdateEntry> = UPDATABLE_CORES + STATIC_CORES

    fun byId(id: String): CoreUpdateEntry? = ALL_CORES.firstOrNull { it.id == id }

    /** URL do zip nightly do buildbot para um núcleo atualizável. */
    fun buildbotUrl(core: CoreUpdateEntry): String? =
        if (core.buildbotZipName.isEmpty()) null else BUILDBOT_BASE + core.buildbotZipName
}
