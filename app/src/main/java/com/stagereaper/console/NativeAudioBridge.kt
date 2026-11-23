package com.stagereaper.console

object NativeAudioBridge {

    var isNativeLoaded: Boolean = false
        private set

    init {
        try {
            System.loadLibrary("stagereaper_audio")
            isNativeLoaded = true
        } catch (t: Throwable) {
            isNativeLoaded = false
        }
    }

    // Ciclo de vida & Hardware
    external fun nativeStartEngine(
        inDeviceId: Int,
        inEnabled: Boolean,
        outDeviceId: Int,
        outEnabled: Boolean,
        isOutputUsb: Boolean
    ): Boolean

    external fun nativeStopEngine()
    external fun nativeIsEngineRunning(): Boolean
    external fun nativeGetActiveSampleRate(): Int
    external fun nativeGetEstimatedLatencyMs(): Float
    external fun nativeGetDetectedInputChannels(): Int

    // Entrada, Joyo Momix Mono & Monitoramento
    external fun nativeSetMonoInputMirror(mirrorLtoBoth: Boolean)
    external fun nativeSetInputTrimDb(db: Float)
    external fun nativeSetMonitorInputMute(mute: Boolean)
    external fun nativeSetMonitorGain(gain: Float)
    external fun nativeSetMasterVolume(gain: Float)
    external fun nativeSetPanicMute(panicMute: Boolean)

    // Channel Strip (HPF, EQ 3 Bandas, Gate, Compressor, Limiter)
    external fun nativeSetHpf(enabled: Boolean, freqHz: Float)
    external fun nativeSetEq3Band(enabled: Boolean, lowDb: Float, midDb: Float, highDb: Float)
    external fun nativeSetNoiseGate(enabled: Boolean, threshDb: Float, releaseMs: Float)
    external fun nativeSetCompressor(enabled: Boolean, threshDb: Float, ratio: Float, makeupDb: Float)
    external fun nativeSetOutputLimiter(enabled: Boolean, ceilingDb: Float)

    // Metrônomo Mestre & Alinhamento
    external fun nativeSetMetronome(
        active: Boolean,
        bpm: Float,
        beatsPerBar: Int,
        subdivision: Int,
        accentFirst: Boolean,
        volume: Float
    )

    external fun nativeSetTimeSignatureDenominator(denominator: Int)
    external fun nativeSetBeatAccent(beatIndex: Int, accentType: Int)
    external fun nativeAlignBeatOneNow()
    external fun nativeNudgeMetronomeMs(deltaMs: Float)
    external fun nativeSetClickRoute(route: Int)

    // Backing Track / VS
    external fun nativeSetVsRoute(route: Int)
    external fun nativeLoadVsTrack(pcmStereo: FloatArray, numFrames: Int, sampleRate: Int)
    external fun nativeUnloadVsTrack()
    external fun nativeSetVsPlayback(playing: Boolean)
    external fun nativeStartVsWithCountIn()
    external fun nativeSeekVsSeconds(sec: Float)
    external fun nativeSetVsVolume(vol: Float)
    external fun nativeSetVsSpeed(speed: Float)
    external fun nativeSetVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    external fun nativeGetVsDurationSec(): Float
    external fun nativeGetVsPositionSec(): Float
    external fun nativeIsVsPlaying(): Boolean
    external fun nativeIsCountInActive(): Boolean

    // Afinador & Diapasão
    external fun nativeSetTunerMode(mode: Int)
    external fun nativeGetDetectedPitchHz(): Float
    external fun nativeSetReferenceTone(active: Boolean, freqHz: Float)

    // Gravação WAV (0=24-bit Estéreo, 1=16-bit Estéreo, 2=16-bit Mono)
    external fun nativeSetRecordMatrix(
        recIn: Boolean,
        inVol: Float,
        recVs: Boolean,
        vsVol: Float,
        recClick: Boolean,
        clickVol: Float
    )

    external fun nativeStartRecording(
        dirPath: String,
        baseName: String,
        chapterMin: Int,
        formatMode: Int
    ): Boolean

    external fun nativeSplitNewChapter()
    external fun nativeStopRecording()
    external fun nativeGetCurrentChapter(): Int
    external fun nativeIsRecording(): Boolean

    // Telemetria & Sensor Vocal
    external fun nativeGetInputPeakDb(): Float
    external fun nativeGetGainReductionDb(): Float
    external fun nativeGetCurrentBeat(): Int
    external fun nativeGetVocalActivityLevel(): Float
}
