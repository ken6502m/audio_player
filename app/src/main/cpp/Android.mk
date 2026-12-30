LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := apedecoder
LOCAL_C_INCLUDES := $(LOCAL_PATH)/mac/MACLib $(LOCAL_PATH)/mac/Shared
MAC_SRC := $(wildcard $(LOCAL_PATH)/mac/MACLib/*.cpp) \
           $(wildcard $(LOCAL_PATH)/mac/MACLib/Old/*.cpp) \
           $(filter-out %/WinFileIO.cpp, $(wildcard $(LOCAL_PATH)/mac/Shared/*.cpp))
LOCAL_SRC_FILES := ape_jni.cpp $(MAC_SRC:$(LOCAL_PATH)/%=%)
# 디버그 빌드에서도 디코더는 최적화한다 (-O0 이면 실시간 재생이 어렵다)
LOCAL_CFLAGS := -O3 -DPLATFORM_LINUX -DPLATFORM_ANDROID -fvisibility=hidden -ffunction-sections -fdata-sections
LOCAL_LDFLAGS := -Wl,--gc-sections
include $(BUILD_SHARED_LIBRARY)
