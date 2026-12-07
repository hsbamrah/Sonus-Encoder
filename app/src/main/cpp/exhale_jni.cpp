#include <functional>
#include <jni.h>
#include <string>

#include "exhale_bridge.h"
#include "lame_bridge.h"
#include "mediainfo_bridge.h"
#include "opus_bridge.h"

namespace {

std::string jstringToStdString(JNIEnv* env, jstring jstr) {
    if (jstr == nullptr) {
        return std::string();
    }
    const char* utf = env->GetStringUTFChars(jstr, nullptr);
    if (utf == nullptr) {
        return std::string();
    }
    std::string out(utf);
    env->ReleaseStringUTFChars(jstr, utf);
    return out;
}

jobject makeNativeResult(JNIEnv* env, int exitCode, const std::string& log) {
    jclass resultClass = env->FindClass("com/sonususac/app/nativebridge/NativeEncodeResult");
    if (resultClass == nullptr) {
        return nullptr;
    }
    jmethodID ctor = env->GetMethodID(resultClass, "<init>", "(ILjava/lang/String;)V");
    if (ctor == nullptr) {
        return nullptr;
    }
    jstring jLog = env->NewStringUTF(log.c_str());
    return env->NewObject(resultClass, ctor, static_cast<jint>(exitCode), jLog);
}

std::function<void(int)> makeJniProgressCallback(JNIEnv* env, jobject jListener) {
    if (jListener == nullptr) {
        return nullptr;
    }
    jclass listenerClass = env->GetObjectClass(jListener);
    if (listenerClass == nullptr) {
        return nullptr;
    }
    jmethodID onProgressMid = env->GetMethodID(listenerClass, "onProgress", "(I)V");
    env->DeleteLocalRef(listenerClass);
    if (onProgressMid == nullptr) {
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        return nullptr;
    }
    return [env, jListener, onProgressMid](int percent) {
        env->CallVoidMethod(jListener, onProgressMid, static_cast<jint>(percent));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
    };
}

} // namespace

extern "C" JNIEXPORT jobject JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeEncodeWav(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPresetCode,
    jstring jInputWavPath,
    jstring jOutputMp4Path,
    jobject jProgressListener
) {
    const std::string presetCode = jstringToStdString(env, jPresetCode);
    const std::string inputWavPath = jstringToStdString(env, jInputWavPath);
    const std::string outputMp4Path = jstringToStdString(env, jOutputMp4Path);
    const std::function<void(int)> progressCb = makeJniProgressCallback(env, jProgressListener);

    const ExhaleBridgeResult result = runExhaleEncode(
        presetCode,
        inputWavPath,
        outputMp4Path,
        progressCb
    );
    return makeNativeResult(env, result.exitCode, result.log);
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeEncodeOpusWav(
    JNIEnv* env,
    jobject /* thiz */,
    jint jBitrateKbps,
    jstring jInputWavPath,
    jstring jOutputOpusPath,
    jobject jProgressListener
) {
    const std::string inputWavPath = jstringToStdString(env, jInputWavPath);
    const std::string outputOpusPath = jstringToStdString(env, jOutputOpusPath);
    const std::function<void(int)> progressCb = makeJniProgressCallback(env, jProgressListener);

    const OpusBridgeResult result = runOpusEncode(
        static_cast<int>(jBitrateKbps),
        inputWavPath,
        outputOpusPath,
        progressCb
    );
    return makeNativeResult(env, result.exitCode, result.log);
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeEncodeMp3Wav(
    JNIEnv* env,
    jobject /* thiz */,
    jint jBitrateKbps,
    jstring jInputWavPath,
    jstring jOutputMp3Path,
    jstring jTitle,
    jstring jArtist,
    jstring jAlbum,
    jstring jYear,
    jstring jGenre,
    jobject jProgressListener
) {
    const std::string inputWavPath = jstringToStdString(env, jInputWavPath);
    const std::string outputMp3Path = jstringToStdString(env, jOutputMp3Path);
    LameId3Tags tags;
    tags.title = jstringToStdString(env, jTitle);
    tags.artist = jstringToStdString(env, jArtist);
    tags.album = jstringToStdString(env, jAlbum);
    tags.year = jstringToStdString(env, jYear);
    tags.genre = jstringToStdString(env, jGenre);
    const std::function<void(int)> progressCb = makeJniProgressCallback(env, jProgressListener);

    const LameBridgeResult result = runLameMp3Encode(
        static_cast<int>(jBitrateKbps),
        inputWavPath,
        outputMp3Path,
        tags,
        progressCb
    );
    return makeNativeResult(env, result.exitCode, result.log);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeGetVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF("exhale 1.2.2 (ISO/IEC 23003-3 USAC / xHE-AAC NDK)");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeGetOpusVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string ver = getSonusOpusVersion();
    return env->NewStringUTF(ver.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeGetLameVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string ver = getSonusLameVersion();
    return env->NewStringUTF(ver.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeGetMediaInfoVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string ver = getSonusMediaInfoVersion();
    return env->NewStringUTF(ver.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeInspectMediaInfoFile(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jFilePath,
    jstring jDisplayName
) {
    const std::string filePath = jstringToStdString(env, jFilePath);
    const std::string displayName = jstringToStdString(env, jDisplayName);
    const std::string report = inspectMediaInfoFilePath(filePath, displayName);
    return env->NewStringUTF(report.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeInspectMediaInfoFd(
    JNIEnv* env,
    jobject /* thiz */,
    jint jFd,
    jstring jDisplayName
) {
    const std::string displayName = jstringToStdString(env, jDisplayName);
    const std::string report = inspectMediaInfoFd(static_cast<int>(jFd), displayName);
    return env->NewStringUTF(report.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sonususac_app_nativebridge_SonusNativeEncoder_nativeInspectMediaInfoBytes(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray jData,
    jstring jDisplayName
) {
    if (jData == nullptr) {
        return env->NewStringUTF("");
    }
    const jsize len = env->GetArrayLength(jData);
    if (len <= 0) {
        return env->NewStringUTF("");
    }
    jbyte* ptr = env->GetByteArrayElements(jData, nullptr);
    if (ptr == nullptr) {
        return env->NewStringUTF("");
    }
    const std::string displayName = jstringToStdString(env, jDisplayName);
    const std::string report = inspectMediaInfoBytes(
        reinterpret_cast<const uint8_t*>(ptr),
        static_cast<size_t>(len),
        displayName
    );
    env->ReleaseByteArrayElements(jData, ptr, JNI_ABORT);
    return env->NewStringUTF(report.c_str());
}
