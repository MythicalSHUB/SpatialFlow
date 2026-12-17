#include "OboeStreamEngine.h"
#include <android/log.h>
#include <algorithm>
#include <chrono>
#include <cmath>

#define LOG_TAG "SpatialFlowOboe"

// Ring buffer capacity: 500ms of audio at maximum resolution (384kHz, 32-bit float/int, stereo)
// 384000 samples/sec * 8 bytes/frame * 0.5s = ~1,536,000 bytes
static constexpr size_t DEFAULT_RING_BUFFER_CAPACITY = 1536000;

OboeStreamEngine::OboeStreamEngine()
    : mRingBuffer(std::make_unique<LockFreeRingBuffer>(DEFAULT_RING_BUFFER_CAPACITY)) {}

OboeStreamEngine::~OboeStreamEngine() {
    close();
}

bool OboeStreamEngine::openStream(int32_t deviceId, int32_t sampleRate, int32_t channels, int32_t bitDepth) {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    closeStreamInternal();
    mStreamDisconnected.store(false, std::memory_order_release);
    mConvertFloatToInt32 = false;

    mSampleRate = (sampleRate > 0) ? sampleRate : 44100;
    mChannelCount = (channels > 0) ? channels : 2;
    const bool isFloatInput = (bitDepth == -32);
    mBitDepth = isFloatInput ? 32 : bitDepth;

    oboe::AudioFormat oboeFormat = oboe::AudioFormat::I16;
    size_t bytesPerSample = 2;

    switch (bitDepth) {
        case 24:
            oboeFormat = oboe::AudioFormat::I24;
            bytesPerSample = 3; // 24-bit packed integer (3 bytes)
            break;
        case 32:
            oboeFormat = oboe::AudioFormat::I32;
            bytesPerSample = 4; // 32-bit integer (4 bytes)
            break;
        case -32: // Special token for 32-bit float
            oboeFormat = oboe::AudioFormat::Float;
            bytesPerSample = 4; // 32-bit float (4 bytes)
            break;
        case 16:
        default:
            oboeFormat = oboe::AudioFormat::I16;
            bytesPerSample = 2; // 16-bit integer (2 bytes)
            mBitDepth = 16;
            break;
    }

    mBytesPerFrame = static_cast<size_t>(mChannelCount) * bytesPerSample;
    mBytesPerFrameAtomic.store(mBytesPerFrame, std::memory_order_release);

    auto tryOpen = [&](oboe::PerformanceMode perfMode,
                       oboe::SharingMode sharingMode,
                       oboe::AudioFormat fmt) -> oboe::Result {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output);
        builder.setPerformanceMode(perfMode);
        builder.setSharingMode(sharingMode);
        builder.setAudioApi(oboe::AudioApi::AAudio);
        builder.setUsage(oboe::Usage::Media);
        builder.setContentType(oboe::ContentType::Music);
        builder.setSpatializationBehavior(oboe::SpatializationBehavior::Never);

        if (deviceId > 0) {
            builder.setDeviceId(deviceId); // Lock to USB DAC hardware endpoint
        }

        builder.setSampleRate(mSampleRate);
        builder.setChannelCount(mChannelCount);
        builder.setFormat(fmt);

        // Strict Audiophile Bit-Perfect Guarantees:
        // Reject any software sample rate conversion or channel/format remapping
        builder.setSampleRateConversionQuality(oboe::SampleRateConversionQuality::None);
        builder.setFormatConversionAllowed(false);
        builder.setChannelConversionAllowed(false);
        builder.setDataCallback(this);
        builder.setErrorCallback(this);

        std::shared_ptr<oboe::AudioStream> candidate;
        oboe::Result openRes = builder.openStream(candidate);
        if (openRes != oboe::Result::OK || !candidate) {
            return (openRes != oboe::Result::OK) ? openRes : oboe::Result::ErrorInternal;
        }

        if (sharingMode == oboe::SharingMode::Exclusive &&
            candidate->getSharingMode() != oboe::SharingMode::Exclusive) {
            __android_log_print(ANDROID_LOG_WARN, LOG_TAG,
                                "AAudio silently downgraded Exclusive to Shared (%d Hz); rejecting",
                                candidate->getSampleRate());
            candidate->close();
            return oboe::Result::ErrorUnavailable;
        }

        if (candidate->getSampleRate() != mSampleRate ||
            candidate->getChannelCount() != mChannelCount ||
            candidate->getFormat() != fmt) {
            __android_log_print(ANDROID_LOG_WARN, LOG_TAG,
                                "Oboe negotiated mismatch (requested %d Hz/%dch, got %d Hz/%dch); rejecting",
                                mSampleRate, mChannelCount,
                                candidate->getSampleRate(), candidate->getChannelCount());
            candidate->close();
            return oboe::Result::ErrorInvalidFormat;
        }

        // Maximize AAudio hardware FIFO depth so scheduling/CPU frequency dips don't underrun 2-burst MMAP defaults
        const int32_t capacityFrames = candidate->getBufferCapacityInFrames();
        if (capacityFrames > 0) {
            candidate->setBufferSizeInFrames(capacityFrames);
        }

        mStream = std::move(candidate);
        return oboe::Result::OK;
    };

    struct OpenAttempt {
        oboe::PerformanceMode perfMode;
        oboe::SharingMode sharingMode;
        oboe::AudioFormat format;
    };
    OpenAttempt attempts[4];
    size_t attemptCount = 0;
    attempts[attemptCount++] = {oboe::PerformanceMode::LowLatency, oboe::SharingMode::Exclusive, oboeFormat};
    if (isFloatInput) {
        attempts[attemptCount++] = {oboe::PerformanceMode::LowLatency, oboe::SharingMode::Exclusive, oboe::AudioFormat::I32};
    }
    // PerformanceMode::None avoids FastMixer's 44.1/48 kHz lock on Shared USB DAC streams
    attempts[attemptCount++] = {oboe::PerformanceMode::None, oboe::SharingMode::Shared, oboeFormat};
    if (isFloatInput) {
        attempts[attemptCount++] = {oboe::PerformanceMode::None, oboe::SharingMode::Shared, oboe::AudioFormat::I32};
    }

    oboe::Result result = oboe::Result::ErrorUnavailable;
    mExclusiveOpenResult = oboe::Result::ErrorUnavailable;
    for (size_t i = 0; i < attemptCount; ++i) {
        result = tryOpen(attempts[i].perfMode, attempts[i].sharingMode, attempts[i].format);
        if (attempts[i].sharingMode == oboe::SharingMode::Exclusive) {
            mExclusiveOpenResult = result;
        }
        if (result == oboe::Result::OK) {
            break;
        }
    }

    if (result != oboe::Result::OK || !mStream) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG,
                            "Failed to open bit-exact Oboe stream at %d Hz (%s); delegating to AudioSink fallback",
                            mSampleRate, oboe::convertToText(result));
        mStream.reset();
        mLastOpenResult = result;
        return false;
    }

    mConvertFloatToInt32 = (isFloatInput && mStream->getFormat() == oboe::AudioFormat::I32);
    mSampleRate = mStream->getSampleRate();
    mLastOpenResult = result;

    // Size ring proportionally (~500ms of opened stream format) so 44.1 kHz doesn't over-buffer ~8.7s
    const size_t targetRingBytes = std::clamp<size_t>(
        (static_cast<size_t>(mSampleRate) * mBytesPerFrame) / 2,
        65536ULL,
        DEFAULT_RING_BUFFER_CAPACITY
    );
    if (!mRingBuffer || mRingBuffer->capacity() != targetRingBytes) {
        mRingBuffer = std::make_unique<LockFreeRingBuffer>(targetRingBytes);
    } else {
        mRingBuffer->reset();
    }
    mFlushRequested.store(false, std::memory_order_release);
    mTotalFramesWritten.store(0, std::memory_order_relaxed);
    mTotalFramesRendered.store(0, std::memory_order_relaxed);
    mUnderflowCount.store(0, std::memory_order_relaxed);

    __android_log_print(ANDROID_LOG_INFO, LOG_TAG,
                        "Opened Oboe Stream: %d Hz, %d channels, %d-bit%s, API: %s, Sharing: %s, Burst: %d",
                        mStream->getSampleRate(),
                        mStream->getChannelCount(),
                        mBitDepth,
                        mConvertFloatToInt32 ? " (Float->I32)" : "",
                        (mStream->getAudioApi() == oboe::AudioApi::AAudio ? "AAudio" : "OpenSLES"),
                        (mStream->getSharingMode() == oboe::SharingMode::Exclusive ? "Exclusive" : "Shared"),
                        mStream->getFramesPerBurst());

    return true;
}

size_t OboeStreamEngine::writePcm(const uint8_t* data, size_t bytes) {
    if (!data || bytes == 0 || !mRingBuffer ||
        mStreamDisconnected.load(std::memory_order_acquire) ||
        mFlushRequested.load(std::memory_order_acquire)) {
        return 0;
    }

    const size_t bpf = mBytesPerFrameAtomic.load(std::memory_order_acquire);
    const size_t avail = mRingBuffer->getAvailableWrite();
    const size_t alignedAvail = (bpf > 0)
        ? (avail / bpf) * bpf
        : avail;
    const size_t alignedBytes = (bpf > 0)
        ? (bytes / bpf) * bpf
        : bytes;
    const size_t bytesToCopy = std::min(alignedBytes, alignedAvail);
    if (bytesToCopy == 0) return 0;

    size_t written = 0;
    if (mConvertFloatToInt32) {
        const float* src = reinterpret_cast<const float*>(data);
        size_t samplesLeft = bytesToCopy / sizeof(float);
        constexpr size_t kChunkSamples = 1024;
        int32_t scratch[kChunkSamples];
        size_t offset = 0;
        while (samplesLeft > 0) {
            const size_t chunk = std::min(samplesLeft, kChunkSamples);
            for (size_t i = 0; i < chunk; ++i) {
                const float raw = src[offset + i];
                const float sample = std::isfinite(raw) ? std::max(-1.0f, std::min(1.0f, raw)) : 0.0f;
                const int64_t scaled = static_cast<int64_t>(
                    std::llround(static_cast<double>(sample) * 2147483648.0)
                );
                scratch[i] = static_cast<int32_t>(
                    std::max<int64_t>(-2147483648LL, std::min<int64_t>(2147483647LL, scaled))
                );
            }
            const size_t chunkBytes = chunk * sizeof(int32_t);
            const size_t chunkWritten = mRingBuffer->write(
                reinterpret_cast<const uint8_t*>(scratch), chunkBytes
            );
            written += chunkWritten;
            if (chunkWritten < chunkBytes) break;
            offset += chunk;
            samplesLeft -= chunk;
        }
    } else {
        written = mRingBuffer->write(data, bytesToCopy);
    }

    if (written > 0 && bpf > 0) {
        mTotalFramesWritten.fetch_add(written / bpf, std::memory_order_relaxed);
    }
    return written;
}

bool OboeStreamEngine::start() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream) return false;
    oboe::Result result = mStream->requestStart();
    return result == oboe::Result::OK;
}

bool OboeStreamEngine::pause() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream) return false;
    oboe::Result result = mStream->requestPause();
    return result == oboe::Result::OK;
}

bool OboeStreamEngine::flush() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream) {
        if (mRingBuffer) mRingBuffer->reset();
        mFlushRequested.store(false, std::memory_order_release);
        return false;
    }

    // Blocking pause so no RT callback is concurrently reading while clearing the SPSC ring.
    oboe::StreamState state = mStream->getState();
    if (state == oboe::StreamState::Starting || state == oboe::StreamState::Started ||
        state == oboe::StreamState::Pausing) {
        mStream->pause(100 * oboe::kNanosPerMillisecond);
        state = mStream->getState();
    }

    if (state == oboe::StreamState::Paused || state == oboe::StreamState::Stopped || state == oboe::StreamState::Open) {
        if (mRingBuffer) {
            mRingBuffer->reset();
        }
        mFlushRequested.store(false, std::memory_order_release);
        oboe::Result result = mStream->requestFlush();
        return result == oboe::Result::OK;
    }

    // Stream still active/transitioning: defer ring clear to onAudioReady() to preserve SPSC thread safety.
    mFlushRequested.store(true, std::memory_order_release);
    return true;
}

bool OboeStreamEngine::stop() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream) return false;
    oboe::Result result = mStream->requestStop();
    return result == oboe::Result::OK;
}

void OboeStreamEngine::close() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    closeStreamInternal();
}

void OboeStreamEngine::closeStreamInternal() {
    if (mStream) {
        mStream->stop();
        mStream->close();
        mStream.reset();
    }
    mConvertFloatToInt32 = false;
    mFlushRequested.store(false, std::memory_order_release);
    if (mRingBuffer) {
        mRingBuffer->reset();
    }
}

bool OboeStreamEngine::hasDrained() const noexcept {
    if (!mRingBuffer) return true;
    return mRingBuffer->getAvailableRead() == 0;
}

int64_t OboeStreamEngine::getHardwareTimestampUs() {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream || mStreamDisconnected.load(std::memory_order_acquire) || mSampleRate <= 0) return 0;

    int64_t framePosition = 0;
    int64_t timeNanoseconds = 0;

    // Interrogate hardware clock directly via AAudio timestamp
    oboe::Result result = mStream->getTimestamp(CLOCK_MONOTONIC, &framePosition, &timeNanoseconds);
    if (result == oboe::Result::OK && framePosition >= 0) {
        return (framePosition * 1000000LL) / mSampleRate;
    }

    // Fallback: estimate from total rendered frames
    int64_t rendered = mTotalFramesRendered.load(std::memory_order_relaxed);
    return (rendered * 1000000LL) / mSampleRate;
}

oboe::DataCallbackResult OboeStreamEngine::onAudioReady(
    oboe::AudioStream * /* audioStream */,
    void *audioData,
    int32_t numFrames
) {
    if (__builtin_expect(!audioData || numFrames <= 0, 0)) {
        return oboe::DataCallbackResult::Continue;
    }

    const size_t bpf = mBytesPerFrameAtomic.load(std::memory_order_acquire);
    const size_t requestedBytes = static_cast<size_t>(numFrames) * bpf;
    uint8_t* out = static_cast<uint8_t*>(audioData);

    if (__builtin_expect(mFlushRequested.load(std::memory_order_acquire), 0)) {
        if (mRingBuffer) mRingBuffer->reset();
        mFlushRequested.store(false, std::memory_order_release);
    }

    const size_t bytesRead = mRingBuffer ? mRingBuffer->read(out, requestedBytes) : 0;

    if (__builtin_expect(bytesRead < requestedBytes, 0)) {
        // Underflow: zero-pad remainder to prevent loud clicks or audio bursts
        std::memset(out + bytesRead, 0, requestedBytes - bytesRead);
        mUnderflowCount.fetch_add(1, std::memory_order_relaxed);
    }

    // Advance clock strictly by real audio frames rendered, excluding underrun silence padding.
    if (bpf > 0 && bytesRead > 0) {
        mTotalFramesRendered.fetch_add(static_cast<int64_t>(bytesRead / bpf), std::memory_order_relaxed);
    }
    return oboe::DataCallbackResult::Continue;
}

void OboeStreamEngine::onErrorAfterClose(
    oboe::AudioStream * /* audioStream */,
    oboe::Result error
) {
    mStreamDisconnected.store(true, std::memory_order_release);
    __android_log_print(ANDROID_LOG_WARN, LOG_TAG,
                        "Oboe stream closed due to error/disconnect: %s",
                        oboe::convertToText(error));

    if (mDisconnectCallback) {
        mDisconnectCallback(static_cast<int32_t>(error));
    }
}

int32_t OboeStreamEngine::getActualSampleRate() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream ? mStream->getSampleRate() : mSampleRate;
}

bool OboeStreamEngine::isStreamOpen() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream != nullptr && !mStreamDisconnected.load(std::memory_order_acquire);
}

bool OboeStreamEngine::isExclusive() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream != nullptr &&
           !mStreamDisconnected.load(std::memory_order_acquire) &&
           mStream->getSharingMode() == oboe::SharingMode::Exclusive;
}

const char* OboeStreamEngine::getSharingModeName() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream || mStreamDisconnected.load(std::memory_order_acquire)) return "Closed";
    return mStream->getSharingMode() == oboe::SharingMode::Exclusive ? "Exclusive" : "Shared";
}

const char* OboeStreamEngine::getAudioApiName() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (!mStream || mStreamDisconnected.load(std::memory_order_acquire)) return "None";
    return mStream->getAudioApi() == oboe::AudioApi::AAudio ? "AAudio" : "OpenSLES";
}

int32_t OboeStreamEngine::getFramesPerBurst() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream ? mStream->getFramesPerBurst() : 0;
}

int32_t OboeStreamEngine::getBufferSizeInFrames() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    return mStream ? mStream->getBufferSizeInFrames() : 0;
}

const char* OboeStreamEngine::getLastOpenResultText() const noexcept {
    std::lock_guard<std::mutex> lock(mStreamMutex);
    if (mStream && !mStreamDisconnected.load(std::memory_order_acquire)) {
        if (mStream->getSharingMode() == oboe::SharingMode::Exclusive) {
            return "OK (Exclusive MMAP Bit-Exact)";
        } else {
            thread_local char sMsg[128];
            snprintf(sMsg, sizeof(sMsg), "Shared OK (Exclusive rejected by HAL: %s)", oboe::convertToText(mExclusiveOpenResult));
            return sMsg;
        }
    }
    return oboe::convertToText(mLastOpenResult);
}
