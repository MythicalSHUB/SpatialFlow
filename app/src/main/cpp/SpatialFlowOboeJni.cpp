
#include <jni.h>
#include <android/log.h>
#include <mutex>
#include "OboeStreamEngine.h"

#define LOG_TAG "SpatialFlowOboeJNI"

static OboeStreamEngine* gEngine = nullptr;
static JavaVM* gJavaVM = nullptr;
static std::mutex gCallbackMutex;
static jobject gEngineObject = nullptr;      // global ref to the NativeOboeEngine class
static jmethodID gOnDisconnectMethodId = nullptr;

static void throwIllegalArgumentException(JNIEnv* env, const char* message) {
    if (!env || env->ExceptionCheck()) return;
    jclass iae = env->FindClass("java/lang/IllegalArgumentException");
    if (iae != nullptr) {
        env->ThrowNew(iae, message);
        env->DeleteLocalRef(iae);
    }
}

jint JNI_OnLoad(JavaVM* vm, void* /* reserved */) {
    gJavaVM = vm;
    return JNI_VERSION_1_6;
}

void JNI_OnUnload(JavaVM* vm, void* /* reserved */) {
    if (gEngine) {
        gEngine->setDisconnectCallback(nullptr);
        delete gEngine;
        gEngine = nullptr;
    }
    JavaVM* targetVm = vm ? vm : gJavaVM;
    jobject globalRefToDelete = nullptr;
    {
        std::lock_guard<std::mutex> lock(gCallbackMutex);
        globalRefToDelete = gEngineObject;
        gEngineObject = nullptr;
        gOnDisconnectMethodId = nullptr;
    }
    if (globalRefToDelete && targetVm) {
        JNIEnv* env = nullptr;
        if (targetVm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK && env != nullptr) {
            env->DeleteGlobalRef(globalRefToDelete);
        }
    }
}

// Helper: invoke the Kotlin onNativeStreamDisconnected callback from native thread.
static void fireDisconnected(int32_t errorCode) {
    JavaVM* vm = gJavaVM;
    if (!vm) return;

    JNIEnv* env = nullptr;
    jint res = vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
    bool attached = false;

    if (res == JNI_EDETACHED) {
        if (vm->AttachCurrentThread(&env, nullptr) == JNI_OK && env != nullptr) {
            attached = true;
        }
    } else if (res != JNI_OK) {
        return;
    }

    if (!env) return;

    jobject localEngineClass = nullptr;
    jmethodID methodId = nullptr;
    {
        std::lock_guard<std::mutex> lock(gCallbackMutex);
        if (gEngineObject != nullptr && gOnDisconnectMethodId != nullptr) {
            localEngineClass = env->NewLocalRef(gEngineObject);
            methodId = gOnDisconnectMethodId;
        }
    }

    if (localEngineClass != nullptr && methodId != nullptr) {
        env->CallStaticVoidMethod(static_cast<jclass>(localEngineClass), methodId, errorCode);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            __android_log_print(ANDROID_LOG_WARN, LOG_TAG,
                                "Exception thrown while firing stream-disconnect callback");
        }
        env->DeleteLocalRef(localEngineClass);
    }

    if (attached) {
        vm->DetachCurrentThread();
    }
}

extern "C" {

JNIEXPORT void JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeInit(
    JNIEnv* env,
    jobject /* thiz */
) {
    if (gJavaVM == nullptr) {
        env->GetJavaVM(&gJavaVM);
    }
    if (!gEngine) {
        gEngine = new OboeStreamEngine();
    }

    // Hold a global reference to the Kotlin singleton class so the native error
    // callback can invoke onNativeStreamDisconnected (static method on the singleton).
    {
        std::lock_guard<std::mutex> lock(gCallbackMutex);
        if (!gEngineObject) {
            jclass clazz = env->FindClass("com/codetrio/spatialflow/service/dac/NativeOboeEngine");
            if (clazz != nullptr && !env->ExceptionCheck()) {
                jobject globalRef = env->NewGlobalRef(clazz);
                jmethodID methodId = env->GetStaticMethodID(
                    clazz,
                    "onNativeStreamDisconnected",
                    "(I)V");
                if (env->ExceptionCheck() || methodId == nullptr || globalRef == nullptr) {
                    if (env->ExceptionCheck()) {
                        env->ExceptionClear();
                    }
                    if (globalRef != nullptr) {
                        env->DeleteGlobalRef(globalRef);
                    }
                    gEngineObject = nullptr;
                    gOnDisconnectMethodId = nullptr;
                    __android_log_print(ANDROID_LOG_WARN, LOG_TAG,
                                        "onNativeStreamDisconnected method not found on NativeOboeEngine");
                } else {
                    gEngineObject = globalRef;
                    gOnDisconnectMethodId = methodId;
                }
                env->DeleteLocalRef(clazz);
            } else {
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                }
                if (clazz != nullptr) {
                    env->DeleteLocalRef(clazz);
                }
                __android_log_print(ANDROID_LOG_ERROR, LOG_TAG,
                                    "NativeOboeEngine class not found");
            }
        }
    }

    gEngine->setDisconnectCallback(fireDisconnected);
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeOpenStream(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint deviceId,
    jint sampleRate,
    jint channels,
    jint bitDepth
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->openStream(deviceId, sampleRate, channels, bitDepth) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeWriteDirectBuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject directByteBuffer,
    jint offsetBytes,
    jint lengthBytes
) {
    if (!directByteBuffer) {
        throwIllegalArgumentException(env, "Direct ByteBuffer must not be null");
        return 0;
    }

    uint8_t* bufferPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(directByteBuffer));
    jlong capacity = env->GetDirectBufferCapacity(directByteBuffer);
    if (!bufferPtr || capacity < 0) {
        throwIllegalArgumentException(env, "ByteBuffer must be a valid direct ByteBuffer");
        return 0;
    }

    if (offsetBytes < 0 || lengthBytes <= 0 ||
        static_cast<jlong>(offsetBytes) > capacity - static_cast<jlong>(lengthBytes)) {
        throwIllegalArgumentException(env, "Direct ByteBuffer offset/length out of bounds");
        return 0;
    }

    if (!gEngine) return 0;

    return static_cast<jint>(gEngine->writePcm(bufferPtr + offsetBytes, static_cast<size_t>(lengthBytes)));
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeWriteByteArray(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray byteArray,
    jint offset,
    jint length
) {
    if (!byteArray) {
        throwIllegalArgumentException(env, "ByteArray must not be null");
        return 0;
    }

    jsize arrayLength = env->GetArrayLength(byteArray);
    if (offset < 0 || length <= 0 || arrayLength < 0 ||
        static_cast<jlong>(offset) > static_cast<jlong>(arrayLength) - static_cast<jlong>(length)) {
        throwIllegalArgumentException(env, "ByteArray offset/length out of bounds");
        return 0;
    }

    if (!gEngine) return 0;

    jbyte* bytes = env->GetByteArrayElements(byteArray, nullptr);
    if (!bytes) {
        if (env->ExceptionCheck()) {
            return 0;
        }
        return 0;
    }

    size_t written = gEngine->writePcm(reinterpret_cast<const uint8_t*>(bytes + offset), static_cast<size_t>(length));
    env->ReleaseByteArrayElements(byteArray, bytes, JNI_ABORT);

    return static_cast<jint>(written);
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeStart(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativePause(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->pause() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeFlush(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->flush() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeStop(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->stop() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeClose(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (gEngine) {
        gEngine->close();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeHasDrained(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_TRUE;
    return gEngine->hasDrained() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetHardwareTimestampUs(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return static_cast<jlong>(gEngine->getHardwareTimestampUs());
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetSampleRate(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getSampleRate();
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetChannelCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getChannelCount();
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetBitDepth(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getBitDepth();
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeIsStreamOpen(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->isStreamOpen() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeIsExclusive(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return JNI_FALSE;
    return gEngine->isExclusive() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetSharingMode(
    JNIEnv* env,
    jobject /* thiz */
) {
    if (!gEngine) return env->NewStringUTF("Closed");
    return env->NewStringUTF(gEngine->getSharingModeName());
}

JNIEXPORT jstring JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetAudioApi(
    JNIEnv* env,
    jobject /* thiz */
) {
    if (!gEngine) return env->NewStringUTF("None");
    return env->NewStringUTF(gEngine->getAudioApiName());
}

JNIEXPORT jstring JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetLastError(
    JNIEnv* env,
    jobject /* thiz */
) {
    if (!gEngine) return env->NewStringUTF("Engine not initialized");
    return env->NewStringUTF(gEngine->getLastOpenResultText());
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetActualSampleRate(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getActualSampleRate();
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetFramesPerBurst(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getFramesPerBurst();
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetBufferSizeInFrames(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return gEngine->getBufferSizeInFrames();
}

JNIEXPORT jint JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetUnderflowCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return static_cast<jint>(gEngine->getUnderflowCount());
}

JNIEXPORT jlong JNICALL
Java_com_codetrio_spatialflow_service_dac_NativeOboeEngine_nativeGetTotalFramesRendered(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    if (!gEngine) return 0;
    return static_cast<jlong>(gEngine->getTotalFramesRendered());
}

} // extern "C"
