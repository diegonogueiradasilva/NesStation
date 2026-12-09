package com.nesstation.app.core.storage

import android.content.Context
import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform

/**
 * v7: modos de exibição do ícone de sistema na Biblioteca de jogos.
 *
 * - CONSOLE: imagem do videogame (drawable sys_<codigo>_console).
 * - CONTROLLER: imagem do controle (sys_<codigo>_controller). Os 6 sistemas
 *   portáteis/celular (GB, GBA, NDS, N3DS, PSP, JAVA) não têm imagem de
 *   controle — nesses casos a imagem do console é usada como alternativa.
 * - ABBREV: sigla (NES, SFC, PSX...), como antes, mas com o nome completo
 *   do sistema sempre visível abaixo e com a possibilidade de editar o
 *   nome do emulador por sistema.
 *
 * O modo pode ser configurado por sistema (long-press no ícone do sistema
 * na biblioteca) e há um padrão global em Configurações. O padrão global
 * também é o que o botão da Biblioteca alterna com um toque.
 *
 * Persistência: SharedPreferences "system_icons", no mesmo padrão do
 * [LocaleHelper] (leitura/escrita síncrona, sem DataStore).
 */
enum class SystemIconMode {
    CONSOLE, CONTROLLER, ABBREV;

    /** Próximo modo no ciclo do botão da Biblioteca: console → controle → sigla. */
    fun next(): SystemIconMode = when (this) {
        CONSOLE -> CONTROLLER
        CONTROLLER -> ABBREV
        ABBREV -> CONSOLE
    }
}

object SystemIconPrefs {
    const val PREFS_NAME = "system_icons"
    private const val KEY_GLOBAL_MODE = "global_mode"
    private const val KEY_MODE_PREFIX = "mode_"
    private const val KEY_NAME_PREFIX = "name_"

    private fun modeKey(platform: GamePlatform) = KEY_MODE_PREFIX + platform.name.lowercase()
    private fun nameKey(platform: GamePlatform) = KEY_NAME_PREFIX + platform.name.lowercase()

    /**
     * Nome completo do sistema — sempre exibido por extenso na biblioteca,
     * nunca cortado com "..." (ex.: "Game Boy", "Mega Drive", "PC Engine",
     * "Dreamcast", "GameCube/Wii").
     */
    fun fullName(platform: GamePlatform): String = when (platform) {
        GamePlatform.NES -> "Nintendo NES"
        GamePlatform.SFC -> "Super Nintendo"
        GamePlatform.GB -> "Game Boy"
        GamePlatform.GBA -> "Game Boy Advance"
        GamePlatform.DOS -> "DOS / PC"
        GamePlatform.ARCADE -> "Arcade"
        GamePlatform.MD -> "Mega Drive"
        GamePlatform.PCE -> "PC Engine"
        GamePlatform.NDS -> "Nintendo DS"
        GamePlatform.PSX -> "PlayStation"
        GamePlatform.PS2 -> "PlayStation 2"
        GamePlatform.JAVA -> "Java / J2ME"
        GamePlatform.DC -> "Dreamcast"
        GamePlatform.N3DS -> "Nintendo 3DS"
        GamePlatform.NGCWII -> "GameCube/Wii"
        GamePlatform.WIIU -> "Wii U"
        GamePlatform.PSP -> "PSP"
        GamePlatform.NSWITCH -> "Nintendo Switch"
    }

    /**
     * Sistemas sem imagem de controle separada (portáteis e celular):
     * GB, GBA, NDS, N3DS, PSP e JAVA. Neles o modo CONTROLLER mostra a
     * imagem do console.
     */
    fun hasControllerImage(platform: GamePlatform): Boolean = when (platform) {
        GamePlatform.GB, GamePlatform.GBA, GamePlatform.NDS,
        GamePlatform.N3DS, GamePlatform.PSP, GamePlatform.JAVA -> false
        else -> true
    }

    /** Drawable da imagem do videogame (sys_<codigo>_console). */
    fun consoleResId(platform: GamePlatform): Int = when (platform) {
        GamePlatform.NES -> R.drawable.sys_nes_console
        GamePlatform.SFC -> R.drawable.sys_sfc_console
        GamePlatform.GB -> R.drawable.sys_gb_console
        GamePlatform.GBA -> R.drawable.sys_gba_console
        GamePlatform.DOS -> R.drawable.sys_dos_console
        GamePlatform.ARCADE -> R.drawable.sys_arcade_console
        GamePlatform.MD -> R.drawable.sys_md_console
        GamePlatform.PCE -> R.drawable.sys_pce_console
        GamePlatform.NDS -> R.drawable.sys_nds_console
        GamePlatform.PSX -> R.drawable.sys_psx_console
        GamePlatform.PS2 -> R.drawable.sys_ps2_console
        GamePlatform.JAVA -> R.drawable.sys_java_console
        GamePlatform.DC -> R.drawable.sys_dc_console
        GamePlatform.N3DS -> R.drawable.sys_n3ds_console
        GamePlatform.NGCWII -> R.drawable.sys_ngcwii_console
        GamePlatform.WIIU -> R.drawable.sys_wiiu_console
        GamePlatform.PSP -> R.drawable.sys_psp_console
        GamePlatform.NSWITCH -> R.drawable.sys_nswitch_console
    }

    /**
     * Drawable da imagem do controle (sys_<codigo>_controller).
     * Nos 6 sistemas sem controle, devolve a imagem do console.
     */
    fun controllerResId(platform: GamePlatform): Int {
        if (!hasControllerImage(platform)) return consoleResId(platform)
        return when (platform) {
            GamePlatform.NES -> R.drawable.sys_nes_controller
            GamePlatform.SFC -> R.drawable.sys_sfc_controller
            GamePlatform.DOS -> R.drawable.sys_dos_controller
            GamePlatform.ARCADE -> R.drawable.sys_arcade_controller
            GamePlatform.MD -> R.drawable.sys_md_controller
            GamePlatform.PCE -> R.drawable.sys_pce_controller
            GamePlatform.PSX -> R.drawable.sys_psx_controller
            GamePlatform.PS2 -> R.drawable.sys_ps2_controller
            GamePlatform.DC -> R.drawable.sys_dc_controller
            GamePlatform.NGCWII -> R.drawable.sys_ngcwii_controller
            GamePlatform.WIIU -> R.drawable.sys_wiiu_controller
            GamePlatform.NSWITCH -> R.drawable.sys_nswitch_controller
            else -> consoleResId(platform)
        }
    }

    /** Imagem a exibir para o modo (ABBREV não usa imagem; devolve o console). */
    fun imageResId(platform: GamePlatform, mode: SystemIconMode): Int = when (mode) {
        SystemIconMode.CONSOLE -> consoleResId(platform)
        SystemIconMode.CONTROLLER -> controllerResId(platform)
        SystemIconMode.ABBREV -> consoleResId(platform)
    }

    private fun parseMode(raw: String?): SystemIconMode? {
        if (raw.isNullOrBlank()) return null
        return try {
            SystemIconMode.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Padrão global (Configurações + botão da Biblioteca). Padrão: CONSOLE. */
    fun getGlobalMode(context: Context): SystemIconMode =
        parseMode(prefs(context).getString(KEY_GLOBAL_MODE, null)) ?: SystemIconMode.CONSOLE

    fun setGlobalMode(context: Context, mode: SystemIconMode) {
        prefs(context).edit().putString(KEY_GLOBAL_MODE, mode.name).apply()
    }

    /** Modo próprio do sistema, ou null quando segue o padrão global. */
    fun getModeOverride(context: Context, platform: GamePlatform): SystemIconMode? =
        parseMode(prefs(context).getString(modeKey(platform), null))

    /** Modo efetivo do sistema: o próprio, ou o padrão global quando não há. */
    fun getModeFor(context: Context, platform: GamePlatform): SystemIconMode =
        getModeOverride(context, platform) ?: getGlobalMode(context)

    fun setModeFor(context: Context, platform: GamePlatform, mode: SystemIconMode) {
        prefs(context).edit().putString(modeKey(platform), mode.name).apply()
    }

    /** Remove o modo próprio do sistema (volta a seguir o padrão global). */
    fun clearModeFor(context: Context, platform: GamePlatform) {
        prefs(context).edit().remove(modeKey(platform)).apply()
    }

    /** Remove os modos próprios de todos os sistemas (o botão da Biblioteca usa). */
    fun clearAllOverrides(context: Context) {
        val editor = prefs(context).edit()
        GamePlatform.values().forEach { editor.remove(modeKey(it)) }
        editor.apply()
    }

    /** Nome personalizado do emulador (modo sigla), ou null quando usa o padrão. */
    fun getCustomName(context: Context, platform: GamePlatform): String? =
        prefs(context).getString(nameKey(platform), null)?.takeIf { it.isNotBlank() }

    /** Salva o nome personalizado; null/vazio remove e volta ao nome completo. */
    fun setCustomName(context: Context, platform: GamePlatform, name: String?) {
        val editor = prefs(context).edit()
        if (name.isNullOrBlank()) editor.remove(nameKey(platform))
        else editor.putString(nameKey(platform), name.trim())
        editor.apply()
    }

    /** Nome a exibir: personalizado, ou o nome completo do sistema. */
    fun displayName(context: Context, platform: GamePlatform): String =
        getCustomName(context, platform) ?: fullName(platform)
}
