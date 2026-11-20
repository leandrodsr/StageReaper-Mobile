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
    external fun setHpfFreq(freq: Float)
    external fun setEqBand(idx: Int, freq: Float, q: Float, gain: Float)
    external fun setCompressor(thresh: Float, ratio: Float, makeup: Float)
    external fun setClickRoute(route: Int)
    external fun setMetronome(active: Boolean, bpm: Float, beats: Int)
    external fun setTestTone(mode: Int)
    external fun startRecording(dir: String, name: String, mins: Int): Boolean
    external fun splitNewChapter()
    external fun stopRecording()
    external fun getInputPeakDb(): Float
    external fun getGainReductionDb(): Float
    external fun getCurrentChapter(): Int

    // Deteta automaticamente a Joyo Momix / Interface USB ligada no Galaxy S25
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
