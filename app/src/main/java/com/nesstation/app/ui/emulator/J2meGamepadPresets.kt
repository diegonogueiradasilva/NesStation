package com.nesstation.app.ui.emulator

import android.content.Context
import android.view.KeyEvent
import com.nesstation.app.R
import com.nesstation.app.ui.settings.KeyMapStore

/**
 * Predefinições de mapeamento de controle por gênero para jogos Java/J2ME,
 * no mesmo estilo do J2ME-Loader modificado (GamepadPresets: Corrida / Luta /
 * Plataforma / Padrão, ampliado para 10 gêneros no v5).
 *
 * ADAPTAÇÃO — o runtime J2ME aqui é outro (jphone/jblend via [com.nesstation.app.core.engine.J2meEngine],
 * não o KeyMapper do J2ME-Loader): o mapeamento físico NÃO é androidKeyCode -> MIDP keyCode.
 * O caminho real é:
 *   1. o preset escreve entradas no [KeyMapStore] (SharedPreferences `keymap_v1`)
 *      para as ações JAVA (`java_a`, `java_b`, ... + sufixo `_p1`);
 *   2. [EmulatorScreen.resolveKeyBits] lê o [KeyMapStore] a cada tecla pressionada e
 *      devolve os bits da ação; [com.nesstation.app.core.engine.J2meEngine.setPad1]
 *      traduz os bits em teclas Canvas (FIRE / SOFT_LEFT / ...).
 *
 * Por isso só as 8 ações JAVA existentes em `buildKeyActions(JAVA)` podem ser
 * remapeadas por preset: direcionais, FIRE (java_a), SOFT_LEFT (java_b),
 * POUND / # (java_select) e END (java_start). X -> SOFT_RIGHT e Y -> STAR já
 * existem no mapeamento padrão do controle físico (`gamepadKeyToBits`) sem
 * precisar de preset; os dígitos 0-9 ficam no teclado virtual do overlay
 * (modo telefone / tecla "123") ou no mapeamento por toque
 * ([J2meGamepadProfile.touchMapping]).
 *
 * Aplicar um preset vale na hora: [KeyMapStore] é lido a cada tecla, então o
 * jogo passa a usar o novo mapeamento sem reiniciar.
 */
enum class J2meGamepadPreset(val id: String) {
    DEFAULT("default"),
    RACING("racing"),
    FIGHTING("fighting"),
    PLATFORM("platform"),
    SHOOTER("shooter"),
    PUZZLE("puzzle"),
    SPORTS("sports"),
    ADVENTURE("adventure"),
    ARCADE("arcade"),
    TOUCH("touch");

    companion object {
        fun fromId(id: String?): J2meGamepadPreset =
            entries.find { it.id == id } ?: DEFAULT
    }
}

object J2meGamepadPresets {

    /** Ações JAVA remapeáveis (as mesmas de `buildKeyActions(GamePlatform.JAVA)`). */
    val JAVA_ACTIONS: List<String> = listOf(
        "java_up", "java_down", "java_left", "java_right",
        "java_a", "java_b", "java_x", "java_y", "java_select", "java_start",
        // ★ v8: teclas do telefone (teclado "123" e modo telefone) também são
        //   remapeáveis — todo botão virtual tem ação, sem exceção.
        "java_num_0", "java_num_1", "java_num_2", "java_num_3", "java_num_4",
        "java_num_5", "java_num_6", "java_num_7", "java_num_8", "java_num_9",
        "java_star", "java_pound"
    )

    /** KeyCode físico do preset para a ação, ou null = manter o padrão de fábrica. */
    fun keyCodeFor(preset: J2meGamepadPreset, actionId: String): Int? {
        // Direcional fica no D-pad em todos os gêneros (o manche esquerdo já
        // funciona como direcional pelo roteamento de eixos do EmulatorScreen).
        when (actionId) {
            "java_up" -> return KeyEvent.KEYCODE_DPAD_UP
            "java_down" -> return KeyEvent.KEYCODE_DPAD_DOWN
            "java_left" -> return KeyEvent.KEYCODE_DPAD_LEFT
            "java_right" -> return KeyEvent.KEYCODE_DPAD_RIGHT
            "java_start" -> return KeyEvent.KEYCODE_BUTTON_START
        }
        return when (preset) {
            J2meGamepadPreset.DEFAULT -> null
            J2meGamepadPreset.TOUCH -> null
            // Corrida (J2ME-Loader v5: acelerar = 8/R2, frear = 2/L2, nitro = Fire):
            // FIRE no R2 (acelerar), SOFT_LEFT no L2 (frear), # no X.
            J2meGamepadPreset.RACING -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_R2
                "java_b" -> KeyEvent.KEYCODE_BUTTON_L2
                "java_select" -> KeyEvent.KEYCODE_BUTTON_X
                else -> null
            }
            // Luta (v5: golpes nos ombros): FIRE no R1, SOFT_LEFT no L1, # no R2.
            J2meGamepadPreset.FIGHTING -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_R1
                "java_b" -> KeyEvent.KEYCODE_BUTTON_L1
                "java_select" -> KeyEvent.KEYCODE_BUTTON_R2
                else -> null
            }
            // Plataforma (v5: pular no botão principal, A/B trocados): FIRE no B.
            J2meGamepadPreset.PLATFORM -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_B
                "java_b" -> KeyEvent.KEYCODE_BUTTON_A
                "java_select" -> KeyEvent.KEYCODE_BUTTON_SELECT
                else -> null
            }
            // Tiro: FIRE no R2 (atirar), SOFT_LEFT no A, # no L1.
            J2meGamepadPreset.SHOOTER -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_R2
                "java_b" -> KeyEvent.KEYCODE_BUTTON_A
                "java_select" -> KeyEvent.KEYCODE_BUTTON_L1
                else -> null
            }
            // Puzzle: mapeamento calmo, igual ao padrão de fábrica.
            J2meGamepadPreset.PUZZLE -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_A
                "java_b" -> KeyEvent.KEYCODE_BUTTON_B
                "java_select" -> KeyEvent.KEYCODE_BUTTON_SELECT
                else -> null
            }
            // Esporte: FIRE no A (chutar), SOFT_LEFT no X (passar), # no Y.
            J2meGamepadPreset.SPORTS -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_A
                "java_b" -> KeyEvent.KEYCODE_BUTTON_X
                "java_select" -> KeyEvent.KEYCODE_BUTTON_Y
                else -> null
            }
            // Aventura: FIRE no A (atacar), SOFT_LEFT no B (pular), # no L1.
            J2meGamepadPreset.ADVENTURE -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_A
                "java_b" -> KeyEvent.KEYCODE_BUTTON_B
                "java_select" -> KeyEvent.KEYCODE_BUTTON_L1
                else -> null
            }
            // Arcade: direcional + um botão de ação, igual ao padrão de fábrica.
            J2meGamepadPreset.ARCADE -> when (actionId) {
                "java_a" -> KeyEvent.KEYCODE_BUTTON_A
                "java_b" -> KeyEvent.KEYCODE_BUTTON_B
                "java_select" -> KeyEvent.KEYCODE_BUTTON_SELECT
                else -> null
            }
        }
    }

    /** Mapa completo ação -> keyCode do preset (sem as ações que ficam no padrão). */
    fun mappingFor(preset: J2meGamepadPreset): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (actionId in JAVA_ACTIONS) {
            keyCodeFor(preset, actionId)?.let { out[actionId] = it }
        }
        return out
    }

    /**
     * Aplica o preset no [KeyMapStore] (jogador 1; J2ME é single-player).
     * DEFAULT e TOUCH removem todos os vínculos personalizados (volta ao
     * mapeamento de fábrica). Vale imediatamente no jogo em execução.
     */
    fun apply(context: Context, preset: J2meGamepadPreset, player: Int = 0) {
        val suffix = "_p${player + 1}"
        if (preset == J2meGamepadPreset.DEFAULT || preset == J2meGamepadPreset.TOUCH) {
            JAVA_ACTIONS.forEach { KeyMapStore.remove(context, it + suffix) }
            return
        }
        val mapping = mappingFor(preset)
        JAVA_ACTIONS.forEach { actionId ->
            val keyCode = mapping[actionId]
            if (keyCode != null) KeyMapStore.put(context, actionId + suffix, keyCode)
            else KeyMapStore.remove(context, actionId + suffix)
        }
    }

    /** Nome do preset (string localizada). */
    fun nameRes(preset: J2meGamepadPreset): Int = when (preset) {
        J2meGamepadPreset.DEFAULT -> R.string.v6_j2me_preset_default
        J2meGamepadPreset.RACING -> R.string.v6_j2me_preset_racing
        J2meGamepadPreset.FIGHTING -> R.string.v6_j2me_preset_fighting
        J2meGamepadPreset.PLATFORM -> R.string.v6_j2me_preset_platform
        J2meGamepadPreset.SHOOTER -> R.string.v6_j2me_preset_shooter
        J2meGamepadPreset.PUZZLE -> R.string.v6_j2me_preset_puzzle
        J2meGamepadPreset.SPORTS -> R.string.v6_j2me_preset_sports
        J2meGamepadPreset.ADVENTURE -> R.string.v6_j2me_preset_adventure
        J2meGamepadPreset.ARCADE -> R.string.v6_j2me_preset_arcade
        J2meGamepadPreset.TOUCH -> R.string.v6_j2me_preset_touch
    }

    /** Descrição curta do preset (string localizada). */
    fun descriptionRes(preset: J2meGamepadPreset): Int = when (preset) {
        J2meGamepadPreset.DEFAULT -> R.string.v6_j2me_preset_default_desc
        J2meGamepadPreset.RACING -> R.string.v6_j2me_preset_racing_desc
        J2meGamepadPreset.FIGHTING -> R.string.v6_j2me_preset_fighting_desc
        J2meGamepadPreset.PLATFORM -> R.string.v6_j2me_preset_platform_desc
        J2meGamepadPreset.SHOOTER -> R.string.v6_j2me_preset_shooter_desc
        J2meGamepadPreset.PUZZLE -> R.string.v6_j2me_preset_puzzle_desc
        J2meGamepadPreset.SPORTS -> R.string.v6_j2me_preset_sports_desc
        J2meGamepadPreset.ADVENTURE -> R.string.v6_j2me_preset_adventure_desc
        J2meGamepadPreset.ARCADE -> R.string.v6_j2me_preset_arcade_desc
        J2meGamepadPreset.TOUCH -> R.string.v6_j2me_preset_touch_desc
    }
}
