package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import java.io.File

object NativeAudioBridge {
    init {
        System.loadLibrary("stagereaper_audio")
    }

    external fun startEngine(inDeviceId: Int, outDeviceId: Int): Boolean
    external fun stopEngine()
    external fun setInputTrimDb(db: Float)
    external fun setPhaseInvert(invert: Boolean)
    external fun setNoiseGate(threshDb: Float, releaseMs: Float)
    external fun setHpfFreq(freq: Float)
    external fun setEqBand(idx: Int, freq: Float, q: Float, gain: Float)
    external fun setCompressor(thresh: Float, ratio: Float, makeup: Float)

    // Roteamento, Click e Auto-Sync
    external fun setClickRoute(route: Int)
    external fun setVsRoute(route: Int)
    external fun setMetronome(active: Boolean, bpm: Float, beats: Int)
    external fun resetClickPhase()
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

    fun findUsbAudioDevices(context: Context): Pair<Int, Int> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val usbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }?.id ?: 0

        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }?.id ?: 0

        return Pair(usbIn, usbOut)
    }

    fun getRecordingsDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "StageReaper_Takes")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
