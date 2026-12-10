package com.nesstation.app.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.View
import com.nesstation.app.R
import com.nesstation.app.core.model.GamePlatform
import com.nesstation.app.ui.components.AppBackgroundState
import com.nesstation.app.ui.components.PixelBackdrop
import com.nesstation.app.ui.neon.NeonBackdrop
import com.nesstation.app.ui.neon.NeonUi

// ---------------------------------------------------------------------------
// Key mapping model
// ---------------------------------------------------------------------------
/**
 * A single controller action (e.g. "A button") and the Android [keyCode]
 * that currently triggers it. [defaultKeyLabel] is the human-readable name
 * shown when no custom key has been assigned.
 */
data class KeyAction(
    val id: String,
    @androidx.annotation.StringRes val nameRes: Int,
    val accent: Color,
    val defaultKeyCode: Int,
    @androidx.annotation.StringRes val defaultKeyLabelRes: Int
) {
    fun keyLabel(context: android.content.Context): String =
        KeyMapStore.get(context, id)?.let { KeyMapStore.keyCodeToLabel(context, it) }
            ?: context.getString(defaultKeyLabelRes)
}

/**
 * v6: captura pendente de confirmação — o botão pressionado já dispara
 * outras ações. [conflictIds] são as ações em conflito (para "Substituir"
 * remover o vínculo personalizado delas); [conflictNames] são os nomes
 * exibidos no aviso; [canReplace] é false quando alguma ação em conflito
 * usa o botão pelo vínculo padrão (que não pode ser removido).
 */
private data class PendingCapture(
    val actionId: String,
    val keyCode: Int,
    val conflictIds: List<String>,
    val conflictNames: List<String>,
    val canReplace: Boolean
)

// Per-platform button sets
private val NES_ACTIONS = listOf(
    KeyAction("nes_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("nes_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("nes_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("nes_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("nes_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("nes_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("nes_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("nes_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    KeyAction("nes_ta", R.string.key_name_turbo_a, Color(0xFF8E44AD), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_l2),
    KeyAction("nes_tb", R.string.key_name_turbo_b, Color(0xFF8E44AD), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_r2)
)

// ★★ v60 SNES 专属表：旧版 SNES_ACTIONS = NES_ACTIONS + listOf(...) ——
//   基础键存的是 nes_* id，而引擎 SFC 分支解析 snes_* id → 基础键自定义
//   绑定静默失效（且会串台改动 NES 平台的绑定）。改为完整 snes_* 表。
private val SNES_ACTIONS = listOf(
    KeyAction("snes_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("snes_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("snes_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("snes_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("snes_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("snes_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("snes_x", R.string.key_name_x, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("snes_y", R.string.key_name_y, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("snes_l", R.string.key_name_l, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("snes_r", R.string.key_name_r, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("snes_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("snes_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// ★★ v60 GBA 专属表：同田旧版 GBA_ACTIONS = NES_ACTIONS + listOf(...) ——
//   基础键存 nes_*，引擎 GBA 分支解析 gba_* → 自定义绑定静默失效。改完整表。
private val GBA_ACTIONS = listOf(
    KeyAction("gba_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("gba_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("gba_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("gba_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("gba_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("gba_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("gba_l", R.string.key_name_l, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("gba_r", R.string.key_name_r, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("gba_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("gba_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// DOS gamepad mapping — dosbox_pure's auto-mapping converts these libretro
// gamepad buttons to DOS keys (A→Enter, B→Esc, X→Space, Y→Tab, L→mouse left,
// R→mouse right, etc.). The user can rebind which physical gamepad button
// triggers each libretro ID.
private val DOS_ACTIONS = listOf(
    KeyAction("dos_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("dos_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("dos_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("dos_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("dos_a", R.string.key_name_a_enter, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("dos_b", R.string.key_name_b_esc, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("dos_x", R.string.key_name_x_space, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("dos_y", R.string.key_name_y_tab, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("dos_l", R.string.key_name_l_mouse_left, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("dos_r", R.string.key_name_r_mouse_right, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("dos_l2", R.string.key_name_l2_mouse_mid, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_l2),
    KeyAction("dos_r2", R.string.key_name_r2, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_r2),
    KeyAction("dos_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("dos_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    KeyAction("dos_l3", R.string.key_name_l3_keyboard, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_THUMBL, R.string.key_name_lstick_press),
    KeyAction("dos_r3", R.string.key_name_r3_menu, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_THUMBR, R.string.key_name_rstick_press),
    KeyAction("dos_mode", R.string.key_name_mode_menu, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_MODE, R.string.key_label_mode)
)

// Java (J2ME) uses the same 12-key phone keypad mapping as the J2ME-Loader
// settings — but here we expose the gamepad buttons for D-pad + soft keys.
private val JAVA_ACTIONS = listOf(
    KeyAction("java_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("java_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("java_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("java_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("java_a", R.string.key_name_a_confirm, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("java_b", R.string.key_name_b_back, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    // ★ v8: X (SOFT_RIGHT) e Y (STAR/*) agora são remapeáveis — antes só
    //   existiam no caminho padrão e não apareciam nesta lista.
    KeyAction("java_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("java_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("java_select", R.string.key_name_left_soft, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("java_start", R.string.key_name_right_soft, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// Arcade (FBNeo) — 6-button fight-stick layout (CPS / NeoGeo style).
// Coin + Start correspond to MAME's "Insert Coin" and "Start Game" inputs.
// 屏幕标签与街机机身一致（A/B/C/D = 街机键 1-4，L/R = 键 5/6）：
// EmulatorScreen.arcadeToLibretroLayout 把 bit8/bit9 按同语义转成
// libretro Y/X —— FBNeo 的 BAYX 指派里 JOYPAD_Y=键3(C)、JOYPAD_X=键4(D)。
private val ARCADE_ACTIONS = listOf(
    KeyAction("arc_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("arc_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("arc_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("arc_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("arc_a", R.string.key_name_a_weak_punch, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("arc_b", R.string.key_name_b_mid_punch, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("arc_x", R.string.key_name_c_strong_punch, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("arc_y", R.string.key_name_d_weak_kick, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("arc_l", R.string.key_name_l_mid_kick, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("arc_r", R.string.key_name_r_strong_kick, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("arc_l2", R.string.key_name_l2_coin, Color(0xFFF57C00), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_name_l2_coin),
    KeyAction("arc_r2", R.string.key_name_r2_start, Color(0xFFF57C00), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_name_r2_start),
    KeyAction("arc_select", R.string.key_name_select_coin, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("arc_start", R.string.key_name_start_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// SEGA Mega Drive / Genesis — supports both 3-button (B/A/C + Start) and
// 6-button (X/Y/Z + Mode) controllers. Genesis-Plus-GX auto-detects the
// layout per game. A/B/C are the primary 3-button face buttons; X/Y/Z are
// the extra 6-button row; Mode toggles 3-button compatibility mode.
// SMS / Game Gear / SG-1000 only use buttons 1 and 2 (mapped to A and B).
private val MD_ACTIONS = listOf(
    KeyAction("md_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("md_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("md_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("md_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("md_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("md_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("md_c", R.string.key_name_c, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1_c),
    KeyAction("md_x", R.string.key_name_x, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("md_y", R.string.key_name_y, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("md_z", R.string.key_name_z, Color(0xFFFFEB3B), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1_z),
    KeyAction("md_mode", R.string.key_name_mode, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_MODE, R.string.key_label_mode),
    KeyAction("md_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// PCE / TurboGrafx-16 / SuperGrafx controller layout.
// Per Geargrafx reference source (libretro.cpp input descriptors):
//   SNES A   → PCE I    (bit0)
//   SNES B   → PCE II   (bit1)
//   SNES Y   → PCE III  (bit9)  [6-button Avenue Pad only]
//   SNES X   → PCE IV   (bit8)  [6-button Avenue Pad only]
//   SNES L   → PCE V    (bit10) [6-button Avenue Pad only]
//   SNES R   → PCE VI   (bit11) [6-button Avenue Pad only]
//   SNES L2  → Toggle Turbo II (bit12)
//   SNES R2  → Toggle Turbo I  (bit13)
//   SNES Select → Select (bit2)
//   SNES Start  → Run     (bit3)
// The standard PCE pad only has I/II/Select/Run, but the 6-button Avenue Pad
// (used by fighting games like Street Fighter II) adds III/IV/V/VI. We include
// all 12+2 buttons so the user can map a physical 6-button controller.
private val PCE_ACTIONS = listOf(
    // D-pad
    KeyAction("pce_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("pce_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("pce_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("pce_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    // Face buttons (2-button standard pad)
    KeyAction("pce_i", R.string.key_name_i, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pce_i),
    KeyAction("pce_ii", R.string.key_name_ii, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pce_ii),
    // 6-button Avenue Pad extra face buttons
    KeyAction("pce_iii", R.string.key_name_iii, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_name_pce3),
    KeyAction("pce_iv", R.string.key_name_iv, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_name_pce4),
    KeyAction("pce_v", R.string.key_name_v, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_name_pce5),
    KeyAction("pce_vi", R.string.key_name_vi, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_name_pce6),
    // Turbo toggle (L2/R2)
    KeyAction("pce_turbo_ii", R.string.key_name_turbo_ii, Color(0xFFFF9800), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_name_pce_turbo2),
    KeyAction("pce_turbo_i", R.string.key_name_turbo_i, Color(0xFFFF9800), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_name_pce_turbo1),
    // Select / Run
    KeyAction("pce_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("pce_run", R.string.key_name_run, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_run_start)
)

// PS2 (PCEE2 — PCSX2 core) — full DualShock 2: 16 buttons incl. L2/R2/L3/R3.
// ★★ v60/v61 摇杆方向：左/右摇杆上下左右八向。v61 起左摇杆四向默认绑
//   手柄十字键（与其它行一致显示"方向上/下/左/右"，运行时十字键同时
//   驱动数字方向与模拟轴）；右摇杆默认无键（物理右摇杆轴直连，
//   行内显示"手柄右摇杆轴"），点击右侧按键框仍可自定义绑定。
// Ids match EmulatorScreen's PS2 table.
private val PS2_ACTIONS = listOf(
    KeyAction("ps2_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("ps2_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("ps2_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("ps2_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("ps2_a", R.string.key_name_cross, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_cross),
    KeyAction("ps2_b", R.string.key_name_circle, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_circle),
    KeyAction("ps2_x", R.string.key_name_square, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_square),
    KeyAction("ps2_y", R.string.key_name_triangle, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_triangle),
    KeyAction("ps2_l", R.string.key_name_l1, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("ps2_r", R.string.key_name_r1, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("ps2_l2", R.string.key_name_l2, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_l2),
    KeyAction("ps2_r2", R.string.key_name_r2, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_r2),
    KeyAction("ps2_l3", R.string.key_name_l3, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_THUMBL, R.string.key_name_lstick_press),
    KeyAction("ps2_r3", R.string.key_name_r3, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_THUMBR, R.string.key_name_rstick_press),
    KeyAction("ps2_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("ps2_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    // ★★ v60 左摇杆四向
    KeyAction("ps2_ls_up", R.string.key_name_lstick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("ps2_ls_down", R.string.key_name_lstick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("ps2_ls_left", R.string.key_name_lstick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("ps2_ls_right", R.string.key_name_lstick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    // ★★ v60 右摇杆四向
    KeyAction("ps2_rs_up", R.string.key_name_rstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ps2_rs_down", R.string.key_name_rstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ps2_rs_left", R.string.key_name_rstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ps2_rs_right", R.string.key_name_rstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

// PSP (PPSSPP) — PPSSPP 默认 Android 手柄映射（defaultPadMapAndroid）。
// Ids match EmulatorScreen's PSP KeyActionInternal table; bits are routed
// through PspEngine（ps2ToLibretroLayout 位转换→libretro JOYPAD）。
// L2 = PPSSPP 暂停菜单（游戏内设置/即时存档/金手指入口）,
// R2 = PPSSPP 快进。PSP 无 L3/R3。
private val PSP_ACTIONS = listOf(
    KeyAction("psp_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("psp_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("psp_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("psp_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("psp_a", R.string.key_name_cross, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_cross),
    KeyAction("psp_b", R.string.key_name_circle, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_circle),
    KeyAction("psp_x", R.string.key_name_square, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_square),
    KeyAction("psp_y", R.string.key_name_triangle, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_triangle),
    KeyAction("psp_l", R.string.key_name_l, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l_l1),
    KeyAction("psp_r", R.string.key_name_r, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r_r1),
    KeyAction("psp_menu", R.string.key_name_menu, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_psp_menu),
    KeyAction("psp_ff", R.string.key_name_fast_forward, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_psp_ff),
    KeyAction("psp_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("psp_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    // ★★ v60 PSP 单摇杆四向（PSP 只有左摇杆）
    KeyAction("psp_ls_up", R.string.key_name_stick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("psp_ls_down", R.string.key_name_stick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("psp_ls_left", R.string.key_name_stick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("psp_ls_right", R.string.key_name_stick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right)
)

// DC (Dreamcast) — standard 12-button pad. Ids match EmulatorScreen's DC
// KeyActionInternal table. flycast's libretro mapping (JOYPAD_B→DC A,
// JOYPAD_A→DC B, JOYPAD_Y→DC X, JOYPAD_X→DC Y) is applied at output time by
// dcToLibretroLayout, so screen labels map 1:1 to in-game DC buttons.
private val DC_ACTIONS = listOf(
    KeyAction("dc_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("dc_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("dc_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("dc_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("dc_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("dc_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("dc_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("dc_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("dc_l", R.string.key_name_l, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_name_l_trigger),
    KeyAction("dc_r", R.string.key_name_r, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_name_r_trigger),
    KeyAction("dc_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select_d),
    KeyAction("dc_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    // ★★ v60 DC 摇杆四向（Dreamcast 手柄单摇杆）
    KeyAction("dc_ls_up", R.string.key_name_stick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("dc_ls_down", R.string.key_name_stick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("dc_ls_left", R.string.key_name_stick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("dc_ls_right", R.string.key_name_stick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right)
)

private val N3DS_ACTIONS = listOf(
    KeyAction("n3ds_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("n3ds_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("n3ds_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("n3ds_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("n3ds_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_a),
    KeyAction("n3ds_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_b),
    KeyAction("n3ds_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_x),
    KeyAction("n3ds_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_y),
    KeyAction("n3ds_l", R.string.key_name_l, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l),
    KeyAction("n3ds_r", R.string.key_name_r, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r),
    KeyAction("n3ds_zl", R.string.key_name_zl, Color(0xFF1F6F8B), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_zl_new3ds),
    KeyAction("n3ds_zr", R.string.key_name_zr, Color(0xFF1F8B6F), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_zr_new3ds),
    KeyAction("n3ds_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("n3ds_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    // ★★ v60 3DS CirclePad / C-Stick（New3DS）四向
    KeyAction("n3ds_ls_up", R.string.key_name_dpad_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("n3ds_ls_down", R.string.key_name_dpad_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("n3ds_ls_left", R.string.key_name_dpad_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("n3ds_ls_right", R.string.key_name_dpad_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("n3ds_rs_up", R.string.key_name_cstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("n3ds_rs_down", R.string.key_name_cstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("n3ds_rs_left", R.string.key_name_cstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("n3ds_rs_right", R.string.key_name_cstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

private val NGCWII_ACTIONS = listOf(
    KeyAction("ngc_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_gc_up),
    KeyAction("ngc_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_gc_down),
    KeyAction("ngc_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_gc_left),
    KeyAction("ngc_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_gc_right),
    KeyAction("ngc_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_gc_a),
    KeyAction("ngc_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_gc_b),
    KeyAction("ngc_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_gc_x),
    KeyAction("ngc_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_gc_y),
    KeyAction("ngc_z", R.string.key_name_z, Color(0xFF8E44AD), KeyEvent.KEYCODE_BUTTON_Z, R.string.key_name_gc_z),
    KeyAction("ngc_l", R.string.key_name_l, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_name_gc_l),
    KeyAction("ngc_r", R.string.key_name_r, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_name_gc_r),
    KeyAction("ngc_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_gc_start),
    KeyAction("ngc_wii_1", R.string.key_name_wii_1, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_1, R.string.key_label_wii_1),
    KeyAction("ngc_wii_2", R.string.key_name_wii_2, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_2, R.string.key_label_wii_2),
    KeyAction("ngc_wii_plus", R.string.key_name_wii_plus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_wii_plus),
    KeyAction("ngc_wii_minus", R.string.key_name_wii_minus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_wii_minus),
    KeyAction("ngc_wii_home", R.string.key_name_wii_home, Color(0xFF607D8B), KeyEvent.KEYCODE_BUTTON_MODE, R.string.key_label_wii_home),
    // ★ 双节棍 C/Z 默认改绑 BUTTON_C/Z（L2/R2 让位给倾斜体感）
    KeyAction("ngc_wii_c", R.string.key_name_nunchuk_c, Color(0xFF16A085), KeyEvent.KEYCODE_BUTTON_C, R.string.key_name_nunchuk_c),
    KeyAction("ngc_wii_z", R.string.key_name_nunchuk_z, Color(0xFF27AE60), KeyEvent.KEYCODE_BUTTON_Z, R.string.key_name_nunchuk_z),
    // ★ Wii 倾斜体感（可自定义键位）：L2 左倾 / R2 右倾 / L3 前倾 / R3 后倾
    KeyAction("ngc_wii_tilt_l", R.string.key_name_tilt_left, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_wii_tilt_left),
    KeyAction("ngc_wii_tilt_r", R.string.key_name_tilt_right, Color(0xFF95A5A6), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_wii_tilt_right),
    KeyAction("ngc_wii_tilt_f", R.string.key_name_tilt_forward, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBL, R.string.key_label_wii_tilt_forward),
    KeyAction("ngc_wii_tilt_b", R.string.key_name_tilt_back, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBR, R.string.key_label_wii_tilt_back),
    // ★★ v60 NGC 主摇杆 / C 摇杆（Wii 双节棍摇杆同主摇杆轴）四向
    KeyAction("ngc_ls_up", R.string.key_name_main_stick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("ngc_ls_down", R.string.key_name_main_stick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("ngc_ls_left", R.string.key_name_main_stick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("ngc_ls_right", R.string.key_name_main_stick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("ngc_rs_up", R.string.key_name_cstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ngc_rs_down", R.string.key_name_cstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ngc_rs_left", R.string.key_name_cstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("ngc_rs_right", R.string.key_name_cstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

// ★★ Wii U（Cemu-AZ 源码核心）GamePad 按键动作表：id 与 EmulatorScreen 的
//   KeyActionInternal wiiu_* 表一一对应，实体手柄按键经 actionToBits 的
//   WIIU 分支映射（L2/R2→ZL/ZR、THUMBL/R→摇杆按下），CemuEngine 按项目
//   位布局直收并翻译为 VPAD 事件。TV 切换/麦克风为虚拟键专属（无实体默认键）。
private val WIIU_ACTIONS = listOf(
    KeyAction("wiiu_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("wiiu_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("wiiu_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("wiiu_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("wiiu_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_gp_a),
    KeyAction("wiiu_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_gp_b),
    KeyAction("wiiu_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_gp_x),
    KeyAction("wiiu_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_gp_y),
    KeyAction("wiiu_l", R.string.key_name_l, Color(0xFF9C27B0), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_gp_l),
    KeyAction("wiiu_r", R.string.key_name_r, Color(0xFF00BCD4), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_gp_r),
    KeyAction("wiiu_zl", R.string.key_name_zl, Color(0xFF1F6F8B), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_gp_zl),
    KeyAction("wiiu_zr", R.string.key_name_zr, Color(0xFF1F8B6F), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_gp_zr),
    KeyAction("wiiu_stickl", R.string.key_name_l3, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBL, R.string.key_name_lstick_press),
    KeyAction("wiiu_stickr", R.string.key_name_r3, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBR, R.string.key_name_rstick_press),
    KeyAction("wiiu_minus", R.string.key_name_minus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_gp_minus),
    KeyAction("wiiu_plus", R.string.key_name_plus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_gp_plus),
    KeyAction("wiiu_home", R.string.key_name_home, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_MODE, R.string.key_label_gp_home),
    // ★★ v60 Wii U GamePad 左/右摇杆四向
    KeyAction("wiiu_ls_up", R.string.key_name_lstick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("wiiu_ls_down", R.string.key_name_lstick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("wiiu_ls_left", R.string.key_name_lstick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("wiiu_ls_right", R.string.key_name_lstick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("wiiu_rs_up", R.string.key_name_rstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("wiiu_rs_down", R.string.key_name_rstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("wiiu_rs_left", R.string.key_name_rstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("wiiu_rs_right", R.string.key_name_rstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

// ★★ v60 PSX（PCSX-ReARMed）专属表：此前 PSX 复用 SNES_ACTIONS（snes_* id）——
//   而 EmulatorScreen 解析的是 psx_* id，自定义绑定【全部静默失效】（绑了
//   没反应）。现与引擎侧 id 对齐（psx_*）+ 补 DualShock 双摇杆八向（原生
//   setAnalog1 新链路，配合「设置→PSX→手柄类型=DualShock 模拟」生效）。
private val PSX_ACTIONS = listOf(
    KeyAction("psx_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("psx_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("psx_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("psx_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("psx_a", R.string.key_name_cross, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_cross),
    KeyAction("psx_b", R.string.key_name_circle, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_circle),
    KeyAction("psx_x", R.string.key_name_square, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_square),
    KeyAction("psx_y", R.string.key_name_triangle, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_triangle),
    KeyAction("psx_l", R.string.key_name_l1, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l1),
    KeyAction("psx_r", R.string.key_name_r1, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r1),
    KeyAction("psx_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("psx_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start),
    // ★★ v60 DualShock 双摇杆八向
    KeyAction("psx_ls_up", R.string.key_name_lstick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("psx_ls_down", R.string.key_name_lstick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("psx_ls_left", R.string.key_name_lstick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("psx_ls_right", R.string.key_name_lstick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("psx_rs_up", R.string.key_name_rstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("psx_rs_down", R.string.key_name_rstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("psx_rs_left", R.string.key_name_rstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("psx_rs_right", R.string.key_name_rstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

// ★★ v60 NDS 专属表：同因 id 不对齐（旧用 snes_*，引擎解析 nds_*）而全静默失效。
private val NDS_ACTIONS = listOf(
    KeyAction("nds_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("nds_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("nds_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("nds_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("nds_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("nds_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("nds_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("nds_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("nds_l", R.string.key_name_l, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l),
    KeyAction("nds_r", R.string.key_name_r, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r),
    KeyAction("nds_select", R.string.key_name_select, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_select),
    KeyAction("nds_start", R.string.key_name_start, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_start)
)

// ★★ v60 Switch（Eden）专属表：同因 id 不对齐（旧用 snes_*，引擎解析
//   switch_*）而全静默失效 + 补双摇杆八向。
private val SWITCH_ACTIONS = listOf(
    KeyAction("switch_up", R.string.key_name_up, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("switch_down", R.string.key_name_down, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("switch_left", R.string.key_name_left, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("switch_right", R.string.key_name_right, Color(0xFF3498DB), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("switch_a", R.string.key_name_a, Color(0xFFE74C3C), KeyEvent.KEYCODE_BUTTON_A, R.string.key_label_pad_a),
    KeyAction("switch_b", R.string.key_name_b, Color(0xFFE67E22), KeyEvent.KEYCODE_BUTTON_B, R.string.key_label_pad_b),
    KeyAction("switch_x", R.string.key_name_x, Color(0xFF3498DB), KeyEvent.KEYCODE_BUTTON_X, R.string.key_label_pad_x),
    KeyAction("switch_y", R.string.key_name_y, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_Y, R.string.key_label_pad_y),
    KeyAction("switch_l", R.string.key_name_l, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_L1, R.string.key_label_l),
    KeyAction("switch_r", R.string.key_name_r, Color(0xFF2ECC71), KeyEvent.KEYCODE_BUTTON_R1, R.string.key_label_r),
    KeyAction("switch_zl", R.string.key_name_zl, Color(0xFF1F6F8B), KeyEvent.KEYCODE_BUTTON_L2, R.string.key_label_zl),
    KeyAction("switch_zr", R.string.key_name_zr, Color(0xFF1F8B6F), KeyEvent.KEYCODE_BUTTON_R2, R.string.key_label_zr),
    KeyAction("switch_stickl", R.string.key_name_l3, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBL, R.string.key_name_lstick_press),
    KeyAction("switch_stickr", R.string.key_name_r3, Color(0xFF7F8C8D), KeyEvent.KEYCODE_BUTTON_THUMBR, R.string.key_name_rstick_press),
    KeyAction("switch_minus", R.string.key_name_minus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_SELECT, R.string.key_label_minus),
    KeyAction("switch_plus", R.string.key_name_plus, Color(0xFF1E2A3A), KeyEvent.KEYCODE_BUTTON_START, R.string.key_label_plus),
    KeyAction("switch_home", R.string.key_name_home, Color(0xFF607D8B), KeyEvent.KEYCODE_BUTTON_MODE, R.string.key_label_home),
    // ★★ v60 Switch 左/右摇杆八向
    KeyAction("switch_ls_up", R.string.key_name_lstick_up, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_UP, R.string.key_label_up),
    KeyAction("switch_ls_down", R.string.key_name_lstick_down, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_DOWN, R.string.key_label_down),
    KeyAction("switch_ls_left", R.string.key_name_lstick_left, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_LEFT, R.string.key_label_left),
    KeyAction("switch_ls_right", R.string.key_name_lstick_right, Color(0xFF9B59B6), KeyEvent.KEYCODE_DPAD_RIGHT, R.string.key_label_right),
    KeyAction("switch_rs_up", R.string.key_name_rstick_up, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("switch_rs_down", R.string.key_name_rstick_down, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("switch_rs_left", R.string.key_name_rstick_left, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis),
    KeyAction("switch_rs_right", R.string.key_name_rstick_right, Color(0xFF8E44AD), 0, R.string.key_name_rstick_axis)
)

private fun actionsFor(platform: GamePlatform, player: Int = 0): List<KeyAction> {
    val suffix = "_p${player + 1}"
    return when (platform) {
        GamePlatform.NES    -> NES_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.SFC    -> SNES_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.GB     -> NES_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.GBA    -> GBA_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.DOS    -> DOS_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.ARCADE -> ARCADE_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.MD     -> MD_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.PCE    -> PCE_ACTIONS.map { it.copy(id = it.id + suffix) }
        // ★★ v60 NDS/PSX/Switch 改用 id 对齐的专属表（旧版复用 SNES_ACTIONS
        //   → 存储的 snes_* 绑定与引擎解析的 nds_*/psx_*/switch_* id 对不上
        //   → 自定义映射静默失效）；PSX/Switch 同时补齐摇杆八向。
        GamePlatform.NDS    -> NDS_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.PSX    -> PSX_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.PS2    -> PS2_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.JAVA   -> JAVA_ACTIONS.map { it.copy(id = it.id + suffix) }
        // DC（libretro Flycast）与其他核心同一按键映射体系：id 对应
        // EmulatorScreen 的 KeyActionInternal DC 表（dc_*），输出经
        // dcToLibretroLayout 转换为 flycast 官方 JOYPAD 映射。
        GamePlatform.DC     -> DC_ACTIONS.map { it.copy(id = it.id + suffix) }
        // 3DS（Azahar）/ NGC-WII（Ishiiruka）：id 对应 EmulatorScreen 的
        // KeyActionInternal n3ds_* / ngc_* 表，引擎按项目位布局直收。
        GamePlatform.N3DS   -> N3DS_ACTIONS.map { it.copy(id = it.id + suffix) }
        GamePlatform.NGCWII -> NGCWII_ACTIONS.map { it.copy(id = it.id + suffix) }
        // PSP（PPSSPP 进程内引擎）：id 对应 EmulatorScreen 的 KeyActionInternal
        // psp_* 表，引擎按项目位布局直收（位→Android 键码→NativeApp.keyDown）。
        GamePlatform.PSP    -> PSP_ACTIONS.map { it.copy(id = it.id + suffix) }
        // ★ Wii U（Cemu-AZ 源码核心）：id 对应 EmulatorScreen 的 wiiu_* 表，
        // 位→VPAD 事件由 CemuEngine.setPad1 翻译。
        GamePlatform.WIIU   -> WIIU_ACTIONS.map { it.copy(id = it.id + suffix) }
        // ★★ v60 Switch：switch_* id（与引擎侧对齐）+ 摇杆八向。
        GamePlatform.NSWITCH -> SWITCH_ACTIONS.map { it.copy(id = it.id + suffix) }
    }
}

// ---------------------------------------------------------------------------
// KeyMapScreen — per-core key mapping with TV D-pad support
// ---------------------------------------------------------------------------
@Composable
fun KeyMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var selectedPlatform by remember { mutableStateOf(GamePlatform.NES) }
    var currentPlayer by remember { mutableStateOf(0) } // 0-indexed: 0=1P, 1=2P, 2=3P, 3=4P
    var capturingActionId by remember { mutableStateOf<String?>(null) }
    // Recarrega a lista após aplicar uma predefinição de controle.
    var refreshTick by remember { mutableStateOf(0) }
    // v6: busca/filtro da lista de ações.
    var query by remember { mutableStateOf("") }
    // v6: captura aguardando confirmação de multi-função.
    var pendingCapture by remember { mutableStateOf<PendingCapture?>(null) }
    // v6: confirmação do "Redefinir tudo".
    var showResetConfirm by remember { mutableStateOf(false) }

    // ★★ v60 Neon 主题适配（用户反馈"neno 的设置里按键映射主题还是 fsd"）：
    //   Neon 新 UI 模式下本页仍用 FSD 像素风浅色背板 + 深色文字 —— 现按
    //   全局风格切换：Neon = 深空背板 + 白字；FSD = 原像素风浅色不变。
    NeonUi.ensureLoaded(context)
    val isNeon = NeonUi.isNeon
    val titleColor = if (isNeon) Color.White else Color(0xFF1E2A3A)
    val subtitleColor = if (isNeon) Color(0x99FFFFFF) else Color(0xFF4A5568)

    // Detect TV mode to show a hint
    val isTv = remember {
        !context.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_TOUCHSCREEN
        )
    }

    // Max players supported by this platform (same logic as EmulatorScreen)
    val maxPlayers = when (selectedPlatform) {
        GamePlatform.ARCADE -> 4
        GamePlatform.DOS, GamePlatform.JAVA, GamePlatform.GB, GamePlatform.GBA -> 1
        else -> 2
    }
    // Clamp player if platform changed to one with fewer players
    if (currentPlayer >= maxPlayers) currentPlayer = 0

    val actions = actionsFor(selectedPlatform, currentPlayer)

    Box(modifier = Modifier.fillMaxSize()) {
        // ★★ v60：Neon 模式用深空背板（与 NeonSettingsScreen 同款）；
        //   FSD 模式保持像素风背板不变。
        if (!AppBackgroundState.active) {
            if (isNeon) NeonBackdrop() else PixelBackdrop()
        }
        Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FocusableBackButton(onBack, isNeon)
                Spacer(Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(context.getString(R.string.ui_keymap), color = titleColor, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    if (isTv) {
                        Text(
                            context.getString(R.string.ui_keymap_tv_hint),
                            color = subtitleColor,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Platform selector tabs
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    listOf(
                        GamePlatform.NES to "NES",
                        GamePlatform.SFC to "SFC",
                        GamePlatform.GBA to "GBA",
                        GamePlatform.GB to "GB/GBC",
                        GamePlatform.MD to "MD",
                        GamePlatform.PCE to "PCE",
                        GamePlatform.NDS to "NDS",
                        GamePlatform.PSX to "PSX",
                        GamePlatform.PS2 to "PS2",
                        GamePlatform.ARCADE to context.getString(R.string.ui_arcade),
                        GamePlatform.DOS to "DOS",
                        GamePlatform.JAVA to "Java",
                        GamePlatform.DC to "DC",
                        GamePlatform.N3DS to "3DS",
                        GamePlatform.NGCWII to "NGC/WII",
                        // ★★ v60 补齐缺失入口：PSP/WiiU/Switch 此前根本没有
                        //   tab —— 表存在但用户无法进入（"所有核心的按键映射"
                        //   检查不到这三个平台）。
                        GamePlatform.PSP to "PSP",
                        GamePlatform.WIIU to "WIIU",
                        GamePlatform.NSWITCH to "Switch"
                    )
                ) { (platform, label) ->
                    PlatformTab(
                        label = label,
                        selected = selectedPlatform == platform,
                        onClick = { selectedPlatform = platform },
                        isNeon = isNeon
                    )
                }
            }

            // Player selector tabs (only show when maxPlayers > 1)
            if (maxPlayers > 1) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(maxPlayers) { playerIdx ->
                        PlayerTab(
                            label = "${playerIdx + 1}P",
                            selected = currentPlayer == playerIdx,
                            onClick = { currentPlayer = playerIdx },
                            isNeon = isNeon
                        )
                    }
                }
            }

            // Predefinições de controle por gênero (estilo J2ME-Loader):
            // Corrida (acelerar R2 / frear L2), Luta (golpes nos ombros),
            // Plataforma (pulo no botão principal) e Padrão (fábrica).
            // v6: + Tiro, Puzzle, Esporte, Aventura, Arcade e Touch.
            // Aplicam-se ao núcleo e jogador atuais e são salvas na hora.
            // Bônus v6: o preset não sobrescreve mapeamentos manuais.
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(
                    context.getString(R.string.preset_title),
                    color = subtitleColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            GamepadPreset.DEFAULT to context.getString(R.string.preset_default),
                            GamepadPreset.RACING to context.getString(R.string.preset_racing),
                            GamepadPreset.FIGHTING to context.getString(R.string.preset_fighting),
                            GamepadPreset.PLATFORM to context.getString(R.string.preset_platform),
                            GamepadPreset.SHOOTER to context.getString(R.string.v6_preset_shooter),
                            GamepadPreset.PUZZLE to context.getString(R.string.v6_preset_puzzle),
                            GamepadPreset.SPORTS to context.getString(R.string.v6_preset_sports),
                            GamepadPreset.ADVENTURE to context.getString(R.string.v6_preset_adventure),
                            GamepadPreset.ARCADE to context.getString(R.string.v6_preset_arcade),
                            GamepadPreset.TOUCH to context.getString(R.string.v6_preset_touch)
                        )
                    ) { (preset, label) ->
                        PlatformTab(
                            label = label,
                            selected = false,
                            onClick = {
                                GamepadPresets.apply(context, actions, preset)
                                refreshTick++
                            },
                            isNeon = isNeon
                        )
                    }
                }
            }

            // v6: busca/filtro da lista de ações (por nome ou id).
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(context.getString(R.string.v6_keymap_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // v6: ações visíveis após o filtro + quantas ações compartilham
            // cada tecla efetiva (personalizada ou padrão). Um botão pode
            // disparar várias ações (multi-função).
            val visibleActions = if (query.isBlank()) actions else actions.filter {
                context.getString(it.nameRes).contains(query, ignoreCase = true) ||
                    it.id.contains(query, ignoreCase = true)
            }
            val effectiveKeyOf: (KeyAction) -> Int =
                { KeyMapStore.get(context, it.id) ?: it.defaultKeyCode }
            val sharedCountByKey = actions.groupBy(effectiveKeyOf)
                .mapValues { it.value.size }

            // Action list
            key(refreshTick) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Gamepad,
                            contentDescription = null,
                            tint = subtitleColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            context.getString(R.string.ui_keymap_hint_args, selectedPlatform.displayName, currentPlayer + 1),
                            color = subtitleColor,
                            fontSize = 12.sp
                        )
                    }
                }
                item {
                    // ★ v7: aqui o mapeamento é do NÚCLEO (vale para todos os
                    //   jogos desta plataforma). O mapeamento feito dentro de
                    //   um jogo tem prioridade sobre este.
                    Text(
                        context.getString(R.string.v7_scope_note_settings),
                        color = subtitleColor,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                    )
                }
                items(visibleActions, key = { it.id }) { action ->
                    KeyMapRow(
                        action = action,
                        currentLabel = action.keyLabel(context),
                        isCapturing = capturingActionId == action.id,
                        isNeon = isNeon,
                        scopeLabel = if (KeyMapStore.get(context, action.id) != null)
                            context.getString(R.string.v7_scope_core_short) else null,
                        sharedCount = sharedCountByKey[effectiveKeyOf(action)] ?: 1,
                        onClick = {
                            capturingActionId = if (capturingActionId == action.id) null else action.id
                        }
                    )
                }
                item {
                    // Reset button
                    Spacer(Modifier.size(8.dp))
                    ResetAllButton(
                        isNeon = isNeon,
                        onClick = { showResetConfirm = true }
                    )
                }
            }
            }
        }
    }

    // Key capture overlay — when capturingActionId != null, the user presses
    // any physical key to assign it. Uses an AndroidView with a View.OnKeyListener
    // for maximum reliability across Compose versions.
    if (capturingActionId != null) {
        val captureId = capturingActionId!!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xCC000000)),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    View(ctx).apply {
                        isFocusable = true
                        isFocusableInTouchMode = true
                        requestFocus()
                        setOnKeyListener { _, keyCode, event ->
                            if (event.action == KeyEvent.ACTION_DOWN) {
                                if (keyCode == KeyEvent.KEYCODE_BACK) {
                                    capturingActionId = null
                                    true
                                } else {
                                    // v6: se o botão já dispara outras ações
                                    // (vínculo personalizado ou padrão),
                                    // pede confirmação de multi-função.
                                    val conflicts = actions.filter { other ->
                                        other.id != captureId &&
                                            (KeyMapStore.get(context, other.id)
                                                ?: other.defaultKeyCode) == keyCode
                                    }
                                    if (conflicts.isEmpty()) {
                                        KeyMapStore.put(context, captureId, keyCode)
                                        KeyMapStore.markManual(context, captureId)
                                        capturingActionId = null
                                    } else {
                                        pendingCapture = PendingCapture(
                                            actionId = captureId,
                                            keyCode = keyCode,
                                            conflictIds = conflicts.map { it.id },
                                            conflictNames = conflicts.map {
                                                context.getString(it.nameRes)
                                            },
                                            canReplace = conflicts.all {
                                                KeyMapStore.get(context, it.id) != null
                                            }
                                        )
                                        capturingActionId = null
                                    }
                                    true
                                }
                            } else {
                                false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.Keyboard,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    context.getString(R.string.ui_press_key),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    context.getString(R.string.ui_press_back_cancel),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    context.getString(R.string.v7_scope_hint_core),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 11.sp
                )
            }
        }
    }

    // v6: aviso de multi-função — o botão capturado já dispara outras ações.
    if (pendingCapture != null) {
        val pending = pendingCapture!!
        AlertDialog(
            onDismissRequest = { pendingCapture = null },
            title = { Text(context.getString(R.string.v6_keymap_conflict_title)) },
            text = {
                Text(
                    context.getString(
                        R.string.v6_keymap_conflict_args,
                        KeyMapStore.keyCodeToLabel(context, pending.keyCode),
                        pending.conflictNames.joinToString(", ")
                    )
                )
            },
            confirmButton = {
                Row {
                    if (pending.canReplace) {
                        TextButton(onClick = {
                            // Substituir: devolve as ações em conflito ao
                            // vínculo padrão e aplica o novo vínculo.
                            pending.conflictIds.forEach {
                                KeyMapStore.remove(context, it)
                                KeyMapStore.unmarkManual(context, it)
                            }
                            KeyMapStore.put(context, pending.actionId, pending.keyCode)
                            KeyMapStore.markManual(context, pending.actionId)
                            pendingCapture = null
                            refreshTick++
                        }) { Text(context.getString(R.string.v6_keymap_conflict_replace)) }
                    }
                    TextButton(onClick = {
                        // Usar mesmo assim: multi-função — o botão passa
                        // a disparar esta ação E as ações em conflito.
                        KeyMapStore.put(context, pending.actionId, pending.keyCode)
                        KeyMapStore.markManual(context, pending.actionId)
                        pendingCapture = null
                        refreshTick++
                    }) { Text(context.getString(R.string.v6_keymap_conflict_keep)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCapture = null }) {
                    Text(context.getString(R.string.v6_keymap_conflict_cancel))
                }
            }
        )
    }

    // v6: confirmação do "Redefinir tudo" (por núcleo/jogador).
    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(context.getString(R.string.v6_keymap_reset_title)) },
            text = {
                Text(
                    context.getString(
                        R.string.v6_keymap_reset_args,
                        selectedPlatform.displayName,
                        currentPlayer + 1
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.forEach {
                        KeyMapStore.remove(context, it.id)
                        KeyMapStore.unmarkManual(context, it.id)
                    }
                    showResetConfirm = false
                    refreshTick++
                }) { Text(context.getString(R.string.v6_keymap_reset_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(context.getString(R.string.v6_keymap_conflict_cancel))
                }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Row components
// ---------------------------------------------------------------------------
@Composable
private fun PlatformTab(label: String, selected: Boolean, onClick: () -> Unit, isNeon: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) Color(0xFF1E2A3A)
                else if (focused) Color.White.copy(alpha = 0.85f)
                else if (isNeon) Color(0x1FFFFFFF) else Color.White.copy(alpha = 0.5f)
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) Color(0xFF8A7BFF) else Color.Transparent,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.White else if (isNeon) Color.White else Color(0xFF1E2A3A),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PlayerTab(label: String, selected: Boolean, onClick: () -> Unit, isNeon: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) Color(0xFFE74C3C)
                else if (focused) Color.White.copy(alpha = 0.85f)
                else if (isNeon) Color(0x1FFFFFFF) else Color.White.copy(alpha = 0.4f)
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) Color(0xFF8A7BFF) else Color.Transparent,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.White else if (isNeon) Color.White else Color(0xFF1E2A3A),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun KeyMapRow(
    action: KeyAction,
    currentLabel: String,
    isCapturing: Boolean,
    onClick: () -> Unit,
    isNeon: Boolean = false,
    sharedCount: Int = 1,
    // ★ v7: alcance do vínculo personalizado ("Núcleo" aqui; o vínculo
    //   "Jogo" só existe dentro do jogo e é mostrado no editor de overlay).
    scopeLabel: String? = null
) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isCapturing) Color(0xFF8A7BFF).copy(alpha = 0.2f)
                else if (focused) Color.White.copy(alpha = if (isNeon) 0.18f else 0.85f)
                else Color.White.copy(alpha = if (isNeon) 0.08f else 0.7f)
            )
            .border(
                width = if (isCapturing || focused) 2.dp else 0.dp,
                color = if (isCapturing) Color(0xFF8A7BFF)
                else if (focused) Color(0xFF4F8AC4)
                else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(action.accent, RoundedCornerShape(50))
        )
        Spacer(Modifier.size(12.dp))
        Text(
            androidx.compose.ui.res.stringResource(action.nameRes),
            color = if (isNeon) Color.White else Color(0xFF1E2A3A),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (scopeLabel != null) {
            Text(
                scopeLabel,
                color = if (isNeon) Color(0xFFFFD66B) else Color(0xFF8A6D00),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isCapturing) Color(0xFF8A7BFF)
                    else action.accent.copy(alpha = if (isNeon) 0.22f else 0.15f)
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                if (isCapturing) context.getString(R.string.ui_waiting_key)
                // v6: "· ×N" indica multi-função — esta tecla dispara N ações.
                else if (sharedCount > 1) "$currentLabel · ×$sharedCount"
                else currentLabel,
                color = if (isCapturing) Color.White else if (isNeon) Color.White else action.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ResetAllButton(onClick: () -> Unit, isNeon: Boolean = false) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (focused) Color(0xFFE74C3C).copy(alpha = 0.85f)
                else Color(0xFFE74C3C).copy(alpha = 0.15f)
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            context.getString(R.string.ui_reset_core_keys),
            color = if (focused) Color.White else Color(0xFFE74C3C),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FocusableBackButton(onBack: () -> Unit, isNeon: Boolean = false) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (focused) Color.White.copy(alpha = if (isNeon) 0.18f else 0.8f)
                else Color.Transparent
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onBack)
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = context.getString(R.string.ui_back),
            tint = if (isNeon) Color.White else Color(0xFF1E2A3A)
        )
    }
}
