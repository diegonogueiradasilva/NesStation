package com.nesstation.app.core.engine

/**
 * v8 — superfície mínima de entrada usada pelo overlay DOS
 * ([com.nesstation.app.ui.emulator.DosOnScreenController]).
 *
 * Tanto o [DosEngine] (DOSBox-Pure) quanto o [AltCoreEngine] (núcleo
 * alternativo DOSBox-SVN) implementam esta interface, então o overlay de
 * teclado/gamepad do DOS funciona nos dois núcleos sem duplicar lógica.
 *
 * Limitação conhecida: o núcleo alternativo DOSBox-SVN não expõe mouse
 * (o frontend genérico `altcore_loader` não implementa RETRO_DEVICE_MOUSE),
 * então [injectMouseMove]/[injectMouseButton] são no-op nele — o teclado
 * e o gamepad funcionam normalmente. O seletor de núcleo avisa que o
 * DOSBox-SVN não tem save states/rewind; o mouse é outra limitação do
 * mesmo núcleo.
 */
interface DosInputEngine {

    fun injectKeyDown(keyCode: Int, modifiers: Int = 0)

    fun injectKeyUp(keyCode: Int, modifiers: Int = 0)

    fun injectMouseMove(dx: Int, dy: Int)

    fun injectMouseButton(button: Int, pressed: Boolean)

    fun setPad1(bits: Int)
}
