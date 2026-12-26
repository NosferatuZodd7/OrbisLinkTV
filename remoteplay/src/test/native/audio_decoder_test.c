// SPDX-License-Identifier: AGPL-3.0-or-later
//
// A sound decoder that dies is made again when the next sound arrives, at most once a second.

#include "../../main/cpp/audio-decoder.h"
#include "check.h"
#include "fake_codec.h"

#include <chiaki/audio.h>

#include <string.h>

static atomic_int written, opened, closed;
static uint64_t now = 5000; // ms
uint64_t __wrap_chiaki_time_now_monotonic_us(void) { return now * 1000; }

static int object, init, open_, write_, close_;
static JNIEnv env;
static JavaVM vm;
static jint get_vm(JNIEnv *e, JavaVM **out) { (void)e; *out = &vm; return JNI_OK; }
static jclass find_class(JNIEnv *e, const char *name) { (void)e; (void)name; return &object; }
static jmethodID method(JNIEnv *e, jclass c, const char *name, const char *signature)
{
	(void)e; (void)c; (void)signature;
	return !strcmp(name, "open") ? &open_ : !strcmp(name, "write") ? &write_ : !strcmp(name, "close") ? &close_ : &init;
}
static jobject new_object(JNIEnv *e, jclass c, jmethodID m, ...) { (void)e; (void)c; (void)m; return &object; }
static void call(JNIEnv *e, jobject o, jmethodID m, ...)
{
	(void)e; (void)o;
	atomic_int *count = m == &open_ ? &opened : m == &write_ ? &written : &closed;
	(*count)++;
}
static jobject ref(JNIEnv *e, jobject o) { (void)e; return o; }
static void unref(JNIEnv *e, jobject o) { (void)e; (void)o; }
static void clear(JNIEnv *e) { (void)e; }
static jobject buffer(JNIEnv *e, void *data, jlong size) { (void)e; (void)size; return data; }
static jint attach(JavaVM *v, JNIEnv **out, void *args) { (void)v; (void)args; *out = &env; return JNI_OK; }
static jint detach(JavaVM *v) { (void)v; return JNI_OK; }
static const struct JNINativeInterface functions = { .GetJavaVM = get_vm, .FindClass = find_class, .GetMethodID = method, .NewObject = new_object,
	.CallVoidMethod = call, .NewGlobalRef = ref, .DeleteGlobalRef = unref, .DeleteLocalRef = unref, .ExceptionClear = clear, .NewDirectByteBuffer = buffer };
static const struct JNIInvokeInterface invoke = { .AttachCurrentThread = attach, .DetachCurrentThread = detach };

static ChiakiAudioSink sink;

static void sound(int pieces)
{
	for(int i = 0; i < pieces; i++)
	{
		uint8_t piece[40] = { 0 };
		sink.frame_cb(piece, sizeof(piece), sink.user);
	}
}

// Its output thread is over, as it closes the sink: each decoder made has had its own.
#define DIED() EVENTUALLY(closed == fake_codec_made)

int main(void)
{
	env = &functions;
	vm = &invoke;
	ChiakiLog log;
	chiaki_log_init(&log, 0, NULL, NULL);
	OltvAudioDecoder decoder;
	CHECK(oltv_audio_decoder_init(&decoder, &log, &env) == CHIAKI_ERR_SUCCESS);
	oltv_audio_decoder_get_sink(&decoder, &sink);
	sound(1); // before the header: nothing to play it with
	CHECK(fake_codec_made == 0);
	ChiakiAudioHeader header;
	chiaki_audio_header_set(&header, 2, 16, 48000, 480);
	sink.header_cb(&header, sink.user);
	sound(3);
	EVENTUALLY(written == 3);
	CHECK(fake_codec_made == 1);

	// It dies, whatever the error: nobody goes on asking it, and the next sound has a new one.
	const int errors[] = { AMEDIA_ERROR_UNKNOWN, AMEDIACODEC_ERROR_RECLAIMED };
	for(int i = 0; i < 2; i++)
	{
		now += 60000;
		fake_codec_answer = errors[i];
		DIED();
		const int asked = fake_codec_asked;
		usleep(20000);
		CHECK(fake_codec_asked == asked);
		CHECK(fake_codec_made == 1 + i);
		written = 0;
		sound(3);
		EVENTUALLY(written == 3);
		now += 60000;
		sound(1); // and it stays
		CHECK(fake_codec_made == 2 + i);
	}

	// Each new one dies too: one a second, not one for each piece of sound (100 a second).
	now += 60000;
	fake_codec_stillborn = AMEDIA_ERROR_UNKNOWN;
	fake_codec_answer = AMEDIA_ERROR_UNKNOWN;
	DIED();
	const int made = fake_codec_made;
	for(int i = 0; i < 300 && !failures; i++) // 0 to 2.99 s
	{
		sound(1);
		DIED();
		now += 10;
	}
	CHECK(fake_codec_made == made + 3);

	// And once one lives, the sound is back.
	fake_codec_stillborn = 0;
	now += 1000;
	written = 0;
	sound(3);
	EVENTUALLY(written == 3);

	oltv_audio_decoder_fini(&decoder, &env);
	CHECK(closed == fake_codec_made && opened == closed);
	return failures ? 1 : 0;
}
