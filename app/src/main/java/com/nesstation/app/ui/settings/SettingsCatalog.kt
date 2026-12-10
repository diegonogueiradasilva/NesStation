package com.nesstation.app.ui.settings

import com.nesstation.app.R

/**
 * v8: catálogo único das seções do menu de configurações.
 *
 * FSD ([SettingsScreen]) e Neon
 * ([com.nesstation.app.ui.neon.NeonSettingsScreen]) usam as mesmas chaves,
 * os mesmos títulos e a mesma busca — as duas telas continuam existindo
 * (cada uma com seu visual), mas nenhuma opção fica só em uma delas e a
 * organização é a mesma nas duas.
 *
 * Ordem das seções (nomes simples, do mais usado ao mais técnico):
 * Biblioteca → Controles → Vídeo → Áudio → Jogos → Sistema → Temas →
 * Núcleos → Ajuda.
 */
object SettingsSections {
    const val LIBRARY = "library"
    const val CONTROLS = "controls"
    const val VIDEO = "video"
    const val AUDIO = "audio"
    const val GAMES = "games"
    const val SYSTEM = "system"
    const val THEMES = "themes"
    const val CORES = "cores"
    const val HELP = "help"

    val ORDERED = listOf(LIBRARY, CONTROLS, VIDEO, AUDIO, GAMES, SYSTEM, THEMES, CORES, HELP)

    /** Título da seção (string resource, traduzido nos 5 locales). */
    fun titleRes(key: String): Int = when (key) {
        LIBRARY -> R.string.v8_section_library
        CONTROLS -> R.string.v8_section_controls
        VIDEO -> R.string.ui_video
        AUDIO -> R.string.v8_section_audio
        GAMES -> R.string.v8_section_games
        SYSTEM -> R.string.v8_section_system
        THEMES -> R.string.v8_section_themes
        CORES -> R.string.ui_core_settings
        HELP -> R.string.v7_manual_section
        else -> R.string.ui_settings
    }
}

/**
 * v8: busca de configurações.
 *
 * True quando a consulta (já aparada) aparece em qualquer um dos textos,
 * sem diferenciar maiúsculas/minúsculas nem acentos ("video" acha "Vídeo",
 * "temas" acha "Tema"). Consulta vazia mostra tudo.
 */
fun settingsMatches(query: String, vararg texts: String?): Boolean {
    val q = normalizeForSearch(query)
    if (q.isEmpty()) return true
    return texts.any { it != null && normalizeForSearch(it).contains(q) }
}

/** Minúsculas + sem diacríticos (NFD remove acentos), para a busca. */
fun normalizeForSearch(s: String): String {
    val decomposed = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
    return decomposed.replace("\\p{Mn}+".toRegex(), "").lowercase()
}
