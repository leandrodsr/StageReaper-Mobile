// Stub minimo do Oboe 1.8 para compilar e simular o AudioEngine no host (auditoria offline).
#pragma once
#include <cstdint>
#include <ctime>
#include <memory>
#include <functional>
#include <mutex>
namespace oboe {
enum class Direction { Output, Input };
enum class PerformanceMode { None = 10, PowerSaving = 11, LowLatency = 12 };
enum class SharingMode { Exclusive = 0, Shared = 1 };
enum class AudioApi { Unspecified = 0, OpenSLES = 1, AAudio = 2 };
enum class AudioFormat { Unspecified, I16, Float };
enum ChannelCount : int32_t { Unspecified = 0, Mono = 1, Stereo = 2 };
enum class Usage { Media };
enum class ContentType { Music };
enum class InputPreset { Generic, Unprocessed };
enum class StreamState { Uninitialized, Open, Starting, Started, Stopped, Closed };
enum class Result { OK, ErrorDisconnected, ErrorInvalidState, ErrorUnimplemented };
enum class DataCallbackResult { Continue, Stop };
struct FrameTimestamp { int64_t position = 0; int64_t timestamp = 0; };
template <typename T> class ResultWithValue {
public:
    ResultWithValue(T v) : mValue(v), mError(Result::OK) {}
    ResultWithValue(Result e) : mValue(), mError(e) {}
    explicit operator bool() const { return mError == Result::OK; }
    T value() const { return mValue; }
    Result error() const { return mError; }
private:
    T mValue; Result mError;
};
class AudioStream;
class AudioStreamDataCallback { public: virtual ~AudioStreamDataCallback() = default;
    virtual DataCallbackResult onAudioReady(AudioStream*, void*, int32_t) = 0; };
class AudioStreamErrorCallback { public: virtual ~AudioStreamErrorCallback() = default;
    virtual void onErrorAfterClose(AudioStream*, Result) {} };
class AudioStream {
public:
    Direction direction = Direction::Output;
    int32_t sampleRate = 48000, channels = 2, burst = 192, bufferSize = 384;
    StreamState state = StreamState::Open;
    // Relogio simulado (controlado pelo teste)
    std::function<ResultWithValue<FrameTimestamp>()> timestampFn;
    double latencyMs = 10.0;
    Direction getDirection() const { return direction; }
    int32_t getSampleRate() const { return sampleRate; }
    int32_t getChannelCount() const { return channels; }
    int32_t getFramesPerBurst() const { return burst; }
    int32_t getBufferSizeInFrames() const { return bufferSize; }
    ResultWithValue<int32_t> setBufferSizeInFrames(int32_t n) { bufferSize = n; return n; }
    StreamState getState() const { return state; }
    Result requestStart() { state = StreamState::Started; return Result::OK; }
    Result stop() { state = StreamState::Stopped; return Result::OK; }
    Result close() { state = StreamState::Closed; return Result::OK; }
    ResultWithValue<FrameTimestamp> getTimestamp(clockid_t) {
        if (timestampFn) return timestampFn();
        return ResultWithValue<FrameTimestamp>(Result::ErrorUnimplemented);
    }
    ResultWithValue<double> calculateLatencyMillis() { return latencyMs; }
    // V7.7.4 (telemetria)
    ResultWithValue<int32_t> getXRunCount() { return xruns; }
    int32_t getBufferCapacityInFrames() const { return bufferSize * 4; }
    SharingMode getSharingMode() const { return SharingMode::Shared; }
    PerformanceMode getPerformanceMode() const { return PerformanceMode::LowLatency; }
    AudioApi getAudioApi() const { return AudioApi::AAudio; }
    int32_t getDeviceId() const { return 2; }
    int32_t xruns = 0;
};
// Gancho do teste: ultimo stream aberto de cada direcao
inline std::shared_ptr<AudioStream>& lastOpened(Direction d) {
    static std::shared_ptr<AudioStream> out, in;
    return d == Direction::Output ? out : in;
}
class AudioStreamBuilder {
public:
    AudioStreamBuilder* setDirection(Direction d) { mDir = d; return this; }
    AudioStreamBuilder* setPerformanceMode(PerformanceMode) { return this; }
    AudioStreamBuilder* setSharingMode(SharingMode) { return this; }
    AudioStreamBuilder* setFormat(AudioFormat) { return this; }
    AudioStreamBuilder* setChannelCount(int32_t c) { mCh = c; return this; }
    AudioStreamBuilder* setSampleRate(int32_t sr) { mSr = sr; return this; }
    AudioStreamBuilder* setUsage(Usage) { return this; }
    AudioStreamBuilder* setContentType(ContentType) { return this; }
    AudioStreamBuilder* setInputPreset(InputPreset) { return this; }
    AudioStreamBuilder* setDataCallback(AudioStreamDataCallback*) { return this; }
    AudioStreamBuilder* setErrorCallback(AudioStreamErrorCallback*) { return this; }
    Result openStream(std::shared_ptr<AudioStream>& out) {
        out = std::make_shared<AudioStream>();
        out->direction = mDir; out->sampleRate = mSr; out->channels = (mDir == Direction::Input) ? 2 : mCh;
        lastOpened(mDir) = out;
        return Result::OK;
    }
private:
    Direction mDir = Direction::Output; int32_t mSr = 48000; int32_t mCh = 2;
};
}  // namespace oboe
