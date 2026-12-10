package com.nesstation.app.ui.settings

import android.content.Context
import android.view.KeyEvent
import com.nesstation.app.R

/**
 * Estilos de controle físico — v8 (gamepad sincronizado com os botões
 * virtuais).
 *
 * Por que o estilo importa: o Android normaliza os botões dos controles
 * por POSIÇÃO, no padrão Xbox (A embaixo, B à direita, X à esquerda,
 * Y em cima), e não pelo que está impresso no botão. Os layouts
 * `Vendor_*.kl` do AOSP mostram isso:
 *
 *   · Xbox / genérico (modo X-input) / PlayStation (DualShock/DualSense):
 *     Cross→BUTTON_A, Circle→BUTTON_B, Square→BUTTON_X, Triangle→BUTTON_Y.
 *     Ou seja: o botão físico na posição "A" sempre chega como
 *     KEYCODE_BUTTON_A — o estilo só muda o desenho (✕○□△) e as cores.
 *   · Nintendo (Switch Pro, Joy-Con, SNES, 8BitDo em modo Switch): o
 *     losango é espelhado em relação ao Xbox — o botão impresso "A" fica
 *     à DIREITA e o "B" EMBAIXO. O `.kl` do AOSP mapeia POR ETIQUETA:
 *     o botão impresso "B" (embaixo) chega como BUTTON_A e o impresso
 *     "A" (direita) chega como BUTTON_B; o mesmo vale para X/Y. Sem a
 *     troca, apertar "A" no controle Nintendo acionaria a ação do "B"
 *     no jogo — o usuário juraria que o controle "não funciona".
 *   · GameCube: A grande verde no centro, B pequeno vermelho, X/Y em
 *     forma de rim, Z no ombro. Os adaptadores USB comuns mapeiam por
 *     etiqueta (A→BUTTON_A ... Z→BUTTON_R1); a troca de face não se
 *     aplica, mas o desenho e as cores seguem o controle.
 *
 * O estilo escolhido é aplicado em dois lugares:
 *
 *   1. Tradução do keyCode físico → lógico ([GamepadStyleStore.translateKeyCode]),
 *      usada pelo caminho genérico ([EmulatorScreen.resolveKeyBits]) e pelo
 *      caminho Java (j2mePreviewKeyHandler). Os vínculos salvos no
 *      [KeyMapStore] e nos perfis J2ME continuam guardando o keyCode
 *      FÍSICO (o que o usuário apertou ao mapear); a tradução só acontece
 *      no fallback para o mapeamento padrão — vínculo manual sempre vence.
 *   2. Desenho dos botões virtuais (rótulo e cor por estilo) no overlay
 *      J2ME ([J2meOnScreenController]) — o botão virtual mostra a letra/
 *      símbolo do controle que o usuário tem na mão.
 *
 * O estilo é global (um controle por vez no aparelho) e vale para todos
 * os emuladores e para o Java. Perguntado na primeira conexão do controle
 * ([GamepadStyleDialog]) e trocável depois em Configurações → Entrada.
 */
enum class GamepadStyle(
    val id: String,
    /** Losango Nintendo (A/B e X/Y trocados em relação ao Xbox). */
    val swapFaceButtons: Boolean
) {
    XBOX("xbox", false),
    PLAYSTATION("playstation", false),
    SNES("snes", true),
    GAMECUBE("gamecube", false),
    NINTENDO_SWITCH("switch", true),
    GENERIC("generic", false);

    companion object {
        fun fromId(id: String?): GamepadStyle? =
            entries.find { it.id == id }

        /** Botões de face aceitos na tradução de estilo (A/B/X/Y). */
        fun isFaceButtonKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y -> true
            else -> false
        }
    }
}

object GamepadStyleStore {
    private const val PREFS_NAME = "gamepad_style_v1"
    private const val KEY_STYLE_ID = "style_id"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Estilo escolhido, ou null = nunca perguntado/escolhido. */
    fun get(context: Context): GamepadStyle? =
        GamepadStyle.fromId(prefs(context).getString(KEY_STYLE_ID, null))

    /** true quando o usuário já escolheu um estilo (não perguntar de novo). */
    fun hasChosen(context: Context): Boolean = get(context) != null

    fun set(context: Context, style: GamepadStyle) {
        prefs(context).edit().putString(KEY_STYLE_ID, style.id).apply()
    }

    /** true quando o estilo ativo usa o losango Nintendo (troca A/B, X/Y). */
    fun isFaceSwap(context: Context): Boolean =
        get(context)?.swapFaceButtons == true

    /**
     * Traduz o keyCode FÍSICO (o que o Android entregou) para o keyCode
     * LÓGICO (a ação que o botão representa no padrão Xbox usado pelo
     * resto do app). Sem troca, devolve o próprio keyCode.
     */
    fun translateKeyCode(context: Context, keyCode: Int): Int {
        if (!isFaceSwap(context)) return keyCode
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
            KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
            else -> keyCode
        }
    }

    /** Rótulo do botão virtual da ação lógica ("a"/"b"/"x"/"y") neste estilo. */
    fun faceLabel(style: GamepadStyle, logical: String): String = when (style) {
        GamepadStyle.PLAYSTATION -> when (logical) {
            "a" -> "✕"
            "b" -> "○"
            "x" -> "□"
            "y" -> "△"
            else -> logical.uppercase()
        }
        else -> logical.uppercase()
    }

    /** Cor ARGB do botão virtual da ação lógica neste estilo. */
    fun faceColor(style: GamepadStyle, logical: String): Long = when (style) {
        GamepadStyle.XBOX -> when (logical) {
            "a" -> 0xFF2ECC71 // A verde
            "b" -> 0xFFE74C3C // B vermelho
            "x" -> 0xFF3498DB // X azul
            "y" -> 0xFFF1C40F // Y amarelo
            else -> 0xFF95A5A6
        }
        GamepadStyle.PLAYSTATION -> when (logical) {
            "a" -> 0xFF3498DB // ✕ azul
            "b" -> 0xFFE74C3C // ○ vermelho
            "x" -> 0xFFAF6EE8 // □ rosa/roxo
            "y" -> 0xFF2ECC71 // △ verde
            else -> 0xFF95A5A6
        }
        GamepadStyle.SNES -> when (logical) {
            "a" -> 0xFFE74C3C // A vermelho (SNES americano)
            "b" -> 0xFF2ECC71 // B verde
            "x" -> 0xFF3498DB // X azul
            "y" -> 0xFFF1C40F // Y amarelo
            else -> 0xFF95A5A6
        }
        GamepadStyle.GAMECUBE -> when (logical) {
            "a" -> 0xFF2ECC71 // A verde (botão grande)
            "b" -> 0xFFE74C3C // B vermelho (botão pequeno)
            "x" -> 0xFF95A5A6 // X cinza (rim direito)
            "y" -> 0xFF7F8C8D // Y cinza escuro (rim superior)
            else -> 0xFF95A5A6
        }
        GamepadStyle.NINTENDO_SWITCH -> 0xFF6B7280 // Pro Controller: botões cinza
        GamepadStyle.GENERIC -> when (logical) {
            "a" -> 0xFFE74C3C // padrão NesStation (igual ao overlay atual)
            "b" -> 0xFFE67E22
            "x" -> 0xFF3498DB
            "y" -> 0xFF2ECC71
            else -> 0xFF95A5A6
        }
    }

    /** Nome do estilo (string localizada). */
    fun nameRes(style: GamepadStyle): Int = when (style) {
        GamepadStyle.XBOX -> R.string.v8_gamepad_style_xbox
        GamepadStyle.PLAYSTATION -> R.string.v8_gamepad_style_playstation
        GamepadStyle.SNES -> R.string.v8_gamepad_style_snes
        GamepadStyle.GAMECUBE -> R.string.v8_gamepad_style_gamecube
        GamepadStyle.NINTENDO_SWITCH -> R.string.v8_gamepad_style_switch
        GamepadStyle.GENERIC -> R.string.v8_gamepad_style_generic
    }

    /** Descrição curta do estilo (string localizada). */
    fun descriptionRes(style: GamepadStyle): Int = when (style) {
        GamepadStyle.XBOX -> R.string.v8_gamepad_style_xbox_desc
        GamepadStyle.PLAYSTATION -> R.string.v8_gamepad_style_playstation_desc
        GamepadStyle.SNES -> R.string.v8_gamepad_style_snes_desc
        GamepadStyle.GAMECUBE -> R.string.v8_gamepad_style_gamecube_desc
        GamepadStyle.NINTENDO_SWITCH -> R.string.v8_gamepad_style_switch_desc
        GamepadStyle.GENERIC -> R.string.v8_gamepad_style_generic_desc
    }
}
