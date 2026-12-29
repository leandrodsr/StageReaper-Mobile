package com.stagereaper.console

import android.media.AudioDeviceInfo

/** v7.8 — nome da saída de áudio mostrado no app (puro, testado na JVM). Só rotula: não troca a rota. */
internal object OutputRoute {
    const val USB = "Saída USB"
    const val WIRED = "Fone P2"
    const val BLUETOOTH = "Saída Bluetooth"
    const val SPEAKER = "Alto-falante"

    /** Bluetooth de música (A2DP ou LE Audio). O SCO fica de fora: é canal de chamada (relógio, viva-voz) e o VS não sai nele. */
    fun isBluetoothMedia(type: Int): Boolean = type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO && MetronomePerf.isBluetooth(type)

    fun label(usbOut: Boolean, wiredOut: Boolean, outputTypes: List<Int>): String = when {
        usbOut -> USB
        wiredOut -> WIRED
        outputTypes.any { isBluetoothMedia(it) } -> BLUETOOTH
        else -> SPEAKER
    }

    /** O cabo P2 saiu e o som iria para o ar: pausa de segurança. Perder o Bluetooth não pausa, como sempre foi. */
    fun lostWired(prev: String, next: String): Boolean = prev == WIRED && (next == SPEAKER || next == BLUETOOTH)
}
