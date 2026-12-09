package com.nesstation.app.ui.emulator

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nesstation.app.core.engine.AfbnEngine
import com.nesstation.app.core.engine.CemuEngine
import info.cemu.cemu.nativeinterface.NativeCheats
import com.nesstation.app.core.engine.FbNeoEngine
import com.nesstation.app.core.engine.Pgm3Engine
import com.nesstation.app.core.engine.RamCheatEngine
import com.nesstation.app.core.model.GamePlatform
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * ★★ v68 金手指 / 虚拟插卡面板。
 *
 * 「全核心加入金手指的支持，他们都默认有支持，只是我的项目没加入」——
 * 各核心的金手指引擎都在，本项目此前缺的是把它们接出来的 UI：
 *
 *  - 街机（FbNeoEngine）：核心内置 FBNeo 金手指引擎（burn/cheat.cpp），
 *    读 <systemDir>/fbneo/cheats/<驱动名>.ini（官方金手指包格式：
 *    cheat "名" / default N / N "选项文本", cpu, addr, val, ...），
 *    每个条目暴露为核心选项 fbneo-cheat-<num>-<驱动名>-<条目名>，
 *    值 = "<i> - <选项文本>"（libretro/FBNeo burner/libretro/libretro.cpp
 *    create_variables_from_cheats 逐行核实）。setCoreOption 置值后核心
 *    在下一帧 GET_VARIABLE_UPDATE 热应用 —— 无需重启。
 *  - 三国战记3HD（Pgm3Engine）：libpgm3.so 原生金手指（cheat ini 同格式）
 *    + 虚拟插卡（IGS 记忆卡：建/选/插/弹/存，武将进度存 IC 卡）。
 *    JNI 签名经 libpgm3.so 反汇编核实，见 Pgm3Activity v68 注释。
 *  - Wii U（CemuEngine）：Cemu-AZ 自带金手指引擎（NativeCheats JNI），
 *    此前从未被 UI 调用 —— 本面板补齐清单/开关/重载。
 *  - PSP（PPSSPP）与 NDS（Drastic）的金手指开关此前已在核心设置面板
 *    （ppsspp_cheats / Drastic 金手指），不在本面板重复。
 */

// ---------------------------------------------------------------------------
// FBNeo cheat ini 解析（官方金手指包 finalburnneo/FBNeo-cheats 的 .ini 格式）
// ---------------------------------------------------------------------------

/** 单个金手指条目。[num] = 文件里的声明序号（0 起）—— 核心选项 key 的组成部分。 */
data class CheatEntry(
    val name: String,
    val options: List<String>,
    val default: Int,
    val num: Int
)

/** 引号内文本提取（跳过转义处理 —— 官方包不含转义引号）。 */
private fun quotedToken(line: String, startIdx: Int): Pair<String, Int>? {
    val open = line.indexOf('"', startIdx)
    if (open < 0) return null
    val close = line.indexOf('"', open + 1)
    if (close < 0) return null
    return line.substring(open + 1, close) to close + 1
}

/**
 * 解析 FBNeo cheat ini。与核心（burner/config.cpp 的 loader + libretro.cpp
 * create_variables_from_cheats）保持同一计数规则：每个 cheat 声明占一个
 * num（无论有无选项），选项按声明行序取 0..n。
 */
fun parseFbnCheatIni(file: File): List<CheatEntry> {
    if (!file.isFile) return emptyList()
    val entries = ArrayList<CheatEntry>()
    var current: CheatEntry? = null
    val optionNames = ArrayList<String>()
    try {
        file.readLines().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("cheat ") || line == "cheat" -> {
                    // 上一条收尾（cheat 声明 = 新条目开始）
                    current?.let {
                        if (it.options.isEmpty() && optionNames.isNotEmpty()) {
                            // 不可能分支，防御性保留
                        }
                        entries.add(it.copy(options = optionNames.toList()))
                    }
                    optionNames.clear()
                    val name = quotedToken(line, 5)?.first ?: line.substringAfter("cheat").trim()
                    current = CheatEntry(
                        name = name,
                        options = emptyList(),
                        default = 0,
                        num = entries.size
                    )
                }
                line.startsWith("default") -> {
                    val d = line.substringAfter("default").trim().toIntOrNull()
                    if (d != null) current = current?.copy(default = d)
                }
                else -> {
                    // N "选项文本" [, cpu, addr, val ...]
                    val numPart = line.substringBefore('"').trim()
                    val idx = numPart.toIntOrNull()
                    if (idx != null && numPart.isNotEmpty()) {
                        val text = quotedToken(line, numPart.length)?.first
                        if (text != null) {
                            // 选项下标必须与声明序一致（0..n），防御：按下标对位
                            while (optionNames.size <= idx) optionNames.add("")
                            optionNames[idx] = text
                        }
                    }
                }
            }
        }
        current?.let { entries.add(it.copy(options = optionNames.toList())) }
    } catch (_: Throwable) {
        // 解析中断：返回已解析部分（坏行不影响其余条目）
    }
    return entries.filter { it.options.isNotEmpty() }
}

/** 核心选项 key 的条目名变换（libretro.cpp：' '='=' ':' '#' → '_'）。 */
private fun cheatKey(name: String): String =
    name.replace(' ', '_').replace('=', '_').replace(':', '_').replace('#', '_')

/** FBNeo cheat 选项 key：fbneo-cheat-<num>-<驱动名>-<条目名>。 */
private fun fbnCheatKey(driver: String, entry: CheatEntry) =
    "fbneo-cheat-${entry.num}-$driver-${cheatKey(entry.name)}"

// ---------------------------------------------------------------------------
// ★★ v71 核心注册的选项定义（金手指 / PGM2 插卡的真实清单 —— 上游
//   create_variables_from_cheats + retro_pgm2_cards 经 SET_CORE_OPTIONS 注册，
//   fbneo_loader v71 起捕获。以此为准，前端不再依赖 ini 解析猜清单。）
// ---------------------------------------------------------------------------

/** 核心注册的单个选项定义。values.first = 提交给核心的值（必须原样回传），second = 显示文本。 */
data class FbnCoreOption(
    val key: String,
    val desc: String,
    val default: String,
    val values: List<Pair<String, String>>
)

private fun parseFbnCoreOptions(json: String?): List<FbnCoreOption> {
    if (json.isNullOrBlank()) return emptyList()
    val out = ArrayList<FbnCoreOption>()
    try {
        val arr = org.json.JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key")
            if (key.isEmpty()) continue
            val vals = ArrayList<Pair<String, String>>()
            val va = o.optJSONArray("values")
            if (va != null) {
                for (j in 0 until va.length()) {
                    val v = va.optJSONObject(j) ?: continue
                    val vv = v.optString("v")
                    if (vv.isEmpty()) continue
                    vals.add(vv to v.optString("l", vv))
                }
            }
            if (vals.isEmpty()) continue
            out.add(FbnCoreOption(key, o.optString("desc"), o.optString("default"), vals))
        }
    } catch (_: Throwable) {}
    return out
}

/** PGM2 记忆卡槽选项（fbneo-pgm2-ic-p1..pN；非插卡游戏 = 空）。 */
private fun fbnCardSlotOptions(engine: FbNeoEngine): List<FbnCoreOption> =
    parseFbnCoreOptions(engine.cheatOptionsJson())
        .filter { it.key.startsWith("fbneo-pgm2-ic-") }
        .sortedBy { it.key }

/** 卡槽选项值分组：固定选择（empty/default/temporary/new/latest_new_card_file）与卡文件（绝对路径）。 */
private fun splitFbnCardValues(opt: FbnCoreOption): Pair<List<Pair<String, String>>, List<Pair<String, String>>> {
    val fixed = ArrayList<Pair<String, String>>()
    val files = ArrayList<Pair<String, String>>()
    for (v in opt.values) {
        if (v.first.startsWith("/")) files.add(v) else fixed.add(v)
    }
    return fixed to files
}

// ---------------------------------------------------------------------------
// 主面板
// ---------------------------------------------------------------------------

@Composable
fun CheatsDialog(
    engine: Any?,
    gameTitle: String,
    onDismiss: () -> Unit,
    // ★★ v69：RAM 金手指用的每游戏稳定键（game.id）+ 平台（地址归一化）。
    cheatKey: String = "",
    platform: GamePlatform = GamePlatform.NES
) {
    val pgm3 = engine as? Pgm3Engine
    val fbn = engine as? FbNeoEngine
    val afbn = engine as? AfbnEngine
    // Tab 显示条件提前算好（原逻辑不变：FBN 有卡槽选项 / afbn 支持插卡才双页）
    val fbnCardSlots = if (fbn != null) {
        remember(fbn.currentDriverName) { fbnCardSlotOptions(fbn) }
    } else emptyList()
    val afbnSupported = if (afbn != null) {
        remember(afbn.hashCode()) {
            try { afbn.pgm2CardSupported() && afbn.pgm2MaxCardSlots() > 0 } catch (_: Throwable) { false }
        }
    } else false
    val showTabs = pgm3 != null || (fbn != null && fbnCardSlots.isNotEmpty()) ||
        (afbn != null && afbnSupported)
    var tab by remember { mutableStateOf(0) } // PGM3: 0=金手指 1=插卡；FBN/afbn 同构

    // ★★ v74 UI 重制：M3 AlertDialog → 自研紧凑弹窗。
    //  横屏痛点：M3 弹窗内容高度不受控 + 大标题 + 底部整条按钮栏，横屏直接被裁掉。
    //  现在 = 0.96 屏宽 + 0.92 屏高上限 + 头部一行（标题+✕）+ 内容区兜底滚动，
    //  任何屏幕方向都完整可见且可滑；各列表仍用自己的 LazyColumn 滚动。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val screenH = LocalConfiguration.current.screenHeightDp.dp
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xF71E2A3A),
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth(0.96f).heightIn(max = screenH * 0.92f)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)
            ) {
                // —— 头部一行：标题 + 游戏名 + ✕（替代原 title 区 + 底部关闭按钮栏）——
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (pgm3 != null || (showTabs && tab == 1)) "Cheats / Cartão" else "Cheats",
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            gameTitle, fontSize = 11.sp, color = Color(0xFF8FA0B5),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    DialogCloseX(onDismiss)
                }
                if (showTabs) TabRowLite(0, 1, tab) { tab = it }
                // —— 内容区：剩余高度内兜底滚动（各列表内部各自滚动，此处管列表之外的溢出）——
                // ★ 用 Column 保持与旧版 AlertDialog.text 相同的纵向堆叠语义（各 Content
                //   可能发出多个兄弟组件，用 Box 会重叠）
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        pgm3 != null -> when (tab) {
                            0 -> Pgm3CheatsContent(pgm3)
                            else -> Pgm3CardsContent(pgm3)
                        }
                        fbn != null -> {
                            if (fbnCardSlots.isEmpty()) FbnCheatsContent(fbn)
                            else when (tab) {
                                0 -> FbnCheatsContent(fbn)
                                else -> FbnCardsContent(fbn, fbnCardSlots)
                            }
                        }
                        afbn != null -> {
                            if (!afbnSupported) AfbnCheatsContent(afbn)
                            else when (tab) {
                                0 -> AfbnCheatsContent(afbn)
                                else -> AfbnCardsContent(afbn)
                            }
                        }
                        engine is CemuEngine -> CemuCheatsContent(engine)
                        engine is RamCheatEngine -> RamCheatsContent(engine, cheatKey, platform, gameTitle)
                        else -> Text(
                            "Este núcleo ainda não tem painel de cheats próprio. Já suportados: consoles de 8/16 bits (RetroArch .cht, adicionar/editar/excluir, patch por quadro com efeito imediato), " +
                                "arcade FBN (lista do núcleo com efeito imediato + edição ini; jogos PGM2 têm página de cartão à parte), arcade modificado afbn (cheats nativos + cartão PGM2), " +
                                "KOV3HD (cheats PGM3 + cartão IC), Wii U (regras txt do Cemu)." +
                                "O interruptor de cheats de PSP / NDS (DraStic) fica em Configurações → Configurações do núcleo.",
                            fontSize = 12.sp, lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabRowLite(a: Int, b: Int, sel: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Cheats" to a, "Cartão (memory card)" to b).forEach { (label, idx) ->
            Box(
                Modifier
                    .background(
                        if (sel == idx) Color(0xFF2F6FB2) else Color(0x338090A0),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(label, color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun MsgLine(text: String?) = text?.let {
    Text(it, color = Color(0xFFE8A33D), fontSize = 12.sp, lineHeight = 16.sp)
}

// ---------------------------------------------------------------------------
// ★★ v74 弹窗 UI 重制公共件 —— 横屏适配（屏高比例上限 + 兜底滚动）+ 紧凑件
//   （用户反馈：弹窗臃肿 / 横屏显示不全 / 好多地方无法滑动）
// ---------------------------------------------------------------------------

/** 弹窗内列表高度上限 = 屏高的 46%（横屏短边也安全），最低 150dp。 */
@Composable
private fun dlgListMax(): Dp {
    val h = LocalConfiguration.current.screenHeightDp.dp
    return (h * 0.46f).coerceAtLeast(150.dp)
}

/** 选卡子弹窗列表高度上限 = 屏高的 56%，最低 140dp。 */
@Composable
private fun dlgPickMax(): Dp {
    val h = LocalConfiguration.current.screenHeightDp.dp
    return (h * 0.56f).coerceAtLeast(140.dp)
}

/** ★ v74 紧凑小按钮（替代 TextButton：约 24dp 高 vs 40dp+，一行能放更多操作）。 */
@Composable
private fun MiniBtn(
    label: String,
    filled: Boolean = false,
    danger: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        label,
        fontSize = 12.sp,
        color = when {
            danger -> Color(0xFFE06C5A)
            filled -> Color.White
            active -> Color(0xFF7ED957)
            else -> Color(0xFF9CC4E8)
        },
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .background(
                if (filled) Color(0xFF2F6FB2) else Color(0x338090A0),
                RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** ★ v74 可折叠使用说明（默认一行，点开才展开 —— 说明文字不再常驻撑高弹窗）。 */
@Composable
private fun HintBar(text: String) {
    var open by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Como usar", fontSize = 11.sp, color = Color(0xFF5B9BD5))
            Spacer(Modifier.width(6.dp))
            Text(if (open) "Recolher" else "Expandir", fontSize = 11.sp, color = Color(0xFF5B9BD5))
        }
        if (open) {
            Text(
                text, fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

/** ★ v74 弹窗右上角小关闭钮（替代 M3 底部整条按钮栏）。 */
@Composable
private fun DialogCloseX(onClose: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .background(Color(0x338090A0), CircleShape)
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) { Text("✕", fontSize = 12.sp, color = Color(0xFFC8D6E5)) }
}

/** ★ v74 紧凑选中指示（替代 48dp Checkbox，行高减半）。 */
@Composable
private fun PickDot(checked: Boolean) {
    Box(
        Modifier
            .size(16.dp)
            .border(1.dp, if (checked) Color(0xFF2F6FB2) else Color(0xFF5B7A99), CircleShape)
            .background(if (checked) Color(0xFF2F6FB2) else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Box(Modifier.size(6.dp).background(Color.White, CircleShape))
    }
}

// ---------------------------------------------------------------------------
// 街机（FBNeo）金手指
// ---------------------------------------------------------------------------

/** 16进制/十进制通用解析（支持 0x / $ 前缀）。null = 无法解析。 */
private fun cheatHexOrDec(s: String): Long = try {
    val t = s.trim()
    when {
        t.startsWith("0x") || t.startsWith("0X") -> t.substring(2).toLong(16)
        t.startsWith("$") -> t.substring(1).toLong(16)
        t.isNotEmpty() -> t.toLong()
        else -> -1L
    }
} catch (_: Throwable) { -1L }

@Composable
private fun FbnCheatsContent(engine: FbNeoEngine) {
    val driver = engine.currentDriverName
    val cheatsDir = remember(engine.systemDirPath) {
        File(File(engine.systemDirPath, "fbneo"), "cheats").apply { mkdirs() }
    }
    val iniFile = remember(cheatsDir, driver) { File(cheatsDir, "$driver.ini") }

    // ★★ v71 双模式：
    //  · 核心清单（默认）—— fbneo_loader v71 起捕获核心经 SET_CORE_OPTIONS 注册的
    //    fbneo-cheat-* 定义。这是核心【实际加载】的金手指（ini + cheat.dat +
    //    父集回退 + include 全算入），与"只显示一条"的前端 ini 猜测彻底告别。
    //  · ini 编辑模式 —— 增/改/删条目写回 <driver>.ini（重启游戏生效）。
    val coreOptions = remember(driver) {
        parseFbnCoreOptions(engine.cheatOptionsJson()).filter { it.key.startsWith("fbneo-cheat-") }
    }
    var iniMode by remember(iniFile) { mutableStateOf(coreOptions.isEmpty()) }

    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .background(if (!iniMode) Color(0xFF2F6FB2) else Color(0x338090A0), RoundedCornerShape(8.dp))
                .clickable { iniMode = false }
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) { Text("Lista do núcleo (efeito imediato)", color = Color.White, fontSize = 12.sp) }
        Box(
            Modifier
                .background(if (iniMode) Color(0xFF2F6FB2) else Color(0x338090A0), RoundedCornerShape(8.dp))
                .clickable { iniMode = true }
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) { Text("Edição ini", color = Color.White, fontSize = 12.sp) }
    }

    if (iniMode) {
        FbnIniCheatsContent(engine, cheatsDir, iniFile)
    } else {
        FbnCoreCheatsContent(engine, coreOptions, driver)
    }
}

/** 核心清单模式：选项即核心注册的 fbneo-cheat-*，值串必须原样回传（apply_cheats_from_variables 精确匹配）。 */
@Composable
private fun FbnCoreCheatsContent(engine: FbNeoEngine, coreOptions: List<FbnCoreOption>, driver: String) {
    val context = LocalContext.current
    var selected by remember(coreOptions, driver) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var info by remember { mutableStateOf<String?>(null) }
    var expandedKey by remember(coreOptions) { mutableStateOf<String?>(null) }

    // 打开时回放上次选择（持久化键 = 核心选项 key，与 ini 模式共享 "fbn_cheats"）
    LaunchedEffect(coreOptions, driver) {
        if (coreOptions.isEmpty()) return@LaunchedEffect
        val map = HashMap<String, Int>()
        try {
            val json = JSONObject(
                context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
                    .getString(driver, "{}") ?: "{}"
            )
            for (o in coreOptions) {
                val v = json.optString(o.key, "")
                if (v.isNotEmpty()) {
                    val i = o.values.indexOfFirst { it.first == v }
                    if (i >= 0) {
                        map[o.key] = i
                        engine.setCoreOption(o.key, v)
                    }
                }
            }
        } catch (_: Throwable) {}
        selected = map
    }

    fun persist(o: FbnCoreOption, i: Int) {
        try {
            val prefs = context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
            val json = JSONObject(prefs.getString(driver, "{}") ?: "{}")
            json.put(o.key, o.values[i].first)
            prefs.edit().putString(driver, json.toString()).apply()
        } catch (_: Throwable) {}
    }

    if (coreOptions.isEmpty()) {
        Text(
            "O núcleo não registrou opções de cheats para este jogo.\n\n" +
                "Duas possibilidades:\n" +
                "1. Nenhum arquivo de cheats — vá em «edição ini» e importe o $driver.ini oficial (suporta cheat \"nome\" / default N / N \"texto da opção\", cpu, endereço, valor…); depois reinicie o jogo;\n" +
                "2. Este jogo não tem cheats oficiais.\n\n" +
                "O núcleo procura também: cheat.dat (formato MAME), <driver>.ini, <driver>.dat e arquivos com o mesmo nome da ROM pai.",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        return
    }

    fun displayName(o: FbnCoreOption): String {
        // 上游 friendly_name = "[Cheat][<file>] <heading><name>" —— 去掉前缀直接显示条目名
        var d = o.desc
        if (d.startsWith("[Cheat][")) {
            val close = d.indexOf("] ")
            if (close >= 0) d = d.substring(close + 2)
        }
        return d.ifBlank { o.key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(coreOptions, key = { _, o -> o.key }) { _, o ->
            val selIdx = selected[o.key] ?: o.values.indexOfFirst { it.first == o.default }.takeIf { it >= 0 } ?: 0
            val expanded = expandedKey == o.key
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(8.dp))
                    .clickable { expandedKey = if (expanded) null else o.key }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(displayName(o), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Opção ${selIdx + 1}/${o.values.size}: ${o.values.getOrNull(selIdx)?.second ?: "?"}" +
                                if (expanded) "(clique para recolher)" else "(clique para expandir todas as ${o.values.size} opções)",
                            fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    MiniBtn("Alternar") {
                        val next = (selIdx + 1) % o.values.size
                        selected = selected + (o.key to next)
                        engine.setCoreOption(o.key, o.values[next].first)
                        persist(o, next)
                    }
                }
                if (expanded) {
                    o.values.forEachIndexed { vi, (vv, vl) ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    selected = selected + (o.key to vi)
                                    engine.setCoreOption(o.key, vv)
                                    persist(o, vi)
                                }
                                .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = vi == selIdx, onClick = {
                                selected = selected + (o.key to vi)
                                engine.setCoreOption(o.key, vv)
                                persist(o, vi)
                            })
                            Text(vl.ifBlank { vv }, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    MiniBtn("Restaurar todos os padrões") {
        val json = JSONObject()
        coreOptions.forEach { o ->
            engine.setCoreOption(o.key, o.default)
            json.put(o.key, o.default)
        }
        try {
            context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
                .edit().putString(driver, json.toString()).apply()
        } catch (_: Throwable) {}
        selected = coreOptions.associate { o ->
            o.key to (o.values.indexOfFirst { it.first == o.default }.takeIf { it >= 0 } ?: 0)
        }
        info = "Todos restaurados para o padrão (${coreOptions.size} itens)"
    }
    MsgLine(info)
    Text(
        "A lista vem do núcleo (inclui todos os itens de cheat.dat / ini / fallback do conjunto pai). Alternar aplica imediatamente; a opção 0 geralmente é Disabled." +
            "Para adicionar/modificar cheats, vá em «edição ini».",
        fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
    )
}

/** ini 分块读取：返回 (前导文本, 每个 cheat 声明一个块)。 */
private fun readFbnIniBlocks(file: File): Pair<String, List<String>> {
    if (!file.isFile) return "" to emptyList()
    val preamble = StringBuilder()
    val blocks = ArrayList<String>()
    var cur: StringBuilder? = null
    for (line in file.readLines()) {
        val t = line.trimStart()
        if (t.startsWith("cheat ") || t == "cheat") {
            cur?.let { blocks.add(it.toString()) }
            cur = StringBuilder(line).append('\n')
        } else {
            val c = cur
            if (c != null) c.append(line).append('\n') else preamble.append(line).append('\n')
        }
    }
    cur?.let { blocks.add(it.toString()) }
    return preamble.toString() to blocks
}

private fun writeFbnIniBlocks(file: File, preamble: String, blocks: List<String>) {
    file.parentFile?.mkdirs()
    val sb = StringBuilder(preamble)
    for (b in blocks) {
        sb.append(b)
        if (!b.endsWith("\n")) sb.append('\n')
    }
    file.writeText(sb.toString())
}

/** ini 编辑模式：v70 的清单/导入/新增 + v71 的逐条编辑与删除。 */
@Composable
private fun FbnIniCheatsContent(engine: FbNeoEngine, cheatsDir: File, iniFile: File) {
    val context = LocalContext.current
    val driver = engine.currentDriverName
    var entries by remember(iniFile) { mutableStateOf(parseFbnCheatIni(iniFile)) }
    var selected by remember(iniFile) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var info by remember { mutableStateOf<String?>(null) }
    var expandedNum by remember(iniFile) { mutableStateOf<Int?>(null) }
    var showAddEntry by remember { mutableStateOf(false) }
    // ★ v71 编辑/删除
    var editBlockIdx by remember { mutableStateOf<Int?>(null) }

    // 打开时回放上次选择（跨启动持久化在 "fbn_cheats"）
    LaunchedEffect(iniFile, driver) {
        if (entries.isEmpty()) return@LaunchedEffect
        val map = HashMap<Int, Int>()
        try {
            val json = JSONObject(
                context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
                    .getString(driver, "{}") ?: "{}"
            )
            for (e in entries) {
                val v = json.optString(fbnCheatKey(driver, e), "")
                if (v.isNotEmpty()) {
                    val i = v.substringBefore(" - ").trim().toIntOrNull()
                    if (i != null && i in e.options.indices) {
                        map[e.num] = i
                        engine.setCoreOption(fbnCheatKey(driver, e), v)
                    }
                }
            }
        } catch (_: Throwable) {}
        selected = map
    }

    fun persist(e: CheatEntry, i: Int) {
        try {
            val prefs = context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
            val json = JSONObject(prefs.getString(driver, "{}") ?: "{}")
            json.put(fbnCheatKey(driver, e), "$i - ${e.options[i]}")
            prefs.edit().putString(driver, json.toString()).apply()
        } catch (_: Throwable) {}
    }

    if (driver.isBlank()) {
        Text("Jogo não carregado; não é possível ler os cheats.", fontSize = 13.sp)
        return
    }

    if (entries.isEmpty()) {
        Text(
            "Arquivo de cheats de ${driver} não encontrado.\n\n" +
                "Coloque o $driver.ini do pacote oficial de cheats em (dá para importar com o botão abaixo):\n" +
                "${iniFile.absolutePath}\n\n" +
                "Suporta o formato ini de cheats do FBNeo (cheat \"nome\" / default N / N \"texto da opção\", cpu, endereço, valor…). ",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        ImportCheatFileButton(cheatsDir, driver) { ok ->
            info = if (ok) "Importado: $driver.ini (vale ao reabrir este painel)" else "Falha na importação"
            if (ok) entries = parseFbnCheatIni(iniFile)
        }
        MsgLine(info)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(entries, key = { _, e -> e.num }) { _, e ->
            val selIdx = selected[e.num] ?: e.default
            val expanded = expandedNum == e.num
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(8.dp))
                    .clickable { expandedNum = if (expanded) null else e.num }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Opção ${selIdx.coerceIn(0, (e.options.size - 1).coerceAtLeast(0)) + 1}/${e.options.size}: ${e.options.getOrElse(selIdx) { "?" }}" +
                                if (expanded) "(clique para recolher)" else "(clique para expandir todas as ${e.options.size} opções)",
                            fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    MiniBtn("Alternar") {
                        val next = (selIdx + 1) % e.options.size
                        selected = selected + (e.num to next)
                        val v = "$next - ${e.options[next]}"
                        engine.setCoreOption(fbnCheatKey(driver, e), v)
                        persist(e, next)
                    }
                }
                if (expanded) {
                    e.options.forEachIndexed { oi, ot ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    selected = selected + (e.num to oi)
                                    val v = "$oi - $ot"
                                    engine.setCoreOption(fbnCheatKey(driver, e), v)
                                    persist(e, oi)
                                }
                                .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = oi == selIdx, onClick = {
                                selected = selected + (e.num to oi)
                                val v = "$oi - $ot"
                                engine.setCoreOption(fbnCheatKey(driver, e), v)
                                persist(e, oi)
                            })
                            Text(ot, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // ★ v71 编辑 / 删除（写回 ini，重启游戏后核心加载新定义）
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniBtn("Editar") { editBlockIdx = entries.indexOfFirst { it.num == e.num }.takeIf { it >= 0 } }
                        MiniBtn("Excluir", danger = true) {
                            try {
                                val (pre, blocks) = readFbnIniBlocks(iniFile)
                                val idx = entries.indexOfFirst { it.num == e.num }
                                if (idx in blocks.indices) {
                                    val nb = blocks.toMutableList()
                                    nb.removeAt(idx)
                                    writeFbnIniBlocks(iniFile, pre, nb)
                                    entries = parseFbnCheatIni(iniFile)
                                    info = "«${e.name}» excluído — vale ao reiniciar o jogo"
                                }
                            } catch (t: Throwable) { info = "Falha ao excluir: ${t.message}" }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniBtn("Restaurar todos os padrões") {
            val json = JSONObject()
            entries.forEach { e ->
                val v = "${e.default} - ${e.options.getOrElse(e.default) { "" }}"
                engine.setCoreOption(fbnCheatKey(driver, e), v)
                json.put(fbnCheatKey(driver, e), v)
            }
            try {
                context.getSharedPreferences("fbn_cheats", android.content.Context.MODE_PRIVATE)
                    .edit().putString(driver, json.toString()).apply()
            } catch (_: Throwable) {}
            selected = entries.associate { it.num to it.default }
            info = "Todos restaurados para o padrão (${entries.size} itens)"
        }
        ImportCheatFileButton(cheatsDir, driver) { ok ->
            info = if (ok) "Importado: $driver.ini (vale ao reabrir este painel)" else "Falha na importação"
            if (ok) entries = parseFbnCheatIni(iniFile)
        }
        MiniBtn("Adicionar item personalizado") { showAddEntry = true }
    }
    MsgLine(info)
    Text(
        "Modo de edição ini: adicionar/modificar/excluir grava no $driver.ini e o núcleo carrega ao reiniciar o jogo." +
            "Para interruptores com efeito imediato, volte em «lista do núcleo».",
        fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
    )

    // ★ v70 追加自定义条目对话框（FBNeo 官方 ini 语法）
    if (showAddEntry) {
        var enName by remember { mutableStateOf("Cheat personalizado") }
        var enAddr by remember { mutableStateOf("") }
        var enVal by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddEntry = false },
            confirmButton = {
                MiniBtn("Gravar no ini", filled = true) {
                    val a = cheatHexOrDec(enAddr)
                    val v = cheatHexOrDec(enVal)
                    if (a < 0 || v < 0 || a > 0xFFFFFFL || v > 0xFFL) {
                        info = "O endereço precisa ser 0x0–0xFFFFFF e o valor 0x0–0xFF (exemplo: endereço 0x815D70, valor 0x64)"
                        showAddEntry = false
                        return@MiniBtn
                    }
                    try {
                        iniFile.parentFile?.mkdirs()
                        val add = StringBuilder()
                        if (iniFile.isFile && iniFile.length() > 0) {
                            val cur = iniFile.readText()
                            if (!cur.endsWith("\n")) add.append('\n')
                        }
                        add.append("cheat \"${enName.trim().ifBlank { "Cheat personalizado" }}\"\n")
                        add.append("default 0\n")
                        add.append("0 \"Disabled\"\n")
                        add.append("1 \"Ativar\", 0, 0x${a.toString(16)}, 0x${v.toString(16)}\n")
                        iniFile.appendText(add.toString())
                        entries = parseFbnCheatIni(iniFile)
                        info = "«${enName.trim()}» adicionado — o núcleo carrega o novo item ao reiniciar o jogo"
                    } catch (t: Throwable) {
                        info = "Falha ao gravar: ${t.message}"
                    }
                    showAddEntry = false
                }
            },
            dismissButton = { MiniBtn("Cancelar") { showAddEntry = false } },
            title = { Text("Adicionar cheat personalizado (FBNeo)", fontSize = 14.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Adiciona ao $driver.ini: ao ativar, grava um valor fixo no endereço de memória (escrita de 8 bits).",
                        fontSize = 12.sp, color = Color(0xFF8FA0B5), lineHeight = 16.sp
                    )
                    OutlinedTextField(
                        value = enName, onValueChange = { enName = it },
                        label = { Text("Nome") }, singleLine = true
                    )
                    OutlinedTextField(
                        value = enAddr, onValueChange = { enAddr = it },
                        label = { Text("Endereço de memória (ex.: 0x815D70)") }, singleLine = true
                    )
                    OutlinedTextField(
                        value = enVal, onValueChange = { enVal = it },
                        label = { Text("Valor a gravar (ex.: 0x64 = 100)") }, singleLine = true
                    )
                }
            }
        )
    }

    // ★ v71 编辑既有条目对话框（原文编辑选项行，最大限度保留语法）
    editBlockIdx?.let { idx ->
        val blocks = remember(idx) { readFbnIniBlocks(iniFile).second }
        val block = blocks.getOrNull(idx)
        if (block == null) {
            editBlockIdx = null
        } else {
            // 从块中解析出名称 / default / 选项行
            val lines = block.lines().filter { it.isNotBlank() }
            val nameLine = lines.firstOrNull { it.trimStart().startsWith("cheat") } ?: ""
            val curName = quotedToken(nameLine, nameLine.indexOf('"').coerceAtLeast(0))?.first ?: ""
            val defLine = lines.firstOrNull { it.trimStart().startsWith("default") }
            val curDefault = defLine?.substringAfter("default")?.trim() ?: "0"
            val optionLines = lines.filter { it !== nameLine && it !== defLine }
                .filter { it.trimStart().firstOrNull()?.isDigit() == true }
            var edName by remember(idx) { mutableStateOf(curName) }
            var edDefault by remember(idx) { mutableStateOf(curDefault) }
            var edLines by remember(idx) { mutableStateOf(optionLines.joinToString("\n")) }
            AlertDialog(
                onDismissRequest = { editBlockIdx = null },
                confirmButton = {
                    MiniBtn("Salvar", filled = true) {
                        val name = edName.trim().ifBlank { "Sem nome" }
                        val def = edDefault.trim().toIntOrNull()?.coerceIn(0, 999) ?: 0
                        val body = edLines.trim()
                        if (body.isEmpty()) {
                            info = "A linha de opções não pode estar vazia (formato por linha: N \"texto da opção\", cpu, endereço, valor)"
                            return@MiniBtn
                        }
                        try {
                            val (pre, blks) = readFbnIniBlocks(iniFile)
                            val nb = blks.toMutableList()
                            val newBlock = buildString {
                                append("cheat \"").append(name).append("\"\n")
                                append("default ").append(def).append('\n')
                                append(body).append('\n')
                            }
                            if (idx in nb.indices) nb[idx] = newBlock else nb.add(newBlock)
                            writeFbnIniBlocks(iniFile, pre, nb)
                            entries = parseFbnCheatIni(iniFile)
                            info = "«$name» salvo — vale ao reiniciar o jogo"
                            editBlockIdx = null
                        } catch (t: Throwable) { info = "Falha ao salvar: ${t.message}" }
                    }
                },
                dismissButton = { MiniBtn("Cancelar") { editBlockIdx = null } },
                title = { Text("Editar item de cheat", fontSize = 14.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Depois de gravar no $driver.ini, reinicie o jogo para aplicar. Uma opção por linha: N \"texto\", cpu, endereço, valor (hexadecimal precisa do prefixo 0x).",
                            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
                        )
                        OutlinedTextField(
                            value = edName, onValueChange = { edName = it },
                            label = { Text("Nome do item") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = edDefault, onValueChange = { edDefault = it },
                            label = { Text("Número da opção padrão (0 = desligado)") }, singleLine = true
                        )
                        OutlinedTextField(
                            value = edLines, onValueChange = { edLines = it },
                            label = { Text("Linhas de opções (uma por linha)") }, minLines = 3, maxLines = 6
                        )
                    }
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// ★★ v71 街机（FBNeo 核心）PGM2 记忆卡 —— 核心选项 fbneo-pgm2-ic-p1..4 驱动。
//   上游 retro_pgm2_cards.cpp：卡目录 <saveDir>/fbneo/pgm2_memcards/，默认卡
//   <drv>_pN_default.pg2 自动建；"new" 核心自产时间戳卡并 SET_VARIABLE 回
//   latest_new_card_file；卡文件接受 .pg2/.bin（≤120 个/槽）。选卡后需在
//   进入选人画面之前生效。
// ---------------------------------------------------------------------------

@Composable
private fun FbnCardsContent(engine: FbNeoEngine, cardSlots: List<FbnCoreOption>) {
    val context = LocalContext.current
    var selected by remember(cardSlots) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var info by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<String?>(null) }

    val cardDir = remember(engine.saveDirPath) {
        engine.saveDirPath.takeIf { it.isNotBlank() }?.let { File(File(it, "fbneo"), "pgm2_memcards") }
    }

    // 回放持久化选择
    LaunchedEffect(cardSlots) {
        val map = HashMap<String, String>()
        try {
            val prefs = context.getSharedPreferences("fbn_cards", android.content.Context.MODE_PRIVATE)
            for (o in cardSlots) {
                val v = prefs.getString(o.key, null) ?: continue
                if (o.values.any { it.first == v }) {
                    map[o.key] = v
                    engine.setCoreOption(o.key, v)
                }
            }
        } catch (_: Throwable) {}
        selected = map
    }

    fun persist(key: String, v: String) {
        try {
            context.getSharedPreferences("fbn_cards", android.content.Context.MODE_PRIVATE)
                .edit().putString(key, v).apply()
        } catch (_: Throwable) {}
    }

    fun apply(opt: FbnCoreOption, v: String) {
        engine.setCoreOption(opt.key, v)
        persist(opt.key, v)
        selected = selected + (opt.key to v)
        info = when {
            v == "new" -> "Novo card criado — o núcleo muda automaticamente para o «arquivo de card novo mais recente» e o insere"
            v == "empty" -> "Ejetado (slot vazio)"
            v == "temporary" -> "Usar card temporário (memory card, expira ao sair)"
            v.startsWith("/") -> "Card escolhido: ${File(v).name}"
            else -> "Aplicado: $v"
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            "Cartão IC da placa PGM2 (KOV2 / Oriental Legend 2 / KOV3 etc.)." +
                (cardDir?.let { " · Diretório de cards: ${it.absolutePath}" } ?: ""),
            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
        )
        Spacer(Modifier.padding(2.dp))
        for (opt in cardSlots) {
            val (fixed, files) = splitFbnCardValues(opt)
            val slotLabel = opt.key.substringAfterLast("fbneo-pgm2-ic-").uppercase()
            val cur = selected[opt.key] ?: opt.default
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    "Memory card de $slotLabel — " + when {
                        cur == "empty" -> "Slot vazio"
                        cur == "temporary" -> "Card temporário"
                        cur == "default" -> "Card padrão"
                        cur == "new" -> "Criando card…"
                        cur == "latest_new_card_file" -> "Card novo mais recente"
                        cur.startsWith("/") -> File(cur).name
                        else -> cur
                    },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniBtn("Slot vazio") { apply(opt, "empty") }
                    MiniBtn("Card padrão") { apply(opt, "default") }
                    MiniBtn("Card temporário") { apply(opt, "temporary") }
                    MiniBtn("Criar card") { apply(opt, "new") }
                    MiniBtn("Card novo mais recente") { apply(opt, "latest_new_card_file") }
                    MiniBtn("Escolher card (${files.size})") { pickFor = opt.key }
                }
            }
            Spacer(Modifier.padding(2.dp))
        }
        MsgLine(info)
        HintBar("O núcleo salva o card atual automaticamente a cada troca; um card novo só entra na lista de «Escolher card» na próxima inicialização (nesta sessão, use o «card novo mais recente»); é recomendável escolher o card antes da tela de seleção de personagens.")
    }

    pickFor?.let { key ->
        val opt = cardSlots.firstOrNull { it.key == key } ?: run { pickFor = null; null }
        if (opt != null) {
            val (_, files) = splitFbnCardValues(opt)
            AlertDialog(
                onDismissRequest = { pickFor = null },
                confirmButton = { MiniBtn("Fechar", filled = true) { pickFor = null } },
                title = { Text("Escolher card ${opt.key.substringAfterLast("fbneo-pgm2-ic-").uppercase()}", fontSize = 14.sp) },
                text = {
                    if (files.isEmpty()) {
                        Text("Ainda não há arquivos de card — toque em «Criar card» para criar um, ou use o «Card padrão» para o card criado pelo próprio núcleo.", fontSize = 13.sp)
                    } else {
                        LazyColumn(Modifier.heightIn(max = dlgPickMax())) {
                            itemsIndexed(files) { _, (path, label) ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        apply(opt, path)
                                        pickFor = null
                                    }.padding(horizontal = 4.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PickDot(checked = (selected[opt.key] ?: opt.default) == path)
                                    Text(label.ifBlank { File(path).name }, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// ★★ v71 afbn 核心（改版街机）金手指 —— libarcade.so 原生金手指引擎，
//   nativeCheatGetList JSON 协议（与 libpgm3 同族；解析容错）。
// ---------------------------------------------------------------------------

@Composable
private fun AfbnCheatsContent(engine: AfbnEngine) {
    var raw by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var expandedIdx by remember { mutableStateOf<Int?>(null) }

    fun refresh() { raw = engine.cheatListJson() }
    LaunchedEffect(Unit) { refresh() }

    // 容错解析：entries/cheats/list 数组或顶层数组；name/desc/title，options/opts/values，selected/current/cur
    val parsed = remember(raw) {
        val list = ArrayList<Triple<Int, String, List<String>>>() // (idx, name, options)
        val selMap = HashMap<Int, Int>()
        var note = ""
        val r = raw
        try {
            if (r == null || r.isBlank()) {
                note = "null"
            } else {
                val trimmed = r.trimStart()
                val arr: org.json.JSONArray? = if (trimmed.startsWith("[")) {
                    try { org.json.JSONArray(r) } catch (_: Throwable) { null }
                } else {
                    JSONObject(r).let { o ->
                        o.optJSONArray("entries") ?: o.optJSONArray("cheats")
                            ?: o.optJSONArray("list") ?: o.optJSONArray("cheatlist")
                    }
                }
                if (arr == null) {
                    note = "raw"
                } else {
                    for (i in 0 until arr.length()) {
                        val e = arr.optJSONObject(i)
                        if (e != null) {
                            val name = e.optString("name", e.optString("desc", e.optString("title", "")))
                            val opts = ArrayList<String>()
                            val oa = e.optJSONArray("options") ?: e.optJSONArray("opts") ?: e.optJSONArray("values")
                            if (oa != null) {
                                for (j in 0 until oa.length()) {
                                    val s = oa.optString(j)
                                    if (s.isNotEmpty()) opts.add(s)
                                }
                            }
                            list.add(Triple(i, name, opts))
                            selMap[i] = e.optInt("selected", e.optInt("current", e.optInt("cur", 0)))
                        } else {
                            val s = arr.optString(i)
                            if (s.isNotEmpty()) list.add(Triple(i, s, emptyList()))
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            note = "error"
        }
        Triple(list, selMap, note)
    }
    val entries = parsed.first
    val selectedMap = parsed.second
    val note = parsed.third

    if (raw == null || note == "null") {
        Text(
            "O núcleo não retornou a lista de cheats (sessão não iniciada ou núcleo não carregou os cheats). O núcleo afbn procura automaticamente " +
                "cheat.dat / <driver>.ini e outros arquivos oficiais de cheats.",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        return
    }
    if (note == "raw" || note == "error") {
        Text("O núcleo retornou um formato de lista irreconhecível:", fontSize = 13.sp)
        Text(
            raw!!.take(600),
            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
        )
        return
    }
    if (entries.isEmpty()) {
        Text("Este jogo não tem itens de cheat (o núcleo retornou uma lista vazia).", fontSize = 13.sp)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(entries) { _, (idx, name, opts) ->
            val selIdx = selectedMap[idx] ?: 0
            val expanded = expandedIdx == idx
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(8.dp))
                    .clickable { expandedIdx = if (expanded) null else idx }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "Item $idx" }, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (opts.isNotEmpty()) {
                            Text(
                                "Opção ${selIdx.coerceIn(0, opts.size - 1) + 1}/${opts.size}: ${opts.getOrElse(selIdx.coerceIn(0, (opts.size - 1).coerceAtLeast(0))) { "?" }}" +
                                    if (expanded) "(clique para recolher)" else "(clique para expandir todas as ${opts.size} opções)",
                                fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (opts.size > 1) {
                        MiniBtn("Alternar") {
                            val next = (selIdx + 1) % opts.size
                            val ok = engine.cheatSetOption(idx, next)
                            info = if (ok) null else "Falha ao aplicar (item $idx)"
                            refresh()
                        }
                    }
                }
                if (expanded && opts.isNotEmpty()) {
                    opts.forEachIndexed { oi, ot ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    val ok = engine.cheatSetOption(idx, oi)
                                    info = if (ok) null else "Falha ao aplicar (item $idx)"
                                    refresh()
                                }
                                .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = oi == selIdx, onClick = {
                                val ok = engine.cheatSetOption(idx, oi)
                                info = if (ok) null else "Falha ao aplicar (item $idx)"
                                refresh()
                            })
                            Text(ot, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    MiniBtn("Restaurar todos os padrões") {
        engine.cheatResetAll()
        info = "Todos restaurados para o padrão"
        refresh()
    }
    MsgLine(info)
}

// ---------------------------------------------------------------------------
// ★★ v71 afbn 核心 PGM2 记忆卡 —— 参考 APK 插卡菜单同源 JNI
//   （nativePgm2* 家族：建卡核心自产 p<槽>_memorycard_<时间戳>.pg2，
//   内置 blank_kov2nl/orleg2 卡模板；接受 .pg2/.bin/.mem/.fc）。
// ---------------------------------------------------------------------------

/** 递归收集 JSON 里全部字符串（卡清单协议容错）。 */
private fun collectJsonStrings(o: Any?, out: ArrayList<String>) {
    when (o) {
        is JSONObject -> {
            val it = o.keys()
            while (it.hasNext()) collectJsonStrings(o.opt(it.next()), out)
        }
        is org.json.JSONArray -> for (i in 0 until o.length()) collectJsonStrings(o.opt(i), out)
        is String -> if (o.isNotBlank()) out.add(o)
    }
}

@Composable
private fun AfbnCardsContent(engine: AfbnEngine) {
    var tick by remember { mutableStateOf(0) }
    var info by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<Int?>(null) }

    val slots = remember(tick) {
        try { if (engine.pgm2CardSupported()) engine.pgm2MaxCardSlots() else 0 } catch (_: Throwable) { 0 }
    }

    if (slots <= 0) {
        Text(
            "Este jogo não suporta memory card (só jogos de placa PGM2: KOV2 / Oriental Legend 2 / KOV3 etc.).",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        return
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            "Cartão IC da placa PGM2 — o progresso de generais/personagens fica no cartão IC. O núcleo gerencia os arquivos de card automaticamente (ao criar um card, ele gera" +
                " p<slot>_memorycard_<timestamp>.pg2, com modelo embutido). Primeiro crie ou escolha um card e depois insira-o.",
            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
        )
        Spacer(Modifier.padding(3.dp))
        for (s in 0 until slots) {
            val status = remember(tick, s) { engine.pgm2CardStatus(s) }
            val enabled = remember(tick, s) { try { engine.pgm2IsCardEnabled(s) } catch (_: Throwable) { false } }
            val path = remember(tick, s) { engine.pgm2CardPath(s) }
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    "Memory card P${s + 1}" + when {
                        enabled -> "(inserido)"
                        path != null -> "(escolhido, não inserido)"
                        status != 0 -> "(ocupado)"
                        else -> "(vazio)"
                    },
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
                Text(
                    path?.let { File(it).name } ?: "Nenhum card escolhido",
                    fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniBtn("Criar card") {
                        val e = engine.pgm2CreateCard(s)
                        info = e ?: "Card criado (P${s + 1}): ${engine.pgm2CardPath(s)?.let { f -> File(f).name } ?: ""} — toque em «Inserir card» para ativar"
                        tick += 1
                    }
                    MiniBtn("Escolher card") { pickFor = s }
                    if (enabled) {
                        MiniBtn("Ejetar card") {
                            val e = engine.pgm2EjectCard(s)
                            info = e ?: "Card ejetado (P${s + 1})"
                            tick += 1
                        }
                    } else {
                        MiniBtn("Inserir card") {
                            val e = engine.pgm2InsertCard(s)
                            info = e ?: "Card inserido (P${s + 1})"
                            tick += 1
                        }
                    }
                    MiniBtn("Salvar card") {
                        val e = engine.pgm2SaveCard(s)
                        info = e ?: "Card salvo (P${s + 1})"
                        tick += 1
                    }
                }
            }
            Spacer(Modifier.padding(2.dp))
        }
        MsgLine(info)
    }

    pickFor?.let { slot ->
        val files = remember(slot, tick) {
            val out = ArrayList<String>()
            val rawJson = engine.pgm2ListCardFilesJson(slot)
            if (rawJson != null) {
                try {
                    collectJsonStrings(if (rawJson.trimStart().startsWith("[")) org.json.JSONArray(rawJson) else JSONObject(rawJson), out)
                } catch (_: Throwable) {}
            }
            // 过滤出像卡文件的条目；无路径的裸文件名尝试用核心数据目录的 memcard/ 拼全路径
            val dirs = listOfNotNull(
                org.libsdl.app.SDLActivity.datapath.takeIf { it.isNotBlank() }?.let { File(File(it, "memcard").absolutePath) },
                org.libsdl.app.SDLActivity.romdatapath.takeIf { it.isNotBlank() }?.let { File(File(it, "memcard").absolutePath) }
            )
            val seen = LinkedHashSet<String>()
            for (s0 in out) {
                val t = s0.trim()
                if (t.contains("/")) { seen.add(t); continue }
                if (listOf(".pg2", ".bin", ".mem", ".fc").any { t.lowercase().endsWith(it) }) {
                    val full = dirs.firstOrNull { File(it, t).isFile }?.let { File(it, t).absolutePath } ?: t
                    seen.add(full)
                }
            }
            seen.toList()
        }
        AlertDialog(
            onDismissRequest = { pickFor = null },
            confirmButton = { MiniBtn("Fechar", filled = true) { pickFor = null } },
            title = { Text("Escolher memory card P${slot + 1}", fontSize = 14.sp) },
            text = {
                if (files.isEmpty()) {
                    Text("O núcleo não retornou a lista de arquivos de card — primeiro «Criar card».", fontSize = 13.sp)
                } else {
                    LazyColumn(Modifier.heightIn(max = dlgPickMax())) {
                        itemsIndexed(files) { _, f ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    val err = engine.pgm2SelectCardPath(slot, f)
                                    info = err ?: "Card escolhido (P${slot + 1}): ${File(f).name} — toque em «Inserir card» para ativar"
                                    pickFor = null
                                    tick += 1
                                }.padding(horizontal = 4.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PickDot(checked = engine.pgm2CardPath(slot) == f)
                                Text(File(f).name, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        )
    }
}

/** SAF 导入：用户选一个 .ini / .dat → 复制为 <cheatsDir>/<driver>.ini。 */
@Composable
private fun ImportCheatFileButton(
    cheatsDir: File,
    driver: String,
    onResult: (Boolean) -> Unit
) {
    ImportToButton(File(cheatsDir, "$driver.ini"), "Importar arquivo de cheats", onResult)
}

/** ★ v70 通用 SAF 导入（复制用户所选文件到 [dst]）。 */
@Composable
private fun ImportToButton(
    dst: File,
    label: String,
    onResult: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        var ok = false
        try {
            dst.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                dst.outputStream().use { input.copyTo(it) }
            }
            ok = dst.length() > 0
        } catch (_: Throwable) {
            ok = false
        }
        onResult(ok)
    }
    MiniBtn(label) { launcher.launch("*/*") }
}

// ---------------------------------------------------------------------------
// 三国战记3HD（PGM3）金手指（核心原生 JSON 协议）
// ---------------------------------------------------------------------------

@Composable
private fun Pgm3CheatsContent(engine: Pgm3Engine) {
    var raw by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    // ★ v70：展开查看全部选项
    var expandedIdx by remember { mutableStateOf<Int?>(null) }

    fun refresh() { raw = engine.cheatListJson() }
    LaunchedEffect(Unit) { refresh() }

    // 简易 JSON 提取（org.json）
    val entries = remember(raw) {
        val list = ArrayList<Triple<Int, String, List<String>>>() // entry, name, options
        try {
            val obj = JSONObject(raw ?: return@remember list)
            val arr = obj.optJSONArray("entries") ?: return@remember list
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val opts = ArrayList<String>()
                val oa = e.optJSONArray("options")
                if (oa != null) for (j in 0 until oa.length()) opts.add(oa.optString(j))
                list.add(Triple(i, e.optString("name"), opts))
            }
        } catch (_: Throwable) {}
        list
    }
    val selected = remember(raw) {
        val map = HashMap<Int, Int>()
        try {
            val obj = JSONObject(raw ?: return@remember map)
            val arr = obj.optJSONArray("entries") ?: return@remember map
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                map[i] = e.optInt("selected", 0)
            }
        } catch (_: Throwable) {}
        map
    }

    if (raw == null) {
        Text(
            "O núcleo não retornou a lista de cheats.\n\nColoque o ini de cheats do kov3hd em:\n" +
                (engine.cheatIniFile()?.absolutePath ?: "<PGM3>/cheats/kov3hd.ini") +
                "\n(é normal o arquivo não existir — depois de colocar, basta entrar novamente no jogo para carregar)",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        // ★ v70：直接导入 kov3hd 金手指 ini（无需手动找目录）
        engine.cheatIniFile()?.let { dst ->
            ImportToButton(dst, "Importar ini de cheats do kov3hd") { ok ->
                info = if (ok) "Importado — saia e entre novamente no jogo para o núcleo carregar os novos cheats" else "Falha na importação"
            }
        }
        MsgLine(info)
        return
    }
    if (entries.isEmpty()) {
        Text("O ini atual não tem itens utilizáveis (ou todos foram considerados declarações inválidas pelo núcleo).", fontSize = 13.sp)
        engine.cheatIniFile()?.let { dst ->
            ImportToButton(dst, "Importar ini de cheats do kov3hd") { ok ->
                info = if (ok) "Importado — saia e entre novamente no jogo para o núcleo carregar os novos cheats" else "Falha na importação"
            }
        }
        MsgLine(info)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(entries) { _, (idx, name, opts) ->
            val selIdx = selected[idx] ?: 0
            val expanded = expandedIdx == idx
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(8.dp))
                    // ★ v70：点条目 = 展开/收起全部选项（与 FBN 同样：此前每条只露当前一个选项）
                    .clickable { expandedIdx = if (expanded) null else idx }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "Item $idx" }, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Opção ${selIdx + 1}/${opts.size}: ${opts.getOrElse(selIdx) { "?" }}" +
                                if (expanded) "(clique para recolher)" else "(clique para expandir todas as ${opts.size} opções)",
                            fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    MiniBtn("Alternar") {
                        val next = (selIdx + 1) % opts.size.coerceAtLeast(1)
                        val ok = engine.cheatSetOption(idx, next)
                        info = if (ok) null else "Falha ao aplicar (item $idx)"
                        refresh()
                    }
                }
                if (expanded) {
                    // ★ v70：全部选项直选（radio）
                    opts.forEachIndexed { oi, ot ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    val ok = engine.cheatSetOption(idx, oi)
                                    info = if (ok) null else "Falha ao aplicar (item $idx)"
                                    refresh()
                                }
                                .padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = oi == selIdx,
                                onClick = {
                                    val ok = engine.cheatSetOption(idx, oi)
                                    info = if (ok) null else "Falha ao aplicar (item $idx)"
                                    refresh()
                                }
                            )
                            Text(ot, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniBtn("Restaurar todos os padrões") {
            engine.cheatResetAll()
            info = "Todos restaurados para o padrão"
            refresh()
        }
        // ★ v70：导入 kov3hd 金手指 ini（覆盖后需重进游戏让核心重新解析）
        engine.cheatIniFile()?.let { dst ->
            ImportToButton(dst, "Importar ini de cheats") { ok ->
                info = if (ok) "Importado — saia e entre novamente no jogo para o núcleo carregar os novos cheats" else "Falha na importação"
            }
        }
    }
    MsgLine(info)
}

// ---------------------------------------------------------------------------
// 三国战记3HD（PGM3）虚拟插卡
// ---------------------------------------------------------------------------

@Composable
private fun Pgm3CardsContent(engine: Pgm3Engine) {
    var tick by remember { mutableStateOf(0) } // 状态刷新器
    var info by remember { mutableStateOf<String?>(null) }
    var showNewCardFor by remember { mutableStateOf<Int?>(null) }
    var showPickFor by remember { mutableStateOf<Int?>(null) }

    val cards = remember(tick) { engine.listCardFiles() }

    fun act(player: Int, action: String) {
        when (action) {
            "insert" -> { val e = engine.insertCard(player); info = e ?: "Card de 1P/2P inserido (P${player + 1})"; tick += 1 }
            "eject" -> { val e = engine.ejectCard(player); info = e ?: "Card ejetado (P${player + 1})"; tick += 1 }
            "save" -> { val e = engine.saveCard(player); info = e ?: "Card salvo (P${player + 1})"; tick += 1 }
            else -> {}
        }
    }

    Column(Modifier.fillMaxWidth()) {
        // ★ v74 卡目录一行常显（外部放卡文件的入口），使用说明折叠进 HintBar
        Text(
            "Diretório de cards:" + (engine.memcardDir()?.absolutePath ?: "Não pronto"),
            fontSize = 10.sp, color = Color(0xFF6E8299), lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        HintBar(
            "O progresso de generais/equipamentos/méritos fica no cartão IC (memory card): primeiro crie ou escolha um card e depois insira-o; o save dentro do jogo grava automaticamente no arquivo do card," +
                "e o card escolhido é inserido automaticamente na próxima inicialização. Arquivos de card já existentes (qualquer extensão) colocados no diretório de cards acima aparecem em «Escolher card» e podem ser usados."
        )
        Spacer(Modifier.padding(2.dp))
        for (p in 0..1) {
            val status = engine.cardStatus(p)
            val inserted = status and 0x2 != 0
            val hasCard = status != 0
            val path = engine.cardPath(p)
            val persisted = engine.persistedCardChoice(p)
            Row(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Memory card P${p + 1}" + when {
                            inserted -> "(inserido)"
                            hasCard -> "(escolhido, não inserido)"
                            else -> "(vazio)"
                        },
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        (path?.takeIf { it.isNotBlank() }?.let { File(it).name } ?: "Nenhum card escolhido") +
                            (if (persisted != null) " · insere automaticamente ao ligar" else ""),
                        fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniBtn("Criar card") { showNewCardFor = p }
                    MiniBtn("Escolher card") { showPickFor = p }
                    if (inserted) {
                        MiniBtn("Ejetar card") { act(p, "eject") }
                    } else {
                        MiniBtn("Inserir card") {
                            val e = engine.insertCard(p)
                            info = e ?: "Card inserido (P${p + 1})"
                            if (e == null) engine.persistCardChoice(p, engine.cardPath(p))
                            tick++
                        }
                    }
                    MiniBtn("Salvar card") { act(p, "save") }
                }
            }
            Spacer(Modifier.padding(2.dp))
        }
        MsgLine(info)

        if (cards.isNotEmpty()) {
            Text("O diretório de memory cards tem ${cards.size} arquivo(s) de card (para escolher um card, veja o botão «Escolher card» de cada jogador)", fontSize = 11.sp, color = Color(0xFF8FA0B5))
        }

        // 新建卡
        showNewCardFor?.let { p ->
            // ★ v73 默认卡名对齐参考实现（Pgm3CardDialog：1p_yyyyMMddHHmm，.bin 由引擎自动补）
            var name by remember(p) {
                mutableStateOf(
                    "${p + 1}p_" + java.text.SimpleDateFormat("yyyyMMddHHmm", java.util.Locale.US)
                        .format(java.util.Date())
                )
            }
            AlertDialog(
                onDismissRequest = { showNewCardFor = null },
                confirmButton = {
                    MiniBtn("Criar", filled = true) {
                        val err = engine.createCard(p, name)
                        info = err ?: ("Card criado e escolhido (P${p + 1}):" +
                            (engine.cardPath(p)?.let { File(it).name } ?: "") +
                            " — toque em «Inserir card» para ativar")
                        if (err == null) engine.persistCardChoice(p, engine.cardPath(p))
                        showNewCardFor = null
                        tick++
                    }
                },
                dismissButton = { MiniBtn("Cancelar") { showNewCardFor = null } },
                title = { Text("Criar memory card P${p + 1}", fontSize = 14.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Nome do card (adiciona .bin e a marca de jogador 1p_/2p_ automaticamente)") },
                            singleLine = true
                        )
                        Text(
                            "Arquivos de card já existentes, com qualquer extensão (.bin / .memcard / .sav…), colocados no diretório de memory cards acima aparecem em «Escolher card» e podem ser usados.",
                            fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
                        )
                    }
                }
            )
        }

        // 选卡（列出记忆卡目录文件）
        showPickFor?.let { p ->
            AlertDialog(
                onDismissRequest = { showPickFor = null },
                confirmButton = { MiniBtn("Fechar", filled = true) { showPickFor = null } },
                title = { Text("Escolher memory card P${p + 1}", fontSize = 14.sp) },
                text = {
                    if (cards.isEmpty()) {
                        Text("Ainda não há arquivos de card no diretório de memory cards — primeiro «Criar card» ou coloque arquivos de card existentes no diretório de memory cards.", fontSize = 13.sp)
                    } else {
                        LazyColumn(Modifier.heightIn(max = dlgPickMax())) {
                            itemsIndexed(cards) { _, f ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        val err = engine.selectCard(p, f)
                                        info = err ?: "Card escolhido (P${p + 1}): ${f.name} — toque em «Inserir card» para ativar"
                                        if (err == null) engine.persistCardChoice(p, f.absolutePath)
                                        showPickFor = null
                                        tick++
                                    }.padding(horizontal = 4.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PickDot(checked = engine.cardPath(p) == f.absolutePath)
                                    Column {
                                        Text(f.name, fontSize = 13.sp)
                                        Text(
                                            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                                                .format(java.util.Date(f.lastModified())) +
                                            (if (f.length() < 1024) " · ${f.length()}B" else " · ${f.length() / 1024}KB"),
                                            fontSize = 11.sp, color = Color(0xFF8FA0B5)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Wii U（Cemu）金手指 —— Cemu-AZ 原生引擎（NativeCheats）
// ---------------------------------------------------------------------------

@Composable
private fun CemuCheatsContent(engine: CemuEngine) {
    var msg by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf(-1) }
    var enabled by remember { mutableStateOf<List<Boolean>>(emptyList()) }

    fun reload() {
        try {
            NativeCheats.reloadCheats()
            val n = NativeCheats.getCheatCount()
            count = n
            enabled = (0 until n).map { NativeCheats.isCheatEnabled(it) }
        } catch (t: Throwable) {
            count = -1
            msg = "Falha ao ler: ${t.message}"
        }
    }
    LaunchedEffect(Unit) { reload() }

    when {
        count < 0 -> Text(msg ?: "Motor de cheats não pronto.", fontSize = 13.sp)
        count == 0 -> Text(
            "O jogo atual não tem cheats disponíveis.\n\nCheats do Cemu = txt de regras do jogo (formato Cemu-AZ), em:" +
                "\n<dados do app>/cemu/gameProfiles/\n(nomeado pelo titleId do jogo; reabra este painel após reiniciar o jogo)",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(enabled) { i, on ->
                val name = try { NativeCheats.getCheatName(i) } catch (_: Throwable) { null } ?: "Item $i"
                val comment = try { NativeCheats.getCheatComment(i) } catch (_: Throwable) { null }
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0x14203040), RoundedCornerShape(8.dp))
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = on, onCheckedChange = { v ->
                        try { NativeCheats.setCheatEnabled(i, v) } catch (_: Throwable) {}
                        enabled = enabled.toMutableList().also { it[i] = v }
                    })
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (!comment.isNullOrBlank()) {
                            Text(comment, fontSize = 11.sp, color = Color(0xFF8FA0B5), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    MiniBtn("Recarregar cheats") { reload() }
    MsgLine(msg)
}

// ---------------------------------------------------------------------------
// ★★ v69 全核心 RAM 金手指（RetroArch 同款：.cht 文件 + 每帧补丁）
//
// 覆盖核心：NES(fceux 总线) / SFC(snes9x) / GB·GBA(mgba) / MD(genesis_plus_gx)
// / PCE(geargrafx) / PSX(pcsx_rearmed) / DC(flycast) / NDS(melonDS)。
// 补丁经 RamCheatEngine.pushCheatPatchList 下发，核心每帧 runFrame 前重放
// （游戏改写 RAM 也会被再补上 —— 无限血/无限币标准做法，布局见
// core/jni/shared/cheat_engine.h）。
// ---------------------------------------------------------------------------

/** 单条 RAM 金手指（.cht 里的一条 cheatN_*）。 */
data class RamCheat(
    val index: Int,
    val desc: String,
    val address: Long,
    val value: Int,
    val size: Int,        // 1/2/4 字节（小端）
    val mask: Int,        // 0 = 整段写；否则按位读-改-写
    val enabledInFile: Boolean,
    val supported: Boolean
)

private fun chtNumber(s: String): Long = try {
    val t = s.trim().removeSuffix("L")
    when {
        t.startsWith("0x") || t.startsWith("0X") -> t.substring(2).toLong(16)
        t.startsWith("$") -> t.substring(1).toLong(16)
        else -> t.toLong()
    }
} catch (_: Throwable) { -1L }

/** 解析 RetroArch 格式 .cht（cheats = N / cheatI_desc / _enable / _address / _value / _memory_search_size / _address_bit_position / _cheat_type）。 */
fun parseRetroArchCht(file: File): List<RamCheat> {
    if (!file.isFile) return emptyList()
    // index -> 字段表（RetroArch 写出的字段顺序不固定，逐行收集）
    val rows = HashMap<Int, HashMap<String, String>>()
    try {
        file.readLines().forEach { raw ->
            val line = raw.trim()
            val m = Regex("^cheat(\\d+)_([A-Za-z_]+)\\s*=\\s*(.+)$").find(line) ?: return@forEach
            val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
            rows.getOrPut(idx) { HashMap() }[m.groupValues[2].lowercase()] = m.groupValues[3].trim()
        }
    } catch (_: Throwable) {
        // 坏行忽略（返回已解析部分）
    }
    return rows.keys.sorted().mapNotNull { i ->
        val f = rows[i] ?: return@mapNotNull null
        val desc = f["desc"]?.removePrefix("\"")?.removeSuffix("\"") ?: "Cheat $i"
        val addr = chtNumber(f["address"] ?: return@mapNotNull null)
        if (addr < 0) return@mapNotNull null
        val value = chtNumber(f["value"] ?: "0").toInt()
        val sizeFromCht = (chtNumber(f["memory_search_size"] ?: "0")).toInt()
        val size = when (sizeFromCht) { 1 -> 2; 2 -> 4; else -> 1 } // 0=1B,1=2B,2=4B
        val mask = (chtNumber(f["address_bit_position"] ?: "0")).toInt()
            .let { if (it in 1..0xFFFFFF) it else 0 }
        val type = (chtNumber(f["cheat_type"] ?: "1")).toInt()
        RamCheat(
            index = i, desc = desc, address = addr, value = value, size = size, mask = mask,
            enabledInFile = (f["enable"] ?: "").equals("true", true) ||
                (f["enable"] ?: "") == "1",
            supported = type == 1  // 1 = CHEAT_TYPE_STANDARD（普通 RAM poke）
        )
    }
}

/**
 * 总线地址 → 核心内存区域偏移（各核心 retro_get_memory_data(SYSTEM_RAM)
 * 的基址约定不同；越界条目原生侧会静默跳过，这里尽量归一到能命中的偏移）。
 */
fun normalizeCheatAddress(platform: GamePlatform, addr: Long): Int {
    val a = addr
    return when (platform) {
        // snes9x SYSTEM_RAM = WRAM 128KB（$7E0000 起）；0x0000-0x1FFFF 直映
        GamePlatform.SFC -> when {
            a in 0x7E0000L until 0x800000L -> (a - 0x7E0000L).toInt()
            else -> a.toInt()
        }
        // mgba：GB WRAM $C000-$DFFF（E000 echo）；GBA EWRAM $02000000 / IWRAM $03000000
        GamePlatform.GB -> when {
            a in 0xC000L until 0xE000L -> (a - 0xC000L).toInt()
            a in 0xE000L until 0xF000L -> (a - 0xE000L).toInt()
            else -> a.toInt()
        }
        GamePlatform.GBA -> when {
            a in 0x02000000L until 0x02040000L -> (a - 0x02000000L).toInt()
            a in 0x03000000L until 0x03008000L -> (a - 0x03000000L).toInt()
            else -> a.toInt()
        }
        // genesis_plus_gx：68K work RAM 64KB（$FF0000 起）
        GamePlatform.MD -> when {
            a in 0xFF0000L until 0x1000000L -> (a - 0xFF0000L).toInt()
            else -> a.toInt()
        }
        // geargrafx：主 RAM 8KB（$1F0000 起）
        GamePlatform.PCE -> when {
            a in 0x1F0000L until 0x1F2000L -> (a - 0x1F0000L).toInt()
            else -> a.toInt()
        }
        // pcsx_rearmed：主 RAM 2MB；cht 地址常带 KUSEG 基址 0x80000000
        GamePlatform.PSX -> when {
            a >= 0x80000000L -> (a and 0x1FFFFFFFL).toInt()
            else -> a.toInt()
        }
        // melonDS：DS 主 RAM 4MB（$02000000 起）
        GamePlatform.NDS -> when {
            a in 0x02000000L until 0x02400000L -> (a - 0x02000000L).toInt()
            else -> a.toInt()
        }
        // flycast / NES(fceux 总线) / 其他：原样（越界由原生侧跳过）
        else -> a.toInt()
    }
}

/** 组装补丁列表（5 Int 一组：enabled / 偏移 / 值 / 字节数 / 位掩码）。 */
private fun buildRamPatchList(
    entries: List<RamCheat>,
    enabled: Map<Int, Boolean>,
    platform: GamePlatform
): IntArray {
    val out = ArrayList<Int>(entries.size * 5)
    for (e in entries) {
        if (!e.supported) continue
        val on = enabled[e.index] ?: e.enabledInFile
        out.add(if (on) 1 else 0)
        out.add(normalizeCheatAddress(platform, e.address))
        out.add(e.value)
        out.add(e.size)
        out.add(e.mask)
    }
    return out.toIntArray()
}

/** 每游戏持久化（SharedPreferences "ram_cheats"，值 = {条目下标: 开关}）。 */
fun loadRamCheatEnabled(context: android.content.Context, cheatKey: String): Map<Int, Boolean> {
    if (cheatKey.isBlank()) return emptyMap()
    return try {
        val json = JSONObject(
            context.getSharedPreferences("ram_cheats", android.content.Context.MODE_PRIVATE)
                .getString(cheatKey, "{}") ?: "{}"
        )
        val map = HashMap<Int, Boolean>()
        for (k in json.keys()) {
            val i = k.toIntOrNull() ?: continue
            map[i] = json.optBoolean(k, false)
        }
        map
    } catch (_: Throwable) { emptyMap() }
}

fun saveRamCheatEnabled(
    context: android.content.Context, cheatKey: String, enabled: Map<Int, Boolean>
) {
    if (cheatKey.isBlank()) return
    try {
        val json = JSONObject()
        for ((k, v) in enabled) json.put(k.toString(), v)
        context.getSharedPreferences("ram_cheats", android.content.Context.MODE_PRIVATE)
            .edit().putString(cheatKey, json.toString()).apply()
    } catch (_: Throwable) {}
}

/** cheat 文件路径（<filesDir>/cheats/<cheatKey>.cht）。 */
fun ramCheatFile(context: android.content.Context, cheatKey: String): File {
    val safe = cheatKey.ifBlank { "game" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
    return File(File(context.filesDir, "cheats").apply { mkdirs() }, "$safe.cht")
}

/**
 * 游戏加载后自动重放上次的 RAM 金手指（EmulatorScreen LaunchedEffect 调）。
 * 无 cheat 文件也必须下发一次空列表 —— 核心引擎是跨游戏复用的单例，
 * 不清空会把上一局的补丁漏进这一局。
 */
fun pushPersistedRamCheats(
    context: android.content.Context,
    cheatKey: String,
    engine: RamCheatEngine,
    platform: GamePlatform
) {
    val entries = parseRetroArchCht(ramCheatFile(context, cheatKey))
    val enabled = loadRamCheatEnabled(context, cheatKey)
    try { engine.pushCheatPatchList(buildRamPatchList(entries, enabled, platform)) } catch (_: Throwable) {}
}

/**
 * 把条目表写回 RetroArch 格式 .cht（★ v70 编辑器用）。
 * 保留原 index 编号（允许空洞）—— enabled 开关持久化按键依赖 index 稳定；
 * RetroArch/本项目解析器均按 cheatI_* 逐行读取，不要求连续编号。
 */
fun writeRetroArchCht(file: File, entries: List<RamCheat>) {
    file.parentFile?.mkdirs()
    val sb = StringBuilder()
    sb.append("cheats = ").append(entries.size).append('\n')
    for (e in entries) {
        sb.append('\n')
        sb.append("cheat").append(e.index).append("_desc = \"")
            .append(e.desc.replace("\"", "'")).append("\"\n")
        sb.append("cheat").append(e.index).append("_enable = ")
            .append(if (e.enabledInFile) "true" else "false").append('\n')
        sb.append("cheat").append(e.index).append("_address = 0x")
            .append(e.address.toString(16)).append('\n')
        sb.append("cheat").append(e.index).append("_address_bit_position = ")
            .append(e.mask).append('\n')
        sb.append("cheat").append(e.index).append("_cheat_type = 1\n")
        sb.append("cheat").append(e.index).append("_memory_search_size = ")
            .append(when (e.size) { 2 -> 1; 4 -> 2; else -> 0 }).append('\n')
        sb.append("cheat").append(e.index).append("_value = ")
            .append(e.value).append('\n')
    }
    file.writeText(sb.toString())
}

@Composable
private fun RamCheatsContent(
    engine: RamCheatEngine,
    cheatKey: String,
    platform: GamePlatform,
    // ★ v7: título do jogo — usado para baixar o .cht pronto (libretro-database).
    gameTitle: String = ""
) {
    val context = LocalContext.current
    val chtFile = remember(cheatKey) { ramCheatFile(context, cheatKey) }
    var reloadTick by remember { mutableStateOf(0) }
    val entries = remember(chtFile, reloadTick) { parseRetroArchCht(chtFile) }
    var enabled by remember(chtFile, reloadTick) {
        mutableStateOf(loadRamCheatEnabled(context, cheatKey))
    }
    var info by remember { mutableStateOf<String?>(null) }
    // ★ v70 编辑器：editTarget = null 关闭；RamCheat? 为编辑对象；新建用哨兵空条目
    var editTarget by remember { mutableStateOf<RamCheat?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    // ★ v7: busca local + download de cheats prontos (libretro-database).
    var cheatQuery by remember { mutableStateOf("") }
    var cheatDownloading by remember { mutableStateOf(false) }
    val cheatDlScope = rememberCoroutineScope()
    val shownEntries = remember(entries, cheatQuery) {
        if (cheatQuery.isBlank()) entries
        else entries.filter { it.desc.contains(cheatQuery, ignoreCase = true) }
    }

    // 打开面板即生效当前选择（进入游戏时 pushPersistedRamCheats 已重放过一次）
    androidx.compose.runtime.LaunchedEffect(chtFile, reloadTick) {
        try { engine.pushCheatPatchList(buildRamPatchList(entries, enabled, platform)) } catch (_: Throwable) {}
    }

    fun toggle(e: RamCheat) {
        val cur = enabled[e.index] ?: e.enabledInFile
        val next = enabled + (e.index to !cur)
        enabled = next
        saveRamCheatEnabled(context, cheatKey, next)
        try { engine.pushCheatPatchList(buildRamPatchList(entries, next, platform)) } catch (_: Throwable) {}
    }

    Text(
        "Cheats .cht no formato RetroArch, com patch automático a cada quadro (efeito imediato, sem reiniciar).\n" +
            "Coloque ou importe ${chtFile.name} em:\n${chtFile.absolutePath}",
        fontSize = 12.sp, color = Color(0xFF8FA0B5), lineHeight = 17.sp
    )
    Spacer(Modifier.padding(3.dp))
    // ★ v7: busca local nos cheats carregados + download de cheats prontos.
    OutlinedTextField(
        value = cheatQuery,
        onValueChange = { cheatQuery = it },
        label = { Text(context.getString(com.nesstation.app.R.string.v7_game_cheats_search)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.padding(3.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniBtn(
            if (cheatDownloading) context.getString(com.nesstation.app.R.string.v7_game_cheats_downloading)
            else context.getString(com.nesstation.app.R.string.v7_game_cheats_download)
        ) {
            if (cheatDownloading) return@MiniBtn
            if (v7LibretroCheatDir(platform) == null) {
                info = context.getString(com.nesstation.app.R.string.v7_game_cheats_download_unsupported)
                return@MiniBtn
            }
            cheatDownloading = true
            cheatDlScope.launch {
                val count = v7DownloadLibretroCheats(context, gameTitle, platform, cheatKey)
                cheatDownloading = false
                if (count >= 0) {
                    reloadTick++
                    info = context.getString(com.nesstation.app.R.string.v7_game_cheats_downloaded, count)
                } else {
                    info = context.getString(com.nesstation.app.R.string.v7_game_cheats_download_failed)
                }
            }
        }
    }
    Text(
        context.getString(com.nesstation.app.R.string.v7_game_cheats_source),
        fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
    )
    Spacer(Modifier.padding(3.dp))

    if (entries.isEmpty()) {
        Text(
            "Ainda não há arquivo .cht de cheats de ${platform.displayName}.\n\n" +
                "Dá para usar direto o diretório de cheats do RetroArch e .cht de sites de cheats;" +
                "Depois de importar, vale imediatamente (o endereço é o endereço do barramento do jogo; este núcleo mapeia automaticamente para a região de memória).",
            fontSize = 13.sp, lineHeight = 19.sp
        )
        RamImportCheatFileButton(chtFile) { ok ->
            info = if (ok) "${chtFile.name} importado" else "Falha na importação"
            if (ok) reloadTick++
        }
        // ★ v70：没有文件也能直接新建条目（首次创建 .cht）
        MiniBtn("Adicionar cheat") { showAdd = true }
        MsgLine(info)
        // ★ v70：新建对话框（空文件状态也可用）
        if (showAdd) {
            RamCheatEditDialog(
                title = "Adicionar cheat",
                initial = null,
                onDismiss = { showAdd = false },
                onSave = { e ->
                    val nextIndex = (parseRetroArchCht(chtFile).maxOfOrNull { it.index } ?: -1) + 1
                    val list = parseRetroArchCht(chtFile) + e.copy(index = nextIndex)
                    try {
                        writeRetroArchCht(chtFile, list)
                        if (e.enabledInFile) {
                            enabled = enabled + (nextIndex to true)
                            saveRamCheatEnabled(context, cheatKey, enabled)
                        }
                        reloadTick++
                        info = "«${e.desc}» adicionado e já em vigor"
                    } catch (t: Throwable) {
                        info = "Falha ao gravar: ${t.message}"
                    }
                    showAdd = false
                }
            )
        }
        return
    }

    if (shownEntries.isEmpty()) {
        Text("Nenhum cheat corresponde à busca.", fontSize = 13.sp, color = Color(0xFF8FA0B5))
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = dlgListMax()),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(shownEntries, key = { _, e -> e.index }) { _, e ->
            val on = enabled[e.index] ?: e.enabledInFile
            Row(
                Modifier.fillMaxWidth()
                    .background(Color(0x14203040), RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = on, onCheckedChange = { if (e.supported) toggle(e) })
                Column(Modifier.weight(1f)) {
                    Text(
                        e.desc, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (e.supported) Color.White else Color(0xFF6B7A8C)
                    )
                    Text(
                        if (e.supported)
                            "Endereço 0x%X · valor %s · %d bytes".format(
                                e.address,
                                if (e.size == 4) "0x%X".format(e.value.toLong() and 0xFFFFFFFFL) else e.value.toString(),
                                e.size
                            )
                        else "Este tipo de item ainda não é suportado (só patches padrão de RAM)",
                        fontSize = 11.sp, color = Color(0xFF8FA0B5),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                // ★ v70 编辑器：编辑 / 删除（写回 .cht 后立即重放补丁）
                MiniBtn("Editar") { editTarget = e }
                MiniBtn("Excluir", danger = true) {
                    val list = entries.filterNot { it.index == e.index }
                    try {
                        writeRetroArchCht(chtFile, list)
                        enabled = enabled - e.index
                        saveRamCheatEnabled(context, cheatKey, enabled)
                        reloadTick++
                        info = "«${e.desc}» excluído"
                    } catch (t: Throwable) {
                        info = "Falha ao excluir: ${t.message}"
                    }
                }
            }
        }
    }
    Spacer(Modifier.padding(2.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MiniBtn("Desligar todos") {
            val off = entries.filter { it.supported }.associate { it.index to false }
            enabled = off
            saveRamCheatEnabled(context, cheatKey, off)
            try { engine.pushCheatPatchList(buildRamPatchList(entries, off, platform)) } catch (_: Throwable) {}
            info = "Todos desligados"
        }
        // ★ v70：添加金手指条目（内存地址/值自定义）
        MiniBtn("Adicionar cheat") { showAdd = true }
        RamImportCheatFileButton(chtFile) { ok ->
            info = if (ok) "${chtFile.name} importado (substituindo o arquivo antigo)" else "Falha na importação"
            if (ok) reloadTick++
        }
    }
    MsgLine(info)
    Text(
        "O endereço é o endereço do barramento do jogo (mapeado automaticamente para a região de memória do núcleo); editar/excluir/adicionar reaplica o patch imediatamente, com efeito imediato.",
        fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
    )

    // ★ v70：编辑现有条目对话框
    editTarget?.let { target ->
        RamCheatEditDialog(
            title = "Editar cheat",
            initial = target,
            onDismiss = { editTarget = null },
            onSave = { e ->
                val list = entries.map { if (it.index == target.index) e.copy(index = target.index) else it }
                try {
                    writeRetroArchCht(chtFile, list)
                    // 文件内 enable 变化同步到持久化开关表
                    if (e.enabledInFile != (enabled[target.index] ?: target.enabledInFile)) {
                        enabled = enabled + (target.index to e.enabledInFile)
                        saveRamCheatEnabled(context, cheatKey, enabled)
                    }
                    reloadTick++
                    info = "«${e.desc}» atualizado e já em vigor"
                } catch (t: Throwable) {
                    info = "Falha ao gravar: ${t.message}"
                }
                editTarget = null
            }
        )
    }

    // ★ v70：新建条目对话框
    if (showAdd) {
        RamCheatEditDialog(
            title = "Adicionar cheat",
            initial = null,
            onDismiss = { showAdd = false },
            onSave = { e ->
                val nextIndex = (entries.maxOfOrNull { it.index } ?: -1) + 1
                try {
                    writeRetroArchCht(chtFile, entries + e.copy(index = nextIndex))
                    if (e.enabledInFile) {
                        enabled = enabled + (nextIndex to true)
                        saveRamCheatEnabled(context, cheatKey, enabled)
                    }
                    reloadTick++
                    info = "«${e.desc}» adicionado e já em vigor"
                } catch (t: Throwable) {
                    info = "Falha ao gravar: ${t.message}"
                }
                showAdd = false
            }
        )
    }
}

/**
 * ★ v70 RAM 金手指编辑对话框（添加/编辑共用）。
 * 地址/值支持 0x 十六进制、$ 十六进制、十进制；掩码 0 = 整段写，
 * 非 0 = 按位读-改-写（RetroArch cheat_address_bit_position 语义）。
 */
@Composable
private fun RamCheatEditDialog(
    title: String,
    initial: RamCheat?,
    onDismiss: () -> Unit,
    onSave: (RamCheat) -> Unit
) {
    var desc by remember { mutableStateOf(initial?.desc ?: "") }
    var addr by remember { mutableStateOf(initial?.let { "0x%X".format(it.address) } ?: "") }
    var value by remember {
        mutableStateOf(
            initial?.let {
                if (it.size == 4) "0x%X".format(it.value.toLong() and 0xFFFFFFFFL)
                else it.value.toString()
            } ?: ""
        )
    }
    var sizeIdx by remember { mutableStateOf(listOf(1, 2, 4).indexOf(initial?.size ?: 1).coerceAtLeast(0)) }
    var maskText by remember { mutableStateOf(initial?.mask?.toString() ?: "0") }
    var enabled by remember { mutableStateOf(initial?.enabledInFile ?: true) }
    var err by remember { mutableStateOf<String?>(null) }
    val sizeBytes = listOf(1, 2, 4)[sizeIdx]
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            MiniBtn("Salvar e aplicar", filled = true) {
                val a = cheatHexOrDec(addr)
                val vRaw = cheatHexOrDec(value)
                val mask = cheatHexOrDec(maskText)
                val maxVal = when (sizeBytes) { 4 -> 0xFFFFFFFFL; 2 -> 0xFFFFL; else -> 0xFFL }
                when {
                    desc.isBlank() -> err = "Preencha a descrição"
                    a < 0 || a > 0xFFFFFFFFL -> err = "Endereço inválido (intervalo 0x0–0xFFFFFFFF)"
                    vRaw < 0 || vRaw > maxVal -> err = "Valor fora do intervalo de ${sizeBytes} bytes (0–$maxVal)"
                    mask < 0 || mask > 0xFFFFFFL -> err = "Máscara inválida (0 = grava o trecho inteiro; ou 0x1–0xFFFFFF)"
                    else -> {
                        onSave(
                            RamCheat(
                                index = initial?.index ?: 0,
                                desc = desc.trim(),
                                address = a,
                                value = vRaw.toInt(),
                                size = sizeBytes,
                                mask = mask.toInt(),
                                enabledInFile = enabled,
                                supported = true
                            )
                        )
                    }
                }
            }
        },
        dismissButton = { MiniBtn("Cancelar") { onDismiss() } },
        title = { Text(title, fontSize = 14.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = desc, onValueChange = { desc = it },
                    label = { Text("Descrição (ex.: vida infinita)") }, singleLine = true
                )
                OutlinedTextField(
                    value = addr, onValueChange = { addr = it },
                    label = { Text("Endereço de memória (ex.: 0x815D70 / ${'$'}815D70 / decimal)") }, singleLine = true
                )
                OutlinedTextField(
                    value = value, onValueChange = { value = it },
                    label = { Text("Valor a gravar (ex.: 0x64 = 100)") }, singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Bytes", fontSize = 12.sp, color = Color(0xFF8FA0B5))
                    listOf("1 byte" to 0, "2 bytes" to 1, "4 bytes" to 2).forEach { (label, idx) ->
                        MiniBtn(label, active = sizeIdx == idx) { sizeIdx = idx }
                    }
                }
                OutlinedTextField(
                    value = maskText, onValueChange = { maskText = it },
                    label = { Text("Máscara de bits (0 = grava o trecho inteiro; diferente de 0 = por bit, ex.: 0x80 só muda o bit mais alto)") }, singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Text("Ativa imediatamente após salvar", fontSize = 12.sp)
                }
                err?.let { Text(it, color = Color(0xFFE06C5A), fontSize = 12.sp) }
                Text(
                    "O endereço é o endereço do barramento do jogo (NES: ${'$'}0000-${'$'}FFFF, SFC: segmento ${'$'}7E0000 etc.; mapeado automaticamente para a região de memória do núcleo).",
                    fontSize = 11.sp, color = Color(0xFF8FA0B5), lineHeight = 15.sp
                )
            }
        }
    )
}

/** SAF 导入 .cht（复制为 <cheats>/<cheatKey>.cht）。 */
@Composable
private fun RamImportCheatFileButton(dst: File, onResult: (Boolean) -> Unit) {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        var ok = false
        try {
            dst.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                dst.outputStream().use { input.copyTo(it) }
            }
            ok = dst.length() > 0
        } catch (_: Throwable) {
            ok = false
        }
        onResult(ok)
    }
    MiniBtn("Importar arquivo .cht") { launcher.launch("*/*") }
}
