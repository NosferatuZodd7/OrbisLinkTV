// SPDX-License-Identifier: AGPL-3.0-or-later
#pragma once
#include <android/native_window.h>
#include <jni.h>
ANativeWindow *ANativeWindow_fromSurface(JNIEnv *env, jobject surface);
