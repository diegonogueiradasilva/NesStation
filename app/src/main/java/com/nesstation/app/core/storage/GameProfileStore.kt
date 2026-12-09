package com.nesstation.app.core.storage

import android.content.Context
import com.google.gson.Gson
import com.nesstation.app.core.model.GamePlatform
import org.json.JSONObject

/**
 * ★★ v7: Perfis de configuração por jogo ★★
 *
 * Um [GameProfile] guarda, para UM jogo, os ajustes que normalmente são
 * globais (ou por núcleo): escala, proporção, formato de tela, filtro de
 * vídeo, velocidade de avanço rápido, região, overclock, orientação da
 * tela e tema do overlay. Cada campo é anulável: null = "usar o padrão
 * global" — o perfil só sobrescreve o que o usuário definiu.
 *
 * Aplicação automática (integração — ver o relatório da v7, a aplicação
 * em si fica em EmulatorScreen, que não foi editada aqui):
 *  1. EmulatorScreen carrega o PadLayout global com
 *     PadLayoutStore.load(context, platform, game.id, ngcWiiMode).
 *  2. Logo depois, aplica o perfil:
 *     `padLayout = GameProfileStore.effectiveLayout(ctx, padLayout, platform, game.id)`
 *  3. A velocidade de avanço rápido não vive no PadLayout — é o estado
 *     `fastForwardSpeed` da EmulatorScreen; o valor inicial passa a ser
 *     `GameProfileStore.effectiveFastForward(ctx, game.id)`.
 *
 * Armazenamento: mesmo padrão do JavaGameSettingsStore — SharedPreferences
 * "game_profiles", key = game.id (o id estável do RomStore/JavaGameStore),
 * value = JSON. Não duplica nada do CoreSettingsPanel (que edita opções
 * por núcleo, globais): o perfil por jogo só guarda overrides de sessão
 * (vídeo/velocidade/overlay) e é aplicado POR CIMA do global.
 *
 * "Voltar ao padrão global": apagar o perfil ([GameProfileStore.remove])
 * ou zerar todos os campos — um perfil vazio ([isEmpty]) é tratado como
 * inexistente em toda leitura.
 */

private val gameProfileGson = Gson()

/**
 * Perfil por jogo. Todos os campos null = perfil vazio (usa o global).
 *
 * Valores aceitos (iguais aos do PadLayout global):
 *  - videoScale: "stretch" | "4:3" | "8:7" | "16:9" | "custom"
 *  - aspectRatio: "4:3" | "16:9" | "8:7" | "2:3" | "3:2" | "auto" |
 *    "uncorrected" | "ntsc" | "pal"
 *  - screenFitMode (v6): "fit" | "fill" | "stretch" | "original" | "4:3" |
 *    "16:9" | "full_cut"
 *  - videoFilter: "none" | "scanline" | "crt" | "dot" | "xbr" | "hq2x" |
 *    "hq4x" | "xbr_dot" | "4xbr" | "4xbr_dot"
 *  - fastForwardSpeed: 2 | 4 | 6 | 8 | 16 (null = desligado/global)
 *  - region: "Auto" | "NTSC" | "PAL" | "Dendy"
 *  - overclocking: "disabled" | "2x-Postrender" | "2x-VBlank"
 *  - screenOrientation: "sensor" | "landscape" | "portrait"
 *  - overlayThemeJson: UM OverlayTheme serializado em JSON (não o blob por
 *    núcleo do PadLayout) — null = tema global do núcleo.
 */
data class GameProfile(
    val videoScale: String? = null,
    val aspectRatio: String? = null,
    val screenFitMode: String? = null,
    val videoFilter: String? = null,
    val fastForwardSpeed: Int? = null,
    val region: String? = null,
    val overclocking: String? = null,
    val screenOrientation: String? = null,
    val overlayThemeJson: String? = null
) {
    /** true quando nenhum campo está definido (equivale a "sem perfil"). */
    fun isEmpty(): Boolean =
        videoScale == null && aspectRatio == null && screenFitMode == null &&
            videoFilter == null && fastForwardSpeed == null && region == null &&
            overclocking == null && screenOrientation == null &&
            overlayThemeJson == null

    /**
     * Aplica os campos definidos por cima do PadLayout global e devolve
     * uma CÓPIA (o global não é modificado). Campos null são ignorados.
     * O tema do overlay, quando definido, é instalado como tema daquele
     * núcleo dentro do blob overlayThemeJson (via [overlayThemeSet]).
     *
     * Implementado com cópia explícita (PadLayout().copyFrom) e atribuição
     * direta nos campos do resultado — sem lambda com receiver, para não
     * haver ambiguidade entre os campos do perfil e os do PadLayout.
     */
    fun applyToPadLayout(global: PadLayout, platform: GamePlatform): PadLayout {
        if (isEmpty()) return global
        val result = PadLayout().also { it.copyFrom(global) }
        if (videoScale != null) result.videoScale = videoScale
        if (aspectRatio != null) result.aspectRatio = aspectRatio
        if (screenFitMode != null) result.screenFitMode = screenFitMode
        if (videoFilter != null) result.videoFilter = videoFilter
        if (region != null) result.region = region
        if (overclocking != null) result.overclocking = overclocking
        if (screenOrientation != null) result.screenOrientation = screenOrientation
        if (overlayThemeJson != null) {
            try {
                val theme = gameProfileGson.fromJson(overlayThemeJson, OverlayTheme::class.java)
                if (theme != null) {
                    result.overlayThemeJson = overlayThemeSet(result.overlayThemeJson, platform, theme)
                }
            } catch (_: Exception) {
                // Tema corrompido: ignora e mantém o global.
            }
        }
        return result
    }

    /** Serializa o tema do overlay atual do núcleo como override do jogo. */
    fun withOverlayTheme(theme: OverlayTheme): GameProfile =
        copy(overlayThemeJson = gameProfileGson.toJson(theme))

    fun toJson(): String {
        val obj = JSONObject()
        if (videoScale != null) obj.put("videoScale", videoScale)
        if (aspectRatio != null) obj.put("aspectRatio", aspectRatio)
        if (screenFitMode != null) obj.put("screenFitMode", screenFitMode)
        if (videoFilter != null) obj.put("videoFilter", videoFilter)
        if (fastForwardSpeed != null) obj.put("fastForwardSpeed", fastForwardSpeed)
        if (region != null) obj.put("region", region)
        if (overclocking != null) obj.put("overclocking", overclocking)
        if (screenOrientation != null) obj.put("screenOrientation", screenOrientation)
        if (overlayThemeJson != null) obj.put("overlayThemeJson", overlayThemeJson)
        return obj.toString()
    }

    companion object {
        fun fromJson(raw: String?): GameProfile? {
            if (raw.isNullOrBlank()) return null
            return try {
                val obj = JSONObject(raw)
                GameProfile(
                    videoScale = obj.optString("videoScale", null as String?),
                    aspectRatio = obj.optString("aspectRatio", null as String?),
                    screenFitMode = obj.optString("screenFitMode", null as String?),
                    videoFilter = obj.optString("videoFilter", null as String?),
                    fastForwardSpeed = if (obj.has("fastForwardSpeed")) obj.optInt("fastForwardSpeed") else null,
                    region = obj.optString("region", null as String?),
                    overclocking = obj.optString("overclocking", null as String?),
                    screenOrientation = obj.optString("screenOrientation", null as String?),
                    overlayThemeJson = obj.optString("overlayThemeJson", null as String?)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

object GameProfileStore {
    private const val PREFS_NAME = "game_profiles"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Carrega o perfil do jogo (null = sem perfil / perfil vazio). */
    fun load(ctx: Context, gameId: String?): GameProfile? {
        if (gameId.isNullOrBlank()) return null
        val raw = prefs(ctx).getString(gameId, null) ?: return null
        val profile = GameProfile.fromJson(raw) ?: return null
        return if (profile.isEmpty()) null else profile
    }

    fun has(ctx: Context, gameId: String?): Boolean {
        if (gameId.isNullOrBlank()) return false
        return load(ctx, gameId) != null
    }

    /**
     * Salva o perfil do jogo. Um perfil vazio é apagado em vez de salvo
     * (equivale a "voltar ao padrão global").
     */
    fun save(ctx: Context, gameId: String?, profile: GameProfile) {
        if (gameId.isNullOrBlank()) return
        if (profile.isEmpty()) {
            remove(ctx, gameId)
            return
        }
        prefs(ctx).edit().putString(gameId, profile.toJson()).apply()
    }

    /** Apaga o perfil do jogo (volta ao padrão global). */
    fun remove(ctx: Context, gameId: String?) {
        if (gameId.isNullOrBlank()) return
        prefs(ctx).edit().remove(gameId).apply()
    }

    /** Ids de todos os jogos que têm perfil salvo. */
    fun allGameIds(ctx: Context): Set<String> =
        try { prefs(ctx).all.keys } catch (_: Exception) { emptySet() }

    /**
     * Atalho para a abertura do jogo: devolve o PadLayout efetivo
     * (global + perfil do jogo, quando existir).
     */
    fun effectiveLayout(
        ctx: Context,
        global: PadLayout,
        platform: GamePlatform,
        gameId: String?
    ): PadLayout {
        val profile = load(ctx, gameId) ?: return global
        return profile.applyToPadLayout(global, platform)
    }

    /**
     * Velocidade de avanço rápido efetiva do jogo (0 = desligado, que é
     * o valor inicial padrão da EmulatorScreen quando não há perfil).
     */
    fun effectiveFastForward(ctx: Context, gameId: String?): Int =
        load(ctx, gameId)?.fastForwardSpeed ?: 0
}
