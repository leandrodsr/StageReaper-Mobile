package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import java.io.File

data class OutputRouteOption(
    val modeIndex: Int, // 0=Auto/USB, 1=Bluetooth, 2=Alto-falante
    val deviceId: Int,
    val label: String,
    val isUsb: Boolean
)

object NativeAudioBridge {
    init {
        System.loadLibrary("stagereaper_audio")
    }

    external fun startEngine(inDeviceId: Int, outDeviceId: Int, isOutputUsb: Boolean): Boolean
    external fun stopEngine()
    external fun setInputTrimDb(db: Float)
    external fun setPhaseInvert(invert: Boolean)
    external fun setNoiseGate(threshDb: Float, releaseMs: Float)
    external fun setHpfFreq(freq: Float)
    external fun setEqBand(idx: Int, freq: Float, q: Float, gain: Float)
    external fun setCompressor(thresh: Float, ratio: Float, makeup: Float)
    external fun setOutputLimiterDb(ceilingDb: Float)

    // Roteamento, Click e Auto-Sync
    external fun setClickRoute(route: Int)
    external fun setVsRoute(route: Int)
    external fun setMetronome(active: Boolean, bpm: Float, beats: Int, subdivision: Int, volume: Float)
    external fun resetClickPhase()
    external fun nudgeClickPhaseMs(deltaMs: Float)
    external fun setTestTone(mode: Int)

    // Player de VS Nativo C++
    external fun loadVsTrack(pcmStereo: ShortArray, sourceSampleRate: Int)
    external fun unloadVsTrack()
    external fun setVsPlayback(playing: Boolean)
    external fun seekVsSeconds(seconds: Float)
    external fun setVsVolume(volume: Float)
    external fun setVsSpeed(speed: Float)
    external fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    external fun setVsBeatSync(enabled: Boolean)
    external fun getVsPositionSec(): Float
    external fun getVsDurationSec(): Float
    external fun isVsPlaying(): Boolean

    // Afinador de Cordas (1) e Bateria (2)
    external fun setTunerMode(mode: Int)
    external fun getDetectedPitchHz(): Float

    // Gravador WAV 24-bit
    external fun startRecording(dir: String, name: String, mins: Int): Boolean
    external fun splitNewChapter()
    external fun stopRecording()
    external fun getInputPeakDb(): Float
    external fun getGainReductionDb(): Float
    external fun getCurrentChapter(): Int

    fun findUsbInputDevice(context: Context): Int {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }?.id ?: 0
    }

    fun resolveOutputDevice(context: Context, outputMode: Int): OutputRouteOption {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val btOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }
        val speakerOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }

        return when (outputMode) {
            1 -> { // Bluetooth forçado
                if (btOut != null) {
                    OutputRouteOption(1, btOut.id, "BT: ${btOut.productName}", false)
                } else {
                    OutputRouteOption(1, 0, "Bluetooth (Desconectado)", false)
                }
            }
            2 -> { // Alto-falante do S25
                OutputRouteOption(2, speakerOut?.id ?: 0, "Alto-falante S25", false)
            }
            else -> { // 0 = USB Momix / XR12 (Padrão Palco)
                if (usbOut != null) {
                    OutputRouteOption(0, usbOut.id, "USB: ${usbOut.productName}", true)
                } else if (btOut != null) {
                    OutputRouteOption(0, btOut.id, "BT: ${btOut.productName}", false)
                } else {
                    OutputRouteOption(0, 0, "Saída Padrão S25", false)
                }
            }
        }
    }

    fun getRecordingsDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "StageReaper_Takes")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
