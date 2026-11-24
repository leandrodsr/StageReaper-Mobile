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
            System.loadLibrary("stagereaper")
            isLoaded = true
        } catch (t: Throwable) {
            isLoaded = false
            loadError = t.message ?: "Falha ao carregar libstagereaper.so"
        }
    }

    fun startEngine(enableInput: Boolean, enableOutput: Boolean): Boolean {
        if (!isLoaded) return false
        return nativeStartEngine(enableInput, enableOutput)
    }

    fun stopEngine() {
        if (!isLoaded) return
        nativeStopEngine()
    }

    fun restartOnDeviceChange() {
        if (!isLoaded) return
        nativeRestartOnDeviceChange()
    }

    fun setPreferredDevices(inputDeviceId: Int, outputDeviceId: Int) {
        if (!isLoaded) return
        nativeSetPreferredDevices(inputDeviceId, outputDeviceId)
    }

    fun setInputEnabled(enabled: Boolean) {
        if (!isLoaded) return
        nativeSetInputEnabled(enabled)
    }

    fun setOutputEnabled(enabled: Boolean) {
        if (!isLoaded) return
        nativeSetOutputEnabled(enabled)
    }

    fun isInputEnabled(): Boolean {
        if (!isLoaded) return false
        return nativeIsInputEnabled()
    }

    fun isOutputEnabled(): Boolean {
        if (!isLoaded) return false
        return nativeIsOutputEnabled()
    }

    fun isOutputStreamActive(): Boolean {
        if (!isLoaded) return false
        return nativeIsOutputStreamActive()
    }

    fun isInputStreamActive(): Boolean {
        if (!isLoaded) return false
        return nativeIsInputStreamActive()
    }

    // Metrônomo
    fun setMetronomePlaying(playing: Boolean) {
        if (!isLoaded) return
        nativeSetMetronomePlaying(playing)
    }

    fun setBpm(bpm: Float) {
        if (!isLoaded) return
        nativeSetBpm(bpm)
    }

    fun setTimeSignature(numerator: Int, denominator: Int) {
        if (!isLoaded) return
        nativeSetTimeSignature(numerator, denominator)
    }

    fun setAccentFirstBeat(enabled: Boolean) {
        if (!isLoaded) return
        nativeSetAccentFirstBeat(enabled)
    }

    fun setClickVolume(volume: Float) {
        if (!isLoaded) return
        nativeSetClickVolume(volume)
    }

    fun setClickRouting(mode: Int) {
        if (!isLoaded) return
        nativeSetClickRouting(mode)
    }

    fun getCurrentBeat(): Int {
        if (!isLoaded) return 0
        return nativeGetCurrentBeat()
    }

    fun isMetronomePlaying(): Boolean {
        if (!isLoaded) return false
        return nativeIsMetronomePlaying()
    }

    fun isAccentFirstBeat(): Boolean {
        if (!isLoaded) return true
        return nativeIsAccentFirstBeat()
    }

    // Backing Track / VS
    fun loadVsTrack(interleavedData: ShortArray, numFrames: Int, channels: Int) {
        if (!isLoaded) return
        nativeLoadVsTrack(interleavedData, numFrames, channels)
    }

    fun unloadVsTrack() {
        if (!isLoaded) return
        nativeUnloadVsTrack()
    }

    fun setVsPlaying(playing: Boolean) {
        if (!isLoaded) return
        nativeSetVsPlaying(playing)
    }

    fun seekVs(positionSec: Float) {
        if (!isLoaded) return
        nativeSeekVs(positionSec)
    }

    fun setVsVolume(volume: Float) {
        if (!isLoaded) return
        nativeSetVsVolume(volume)
    }

    fun setVsRouting(mode: Int) {
        if (!isLoaded) return
        nativeSetVsRouting(mode)
    }

    fun setVsPlaybackRate(rate: Float) {
        if (!isLoaded) return
        nativeSetVsPlaybackRate(rate)
    }

    fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float) {
        if (!isLoaded) return
        nativeSetVsLoop(enabled, startSec, endSec)
    }

    fun getVsPositionSec(): Float {
        if (!isLoaded) return 0f
        return nativeGetVsPositionSec()
    }

    fun getVsDurationSec(): Float {
        if (!isLoaded) return 0f
        return nativeGetVsDurationSec()
    }

    fun isVsPlaying(): Boolean {
        if (!isLoaded) return false
        return nativeIsVsPlaying()
    }

    // Master e DSP da Entrada
    fun setMasterVolume(volume: Float) {
        if (!isLoaded) return
        nativeSetMasterVolume(volume)
    }

    fun setInputGainDb(gainDb: Float) {
        if (!isLoaded) return
        nativeSetInputGainDb(gainDb)
    }

    fun setEqBandsDb(lowDb: Float, midDb: Float, highDb: Float) {
        if (!isLoaded) return
        nativeSetEqBandsDb(lowDb, midDb, highDb)
    }

    fun setDynamics(hpfEnabled: Boolean, gateEnabled: Boolean, compEnabled: Boolean, limiterEnabled: Boolean) {
        if (!isLoaded) return
        nativeSetDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
    }

    // Telemetria e Afinador
    fun getInputLevelDb(): Float {
        if (!isLoaded) return -96f
        return nativeGetInputLevelDb()
    }

    fun getCompressorGrDb(): Float {
        if (!isLoaded) return 0f
        return nativeGetCompressorGrDb()
    }

    fun getDetectedPitchHz(): Float {
        if (!isLoaded) return 0f
        return nativeGetDetectedPitchHz()
    }

    fun getOutputSampleRate(): Int {
        if (!isLoaded) return 48000
        return nativeGetOutputSampleRate()
    }

    fun getInputSampleRate(): Int {
        if (!isLoaded) return 48000
        return nativeGetInputSampleRate()
    }

    fun getInputChannelCount(): Int {
        if (!isLoaded) return 2
        return nativeGetInputChannelCount()
    }

    // Tom de Referência do Afinador
    fun playReferenceTone(freqHz: Float, durationSec: Float) {
        if (!isLoaded) return
        nativePlayReferenceTone(freqHz, durationSec)
    }

    // Gravação WAV (Matriz: Entrada + VS + Click)
    fun startRecording(includeInput: Boolean, includeVs: Boolean, includeClick: Boolean, stereo: Boolean) {
        if (!isLoaded) return
        nativeStartRecording(includeInput, includeVs, includeClick, stereo)
    }

    fun stopRecording() {
        if (!isLoaded) return
        nativeStopRecording()
    }

    fun isRecording(): Boolean {
        if (!isLoaded) return false
        return nativeIsRecording()
    }

    fun drainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int {
        if (!isLoaded) return 0
        return nativeDrainRecordingBuffer(outBuffer, maxSamples)
    }

    private external fun nativeStartEngine(enableInput: Boolean, enableOutput: Boolean): Boolean
    private external fun nativeStopEngine()
    private external fun nativeRestartOnDeviceChange()
    private external fun nativeSetPreferredDevices(inputDeviceId: Int, outputDeviceId: Int)
    private external fun nativeSetInputEnabled(enabled: Boolean)
    private external fun nativeSetOutputEnabled(enabled: Boolean)
    private external fun nativeIsInputEnabled(): Boolean
    private external fun nativeIsOutputEnabled(): Boolean
    private external fun nativeIsOutputStreamActive(): Boolean
    private external fun nativeIsInputStreamActive(): Boolean

    private external fun nativeSetMetronomePlaying(playing: Boolean)
    private external fun nativeSetBpm(bpm: Float)
    private external fun nativeSetTimeSignature(numerator: Int, denominator: Int)
    private external fun nativeSetAccentFirstBeat(enabled: Boolean)
    private external fun nativeSetClickVolume(volume: Float)
    private external fun nativeSetClickRouting(mode: Int)
    private external fun nativeGetCurrentBeat(): Int
    private external fun nativeIsMetronomePlaying(): Boolean
    private external fun nativeIsAccentFirstBeat(): Boolean

    private external fun nativeLoadVsTrack(interleavedData: ShortArray, numFrames: Int, channels: Int)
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

    private external fun nativeStartRecording(includeInput: Boolean, includeVs: Boolean, includeClick: Boolean, stereo: Boolean)
    private external fun nativeStopRecording()
    private external fun nativeIsRecording(): Boolean
    private external fun nativeDrainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int
}
