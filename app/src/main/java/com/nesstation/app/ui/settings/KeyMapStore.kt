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
 */
object KeyMapStore {
    private const val PREFS_NAME = "keymap_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
