package com.nesstation.app.core.storage

import android.content.Context

/**
 * v8 — escolha de núcleo por jogo (núcleo principal vs núcleo alternativo).
 *
 * Cada jogo pode usar o núcleo principal (padrão, o de sempre) ou o núcleo
 * alternativo daquele sistema (ver [com.nesstation.app.core.engine.CoreRegistry]).
 * A escolha é salva por jogo e vale nas próximas aberturas; sem escolha
 * salva, o app pergunta na primeira abertura do jogo (V8CorePickerDialog).
 *
 * Valores: [PRIMARY] ("primary") ou o id do núcleo alternativo (ex.: "nestopia").
 */
object CoreChoiceStore {

    const val PRIMARY = "primary"

    private const val PREFS = "core_choice_v1"

    private fun key(gameId: String) = "core_choice_$gameId"

    fun getChoice(context: Context, gameId: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(gameId), null)

    fun setChoice(context: Context, gameId: String, coreId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(key(gameId), coreId).apply()
    }

    fun clearChoice(context: Context, gameId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(key(gameId)).apply()
    }
}
