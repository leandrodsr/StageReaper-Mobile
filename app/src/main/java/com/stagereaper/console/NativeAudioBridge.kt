package com.stagereaper.console

object NativeAudioBridge {
    init {
        System.loadLibrary("stagereaper_audio")
    }

    // Motor Principal
    external fun startEngine(
        inDeviceId: Int,
        inEnabled: Boolean,
        outDeviceId: Int,
        outEnabled: Boolean,
        isOutputUsb: Boolean
    ): Boolean

    external fun stopEngine()
    external fun isEngineRunning(): Boolean

    // Channel Strip Modular (Cada bloco com Bypass independente)
    external fun setInputTrimDb(db: Float)
    external fun setPhaseInvert(invert: Boolean)
    external fun setMonitorInputMute(mute: Boolean)
    external fun setNoiseGate(enabled: Boolean, thresholdDb: Float, releaseMs: Float)
    external fun setHpf(enabled: Boolean, freqHz: Float)
    external fun setEqEnabled(enabled: Boolean)
    external fun setEqBand(bandIndex: Int, freq: Float, q: Float, gainDb: Float)
    external fun setCompressor(enabled: Boolean, thresholdDb: Float, ratio: Float, makeupDb: Float)
    external fun setOutputLimiter(enabled: Boolean, ceilingDb: Float)

    // Roteamento, Metrônomo & Relógio Mestre
    external fun setClickRoute(route: Int)
    external fun setVsRoute(route: Int)
    external fun setMetronome(
        active: Boolean,
        bpm: Float,
        beatsPerBar: Int,
        subdivision: Int,
        accentFirst: Boolean,
        volume: Float
    )

    external fun resetClickPhase()
    external fun nudgeClickPhaseMs(deltaMs: Float)
    external fun setTestTone(mode: Int)

    // Player de VS Nativo C++
    external fun loadVsTrack(pcmData: ShortArray, numFrames: Int, sourceSampleRate: Int)
    external fun unloadVsTrack()
    external fun setVsPlayback(playing: Boolean)
    external fun startVsWithCountIn()
    external fun seekVsSeconds(seconds: Float)
    external fun setVsVolume(volume: Float)
    external fun setVsSpeed(speed: Float)
    external fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    external fun setVsBeatSync(enabled: Boolean)
    external fun getVsPositionSec(): Float
    external fun getVsDurationSec(): Float
    external fun isVsPlaying(): Boolean
    external fun isCountInActive(): Boolean

    // Afinador Cromático
    external fun setTunerMode(mode: Int)
    external fun getDetectedPitchHz(): Float

    // Gravador WAV Blindado + Matriz com Volumes Individuais
    external fun startRecording(
        directory: String,
        baseName: String,
        chapterMinutes: Int,
        formatMode: Int
    ): Boolean

    external fun setRecordMatrix(
        recInput: Boolean,
        inVol: Float,
        recVs: Boolean,
        vsVol: Float,
        recClick: Boolean,
        clickVol: Float
    )

    external fun splitNewChapter()
    external fun stopRecording()

    // Telemetria em Tempo Real
    external fun getInputPeakDb(): Float
    external fun getGainReductionDb(): Float
    external fun getCurrentChapter(): Int
    external fun getCurrentBeat(): Int
    external fun getDetectedInputChannels(): Int
    external fun getActiveSampleRate(): Int
}

