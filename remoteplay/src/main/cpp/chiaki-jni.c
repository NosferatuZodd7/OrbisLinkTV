// SPDX-License-Identifier: AGPL-3.0-or-later

#include <jni.h>

#include <chiaki/common.h>

JNIEXPORT jstring JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_libInit(JNIEnv *env, jobject thiz)
{
	(void)thiz;
	return (*env)->NewStringUTF(env, chiaki_error_string(chiaki_lib_init()));
}
