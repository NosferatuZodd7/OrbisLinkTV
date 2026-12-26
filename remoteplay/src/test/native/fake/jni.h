// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The part of Android's jni.h that our native code uses, for the host tests: each test fills in the functions it needs.
#pragma once
#include <stdint.h>
#define JNIEXPORT
#define JNICALL
#define JNI_OK 0
#define JNI_VERSION_1_6 0x00010006
#define JNI_FALSE 0
#define JNI_TRUE 1
typedef int32_t jint, jsize;
typedef int64_t jlong;
typedef int8_t jbyte;
typedef uint8_t jboolean;
typedef double jdouble;
typedef void *jobject, *jclass, *jstring, *jbyteArray, *jdoubleArray, *jmethodID;
typedef const struct JNINativeInterface *JNIEnv;
typedef const struct JNIInvokeInterface *JavaVM;
struct JNIInvokeInterface
{
	jint (*GetEnv)(JavaVM *, void **, jint);
	jint (*AttachCurrentThread)(JavaVM *, JNIEnv **, void *);
	jint (*AttachCurrentThreadAsDaemon)(JavaVM *, JNIEnv **, void *);
	jint (*DetachCurrentThread)(JavaVM *);
};
struct JNINativeInterface
{
	jint (*GetJavaVM)(JNIEnv *, JavaVM **);
	jclass (*FindClass)(JNIEnv *, const char *);
	jclass (*GetObjectClass)(JNIEnv *, jobject);
	jmethodID (*GetMethodID)(JNIEnv *, jclass, const char *, const char *);
	jobject (*NewObject)(JNIEnv *, jclass, jmethodID, ...);
	void (*CallVoidMethod)(JNIEnv *, jobject, jmethodID, ...);
	jobject (*NewGlobalRef)(JNIEnv *, jobject);
	void (*DeleteGlobalRef)(JNIEnv *, jobject);
	void (*DeleteLocalRef)(JNIEnv *, jobject);
	jboolean (*ExceptionCheck)(JNIEnv *);
	void (*ExceptionClear)(JNIEnv *);
	jint (*ThrowNew)(JNIEnv *, jclass, const char *);
	jsize (*GetArrayLength)(JNIEnv *, jobject);
	void (*GetByteArrayRegion)(JNIEnv *, jbyteArray, jsize, jsize, jbyte *);
	void (*SetDoubleArrayRegion)(JNIEnv *, jdoubleArray, jsize, jsize, const jdouble *);
	const char *(*GetStringUTFChars)(JNIEnv *, jstring, jboolean *);
	void (*ReleaseStringUTFChars)(JNIEnv *, jstring, const char *);
	jobject (*NewDirectByteBuffer)(JNIEnv *, void *, jlong);
	void *(*GetDirectBufferAddress)(JNIEnv *, jobject);
	jlong (*GetDirectBufferCapacity)(JNIEnv *, jobject);
};
