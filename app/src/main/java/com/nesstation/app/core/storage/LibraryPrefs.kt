package com.nesstation.app.core.storage

import android.content.Context
import com.nesstation.app.core.model.GamePlatform

/**
 * v7: filtro da biblioteca (todos/favoritos/recentes/ocultos), vista de
 * pastas por sistema e imagem de fundo do menu de jogos.
 *
 * Persistência: SharedPreferences próprio ("library_prefs"), no mesmo
 * padrão do [SystemIconPrefs] (leitura/escrita síncrona, sem DataStore).
 * São preferências compartilhadas e independentes do tema: valem no tema
 * atual e em temas novos (não ficam guardadas junto às configurações de
 * aparência/AMOLED), então trocar de tema não apaga nem altera o fundo.
 */
enum class LibraryFilter {
    ALL, FAVORITES, RECENT, HIDDEN
}

enum class LibraryBgMode {
    /** Padrão: console em cima + controle embaixo (só console nos 6 portáteis). */
    DEFAULT,
    /** Só a imagem do videogame. */
    CONSOLE,
    /** Só a imagem do controle (nos 6 portáteis mostra o console). */
    CONTROLLER,
    /** Sem imagem de fundo neste sistema. */
    NONE
}

object LibraryPrefs {
    const val PREFS_NAME = "library_prefs"
    private const val KEY_FILTER = "filter"
    private const val KEY_FOLDERS_VIEW = "folders_view"
    private const val KEY_BG_VISIBLE = "bg_visible"
    private const val KEY_BG_MODE_PREFIX = "bg_mode_"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun bgModeKey(platform: GamePlatform) =
        KEY_BG_MODE_PREFIX + platform.name.lowercase()

    private fun parseFilter(raw: String?): LibraryFilter? {
        if (raw.isNullOrBlank()) return null
        return try {
            LibraryFilter.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun parseBgMode(raw: String?): LibraryBgMode? {
        if (raw.isNullOrBlank()) return null
        return try {
            LibraryBgMode.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Filtro atual da biblioteca. Padrão: ALL. */
    fun getFilter(context: Context): LibraryFilter =
        parseFilter(prefs(context).getString(KEY_FILTER, null)) ?: LibraryFilter.ALL

    fun setFilter(context: Context, filter: LibraryFilter) {
        prefs(context).edit().putString(KEY_FILTER, filter.name).apply()
    }

    /** Vista de pastas por sistema (em vez do fluxo de capas). Padrão: false. */
    fun getFoldersView(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FOLDERS_VIEW, false)

    fun setFoldersView(context: Context, foldersView: Boolean) {
        prefs(context).edit().putBoolean(KEY_FOLDERS_VIEW, foldersView).apply()
    }

    /** Mostrar a imagem de fundo do menu de jogos (chave geral). Padrão: true. */
    fun getBgVisible(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_VISIBLE, true)

    fun setBgVisible(context: Context, visible: Boolean) {
        prefs(context).edit().putBoolean(KEY_BG_VISIBLE, visible).apply()
    }

    /** Modo de fundo próprio do sistema, ou null quando segue o padrão. */
    fun getBgModeOverride(context: Context, platform: GamePlatform): LibraryBgMode? =
        parseBgMode(prefs(context).getString(bgModeKey(platform), null))

    /** Modo de fundo efetivo do sistema: o próprio, ou DEFAULT. */
    fun getBgModeFor(context: Context, platform: GamePlatform): LibraryBgMode =
        getBgModeOverride(context, platform) ?: LibraryBgMode.DEFAULT

    /**
     * Salva o modo de fundo próprio do sistema. DEFAULT remove o modo
     * próprio (volta a seguir o padrão global).
     */
    fun setBgModeFor(context: Context, platform: GamePlatform, mode: LibraryBgMode) {
        val editor = prefs(context).edit()
        if (mode == LibraryBgMode.DEFAULT) editor.remove(bgModeKey(platform))
        else editor.putString(bgModeKey(platform), mode.name)
        editor.apply()
    }

    /** Remove os modos de fundo próprios de todos os sistemas. */
    fun clearAllBgModes(context: Context) {
        val editor = prefs(context).edit()
        GamePlatform.values().forEach { editor.remove(bgModeKey(it)) }
        editor.apply()
    }
}
