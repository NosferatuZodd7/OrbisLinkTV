// SPDX-License-Identifier: AGPL-3.0-or-later
//
// session-jni.c with chiaki's own video receiver and our decoder, on a made-up MediaCodec: when a full frame is asked
// for, and what Kotlin hears when the decoder dies.

// The encoder's type, also when chiaki-lib was built without it: the four functions session-jni.c uses are below.
#include <chiaki/config.h>
#undef CHIAKI_LIB_ENABLE_OPUS
#define CHIAKI_LIB_ENABLE_OPUS 1

#include "../../main/cpp/session-jni.c"
#include "check.h"
#include "fake_codec.h"

#include <chiaki/videoreceiver.h>

#include <stdarg.h>

static uint64_t now = 5000; // ms
uint64_t __wrap_chiaki_time_now_monotonic_us(void) { return now * 1000; }
static int asked; // for a full frame
ChiakiErrorCode __wrap_stream_connection_send_idr_request(ChiakiStreamConnection *c) { (void)c; asked++; return CHIAKI_ERR_SUCCESS; }
ChiakiErrorCode __wrap_stream_connection_send_corrupt_frame(ChiakiStreamConnection *c, ChiakiSeqNum16 a, ChiakiSeqNum16 b) { (void)c; (void)a; (void)b; return CHIAKI_ERR_SUCCESS; }

// chiaki-lib's own need libopus.
void chiaki_opus_encoder_init(ChiakiOpusEncoder *e, ChiakiLog *log) { (void)e; (void)log; }
void chiaki_opus_encoder_fini(ChiakiOpusEncoder *e) { (void)e; }
void chiaki_opus_encoder_header(ChiakiAudioHeader *h, ChiakiOpusEncoder *e, ChiakiSession *s) { (void)h; (void)e; (void)s; }
void chiaki_opus_encoder_frame(int16_t *pcm, ChiakiOpusEncoder *e) { (void)pcm; (void)e; }

static ChiakiLog quiet;
ChiakiLog *oltv_chiaki_log(void) { return &quiet; }
ANativeWindow *ANativeWindow_fromSurface(JNIEnv *env, jobject surface) { (void)env; return surface; }

static int object;
static JNIEnv env;
static JavaVM vm;
static atomic_int decoder_failed;
static uint32_t quit_code; // what the console said, as Kotlin gets it
static jint get_vm(JNIEnv *e, JavaVM **out) { (void)e; *out = &vm; return JNI_OK; }
static jclass find_class(JNIEnv *e, const char *name) { (void)e; (void)name; return NULL; } // no PcmSink: no sound here
static jclass class_of(JNIEnv *e, jobject o) { (void)e; (void)o; return &object; }
static jmethodID method(JNIEnv *e, jclass c, const char *name, const char *signature) { (void)e; (void)c; (void)name; (void)signature; return &object; }
static void on_event(JNIEnv *e, jobject o, jmethodID m, ...)
{
	(void)e; (void)o;
	va_list args;
	va_start(args, m);
	const jint type = va_arg(args, jint);
	if(type == EVENT_DECODER_FAILED)
		decoder_failed++;
	if(type == EVENT_QUIT)
	{
		(void)va_arg(args, jint); // chiaki's own reason
		quit_code = (uint32_t)va_arg(args, jint);
	}
	va_end(args);
}
static jobject ref(JNIEnv *e, jobject o) { (void)e; return o; }
static void unref(JNIEnv *e, jobject o) { (void)e; (void)o; }
static jboolean no_exception(JNIEnv *e) { (void)e; return JNI_FALSE; }
static void clear(JNIEnv *e) { (void)e; }
static jsize sixteen(JNIEnv *e, jobject o) { (void)e; (void)o; return 16; }
static void region(JNIEnv *e, jbyteArray a, jsize from, jsize size, jbyte *out) { (void)e; (void)a; (void)from; memset(out, 0, (size_t)size); }
static void take_doubles(JNIEnv *e, jdoubleArray a, jsize from, jsize size, const jdouble *in) { (void)e; memcpy((jdouble *)a + from, in, (size_t)size * sizeof(*in)); }
static const char *chars(JNIEnv *e, jstring s, jboolean *copied) { (void)e; (void)copied; return s; }
static void release(JNIEnv *e, jstring s, const char *c) { (void)e; (void)s; (void)c; }
static jint get_env(JavaVM *v, void **out, jint version) { (void)v; (void)version; *out = &env; return JNI_OK; }
static const struct JNINativeInterface functions = { .GetJavaVM = get_vm, .FindClass = find_class, .GetObjectClass = class_of, .GetMethodID = method,
	.CallVoidMethod = on_event, .NewGlobalRef = ref, .DeleteGlobalRef = unref, .DeleteLocalRef = unref, .ExceptionCheck = no_exception,
	.ExceptionClear = clear, .GetArrayLength = sixteen, .GetByteArrayRegion = region, .SetDoubleArrayRegion = take_doubles,
	.GetStringUTFChars = chars, .ReleaseStringUTFChars = release };
static const struct JNIInvokeInterface invoke = { .GetEnv = get_env };

#define JNI(name) Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_##name

static OltvSession *session;
static ChiakiPacketStats packets;
static int frame;

// The session as Kotlin makes it, and its stream open as chiaki leaves it.
static void open_stream(void)
{
	char host[] = "192.0.2.20";
	session = session_of(JNI(sessionCreate)(&env, NULL, host, JNI_FALSE, &object, &object, 1280, 720, 60, 10000, 0, &object));
	ChiakiStreamConnection *connection = &session->session.stream_connection;
	chiaki_packet_stats_init(&packets);
	connection->video_receiver = chiaki_video_receiver_new(&session->session, &packets);
	ChiakiVideoProfile profile = { .width = 1280, .height = 720, .header_sz = 16, .header = malloc(CHIAKI_VIDEO_BUFFER_PADDING_SIZE + 16) };
	memset(profile.header, 0xff, CHIAKI_VIDEO_BUFFER_PADDING_SIZE + 16);
	memcpy(profile.header, "\0\0\0\1\x67\x42\0\x1e", 8);
	chiaki_video_receiver_stream_info(connection->video_receiver, &profile, 1);
	connection->feedback_sender_active = true;
	frame = 1;
	asked = 0;
	decoder_failed = 0;
	fake_codec_given = 0;
}

static void close_stream(void)
{
	ChiakiStreamConnection *connection = &session->session.stream_connection;
	JNI(sessionSetSurface)(&env, NULL, (jlong)(intptr_t)session, NULL);
	connection->feedback_sender_active = false;
	chiaki_video_receiver_free(connection->video_receiver);
	connection->video_receiver = NULL;
	JNI(sessionClose)(&env, NULL, (jlong)(intptr_t)session, JNI_FALSE);
}

static void surface(bool there) { JNI(sessionSetSurface)(&env, NULL, (jlong)(intptr_t)session, there ? &object : NULL); }

typedef enum { WHOLE, DAMAGED, LOST } Fate;
static bool leans_back; // an ordinary frame that leans on the sixth before it, not on the last

// One frame of four packets, the last for repair: two of them missing are beyond it.
static void send_frame(bool full, Fate fate)
{
	static const uint8_t i_slice[] = { 0, 0, 0, 1, 0x65, 0x88 }, p_slice[] = { 0, 0, 0, 1, 0x41, 0x9a, 0x07 },
		older_slice[] = { 0, 0, 0, 1, 0x41, 0x9a, 0x0c, 0xc4 };
	for(int i = 0; i < 4 && fate != LOST; i++)
	{
		if(fate == DAMAGED && (i == 1 || i == 2))
			continue;
		uint8_t unit[64];
		memset(unit, 0xff, sizeof(unit));
		unit[0] = unit[1] = 0;
		if(i == 0)
			memcpy(unit + 2, full ? i_slice : leans_back ? older_slice : p_slice, full ? sizeof(i_slice) : leans_back ? sizeof(older_slice) : sizeof(p_slice));
		ChiakiTakionAVPacket packet = { .is_video = true, .frame_index = (uint16_t)frame, .unit_index = (uint16_t)i,
			.units_in_frame_total = 4, .units_in_frame_fec = 1, .data = unit, .data_size = sizeof(unit) };
		chiaki_video_receiver_av_packet(session->session.stream_connection.video_receiver, &packet);
	}
	frame++;
}

static void read_stats(void)
{
	EVENTUALLY(fake_codec_queued == 0 && atomic_load(&session->video.frames) == fake_codec_given);
	jdouble values[4];
	JNI(sessionStats)(&env, NULL, (jlong)(intptr_t)session, values);
	CHECK(values[0] == fake_codec_given);
}

// Whole ordinary frames for that long, the stats read as the coordinator does: once a second. How often a full frame was asked for.
static int run_for(int seconds)
{
	const int before = asked;
	while(seconds-- > 0)
	{
		for(int i = 0; i < 60; i++)
			send_frame(false, WHOLE);
		now += 1000;
		read_stats();
	}
	return asked - before;
}

// A stream that plays, ten seconds of it with nothing lost: what is asked of the console is what a new decoder asks.
static void play(void)
{
	open_stream();
	surface(true);
	CHECK(asked == 1);
	send_frame(true, WHOLE);
	CHECK(run_for(10) == 0);
	CHECK(atomic_load(&session->video.frames) == 601);
}

// A full frame arrives: the picture runs again and nothing more is asked for.
static void heals(void)
{
	const long long shown = atomic_load(&session->video.frames);
	send_frame(true, WHOLE);
	CHECK(run_for(5) == 0);
	CHECK(atomic_load(&session->video.frames) == shown + 301);
}

int main(void)
{
	env = &functions;
	vm = &invoke;
	chiaki_log_init(&quiet, 0, NULL, NULL);

	play();
	// A frame damaged beyond repair: chiaki asks for a full one. That one is damaged too, and chiaki does not ask again.
	send_frame(false, DAMAGED);
	CHECK(asked == 2);
	send_frame(true, DAMAGED);
	run_for(1); // the frames of before are in this second
	CHECK(run_for(5) == 5);
	// The numbers read a hundred times a second (the launch looks for the first picture so) ask no more often.
	asked = 0;
	for(int i = 0; i < 300; i++)
	{
		send_frame(false, WHOLE);
		now += 10;
		read_stats();
	}
	CHECK(asked == 3);
	// A new decoder asks for its own full frame: that one has its second too.
	now += 900;
	surface(false);
	surface(true);
	CHECK(asked == 4);
	send_frame(false, WHOLE);
	now += 100;
	read_stats();
	CHECK(asked == 4);
	heals();

	// Lost whole, with no packet of it: chiaki never asks.
	send_frame(false, LOST);
	run_for(1);
	CHECK(run_for(2) == 2);
	heals();

	// The full frame came whole and our decoder had no room for it: chiaki thinks that it has it.
	send_frame(false, DAMAGED);
	fake_codec_answer = AMEDIACODEC_INFO_TRY_AGAIN_LATER;
	send_frame(true, WHOLE);
	fake_codec_answer = 0;
	run_for(1);
	CHECK(run_for(2) == 2);
	heals();

	// Frames go into the decoder and none comes out.
	fake_codec_shows_nothing = true;
	run_for(1);
	CHECK(run_for(2) == 2);
	fake_codec_shows_nothing = false;
	heals();

	// Nothing arrives: nothing is asked for.
	asked = 0;
	for(int i = 0; i < 5; i++)
	{
		now += 1000;
		read_stats();
	}
	CHECK(asked == 0);

	// No surface (the person is away): nothing is asked for, and back again only what the new decoder asks.
	surface(false);
	send_frame(false, LOST);
	CHECK(run_for(5) == 0);
	surface(true);
	CHECK(asked == 1);
	fake_codec_shows_nothing = true; // a decoder that takes its time
	send_frame(true, WHOLE);
	CHECK(run_for(4) == 0);
	fake_codec_shows_nothing = false;
	CHECK(run_for(5) == 0);
	close_stream();

	// Before the first picture chiaki asks once: when that frame is damaged there would be none.
	open_stream();
	surface(true);
	CHECK(asked == 1);
	send_frame(true, DAMAGED);
	run_for(1);
	CHECK(run_for(3) == 3);
	heals();

	// The full frame that a new decoder asked for finds no room in it. The next one leans on a frame from before that decoder
	// (chiaki changes HEVC so itself), so chiaki has whole frames again and the decoder nothing to show.
	surface(false);
	run_for(1);
	asked = 0;
	surface(true);
	CHECK(asked == 1);
	fake_codec_shows_nothing = true; // without a full frame
	for(int i = 0; i < 3; i++)
		send_frame(false, WHOLE); // on their way
	fake_codec_answer = AMEDIACODEC_INFO_TRY_AGAIN_LATER;
	send_frame(true, WHOLE);
	fake_codec_answer = 0;
	leans_back = true;
	send_frame(false, WHOLE);
	leans_back = false;
	run_for(1);
	CHECK(session->session.stream_connection.video_receiver->frame_index_prev_complete == frame - 1);
	CHECK(run_for(3) == 3);
	fake_codec_shows_nothing = false;
	heals();
	// What it refused is not held against the next one, which may only be slow.
	surface(false);
	surface(true);
	fake_codec_shows_nothing = true;
	send_frame(true, WHOLE);
	CHECK(run_for(4) == 0);
	fake_codec_shows_nothing = false;
	CHECK(run_for(5) == 0);

	// The decoder dies: Kotlin hears it once, without a new surface.
	fake_codec_answer = AMEDIA_ERROR_UNKNOWN;
	EVENTUALLY(decoder_failed == 1);
	fake_codec_answer = 0; // its output thread is over

	// The console's own code, which chiaki only logs, reaches Kotlin with the end of the session.
	CHIAKI_LOGE(session->session.log, "Reported Application Reason: 0x%x", 0x80108b09);
	ChiakiEvent quit = { .type = CHIAKI_EVENT_QUIT, .quit.reason = CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN };
	event_cb(&quit, session);
	CHECK(quit_code == 0x80108b09);
	close_stream();
	CHECK(decoder_failed == 1);
	return failures ? 1 : 0;
}
