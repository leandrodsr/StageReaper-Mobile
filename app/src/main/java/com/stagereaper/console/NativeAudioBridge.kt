package com.stagereaper.console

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
    external fun isEngineRunning(): Boolean
    external fun getActiveSampleRate(): Int

    // Channel Strip & DSP
    external fun setInputTrimDb(db: Float)
    external fun setMonitorInputMute(mute: Boolean)
    external fun setMonitorGain(gain: Float)
    external fun setHpf(enabled: Boolean, freqHz: Float)
    external fun setNoiseGate(enabled: Boolean, threshDb: Float, releaseMs: Float)
    external fun setCompressor(enabled: Boolean, threshDb: Float, ratio: Float, makeupDb: Float)
    external fun setOutputLimiter(enabled: Boolean, ceilingDb: Float)

    // Metrônomo, Compassos & Nudge
    external fun setMetronome(
        active: Boolean,
        bpm: Float,
        beatsPerBar: Int,
        subdivision: Int,
        accentFirst: Boolean,
        volume: Float
    )
    external fun setTimeSignatureDenominator(denominator: Int)
    external fun setBeatAccent(beatIndex: Int, accentType: Int)
    external fun nudgeMetronomeMs(deltaMs: Float)
    external fun setClickRoute(route: Int)
    external fun setVsRoute(route: Int)

    // Backing Track / VS
    external fun loadVsTrack(pcmStereo: FloatArray, numFrames: Int, sampleRate: Int)
    external fun setVsPlayback(playing: Boolean)
    external fun startVsWithCountIn()
    external fun seekVsSeconds(sec: Float)
    external fun setVsVolume(vol: Float)
    external fun setVsSpeed(speed: Float)
    external fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    external fun getVsDurationSec(): Float
    external fun getVsPositionSec(): Float
    external fun isVsPlaying(): Boolean
    external fun isCountInActive(): Boolean

    // Afinador & Diapasão
    external fun setTunerMode(mode: Int)
    external fun getDetectedPitchHz(): Float
    external fun setReferenceTone(active: Boolean, freqHz: Float)

    // Gravador WAV
    external fun setRecordMatrix(
        recIn: Boolean,
        inVol: Float,
        recVs: Boolean,
        vsVol: Float,
        recClick: Boolean,
        clickVol: Float
    )
    external fun startRecording(dirPath: String, baseName: String, chapterMin: Int, formatMode: Int): Boolean
    external fun splitNewChapter()
    external fun stopRecording()
    external fun getCurrentChapter(): Int

    // Telemetria
    external fun getInputPeakDb(): Float
    external fun getGainReductionDb(): Float
    external fun getCurrentBeat(): Int
}
