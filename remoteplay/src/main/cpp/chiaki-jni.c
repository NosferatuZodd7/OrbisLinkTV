// SPDX-License-Identifier: AGPL-3.0-or-later

#include <jni.h>

#include <chiaki/common.h>

#include "chiaki-log.h"
#include "discovery.h"
#include "registration.h"

#include <stdlib.h>
#include <string.h>

// Must match ChiakiNative.FIELDS_PER_CONSOLE and the order consolesFrom() reads.
#define FIELDS_PER_CONSOLE 8

JNIEXPORT jstring JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_libInit(JNIEnv *env, jobject thiz)
{
	(void)thiz;
	return (*env)->NewStringUTF(env, chiaki_error_string(chiaki_lib_init()));
}

static void throw_new(JNIEnv *env, const char *class_name, const char *message)
{
	jclass type = (*env)->FindClass(env, class_name);
	if(type)
	{
		(*env)->ThrowNew(env, type, message);
		(*env)->DeleteLocalRef(env, type);
	}
}

// Text from the network goes out as raw bytes, decoded as UTF-8 in Kotlin:
// NewStringUTF takes modified UTF-8 and breaks on 4-byte characters (emoji).
static bool put_bytes(JNIEnv *env, jobjectArray array, jsize index, const char *text)
{
	if(!text)
		return true;
	const jsize length = (jsize)strlen(text);
	jbyteArray bytes = (*env)->NewByteArray(env, length);
	if(!bytes)
		return false;
	(*env)->SetByteArrayRegion(env, bytes, 0, length, (const jbyte *)text);
	if(!(*env)->ExceptionCheck(env))
		(*env)->SetObjectArrayElement(env, array, index, bytes);
	(*env)->DeleteLocalRef(env, bytes);
	return !(*env)->ExceptionCheck(env);
}

static jobjectArray to_java(JNIEnv *env, OltvDiscoveryResult *result)
{
	jclass byte_array = (*env)->FindClass(env, "[B");
	if(!byte_array)
		return NULL;
	jobjectArray array = (*env)->NewObjectArray(env, (jsize)(result->count * FIELDS_PER_CONSOLE), byte_array, NULL);
	(*env)->DeleteLocalRef(env, byte_array);
	if(!array)
		return NULL;
	for(size_t i = 0; i < result->count; i++)
	{
		const OltvConsole *c = &result->hosts[i];
		const jsize at = (jsize)(i * FIELDS_PER_CONSOLE);
		if(!put_bytes(env, array, at + 0, c->id)
			|| !put_bytes(env, array, at + 1, c->name)
			|| !put_bytes(env, array, at + 2, c->address)
			|| !put_bytes(env, array, at + 3, chiaki_discovery_host_state_string(c->state))
			|| !put_bytes(env, array, at + 4, c->ps5 ? "1" : "0")
			|| !put_bytes(env, array, at + 5, c->system_version)
			|| !put_bytes(env, array, at + 6, c->running_app_name)
			|| !put_bytes(env, array, at + 7, c->running_app_titleid))
		{
			(*env)->DeleteLocalRef(env, array);
			return NULL;
		}
	}
	return array;
}

static jobjectArray finish(JNIEnv *env, ChiakiErrorCode err, OltvDiscoveryResult *result)
{
	jobjectArray array = NULL;
	if(err == CHIAKI_ERR_PARSE_ADDR)
		throw_new(env, "java/lang/IllegalArgumentException", chiaki_error_string(err));
	else if(err != CHIAKI_ERR_SUCCESS)
		throw_new(env, "java/io/IOException", chiaki_error_string(err));
	else
		array = to_java(env, result);
	oltv_discovery_result_fini(result);
	return array;
}

JNIEXPORT jobjectArray JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_discoveryProbe(JNIEnv *env, jobject thiz,
	jstring address, jint timeout_ms, jint ps4_port)
{
	(void)thiz;
	const char *text = (*env)->GetStringUTFChars(env, address, NULL);
	if(!text)
		return NULL; // OutOfMemoryError pending
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	const ChiakiErrorCode err = oltv_discovery_probe(oltv_chiaki_log(), text, timeout_ms, (uint16_t)ps4_port, &result);
	(*env)->ReleaseStringUTFChars(env, address, text);
	return finish(env, err, &result);
}

static void free_strings(char **texts, jsize count)
{
	for(jsize i = 0; i < count; i++)
		free(texts[i]);
	free(texts);
}

// Copies a String[] of IP addresses (ASCII) to C strings; NULL with an exception pending on failure.
static char **get_strings(JNIEnv *env, jobjectArray strings, jsize count)
{
	char **texts = calloc(count ? (size_t)count : 1, sizeof(char *));
	for(jsize i = 0; texts && i < count; i++)
	{
		jstring string = (*env)->GetObjectArrayElement(env, strings, i);
		const char *text = string ? (*env)->GetStringUTFChars(env, string, NULL) : NULL;
		if(text)
		{
			texts[i] = strdup(text);
			(*env)->ReleaseStringUTFChars(env, string, text);
		}
		(*env)->DeleteLocalRef(env, string);
		if(!texts[i])
		{
			free_strings(texts, i);
			texts = NULL;
		}
	}
	if(!texts && !(*env)->ExceptionCheck(env))
		throw_new(env, "java/lang/IllegalArgumentException", "invalid discovery target");
	return texts;
}

JNIEXPORT jobjectArray JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_discoveryScan(JNIEnv *env, jobject thiz,
	jobjectArray broadcasts, jobjectArray hosts, jint timeout_ms)
{
	(void)thiz;
	const jsize broadcast_count = (*env)->GetArrayLength(env, broadcasts);
	const jsize host_count = (*env)->GetArrayLength(env, hosts);
	char **broadcast_texts = get_strings(env, broadcasts, broadcast_count);
	if(!broadcast_texts)
		return NULL;
	char **host_texts = get_strings(env, hosts, host_count);
	if(!host_texts)
	{
		free_strings(broadcast_texts, broadcast_count);
		return NULL;
	}
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	const ChiakiErrorCode err = oltv_discovery_scan(oltv_chiaki_log(), (const char *const *)broadcast_texts,
		(size_t)broadcast_count, (const char *const *)host_texts, (size_t)host_count, timeout_ms, &result);
	free_strings(broadcast_texts, broadcast_count);
	free_strings(host_texts, host_count);
	return finish(env, err, &result);
}

// Registration result for Kotlin, big-endian (ChiakiNative.register documents the layout):
// outcome, reason/error, then only with OLTV_REGIST_OK: target, rp_key_type,
// server_mac, server_nickname, rp_regist_key, rp_key. The keys go straight from
// here into a byte[]: never into a log, a String or an exception.
#define REGIST_BLOB_SIZE (4 + 4 + 4 + 4 + 6 + 0x20 + CHIAKI_SESSION_AUTH_SIZE + 0x10)

static uint8_t *put_u32(uint8_t *at, uint32_t value)
{
	at[0] = (uint8_t)(value >> 24);
	at[1] = (uint8_t)(value >> 16);
	at[2] = (uint8_t)(value >> 8);
	at[3] = (uint8_t)value;
	return at + 4;
}

static uint8_t *put_raw(uint8_t *at, const void *data, size_t size)
{
	memcpy(at, data, size);
	return at + size;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_register(JNIEnv *env, jobject thiz,
	jstring address, jboolean ps5, jstring system_version, jbyteArray account_id, jint pin, jint timeout_ms)
{
	(void)thiz;
	if((*env)->GetArrayLength(env, account_id) != CHIAKI_PSN_ACCOUNT_ID_SIZE)
	{
		throw_new(env, "java/lang/IllegalArgumentException", "account ID must be 8 bytes");
		return NULL;
	}
	uint8_t account[CHIAKI_PSN_ACCOUNT_ID_SIZE];
	(*env)->GetByteArrayRegion(env, account_id, 0, CHIAKI_PSN_ACCOUNT_ID_SIZE, (jbyte *)account);
	const char *version = (*env)->GetStringUTFChars(env, system_version, NULL);
	if(!version)
		return NULL;
	const ChiakiTarget target = oltv_target_for(ps5, version);
	(*env)->ReleaseStringUTFChars(env, system_version, version);
	const char *host = (*env)->GetStringUTFChars(env, address, NULL);
	if(!host)
		return NULL;

	OltvRegistResult *result = malloc(sizeof(*result));
	if(!result)
	{
		(*env)->ReleaseStringUTFChars(env, address, host);
		throw_new(env, "java/lang/OutOfMemoryError", "registration");
		return NULL;
	}
	oltv_register(oltv_chiaki_log(), host, target, account, (uint32_t)pin, timeout_ms, result);
	(*env)->ReleaseStringUTFChars(env, address, host);
	oltv_wipe(account, sizeof(account));

	uint8_t blob[REGIST_BLOB_SIZE] = { 0 };
	uint8_t *at = put_u32(blob, (uint32_t)result->outcome);
	at = put_u32(at, result->outcome == OLTV_REGIST_START_FAILED ? (uint32_t)result->error : result->reason);
	if(result->outcome == OLTV_REGIST_OK)
	{
		const ChiakiRegisteredHost *h = &result->host;
		at = put_u32(at, (uint32_t)h->target);
		at = put_u32(at, h->rp_key_type);
		at = put_raw(at, h->server_mac, sizeof(h->server_mac));
		at = put_raw(at, h->server_nickname, sizeof(h->server_nickname));
		at = put_raw(at, h->rp_regist_key, sizeof(h->rp_regist_key));
		put_raw(at, h->rp_key, sizeof(h->rp_key));
	}
	oltv_wipe(result, sizeof(*result));
	free(result);

	jbyteArray out = (*env)->NewByteArray(env, REGIST_BLOB_SIZE);
	if(out)
		(*env)->SetByteArrayRegion(env, out, 0, REGIST_BLOB_SIZE, (const jbyte *)blob);
	oltv_wipe(blob, sizeof(blob));
	return out;
}

JNIEXPORT jint JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_wakeup(JNIEnv *env, jobject thiz,
	jstring address, jbyteArray regist_key, jboolean ps5)
{
	(void)thiz;
	if((*env)->GetArrayLength(env, regist_key) != CHIAKI_SESSION_AUTH_SIZE)
		return CHIAKI_ERR_INVALID_DATA;
	char key[CHIAKI_SESSION_AUTH_SIZE];
	(*env)->GetByteArrayRegion(env, regist_key, 0, CHIAKI_SESSION_AUTH_SIZE, (jbyte *)key);
	const char *host = (*env)->GetStringUTFChars(env, address, NULL);
	if(!host)
	{
		oltv_wipe(key, sizeof(key));
		return CHIAKI_ERR_MEMORY;
	}
	const ChiakiErrorCode err = oltv_wakeup(oltv_chiaki_log(), host, key, ps5);
	(*env)->ReleaseStringUTFChars(env, address, host);
	oltv_wipe(key, sizeof(key));
	return (jint)err;
}
