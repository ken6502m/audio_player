// Monkey's Audio SDK 의 디코더를 ApeDecoder.kt 에 연결한다.
#include <jni.h>
#include <string>
#include "All.h"
#include "MACLib.h"
#include "CharacterHelper.h"

using namespace APE;

static IAPEDecompress *decoder(jlong handle) { return reinterpret_cast<IAPEDecompress *>(handle); }

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_example_audioplayer_ApeDecoder_##name

// path 는 UTF-8 바이트. 실패하면 -(오류 코드)
JNI(jlong, nativeOpen)(JNIEnv *env, jobject, jbyteArray path) {
    std::string utf8(static_cast<size_t>(env->GetArrayLength(path)), '\0');
    env->GetByteArrayRegion(path, 0, static_cast<jsize>(utf8.size()), reinterpret_cast<jbyte *>(&utf8[0]));
    int error = APE_ERROR_UNDEFINED;
    try {
        CSmartPtr<str_utfn> wide(CAPECharacterHelper::GetUTFNFromUTF8(
            reinterpret_cast<const str_utf8 *>(utf8.c_str())), true);
        IAPEDecompress *d = CreateIAPEDecompress(wide, &error, true, false, false);
        if (d != nullptr) {
            d->SetNumberOfThreads(2);
            return reinterpret_cast<jlong>(d);
        }
    } catch (...) {
    }
    return error > 0 ? -error : -1;
}

// {샘플레이트, 비트, 채널, 블록 바이트 수, 전체 블록 수, 부동소수점 여부}
JNI(jlongArray, nativeInfo)(JNIEnv *env, jobject, jlong handle) {
    IAPEDecompress *d = decoder(handle);
    const jlong v[6] = {
        d->GetInfo(IAPEInfo::APE_INFO_SAMPLE_RATE),
        d->GetInfo(IAPEInfo::APE_INFO_BITS_PER_SAMPLE),
        d->GetInfo(IAPEInfo::APE_INFO_CHANNELS),
        d->GetInfo(IAPEInfo::APE_INFO_BLOCK_ALIGN),
        d->GetInfo(IAPEInfo::APE_INFO_TOTAL_BLOCKS),
        (d->GetInfo(IAPEInfo::APE_INFO_FORMAT_FLAGS) & APE_FORMAT_FLAG_FLOATING_POINT) ? 1 : 0,
    };
    jlongArray result = env->NewLongArray(6);
    if (result != nullptr) env->SetLongArrayRegion(result, 0, 6, v);
    return result;
}

JNI(jint, nativeSeek)(JNIEnv *, jobject, jlong handle, jlong block) {
    try {
        return decoder(handle)->Seek(block);
    } catch (...) {
        return APE_ERROR_UNDEFINED;
    }
}

// 읽은 블록 수. 실패하면 -(오류 코드)
JNI(jint, nativeRead)(JNIEnv *env, jobject, jlong handle, jbyteArray buffer, jint blocks) {
    jbyte *out = env->GetByteArrayElements(buffer, nullptr);
    if (out == nullptr) return -1;
    int64 got = 0;
    int error = APE_ERROR_UNDEFINED;
    try {
        error = decoder(handle)->GetData(reinterpret_cast<unsigned char *>(out), blocks, &got);
    } catch (...) {
    }
    env->ReleaseByteArrayElements(buffer, out, 0);
    // 일부 프레임만 손상된 경우 SDK 가 그 구간을 무음으로 채우므로 계속 재생한다.
    if (error == APE_ERROR_SUCCESS || (error == APE_ERROR_INVALID_CHECKSUM && got > 0)) return static_cast<jint>(got);
    return -error;
}

JNI(void, nativeClose)(JNIEnv *, jobject, jlong handle) { delete decoder(handle); }
