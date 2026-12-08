package com.nesstation.app.core.storage

import android.content.Context
import android.content.res.Configuration
import com.nesstation.app.R
import java.util.Locale

/**
 * Idioma do aplicativo — detecção automática + troca manual (pt-BR).
 *
 * Regras:
 * - Sem escolha salva ("auto"): usa o idioma do celular — pt → português
 *   (pt-BR), es → espanhol, qualquer outro → inglês (fallback).
 * - A escolha manual (Português / English / Español) é salva em
 *   SharedPreferences ("app_language") e prevalece sobre a detecção
 *   automática em todas as próximas aberturas.
 * - Aplicado em [NesApp.attachBaseContext] e [MainActivity.attachBaseContext]
 *   via [wrapContext], então vale para as telas Compose e para as telas
 *   J2ME (activities separadas) — todas herdam o contexto da Application.
 *
 * Limitação conhecida: os textos fixos em código Kotlin (literais chineses
 * nas telas Compose) só passam a respeitar o idioma quando migrados para
 * recursos de string; os recursos de string (values-pt-rBR, values-en,
 * values-es) já respeitam.
 */
object LocaleHelper {
    const val PREFS_NAME = "app_language"
    const val KEY_LANGUAGE = "language"

    const val LANG_AUTO = "auto"
    const val LANG_PT_BR = "pt-rBR"
    const val LANG_EN = "en"
    const val LANG_ES = "es"

    /** Código salvo ("auto" | "pt-rBR" | "en" | "es"); "auto" quando nada salvo. */
    fun getSavedLanguage(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, LANG_AUTO) ?: LANG_AUTO

    fun saveLanguage(context: Context, code: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, code).apply()
    }

    /** Locale efetivo: escolha salva vence; "auto" segue o celular. */
    fun resolveLocale(context: Context): Locale {
        return when (getSavedLanguage(context)) {
            LANG_PT_BR -> Locale("pt", "BR")
            LANG_EN -> Locale.ENGLISH
            LANG_ES -> Locale("es")
            else -> systemLocale()
        }
    }

    private fun systemLocale(): Locale {
        return when (Locale.getDefault().language) {
            "pt" -> Locale("pt", "BR")
            "es" -> Locale("es")
            else -> Locale.ENGLISH
        }
    }

    /** Devolve um contexto com a configuração de locale resolvida. */
    fun wrapContext(context: Context): Context {
        val locale = resolveLocale(context)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    /** Rótulo da escolha atual para exibição em Configurações. */
    fun languageDisplayName(context: Context): String {
        return when (getSavedLanguage(context)) {
            LANG_PT_BR -> context.getString(R.string.language_portuguese)
            LANG_EN -> context.getString(R.string.language_english)
            LANG_ES -> context.getString(R.string.language_spanish)
            else -> context.getString(R.string.language_auto)
        }
    }
}
