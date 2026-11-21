package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import java.io.File

data class AudioDeviceChoice(
    val modeIndex: Int,
    val deviceId: Int,
    val label: String,
    val isUsb: Boolean
)

object NativeAudioBridge {
    init {
        System.loadLibrary("stagereaper_audio")
    }

    external fun startEngine(
        inDeviceId: Int,
        inEnabled: Boolean,
        outDeviceId: Int,
        outEnabled: Boolean,
        isOutputUsb: Boolean
    ): Boolean

    external fun stopEngine()
    external fun setInputTrimDb(db: Float)
    external fun setPhaseInvert(invert: Boolean)
    external fun setMonitorInputMute(mute: Boolean)
    external fun setNoiseGate(threshDb: Float, releaseMs: Float)
    external fun setHpfFreq(freq: Float)
    external fun setEqBand(idx: Int, freq: Float, q: Float, gain: Float)
    external fun setCompressor(thresh: Float, ratio: Float, makeup: Float)
    external fun setOutputLimiterDb(ceilingDb: Float)

    // Roteamento, Click e Auto-Sync
    external fun setClickRoute(route: Int)
    external fun setVsRoute(route: Int)
    external fun setMetronome(
        active: Boolean,
        bpm: Float,
        beats: Int,
        subdivision: Int,
        accentFirst: Boolean,
        volume: Float
    )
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
    external fun getCurrentBeat(): Int

    // inputMode: 0=USB Momix, 1=Mic Celular
    fun resolveInputDevice(context: Context, inputMode: Int): AudioDeviceChoice {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)

        val usbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val builtinMic = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
        }

        return when (inputMode) {
            1 -> AudioDeviceChoice(1, builtinMic?.id ?: 0, "Mic Interno S25", false)
            else -> {
                if (usbIn != null) {
                    AudioDeviceChoice(0, usbIn.id, "USB: ${usbIn.productName}", true)
                } else {
                    AudioDeviceChoice(0, builtinMic?.id ?: 0, "Mic S25 (Sem USB)", false)
                }
            }
        }
    }

    // outputMode: 0=USB Momix, 1=Bluetooth, 2=Alto-falante S25
    fun resolveOutputDevice(context: Context, outputMode: Int): AudioDeviceChoice {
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
            1 -> {
                if (btOut != null) {
                    AudioDeviceChoice(1, btOut.id, "BT: ${btOut.productName}", false)
                } else {
                    AudioDeviceChoice(1, 0, "Bluetooth (Desconectado)", false)
                }
            }
            2 -> AudioDeviceChoice(2, speakerOut?.id ?: 0, "Alto-falante S25", false)
            else -> {
                if (usbOut != null) {
                    AudioDeviceChoice(0, usbOut.id, "USB: ${usbOut.productName}", true)
                } else if (btOut != null) {
                    AudioDeviceChoice(0, btOut.id, "BT: ${btOut.productName}", false)
                } else {
                    AudioDeviceChoice(0, 0, "Saída Padrão S25", false)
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
