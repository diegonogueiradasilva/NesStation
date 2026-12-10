package com.nesstation.app.core.engine

import android.graphics.Bitmap
import android.graphics.RectF
import javax.microedition.lcdui.skin.SkinLayer

/**
 * Lado do host (Compose) do fundo/skin do JL-Mod atrás da tela do jogo Java.
 *
 * O núcleo Java já carrega a skin em [javax.microedition.shell.MicroLoader]
 * (quando `ScreenBackgroundImage` está definido no config.json do jogo) e
 * guarda o bitmap + o quadro transparente onde o jogo deve aparecer em
 * [SkinLayer]. No modo embutido não existe OverlayView para pintar a skin
 * dentro do Canvas, então o host desenha o bitmap atrás da view do jogo e
 * posiciona a view sobre o quadro — ver [layoutGameRect].
 *
 * Gancho para o coordenador (EmulatorScreen, plataforma JAVA):
 *   1. Quando o jogo carrega, ler [current] (null = jogo sem skin).
 *   2. Desenhar `skin.bitmap` preenchendo o container do jogo.
 *   3. Dimensionar/posicionar a view do jogo com [layoutGameRect].
 *   4. Quando o jogo descarrega ou não tem skin, voltar ao layout normal.
 *
 * A geometria interna do Canvas (virtualScreen / glScissor) continua sem
 * a skin — só o posicionamento da view muda, por isso o jogo preenche o
 * quadro exatamente. Se um dia o Canvas passar a consultar o SkinLayer
 * (como o JL-Mod faz), este helper continua válido.
 */
object J2meSkinBackground {

    /**
     * Skin carregada + quadro transparente (em pixels da imagem).
     * O bitmap pertence ao [SkinLayer] — não modificar nem reciclar.
     */
    data class Skin(val bitmap: Bitmap, val frame: RectF)

    /** Skin do jogo atual, ou null se o jogo não define ScreenBackgroundImage. */
    fun current(): Skin? {
        val layer = SkinLayer.getInstance() ?: return null
        val bitmap = try {
            layer.image
        } catch (_: Throwable) {
            null
        } ?: return null
        if (bitmap.isRecycled) return null
        return Skin(bitmap, layer.displayFrame)
    }

    fun hasSkin(): Boolean = current() != null

    /**
     * Onde a view do jogo deve ficar dentro de um container de
     * [containerWidth] x [containerHeight], quando o bitmap da skin é
     * desenhado preenchendo o container (center-crop, proporção preservada).
     *
     * Sem quadro detectado na skin, o jogo ocupa o container inteiro.
     * Retorna um RectF em pixels do container.
     */
    fun layoutGameRect(containerWidth: Float, containerHeight: Float, skin: Skin): RectF {
        val bw = skin.bitmap.width.toFloat()
        val bh = skin.bitmap.height.toFloat()
        if (bw <= 0f || bh <= 0f || containerWidth <= 0f || containerHeight <= 0f) {
            return RectF(0f, 0f, containerWidth, containerHeight)
        }
        val frame = skin.frame
        if (frame.isEmpty) {
            return RectF(0f, 0f, containerWidth, containerHeight)
        }
        val scale = maxOf(containerWidth / bw, containerHeight / bh)
        val dx = (containerWidth - bw * scale) / 2f
        val dy = (containerHeight - bh * scale) / 2f
        return RectF(
            dx + frame.left * scale,
            dy + frame.top * scale,
            dx + frame.right * scale,
            dy + frame.bottom * scale
        )
    }
}
