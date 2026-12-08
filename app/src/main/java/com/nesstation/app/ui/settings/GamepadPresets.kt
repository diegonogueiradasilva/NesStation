package com.nesstation.app.ui.settings

import android.content.Context
import android.view.KeyEvent

/**
 * Predefinições de mapeamento de controle por gênero de jogo — no mesmo
 * estilo do J2ME-Loader modificado (GamepadPresets: Corrida/Luta/
 * Plataforma/Padrão). Aplicam-se por núcleo e por jogador (1P–4P) sobre a
 * tabela de ações da tela de mapeamento ([KeyAction]) e são salvas no
 * [KeyMapStore], valendo imediatamente no jogo.
 *
 * - Padrão: remove todos os vínculos personalizados do núcleo (volta ao
 *   mapeamento de fábrica).
 * - Corrida: acelerar no R2, frear no L2 (gatilhos); demais botões de ação
 *   sobem para os botões frontais.
 * - Luta: golpes nos botões de ombro (R1/L1/R2/L2) para combos.
 * - Plataforma: pulo no botão principal (A e B trocados).
 *
 * Ações sem papel no preset (direções, sticks, Start/Select) não são
 * tocadas. Núcleos sem os botões do preset (ex.: NES não tem X/Y) só
 * aplicam o que existe na tabela daquele núcleo.
 */
enum class GamepadPreset { DEFAULT, RACING, FIGHTING, PLATFORM }

object GamepadPresets {
    /** Papel da ação: sufixo do id sem o prefixo do núcleo nem "_pN". */
    fun roleOf(actionId: String): String {
        val noPlayer = actionId.replace(Regex("_p[0-9]+$"), "")
        return noPlayer.substringAfter("_")
    }

    /** KeyCode do preset para o papel, ou null = manter o vínculo atual. */
    fun keyCodeFor(preset: GamepadPreset, role: String): Int? {
        return when (preset) {
            GamepadPreset.DEFAULT -> null // tratado em apply() (remove tudo)
            GamepadPreset.RACING -> when (role) {
                "a" -> KeyEvent.KEYCODE_BUTTON_R2
                "b" -> KeyEvent.KEYCODE_BUTTON_L2
                "x" -> KeyEvent.KEYCODE_BUTTON_A
                "y" -> KeyEvent.KEYCODE_BUTTON_B
                "ta" -> KeyEvent.KEYCODE_BUTTON_A
                "tb" -> KeyEvent.KEYCODE_BUTTON_B
                else -> null
            }
            GamepadPreset.FIGHTING -> when (role) {
                "a" -> KeyEvent.KEYCODE_BUTTON_R1
                "b" -> KeyEvent.KEYCODE_BUTTON_L1
                "x" -> KeyEvent.KEYCODE_BUTTON_R2
                "y" -> KeyEvent.KEYCODE_BUTTON_L2
                else -> null
            }
            GamepadPreset.PLATFORM -> when (role) {
                "a" -> KeyEvent.KEYCODE_BUTTON_B
                "b" -> KeyEvent.KEYCODE_BUTTON_A
                "ta" -> KeyEvent.KEYCODE_BUTTON_X
                "tb" -> KeyEvent.KEYCODE_BUTTON_Y
                else -> null
            }
        }
    }

    /** Aplica o preset às ações do núcleo/jogador atual e salva. */
    fun apply(context: Context, actions: List<KeyAction>, preset: GamepadPreset) {
        if (preset == GamepadPreset.DEFAULT) {
            actions.forEach { KeyMapStore.remove(context, it.id) }
            return
        }
        actions.forEach { action ->
            keyCodeFor(preset, roleOf(action.id))?.let { KeyMapStore.put(context, action.id, it) }
        }
    }
}
