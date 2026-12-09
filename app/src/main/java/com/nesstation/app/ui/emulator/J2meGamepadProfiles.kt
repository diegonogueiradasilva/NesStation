package com.nesstation.app.ui.emulator

import android.content.Context
import android.view.MotionEvent
import com.nesstation.app.core.engine.J2meEngine
import com.nesstation.app.core.storage.JavaGameSettingsStore
import com.nesstation.app.ui.settings.KeyMapStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Perfis de controle salvos por jogo Java/J2ME — no mesmo estilo do
 * J2ME-Loader modificado (GamepadProfilesStore: vários perfis nomeados por
 * jogo, serializados em JSON), adaptado ao NesStation:
 *
 * - Armazenamento: SharedPreferences `j2me_gamepad_profiles_v1`, uma chave
 *   por jogo (a mesma chave de [JavaGameSettingsStore.gameKey]: o nome do
 *   diretório do jogo), valor = JSON `{"active": "<nome>", "profiles": [...]}`.
 *   O NesStation não tem diretório de config por jogo Java, então o
 *   SharedPreferences com chave por nome do jogo é o equivalente.
 * - Um perfil = nome + preset de origem + mapeamento de teclas
 *   (ação JAVA -> keyCode físico, aplicado via [KeyMapStore]) + mapeamento
 *   de toque (keyCode físico -> ponto na tela, injetado por [J2meTouchInjector]).
 * - Exclusão mútua (igual ao v5): um botão não pode ser ao mesmo tempo tecla
 *   e toque — mapear um lado limpa o outro ([withKeyMapping] /
 *   [withTouchMapping]).
 * - Aplicar um perfil escreve no [KeyMapStore], que é lido a cada tecla
 *   pressionada — por isso o mapeamento vale na hora, sem reiniciar o jogo.
 */

/** Um ponto na tela do jogo, em frações de 0..1 (igual ao TouchPoint do v5). */
data class J2meTouchPoint(val fx: Float, val fy: Float) {
    fun toJson(): JSONObject = JSONObject()
        .put("fx", fx.toDouble())
        .put("fy", fy.toDouble())

    companion object {
        fun fromJson(o: JSONObject?): J2meTouchPoint? {
            if (o == null) return null
            val fx = o.optDouble("fx", -1.0)
            val fy = o.optDouble("fy", -1.0)
            if (fx < 0.0 || fx > 1.0 || fy < 0.0 || fy > 1.0) return null
            return J2meTouchPoint(fx.toFloat(), fy.toFloat())
        }
    }
}

data class J2meGamepadProfile(
    val name: String,
    val presetId: String = J2meGamepadPreset.DEFAULT.id,
    /** Ação JAVA ("java_a", ...) -> keyCode físico Android. */
    val keyMapping: Map<String, Int> = emptyMap(),
    /** keyCode físico Android -> ponto de toque na tela do jogo. */
    val touchMapping: Map<Int, J2meTouchPoint> = emptyMap()
) {
    /** Vincula uma tecla J2ME a um botão do controle (limpa o toque desse botão). */
    fun withKeyMapping(actionId: String, keyCode: Int): J2meGamepadProfile =
        copy(
            keyMapping = keyMapping + (actionId to keyCode),
            touchMapping = touchMapping - keyCode
        )

    fun withoutKeyMapping(actionId: String): J2meGamepadProfile =
        copy(keyMapping = keyMapping - actionId)

    /** Vincula um botão do controle a um ponto de toque (limpa a tecla desse botão). */
    fun withTouchMapping(keyCode: Int, point: J2meTouchPoint): J2meGamepadProfile =
        copy(
            touchMapping = touchMapping + (keyCode to point),
            keyMapping = keyMapping.filterValues { it != keyCode }
        )

    fun withoutTouchMapping(keyCode: Int): J2meGamepadProfile =
        copy(touchMapping = touchMapping - keyCode)

    /** Aplica um preset de gênero a este perfil (teclas; toques preservados). */
    fun withPreset(preset: J2meGamepadPreset): J2meGamepadProfile {
        val mapping = J2meGamepadPresets.mappingFor(preset)
        val keptTouch = touchMapping.filterKeys { it !in mapping.values }
        return copy(presetId = preset.id, keyMapping = mapping, touchMapping = keptTouch)
    }

    fun toJson(): JSONObject {
        val keys = JSONObject()
        for ((actionId, keyCode) in keyMapping) keys.put(actionId, keyCode)
        val touches = JSONObject()
        for ((keyCode, point) in touchMapping) touches.put(keyCode.toString(), point.toJson())
        return JSONObject()
            .put("name", name)
            .put("preset", presetId)
            .put("keys", keys)
            .put("touches", touches)
    }

    companion object {
        fun fromJson(o: JSONObject?): J2meGamepadProfile? {
            if (o == null) return null
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) return null
            val keys = LinkedHashMap<String, Int>()
            val keysObj = o.optJSONObject("keys")
            if (keysObj != null) {
                val it = keysObj.keys()
                while (it.hasNext()) {
                    val actionId = it.next()
                    val keyCode = keysObj.optInt(actionId, -1)
                    if (keyCode >= 0) keys[actionId] = keyCode
                }
            }
            val touches = LinkedHashMap<Int, J2meTouchPoint>()
            val touchesObj = o.optJSONObject("touches")
            if (touchesObj != null) {
                val it = touchesObj.keys()
                while (it.hasNext()) {
                    val key = it.next()
                    val keyCode = key.toIntOrNull() ?: continue
                    val point = J2meTouchPoint.fromJson(touchesObj.optJSONObject(key)) ?: continue
                    touches[keyCode] = point
                }
            }
            return J2meGamepadProfile(
                name = name,
                presetId = o.optString("preset", J2meGamepadPreset.DEFAULT.id),
                keyMapping = keys,
                touchMapping = touches
            )
        }
    }
}

/** Todos os perfis de um jogo + qual está ativo. */
data class J2meProfilesStore(
    val activeName: String?,
    val profiles: List<J2meGamepadProfile>
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (p in profiles) arr.put(p.toJson())
        return JSONObject()
            .put("active", activeName ?: JSONObject.NULL)
            .put("profiles", arr)
    }

    companion object {
        fun fromJson(raw: String?): J2meProfilesStore {
            if (raw.isNullOrBlank()) return J2meProfilesStore(null, emptyList())
            return try {
                val o = JSONObject(raw)
                val list = ArrayList<J2meGamepadProfile>()
                val arr = o.optJSONArray("profiles")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        J2meGamepadProfile.fromJson(arr.optJSONObject(i))?.let { list.add(it) }
                    }
                }
                val active = o.optString("active", "").trim().takeIf { it.isNotEmpty() }
                J2meProfilesStore(active, list)
            } catch (_: Exception) {
                J2meProfilesStore(null, emptyList())
            }
        }
    }
}

object J2meGamepadProfiles {
    private const val PREFS_NAME = "j2me_gamepad_profiles_v1"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Chave do jogo: mesma derivação de [JavaGameSettingsStore.gameKey]. */
    fun gameKeyFor(romPath: String?): String? = JavaGameSettingsStore.gameKey(romPath)

    fun loadStore(context: Context, gameKey: String?): J2meProfilesStore {
        if (gameKey == null) return J2meProfilesStore(null, emptyList())
        return J2meProfilesStore.fromJson(prefs(context).getString(gameKey, null))
    }

    fun saveStore(context: Context, gameKey: String?, store: J2meProfilesStore) {
        if (gameKey == null) return
        prefs(context).edit().putString(gameKey, store.toJson().toString()).apply()
    }

    fun listProfiles(context: Context, gameKey: String?): List<J2meGamepadProfile> =
        loadStore(context, gameKey).profiles

    fun activeProfile(context: Context, gameKey: String?): J2meGamepadProfile? {
        val store = loadStore(context, gameKey)
        return store.profiles.find { it.name == store.activeName }
    }

    /** Ativa um perfil e aplica na hora (escreve no [KeyMapStore]). */
    fun setActive(context: Context, gameKey: String?, name: String?) {
        if (gameKey == null) return
        val store = loadStore(context, gameKey)
        val next = store.copy(activeName = name)
        saveStore(context, gameKey, next)
        applyProfile(context, next.profiles.find { it.name == name })
    }

    /** Insere ou substitui um perfil de mesmo nome; salva (não aplica sozinho). */
    fun upsertProfile(context: Context, gameKey: String?, profile: J2meGamepadProfile) {
        if (gameKey == null) return
        val store = loadStore(context, gameKey)
        val next = store.profiles.filter { it.name != profile.name } + profile
        val active = store.activeName ?: profile.name
        saveStore(context, gameKey, store.copy(profiles = next, activeName = active))
    }

    /** Remove um perfil; se era o ativo, ativa o primeiro restante (e aplica). */
    fun deleteProfile(context: Context, gameKey: String?, name: String) {
        if (gameKey == null) return
        val store = loadStore(context, gameKey)
        val next = store.profiles.filter { it.name != name }
        val nextActive = if (store.activeName == name) next.firstOrNull()?.name else store.activeName
        saveStore(context, gameKey, store.copy(profiles = next, activeName = nextActive))
        applyProfile(context, next.find { it.name == nextActive })
    }

    fun renameProfile(context: Context, gameKey: String?, oldName: String, newName: String): Boolean {
        if (gameKey == null) return false
        val clean = newName.trim()
        if (clean.isEmpty() || clean == oldName) return false
        val store = loadStore(context, gameKey)
        if (store.profiles.any { it.name == clean }) return false
        val renamed = store.profiles.find { it.name == oldName } ?: return false
        val next = store.profiles.map { if (it.name == oldName) it.copy(name = clean) else it }
        val nextActive = if (store.activeName == oldName) clean else store.activeName
        saveStore(context, gameKey, store.copy(profiles = next, activeName = nextActive))
        return true
    }

    /** Duplica um perfil com nome único ("Nome (2)", "Nome (3)", ...). */
    fun duplicateProfile(context: Context, gameKey: String?, name: String): String? {
        if (gameKey == null) return null
        val store = loadStore(context, gameKey)
        val src = store.profiles.find { it.name == name } ?: return null
        val newName = uniqueName(store, name)
        upsertProfile(context, gameKey, src.copy(name = newName))
        return newName
    }

    fun uniqueName(store: J2meProfilesStore, base: String): String {
        val taken = store.profiles.map { it.name }.toSet()
        if (base !in taken) return base
        var n = 2
        while ("$base ($n)" in taken) n++
        return "$base ($n)"
    }

    /**
     * Aplica um perfil no [KeyMapStore] (jogador 1; J2ME é single-player).
     * Ações fora do perfil voltam ao padrão de fábrica. Perfil nulo = padrão.
     * Vale imediatamente: o [KeyMapStore] é lido a cada tecla pressionada.
     */
    fun applyProfile(context: Context, profile: J2meGamepadProfile?) {
        if (profile == null) {
            J2meGamepadPresets.apply(context, J2meGamepadPreset.DEFAULT)
            return
        }
        for (actionId in J2meGamepadPresets.JAVA_ACTIONS) {
            val keyCode = profile.keyMapping[actionId]
            if (keyCode != null) KeyMapStore.put(context, actionId + "_p1", keyCode)
            else KeyMapStore.remove(context, actionId + "_p1")
        }
    }

    /** Aplica o perfil ativo do jogo ao abrir (ou o padrão, se não houver perfil). */
    fun applyActive(context: Context, gameKey: String?) {
        applyProfile(context, activeProfile(context, gameKey))
    }

    /** Ponto de toque do perfil ativo para o botão, ou null (não é toque). */
    fun touchPointFor(context: Context, gameKey: String?, keyCode: Int): J2meTouchPoint? =
        activeProfile(context, gameKey)?.touchMapping?.get(keyCode)

    /** Exporta todos os perfis do jogo como um único JSON. */
    fun exportJson(store: J2meProfilesStore): String = store.toJson().toString()

    /** Lê perfis de um JSON importado (mesmo formato de [exportJson]); null = inválido. */
    fun parseImport(json: String): List<J2meGamepadProfile>? {
        return try {
            val o = JSONObject(json)
            val arr = o.optJSONArray("profiles") ?: return null
            val list = ArrayList<J2meGamepadProfile>()
            for (i in 0 until arr.length()) {
                J2meGamepadProfile.fromJson(arr.optJSONObject(i))?.let { list.add(it) }
            }
            if (list.isEmpty()) null else list
        } catch (_: Exception) {
            null
        }
    }

    /** Mescla perfis importados; com replaceConflicts=true substitui nomes iguais. */
    fun mergeImport(
        existing: J2meProfilesStore,
        imported: List<J2meGamepadProfile>,
        replaceConflicts: Boolean
    ): J2meProfilesStore {
        val names = existing.profiles.map { it.name }.toSet()
        val kept = if (replaceConflicts) {
            existing.profiles.filter { it.name !in imported.map { p -> p.name }.toSet() }
        } else {
            existing.profiles
        }
        val added = imported.filter { replaceConflicts || it.name !in names }
        val merged = kept + added
        val active = existing.activeName ?: merged.firstOrNull()?.name
        return J2meProfilesStore(active, merged)
    }

    // =======================================================================
    // Bônus: sugestão de perfil pronto pelo nome do jogo (lista de populares)
    // =======================================================================

    /** Sugere um gênero pelo título do jogo, ou null se não houver palpite. */
    fun suggestPreset(gameTitle: String?): J2meGamepadPreset? {
        val t = gameTitle?.lowercase()?.trim() ?: return null
        if (t.isEmpty()) return null
        fun has(vararg words: String): Boolean = words.any { t.contains(it) }
        return when {
            has("asphalt", "need for speed", "nfs", "burnout", "ridge racer", "gran turismo",
                "motogp", "moto gp", "rally", "racing", "corrida", "kart", "colin mcrae",
                "midnight club", "flatout", "top gear") -> J2meGamepadPreset.RACING
            has("tekken", "street fighter", "mortal kombat", "king of fighters", "kof",
                "soul calibur", "virtua fighter", "luta", "boxing", "boxe", "wrestling",
                "dead or alive") -> J2meGamepadPreset.FIGHTING
            has("prince of persia", "bounce", "mario", "sonic", "castlevania", "metroid",
                "megaman", "mega man", "kirby", "donkey kong", "platform", "plataforma",
                "crash bandicoot", "rayman", "limbo") -> J2meGamepadPreset.PLATFORM
            has("metal slug", "contra", "doom", "sniper", "space impact", "galaxy on fire",
                "call of duty", "tiro", "shooter", "1942", "raiden", "wolfenstein") -> J2meGamepadPreset.SHOOTER
            has("tetris", "puzzle", "bejeweled", "sudoku", "minesweeper", "campo minado",
                "mahjong", "bubble", "zuma", "snake", "cobrinha") -> J2meGamepadPreset.PUZZLE
            has("fifa", "pes ", "pro evolution", "football", "futebol", "soccer", "tennis",
                "golf", "golfe", "cricket", "nba", "baseball", "beisebol", "hockey",
                "real football", "real soccer") -> J2meGamepadPreset.SPORTS
            has("zelda", "god of war", "adventure", "aventura", "final fantasy", "diablo",
                "tomb raider", "splinter cell", "resident evil", "silent hill", "gta",
                "gangstar", "assassin") -> J2meGamepadPreset.ADVENTURE
            has("pacman", "pac-man", "arcade", "space invaders", "asteroids", "frogger",
                "breakout", "arkanoid", "bomberman") -> J2meGamepadPreset.ARCADE
            has("touch", "toque", "piano", "guitar hero", "rhythm", "dance", "tap ") -> J2meGamepadPreset.TOUCH
            else -> null
        }
    }
}

/**
 * Injeção de toque durante o jogo: um botão do controle mapeado para toque
 * (perfil ativo) injeta DOWN/UP naquele ponto da tela, em vez de enviar uma
 * tecla J2ME — o "Touch" do J2ME-Loader v5.
 *
 * Usa o mesmo caminho de toque do overlay ([J2meEngine.postTouch], que é o
 * destino do `onUnhandledTouch` do overlay): coordenadas em px locais da
 * vista do jogo, com o keyCode como pointerId (estável por botão, único por
 * botão — o Canvas diferencia os toques por esse id).
 *
 * O listener de teclas físicas fica no EmulatorScreen (fora deste escopo):
 * antes de [resolveKeyBits], ele deve consultar
 * [J2meGamepadProfiles.touchPointFor] e, se houver ponto, chamar
 * [onGamepadKey] e consumir o evento (ver trecho de wiring no relatório).
 */
class J2meTouchInjector {
    /** Botões de toque atualmente pressionados: keyCode -> ponto injetado. */
    private val pressedPoints = mutableMapOf<Int, J2meTouchPoint>()

    /**
     * Roteia uma tecla do controle: se [point] for nulo, não é toque (false =
     * seguir o caminho normal de teclas). Se houver ponto, injeta o toque e
     * retorna true (evento consumido — não vira tecla J2ME).
     */
    fun onGamepadKey(
        keyCode: Int,
        isDown: Boolean,
        engine: J2meEngine,
        viewWidth: Int,
        viewHeight: Int,
        point: J2meTouchPoint?
    ): Boolean {
        if (point == null) return false
        val w = viewWidth.coerceAtLeast(1)
        val h = viewHeight.coerceAtLeast(1)
        if (isDown) {
            // Repetição de tecla (key repeat): já está pressionado, só consome.
            if (pressedPoints.containsKey(keyCode)) return true
            pressedPoints[keyCode] = point
            engine.postTouch(MotionEvent.ACTION_DOWN, keyCode, point.fx * w, point.fy * h)
        } else {
            val held = pressedPoints.remove(keyCode) ?: point
            engine.postTouch(MotionEvent.ACTION_UP, keyCode, held.fx * w, held.fy * h)
        }
        return true
    }

    /** Solta todos os toques injetados (ao abrir menu / pausar / sair). */
    fun releaseAll(engine: J2meEngine, viewWidth: Int, viewHeight: Int) {
        val w = viewWidth.coerceAtLeast(1)
        val h = viewHeight.coerceAtLeast(1)
        for ((keyCode, point) in pressedPoints.toMap()) {
            engine.postTouch(MotionEvent.ACTION_CANCEL, keyCode, point.fx * w, point.fy * h)
        }
        pressedPoints.clear()
    }
}
