package com.stagereaper.console

object NativeAudioBridge {

    const val ROUTE_LR = 0
    const val ROUTE_L = 1
    const val ROUTE_R = 2
    const val ROUTE_MUTE = 3

    var isLoaded: Boolean = false
        private set

    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("stagereaper_audio")
            isLoaded = true
            loadError = null
        } catch (t: Throwable) {
            isLoaded = false
            loadError = t.message ?: "Falha ao carregar biblioteca nativa"
        }
    }

    // Ciclo de vida e chaves rápidas IN / OUT
    fun startEngine(enableInput: Boolean = true, enableOutput: Boolean = true): Boolean =
        if (isLoaded) nativeStartEngine(enableInput, enableOutput) else false

    fun stopEngine() {
        if (isLoaded) nativeStopEngine()
    }

    fun restartOnDeviceChange() {
        if (isLoaded) nativeRestartOnDeviceChange()
    }

    fun setInputEnabled(enabled: Boolean) {
        if (isLoaded) nativeSetInputEnabled(enabled)
    }

    fun setOutputEnabled(enabled: Boolean) {
        if (isLoaded) nativeSetOutputEnabled(enabled)
    }

    fun isInputEnabled(): Boolean =
        if (isLoaded) nativeIsInputEnabled() else false

    fun isOutputEnabled(): Boolean =
        if (isLoaded) nativeIsOutputEnabled() else false

    fun isOutputStreamActive(): Boolean =
        if (isLoaded) nativeIsOutputStreamActive() else false

    fun isInputStreamActive(): Boolean =
        if (isLoaded) nativeIsInputStreamActive() else false

    // Metrônomo (Click)
    fun setMetronomePlaying(playing: Boolean) {
        if (isLoaded) nativeSetMetronomePlaying(playing)
    }

    fun setBpm(bpm: Float) {
        if (isLoaded) nativeSetBpm(bpm)
    }

    fun setTimeSignature(numerator: Int, denominator: Int) {
        if (isLoaded) nativeSetTimeSignature(numerator, denominator)
    }

    fun setClickVolume(volume: Float) {
        if (isLoaded) nativeSetClickVolume(volume)
    }

    fun setClickRouting(mode: Int) {
        if (isLoaded) nativeSetClickRouting(mode)
    }

    fun getCurrentBeat(): Int =
        if (isLoaded) nativeGetCurrentBeat() else 0

    fun isMetronomePlaying(): Boolean =
        if (isLoaded) nativeIsMetronomePlaying() else false

    // Backing Track / VS
    fun loadVsTrack(pcmData: ShortArray, numFrames: Int, channels: Int) {
        if (isLoaded) nativeLoadVsTrack(pcmData, numFrames, channels)
    }

    fun unloadVsTrack() {
        if (isLoaded) nativeUnloadVsTrack()
    }

    fun setVsPlaying(playing: Boolean) {
        if (isLoaded) nativeSetVsPlaying(playing)
    }

    fun seekVs(positionSec: Float) {
        if (isLoaded) nativeSeekVs(positionSec)
    }

    fun setVsVolume(volume: Float) {
        if (isLoaded) nativeSetVsVolume(volume)
    }

    fun setVsRouting(mode: Int) {
        if (isLoaded) nativeSetVsRouting(mode)
    }

    fun setVsPlaybackRate(rate: Float) {
        if (isLoaded) nativeSetVsPlaybackRate(rate)
    }

    fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float) {
        if (isLoaded) nativeSetVsLoop(enabled, startSec, endSec)
    }

    fun getVsPositionSec(): Float =
        if (isLoaded) nativeGetVsPositionSec() else 0f

    fun getVsDurationSec(): Float =
        if (isLoaded) nativeGetVsDurationSec() else 0f

    fun isVsPlaying(): Boolean =
        if (isLoaded) nativeIsVsPlaying() else false

    // Master e DSP da Entrada (VU, Afinador e Gravação)
    fun setMasterVolume(volume: Float) {
        if (isLoaded) nativeSetMasterVolume(volume)
    }

    fun setInputGainDb(gainDb: Float) {
        if (isLoaded) nativeSetInputGainDb(gainDb)
    }

    fun setEqBandsDb(lowDb: Float, midDb: Float, highDb: Float) {
        if (isLoaded) nativeSetEqBandsDb(lowDb, midDb, highDb)
    }

    fun setDynamics(hpfEnabled: Boolean, gateEnabled: Boolean, compEnabled: Boolean, limiterEnabled: Boolean) {
        if (isLoaded) nativeSetDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
    }

    // Telemetria e Afinador
    fun getInputLevelDb(): Float =
        if (isLoaded) nativeGetInputLevelDb() else -96f

    fun getCompressorGrDb(): Float =
        if (isLoaded) nativeGetCompressorGrDb() else 0f

    fun getDetectedPitchHz(): Float =
        if (isLoaded) nativeGetDetectedPitchHz() else 0f

    fun getOutputSampleRate(): Int =
        if (isLoaded) nativeGetOutputSampleRate() else 48000

    fun getInputSampleRate(): Int =
        if (isLoaded) nativeGetInputSampleRate() else 48000

    fun getInputChannelCount(): Int =
        if (isLoaded) nativeGetInputChannelCount() else 1

    fun playReferenceTone(freqHz: Float, durationSec: Float = 1.5f) {
        if (isLoaded) nativePlayReferenceTone(freqHz, durationSec)
    }

    // Gravação WAV
    fun startRecording(includeVs: Boolean, includeClick: Boolean, stereo: Boolean) {
        if (isLoaded) nativeStartRecording(includeVs, includeClick, stereo)
    }

    fun stopRecording() {
        if (isLoaded) nativeStopRecording()
    }

    fun isRecording(): Boolean =
        if (isLoaded) nativeIsRecording() else false

    fun drainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int =
        if (isLoaded) nativeDrainRecordingBuffer(outBuffer, maxSamples) else 0

    // Declarações JNI
    private external fun nativeStartEngine(enableInput: Boolean, enableOutput: Boolean): Boolean
    private external fun nativeStopEngine()
    private external fun nativeRestartOnDeviceChange()
    private external fun nativeSetInputEnabled(enabled: Boolean)
    private external fun nativeSetOutputEnabled(enabled: Boolean)
    private external fun nativeIsInputEnabled(): Boolean
    private external fun nativeIsOutputEnabled(): Boolean
    private external fun nativeIsOutputStreamActive(): Boolean
    private external fun nativeIsInputStreamActive(): Boolean

    private external fun nativeSetMetronomePlaying(playing: Boolean)
    private external fun nativeSetBpm(bpm: Float)
    private external fun nativeSetTimeSignature(numerator: Int, denominator: Int)
    private external fun nativeSetClickVolume(volume: Float)
    private external fun nativeSetClickRouting(mode: Int)
    private external fun nativeGetCurrentBeat(): Int
    private external fun nativeIsMetronomePlaying(): Boolean

    private external fun nativeLoadVsTrack(pcmData: ShortArray, numFrames: Int, channels: Int)
    private external fun nativeUnloadVsTrack()
    private external fun nativeSetVsPlaying(playing: Boolean)
    private external fun nativeSeekVs(positionSec: Float)
    private external fun nativeSetVsVolume(volume: Float)
    private external fun nativeSetVsRouting(mode: Int)
    private external fun nativeSetVsPlaybackRate(rate: Float)
    private external fun nativeSetVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    private external fun nativeGetVsPositionSec(): Float
    private external fun nativeGetVsDurationSec(): Float
    private external fun nativeIsVsPlaying(): Boolean

    private external fun nativeSetMasterVolume(volume: Float)
    private external fun nativeSetInputGainDb(gainDb: Float)
    private external fun nativeSetEqBandsDb(lowDb: Float, midDb: Float, highDb: Float)
    private external fun nativeSetDynamics(hpfEnabled: Boolean, gateEnabled: Boolean, compEnabled: Boolean, limiterEnabled: Boolean)

    private external fun nativeGetInputLevelDb(): Float
    private external fun nativeGetCompressorGrDb(): Float
    private external fun nativeGetDetectedPitchHz(): Float
    private external fun nativeGetOutputSampleRate(): Int
    private external fun nativeGetInputSampleRate(): Int
    private external fun nativeGetInputChannelCount(): Int
    private external fun nativePlayReferenceTone(freqHz: Float, durationSec: Float)

    private external fun nativeStartRecording(includeVs: Boolean, includeClick: Boolean, stereo: Boolean)
    private external fun nativeStopRecording()
    private external fun nativeIsRecording(): Boolean
    private external fun nativeDrainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int
}
