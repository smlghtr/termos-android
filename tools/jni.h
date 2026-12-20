/* Minimal fake jni.h so termos_pty.c can be exercised on a plain Linux host. */
#ifndef FAKE_JNI_H
#define FAKE_JNI_H

#include <stddef.h>

typedef int jint;
typedef signed char jbyte;
typedef short jsize;
typedef unsigned char jboolean;
typedef void *jclass;
typedef void *jobject;

struct jstr { const char *s; };
typedef struct jstr *jstring;

struct jarr { int n; char **v; };
typedef struct jarr *jobjectArray;

struct jbytes { jbyte *data; int len; };
typedef struct jbytes *jbyteArray;

struct jints { jint v[16]; int len; };
typedef struct jints *jintArray;

#define JNIEXPORT __attribute__((visibility("default")))
#define JNICALL
#define JNI_FALSE 0
#define JNI_TRUE 1

struct JNINativeInterface {
    jclass (*FindClass)(void *, const char *);
    void (*ThrowNew)(void *, jclass, const char *);
    jsize (*GetArrayLength)(void *, jobjectArray);
    jobject (*GetObjectArrayElement)(void *, jobjectArray, jsize);
    const char *(*GetStringUTFChars)(void *, jstring, void *);
    void (*ReleaseStringUTFChars)(void *, jstring, const char *);
    void (*DeleteLocalRef)(void *, jobject);
    void (*SetByteArrayRegion)(void *, jbyteArray, jsize, jsize, const jbyte *);
    void (*GetByteArrayRegion)(void *, jbyteArray, jsize, jsize, jbyte *);
    jintArray (*NewIntArray)(void *, jsize);
    void (*SetIntArrayRegion)(void *, jintArray, jsize, jsize, const jint *);
};
typedef const struct JNINativeInterface *JNIEnv;

#endif
