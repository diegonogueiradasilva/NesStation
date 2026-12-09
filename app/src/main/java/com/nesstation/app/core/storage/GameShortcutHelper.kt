package com.nesstation.app.core.storage

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Build
import com.nesstation.app.MainActivity
import com.nesstation.app.core.model.GameEntry

/**
 * v7: atalho fixado (pinned shortcut) do jogo na tela inicial do celular.
 *
 * O atalho abre o app direto no jogo: o Intent carrega o extra
 * `nesstation_auto_open_game` com o id do jogo, que o [com.nesstation.app.ui.NesApp]
 * já consome na abertura (mesmo extra usado pelo reinício automático do
 * PGM3). As flags `NEW_TASK | CLEAR_TASK` garantem que o atalho sempre
 * abra uma tarefa nova — sem elas, com o app já aberto, o extra não
 * chegaria e o atalho só abriria a tela onde o usuário estava.
 *
 * Ícone: a capa do jogo (ou o ícone personalizado), se houver; senão o
 * atalho fica sem ícone próprio e o launcher usa o ícone do app.
 * Requer Android 8 (API 26) e um launcher que aceite atalhos fixados.
 */
object GameShortcutHelper {

    const val EXTRA_GAME_ID = "nesstation_auto_open_game"

    enum class ShortcutResult {
        CREATED, NOT_SUPPORTED, ANDROID_TOO_OLD, FAILED
    }

    fun createGameShortcut(context: Context, game: GameEntry): ShortcutResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return ShortcutResult.ANDROID_TOO_OLD
        }
        return try {
            val shortcutManager =
                context.getSystemService(ShortcutManager::class.java)
                    ?: return ShortcutResult.NOT_SUPPORTED
            if (!shortcutManager.isRequestPinShortcutSupported) {
                return ShortcutResult.NOT_SUPPORTED
            }
            val title = game.customTitle?.takeIf { it.isNotBlank() } ?: game.title
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                putExtra(EXTRA_GAME_ID, game.id)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val builder = ShortcutInfo.Builder(context, "game_${game.id}")
                .setShortLabel(title.take(25))
                .setLongLabel(title.take(100))
                .setIntent(intent)
            shortcutIcon(context, game)?.let { builder.setIcon(it) }
            if (shortcutManager.requestPinShortcut(builder.build(), null)) {
                ShortcutResult.CREATED
            } else {
                ShortcutResult.FAILED
            }
        } catch (_: Throwable) {
            ShortcutResult.FAILED
        }
    }

    /** Ícone do atalho a partir da capa/ícone do jogo (máx. ~192px). */
    private fun shortcutIcon(context: Context, game: GameEntry): Icon? {
        val path = game.customIconPath?.takeIf { it.isNotBlank() }
            ?: game.coverPath?.takeIf { it.isNotBlank() }
            ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 192) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(path, opts) ?: return null
            Icon.createWithBitmap(bitmap)
        } catch (_: Throwable) {
            null
        }
    }
}
