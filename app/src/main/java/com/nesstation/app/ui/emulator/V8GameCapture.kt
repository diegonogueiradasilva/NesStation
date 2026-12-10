package com.nesstation.app.ui.emulator

import android.graphics.Bitmap
import com.nesstation.app.core.engine.J2meEngine

/**
 * ★ v8 — Captura do quadro do jogo Java para a miniatura da tela de
 * mapeamento (e qualquer outro lugar que precise de um print do J2ME).
 *
 * Por que não `engine.captureFrame()`: no J2ME ele devolve null — o jogo
 * desenha no SurfaceView próprio do Canvas, sem framebuffer nativo. O
 * quadro real vive no `offscreenCopy` do Canvas e
 * [J2meEngine.captureGameBitmap] o copia via `Canvas.getScreenShot()`
 * (mesmo caminho do print do MicroLoader, só que devolvendo o Bitmap em
 * vez de salvar arquivo).
 *
 * A captura é assíncrona (Rx) e o callback chega na thread principal,
 * pronto para guardar num `mutableStateOf<Bitmap?>`. Devolve null quando
 * não é um jogo Java, quando não há Canvas ativo (ex.: o jogo está numa
 * tela Form) ou quando a captura falha — nesse caso a miniatura mostra
 * o aviso e o botão "Atualizar captura" em vez de um quadrado preto.
 */
object V8GameCapture {
    fun capture(engine: Any?, onResult: (Bitmap?) -> Unit) {
        val j2me = engine as? J2meEngine
        if (j2me == null) {
            onResult(null)
            return
        }
        try {
            j2me.captureGameBitmap(onResult)
        } catch (_: Throwable) {
            onResult(null)
        }
    }
}
