package com.nesstation.app.ui.settings

import android.view.InputDevice

/**
 * Controles físicos conectados (USB-C/OTG e Bluetooth) — no mesmo estilo
 * do J2ME-Loader modificado (GamepadManager): o Android entrega os dois
 * transportes como KeyEvent/MotionEvent, então basta procurar dispositivos
 * com SOURCE_GAMEPAD ou SOURCE_JOYSTICK. Usado na linha "Controle /
 * Gamepad" em Configurações → Entrada.
 */
object GamepadStatus {
    /** Nomes dos controles físicos conectados no momento (vazio = nenhum). */
    fun connectedGamepads(): List<String> {
        val names = mutableListOf<String>()
        try {
            for (id in InputDevice.getDeviceIds()) {
                val dev = InputDevice.getDevice(id) ?: continue
                val sources = dev.sources
                if ((sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                    names.add(dev.name)
                }
            }
        } catch (_: Exception) {
            // InputDevice pode falhar em aparelhos sem o serviço — sem controle.
        }
        return names
    }
}
