package com.nesstation.app.ui.settings

import android.content.Context
import android.view.KeyEvent
import com.nesstation.app.R

/**
 * Persistent store for custom key mappings.
 *
 * Keys are action IDs (e.g. "nes_a", "snes_l") and values are Android
 * [KeyEvent.keyCode] integers. The mappings are stored in a dedicated
 * SharedPreferences file (`keymap_v1`) so they survive app restarts.
 *
 * The [EmulatorScreen] reads these mappings to route physical gamepad /
 * D-pad key events to the correct controller bits for each platform.
 *
 * Labels: keyCodeToLabel resolves through string resources (values-*),
 * so the mapping screen follows the app language (pt-BR / en / es).
 *
 * ★ v7 — Alcance (scope) do mapeamento:
 *   · CORE (núcleo): vale para todos os jogos da plataforma. É onde vivem
 *     TODOS os mapeamentos salvos até a v6 — o arquivo `keymap_v1` não
 *     mudou, então nada do que já existia quebra (o comportamento de
 *     hoje já era global por plataforma; a migração honesta é tratá-los
 *     como núcleo, não como jogo).
 *   · GAME (jogo): vale só para um jogo; guardado em `keymap_game_v1`
 *     com a chave "<gameId>|<actionId>".
 *   Prioridade na leitura: jogo vence núcleo; núcleo vence padrão.
 *   As funções sem `scope` (get/put/remove/getActionsForKey) continuam
 *   operando só a camada do núcleo, para não mudar nenhum chamador antigo.
 */
enum class KeymapScope { GAME, CORE }

object KeyMapStore {
    private const val PREFS_NAME = "keymap_v1"
    private const val GAME_PREFS_NAME = "keymap_game_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun gamePrefs(ctx: Context) =
        ctx.getSharedPreferences(GAME_PREFS_NAME, Context.MODE_PRIVATE)

    private fun gameKey(gameId: String, actionId: String) = gameId + "|" + actionId

    /** Get the custom keyCode for [actionId], or null if none is set. */
    fun get(ctx: Context, actionId: String): Int? {
        val v = prefs(ctx).getInt(actionId, -1)
        return if (v < 0) null else v
    }

    /** Set the custom [keyCode] for [actionId]. */
    fun put(ctx: Context, actionId: String, keyCode: Int) {
        prefs(ctx).edit().putInt(actionId, keyCode).apply()
    }

    /** Remove the custom mapping for [actionId], reverting to the default. */
    fun remove(ctx: Context, actionId: String) {
        prefs(ctx).edit().remove(actionId).apply()
    }

    // --- ★ v7: camada com alcance (jogo > núcleo > padrão) ---

    /**
     * Leitura com prioridade: vínculo do jogo (se [gameId] dado) vence o
     * do núcleo; sem nenhum, null (= padrão).
     */
    fun getScoped(ctx: Context, actionId: String, gameId: String?): Int? {
        if (gameId != null) {
            val gv = gamePrefs(ctx).getInt(gameKey(gameId, actionId), -1)
            if (gv >= 0) return gv
        }
        return get(ctx, actionId)
    }

    /** Grava o vínculo na camada indicada por [scope]. */
    fun putScoped(ctx: Context, actionId: String, keyCode: Int, scope: KeymapScope, gameId: String?) {
        if (scope == KeymapScope.GAME && gameId != null) {
            gamePrefs(ctx).edit().putInt(gameKey(gameId, actionId), keyCode).apply()
        } else {
            put(ctx, actionId, keyCode)
        }
    }

    /** Remove o vínculo da camada indicada por [scope]. */
    fun removeScoped(ctx: Context, actionId: String, scope: KeymapScope, gameId: String?) {
        if (scope == KeymapScope.GAME && gameId != null) {
            gamePrefs(ctx).edit().remove(gameKey(gameId, actionId)).apply()
        } else {
            remove(ctx, actionId)
        }
    }

    /**
     * De qual camada vem o vínculo efetivo de [actionId] neste jogo:
     * GAME, CORE ou null (sem vínculo personalizado).
     */
    fun scopeOf(ctx: Context, actionId: String, gameId: String?): KeymapScope? {
        if (gameId != null && gamePrefs(ctx).contains(gameKey(gameId, actionId))) {
            return KeymapScope.GAME
        }
        return if (prefs(ctx).contains(actionId)) KeymapScope.CORE else null
    }

    /**
     * Multi-função com alcance: todas as ações ligadas a [keyCode],
     * somando a camada do jogo (prioritária) com a do núcleo — um vínculo
     * do núcleo é IGNORADO quando a mesma ação tem vínculo do jogo
     * (a sombra do jogo vence; sem isto o botão antigo continuaria
     * disparando junto com o novo).
     */
    fun getActionsForKeyScoped(ctx: Context, keyCode: Int, gameId: String?): List<String> {
        if (gameId == null) return getActionsForKey(ctx, keyCode)
        val gameActions = HashMap<String, Int>()
        for ((k, v) in gamePrefs(ctx).all) {
            val sep = k.indexOf('|')
            if (sep < 0) continue
            if (k.substring(0, sep) != gameId) continue
            if (v is Int) gameActions[k.substring(sep + 1)] = v
        }
        val out = ArrayList<String>()
        for ((action, code) in gameActions) {
            if (code == keyCode) out.add(action)
        }
        for ((actionId, value) in prefs(ctx).all) {
            if (value is Int && value == keyCode && !gameActions.containsKey(actionId)) {
                out.add(actionId)
            }
        }
        return out.sorted()
    }

    /**
     * Multi-função (v6): todas as ações ligadas a [keyCode] — isto é,
     * todas as ações cujo vínculo personalizado é [keyCode]. Várias ações
     * podem apontar para o mesmo keyCode e o motor dispara todas elas
     * (ver o patch de `resolveKeyBits` em EmulatorScreen.kt).
     * Retorna os ids das ações (ex.: ["nes_a_p1", "nes_ta_p1"]).
     * Vínculos padrão (sem entrada no prefs) não aparecem aqui.
     */
    fun getActionsForKey(ctx: Context, keyCode: Int): List<String> {
        val out = mutableListOf<String>()
        for ((actionId, value) in prefs(ctx).all) {
            if (value is Int && value == keyCode) out.add(actionId)
        }
        return out.sorted()
    }

    /** Ids das ações que usam [keyCode] (alias de [getActionsForKey]). */
    fun isKeyCodeUsed(ctx: Context, keyCode: Int): List<String> =
        getActionsForKey(ctx, keyCode)

    // Bônus v6: marca ações mapeadas à mão pelo usuário, para que a troca
    // de preset não as sobrescreva. Um preset só muda ações do preset que
    // o usuário nunca mapeou manualmente. "Redefinir tudo" limpa as marcas.
    private const val MANUAL_PREFS_NAME = "keymap_manual_v1"

    private fun manualPrefs(ctx: Context) =
        ctx.getSharedPreferences(MANUAL_PREFS_NAME, Context.MODE_PRIVATE)

    /** Marca [actionId] como mapeada manualmente pelo usuário. */
    fun markManual(ctx: Context, actionId: String) {
        manualPrefs(ctx).edit().putBoolean(actionId, true).apply()
    }

    /** Desmarca o mapeamento manual de [actionId]. */
    fun unmarkManual(ctx: Context, actionId: String) {
        manualPrefs(ctx).edit().remove(actionId).apply()
    }

    /** true se [actionId] foi mapeada à mão pelo usuário. */
    fun isManual(ctx: Context, actionId: String): Boolean =
        manualPrefs(ctx).getBoolean(actionId, false)

    /** Marca manual com alcance (a chave do jogo leva o gameId). */
    fun markManualScoped(ctx: Context, actionId: String, scope: KeymapScope, gameId: String?) {
        if (scope == KeymapScope.GAME && gameId != null) {
            manualPrefs(ctx).edit().putBoolean(gameKey(gameId, actionId), true).apply()
        } else {
            markManual(ctx, actionId)
        }
    }

    /** Desmarca o mapeamento manual com alcance. */
    fun unmarkManualScoped(ctx: Context, actionId: String, scope: KeymapScope, gameId: String?) {
        if (scope == KeymapScope.GAME && gameId != null) {
            manualPrefs(ctx).edit().remove(gameKey(gameId, actionId)).apply()
        } else {
            unmarkManual(ctx, actionId)
        }
    }

    /** true se [actionId] foi mapeada à mão nesta camada. */
    fun isManualScoped(ctx: Context, actionId: String, scope: KeymapScope, gameId: String?): Boolean {
        if (scope == KeymapScope.GAME && gameId != null) {
            return manualPrefs(ctx).getBoolean(gameKey(gameId, actionId), false)
        }
        return isManual(ctx, actionId)
    }

    /** Human-readable label for an Android keyCode, in the app language. */
    fun keyCodeToLabel(ctx: Context, keyCode: Int): String {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> ctx.getString(R.string.key_label_up)
            KeyEvent.KEYCODE_DPAD_DOWN -> ctx.getString(R.string.key_label_down)
            KeyEvent.KEYCODE_DPAD_LEFT -> ctx.getString(R.string.key_label_left)
            KeyEvent.KEYCODE_DPAD_RIGHT -> ctx.getString(R.string.key_label_right)
            KeyEvent.KEYCODE_DPAD_CENTER -> ctx.getString(R.string.key_label_confirm)
            KeyEvent.KEYCODE_BUTTON_A -> ctx.getString(R.string.key_label_pad_a)
            KeyEvent.KEYCODE_BUTTON_B -> ctx.getString(R.string.key_label_pad_b)
            KeyEvent.KEYCODE_BUTTON_X -> ctx.getString(R.string.key_label_pad_x)
            KeyEvent.KEYCODE_BUTTON_Y -> ctx.getString(R.string.key_label_pad_y)
            KeyEvent.KEYCODE_BUTTON_L1 -> ctx.getString(R.string.key_label_l1)
            KeyEvent.KEYCODE_BUTTON_R1 -> ctx.getString(R.string.key_label_r1)
            KeyEvent.KEYCODE_BUTTON_L2 -> ctx.getString(R.string.key_label_l2)
            KeyEvent.KEYCODE_BUTTON_R2 -> ctx.getString(R.string.key_label_r2)
            KeyEvent.KEYCODE_BUTTON_START -> ctx.getString(R.string.key_label_start)
            KeyEvent.KEYCODE_BUTTON_SELECT -> ctx.getString(R.string.key_label_select)
            KeyEvent.KEYCODE_BUTTON_MODE -> ctx.getString(R.string.key_label_mode)
            KeyEvent.KEYCODE_BUTTON_THUMBL -> ctx.getString(R.string.key_label_lstick)
            KeyEvent.KEYCODE_BUTTON_THUMBR -> ctx.getString(R.string.key_label_rstick)
            KeyEvent.KEYCODE_ENTER -> "Enter"
            KeyEvent.KEYCODE_SPACE -> "Space"
            KeyEvent.KEYCODE_SHIFT_LEFT -> ctx.getString(R.string.key_label_left_shift)
            KeyEvent.KEYCODE_SHIFT_RIGHT -> ctx.getString(R.string.key_label_right_shift)
            KeyEvent.KEYCODE_CTRL_LEFT -> ctx.getString(R.string.key_label_left_ctrl)
            KeyEvent.KEYCODE_CTRL_RIGHT -> ctx.getString(R.string.key_label_right_ctrl)
            KeyEvent.KEYCODE_ALT_LEFT -> ctx.getString(R.string.key_label_left_alt)
            KeyEvent.KEYCODE_ALT_RIGHT -> ctx.getString(R.string.key_label_right_alt)
            KeyEvent.KEYCODE_TAB -> "Tab"
            KeyEvent.KEYCODE_ESCAPE -> "Esc"
            KeyEvent.KEYCODE_BACK -> ctx.getString(R.string.ui_back)
            KeyEvent.KEYCODE_MENU -> ctx.getString(R.string.key_name_menu)
            KeyEvent.KEYCODE_SEARCH -> ctx.getString(R.string.ui_search)
            else -> {
                // Fallback: use Android's symbolic name or "Key N"
                val name = KeyEvent.keyCodeToString(keyCode)
                if (name.startsWith("KEYCODE_")) name.removePrefix("KEYCODE_") else "Key $keyCode"
            }
        }
    }
}
