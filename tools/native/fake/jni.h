/* A stand-in jni.h with only what app/src/main/cpp/mmaudio.c uses, so tools/native-test.sh builds it on Linux. */
#ifndef MM_FAKE_JNI_H
#define MM_FAKE_JNI_H
#include <stdint.h>
typedef int32_t jint;
typedef int64_t jlong;
typedef float jfloat;
typedef void *jobject;
typedef float *jfloatArray; /* the test's arrays are plain C arrays */
typedef int64_t *jlongArray;
typedef const char *jstring;
struct MMFakeJni;
typedef const struct MMFakeJni *JNIEnv;
struct MMFakeJni {
    void (*GetFloatArrayRegion)(JNIEnv *, jfloatArray, jint, jint, jfloat *);
    void (*SetFloatArrayRegion)(JNIEnv *, jfloatArray, jint, jint, const jfloat *);
    void (*SetLongArrayRegion)(JNIEnv *, jlongArray, jint, jint, const jlong *);
    jstring (*NewStringUTF)(JNIEnv *, const char *);
};
#define JNIEXPORT
#define JNICALL
#endif
