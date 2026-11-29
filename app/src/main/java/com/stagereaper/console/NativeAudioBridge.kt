package com.stagereaper.console

object NativeAudioBridge {

    const val ROUTE_MUTE = 0
    const val ROUTE_L = 1
    const val ROUTE_R = 2
    const val ROUTE_LR = 3

    var isLoaded: Boolean = false
        private set

    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("stagereaper_audio")
            isLoaded = true
        } catch (t: Throwable) {
            isLoaded = false
            loadError = t.message ?: t.toString()
        }
    }

    fun startEngine(enableInput: Boolean, enableOutput: Boolean): Boolean {
        if (!isLoaded) return false
        return nativeStartEngine(enableInput, enableOutput)
    }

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

    fun isInputEnabled(): Boolean = isLoaded && nativeIsInputEnabled()
    fun isOutputEnabled(): Boolean = isLoaded && nativeIsOutputEnabled()
    fun isOutputStreamActive(): Boolean = isLoaded && nativeIsOutputStreamActive()
    fun isInputStreamActive(): Boolean = isLoaded && nativeIsInputStreamActive()

    // Metrônomo e Auto-Sync Multi-Banda
    fun setMetronomePlaying(playing: Boolean) {
        if (isLoaded) nativeSetMetronomePlaying(playing)
    }

    fun setBpm(bpm: Float) {
        if (isLoaded) nativeSetBpm(bpm)
    }

    fun setManualBpm(bpm: Float) {
        if (isLoaded) nativeSetManualBpm(bpm)
    }

    fun setAutoSyncBpmEnabled(enabled: Boolean) {
        if (isLoaded) nativeSetAutoSyncBpmEnabled(enabled)
    }

    fun isAutoSyncBpmEnabled(): Boolean = isLoaded && nativeIsAutoSyncBpmEnabled()

    fun getBpm(): Float = if (isLoaded) nativeGetBpm() else 120f

    fun getDetectedBpm(): Float = if (isLoaded) nativeGetDetectedBpm() else 0f

    fun getDetectedBeatCounter(): Int = if (isLoaded) nativeGetDetectedBeatCounter() else 0

    fun resetBeatDetector() {
        if (isLoaded) nativeResetBeatDetector()
    }

    fun startCountIn(bars: Int = 1, startVsAfter: Boolean = false, keepClickAfter: Boolean = true) {
        if (isLoaded) nativeStartCountIn(bars, startVsAfter, keepClickAfter)
    }

    fun isCountingIn(): Boolean = isLoaded && nativeIsCountingIn()

    fun getCountInBeatsRemaining(): Int = if (isLoaded) nativeGetCountInBeatsRemaining() else 0

    fun setTimeSignature(numerator: Int, denominator: Int) {
        if (isLoaded) nativeSetTimeSignature(numerator, denominator)
    }

    fun setAccentFirstBeat(enabled: Boolean) {
        if (isLoaded) nativeSetAccentFirstBeat(enabled)
    }

    fun isAccentFirstBeat(): Boolean = if (isLoaded) nativeIsAccentFirstBeat() else true

    fun setClickVolume(volume: Float) {
        if (isLoaded) nativeSetClickVolume(volume)
    }

    fun setClickRouting(mode: Int) {
        if (isLoaded) nativeSetClickRouting(mode)
    }

    fun getCurrentBeat(): Int = if (isLoaded) nativeGetCurrentBeat() else 0
    fun isMetronomePlaying(): Boolean = isLoaded && nativeIsMetronomePlaying()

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

    fun getVsPositionSec(): Float = if (isLoaded) nativeGetVsPositionSec() else 0f
    fun getVsDurationSec(): Float = if (isLoaded) nativeGetVsDurationSec() else 0f
    fun isVsPlaying(): Boolean = isLoaded && nativeIsVsPlaying()

    // Master e DSP da Entrada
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
    fun getInputLevelDb(): Float = if (isLoaded) nativeGetInputLevelDb() else -96f
    fun getCompressorGrDb(): Float = if (isLoaded) nativeGetCompressorGrDb() else 0f
    fun getDetectedPitchHz(): Float = if (isLoaded) nativeGetDetectedPitchHz() else 0f
    fun getOutputSampleRate(): Int = if (isLoaded) nativeGetOutputSampleRate() else 48000
    fun getInputSampleRate(): Int = if (isLoaded) nativeGetInputSampleRate() else 48000
    fun getInputChannelCount(): Int = if (isLoaded) nativeGetInputChannelCount() else 2

    fun playReferenceTone(freqHz: Float, durationSec: Float = 1.5f) {
        if (isLoaded) nativePlayReferenceTone(freqHz, durationSec)
    }

    fun playStartupRockRiff() {
        if (isLoaded) nativePlayStartupRockRiff()
    }

    // Gravação WAV (Matriz 3 Fontes Independentes: Entrada / VS / Click)
    fun startRecording(includeInput: Boolean, includeVs: Boolean, includeClick: Boolean, stereo: Boolean) {
        if (isLoaded) nativeStartRecording(includeInput, includeVs, includeClick, stereo)
    }

    fun stopRecording() {
        if (isLoaded) nativeStopRecording()
    }

    fun isRecording(): Boolean = isLoaded && nativeIsRecording()

    fun drainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int {
        if (!isLoaded) return 0
        return nativeDrainRecordingBuffer(outBuffer, maxSamples)
    }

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
    private external fun nativeSetManualBpm(bpm: Float)
    private external fun nativeSetAutoSyncBpmEnabled(enabled: Boolean)
    private external fun nativeIsAutoSyncBpmEnabled(): Boolean
    private external fun nativeGetBpm(): Float
    private external fun nativeGetDetectedBpm(): Float
    private external fun nativeGetDetectedBeatCounter(): Int
    private external fun nativeResetBeatDetector()
    private external fun nativeStartCountIn(bars: Int, startVsAfter: Boolean, keepClickAfter: Boolean)
    private external fun nativeIsCountingIn(): Boolean
    private external fun nativeGetCountInBeatsRemaining(): Int
    private external fun nativeSetTimeSignature(numerator: Int, denominator: Int)
    private external fun nativeSetAccentFirstBeat(enabled: Boolean)
    private external fun nativeIsAccentFirstBeat(): Boolean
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
    private external fun nativePlayStartupRockRiff()

    private external fun nativeStartRecording(includeInput: Boolean, includeVs: Boolean, includeClick: Boolean, stereo: Boolean)
    private external fun nativeStopRecording()
    private external fun nativeIsRecording(): Boolean
    private external fun nativeDrainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int
}
