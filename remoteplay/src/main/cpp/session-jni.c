// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// A Remote Play session for Kotlin (ChiakiSessionBackend): chiaki_session_* with the stored registration keys,
// video to MediaCodec on the stream's Surface, audio to an AudioTrack, controller state in, rumble out, and the TV's
// microphone out when the user turned it on (chiaki's Opus encoder, the flow of chiaki-ng's gui/src/streamsession.cpp).
// The session lifecycle follows chiaki-ng's android/app/src/main/cpp/chiaki-jni.c (AGPL-3.0, the chiaki-ng and
// Chiaki authors), see docs/licenses.md, with these changes:
//   - the display sink is always set (ADR-0001: without it chiaki crashes when the console shows protected content);
//   - chiaki's threads are attached to the JVM once and detached when they exit (upstream detaches after every
//     event, which also detaches Java threads that happened to call in);
//   - controller state comes as plain ints, not by reflection over a Kotlin object;
//   - keys are copied into the connect info and wiped from every buffer of ours right after chiaki_session_init.
// Logs never carry keys: everything goes through oltv_chiaki_log() (log-filter.c, SEC-01).

#include <jni.h>

#include <chiaki/controller.h>
#include <chiaki/opusencoder.h>
#include <chiaki/session.h>
#include <chiaki/time.h>

#include <android/native_window_jni.h>

#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>

#include "audio-decoder.h"
#include "chiaki-log.h"
#include "mic.h"
#include "registration.h"
#include "video-decoder.h"

// Must match ChiakiSessionBackend.EVENT_*.
#define EVENT_CONNECTED 0
#define EVENT_QUIT 1
#define EVENT_RUMBLE 2
#define EVENT_LOGIN_PIN 3
#define EVENT_CANT_DISPLAY 4
#define EVENT_DECODER_FAILED 5

typedef struct oltv_session_t
{
	ChiakiSession session;
	OltvRefusalLog refusal; // the session's log
	JavaVM *vm;
	jobject listener; // global ref
	jmethodID on_event;
	OltvVideoDecoder video;
	OltvAudioDecoder audio;
	atomic_bool connected;
	// Of ask_if_still, under Kotlin's lock like touch: what there was when it last saw a new picture, or asked.
	long long still_shown; // pictures shown; -1: a surface has just been set
	int32_t still_arrived, still_whole; // the receiver's frame_index_cur and frame_index_prev_complete
	uint64_t still_ms;
	long long shown_before_surface;
	ChiakiControllerState touch; // only its touches: one finger keeps its id while it stays down (under Kotlin's lock)
	// The microphone, under Kotlin's lock like touch: the encoder and audio sender are made the first time it is turned
	// on, MIC_CONNECT goes once per session, and frames are encoded only while mic_on.
	ChiakiOpusEncoder mic;
	bool mic_connected;
	bool mic_on;
} OltvSession;

static pthread_key_t detach_key;
static pthread_once_t detach_once = PTHREAD_ONCE_INIT;

static void detach_thread(void *vm)
{
	(*(JavaVM *)vm)->DetachCurrentThread((JavaVM *)vm);
}

static void make_detach_key(void)
{
	pthread_key_create(&detach_key, detach_thread);
}

// The JNIEnv of the calling thread, attaching chiaki's own threads once; they are detached when they exit.
static JNIEnv *thread_env(JavaVM *vm)
{
	JNIEnv *env = NULL;
	if((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) == JNI_OK)
		return env;
	if((*vm)->AttachCurrentThreadAsDaemon(vm, &env, NULL) != JNI_OK)
		return NULL;
	pthread_once(&detach_once, make_detach_key);
	pthread_setspecific(detach_key, vm);
	return env;
}

static void send_event(OltvSession *s, jint type, jint a, jint b)
{
	JNIEnv *env = thread_env(s->vm);
	if(!env)
		return;
	(*env)->CallVoidMethod(env, s->listener, s->on_event, type, a, b);
	if((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env); // a Kotlin bug must not take chiaki's thread down
}

static void event_cb(ChiakiEvent *event, void *user)
{
	OltvSession *s = user;
	switch(event->type)
	{
		case CHIAKI_EVENT_CONNECTED:
			atomic_store(&s->connected, true);
			send_event(s, EVENT_CONNECTED, 0, 0);
			break;
		case CHIAKI_EVENT_QUIT:
			atomic_store(&s->connected, false);
			// The console's own code tells a refusal from a silence. reason_str is the console's text: not passed on.
			send_event(s, EVENT_QUIT, (jint)event->quit.reason, (jint)s->refusal.reason);
			break;
		case CHIAKI_EVENT_RUMBLE:
			send_event(s, EVENT_RUMBLE, event->rumble.left, event->rumble.right);
			break;
		case CHIAKI_EVENT_LOGIN_PIN_REQUEST:
			send_event(s, EVENT_LOGIN_PIN, event->login_pin_request.pin_incorrect, 0);
			break;
		default:
			break;
	}
}

static void cant_display_cb(void *user, bool cant_display)
{
	send_event(user, EVENT_CANT_DISPLAY, cant_display, 0);
}

static void throw_io(JNIEnv *env, const char *message)
{
	jclass type = (*env)->FindClass(env, "java/io/IOException");
	if(type)
		(*env)->ThrowNew(env, type, message);
}

static OltvSession *session_of(jlong ptr)
{
	return (OltvSession *)(intptr_t)ptr;
}

// chiaki_session_fini leaves its copy of the registration keys in the struct: wiped before the memory goes back.
static void free_session(OltvSession *s)
{
	oltv_wipe(s, sizeof(*s));
	free(s);
}

// The decoder's codec_starting: a codec started mid-stream needs a keyframe, and the receiver skips P-frames until it
// comes, as chiaki does after a FEC failure. Called before the codec starts with the decoder's mutex held, so the
// frame chiaki's receive thread hands over while the codec starts is already held back if it is a P-frame, and the
// keyframe lands in the new codec right after the kept header. Before the session connects it does nothing (the
// stream starts with a keyframe).
// Asks only while the stream is open. chiaki clears feedback_sender_active under feedback_sender_mutex before it
// closes takion (and frees the video receiver), so with the mutex held and the flag set both stay until we let go
// (the CONNECTED/QUIT flag alone is not enough: takion closes before QUIT). As OrbisLink's requestKeyframe.
static void request_keyframe(void *user)
{
	OltvSession *s = user;
	ChiakiStreamConnection *connection = &s->session.stream_connection;
	if(chiaki_mutex_lock(&connection->feedback_sender_mutex) != CHIAKI_ERR_SUCCESS)
		return;
	if(connection->feedback_sender_active && chiaki_session_request_idr(&s->session) == CHIAKI_ERR_SUCCESS)
		chiaki_video_receiver_set_waiting_for_idr(connection->video_receiver, true);
	chiaki_mutex_unlock(&connection->feedback_sender_mutex);
}

// The picture has stood still for a second while the video goes on arriving: asks for a full frame, and again each second
// until one shows. chiaki asks once after a failed repair: not again when that frame is damaged too or our decoder
// refuses it, and never for a frame lost whole. Before a new decoder's first picture that decoder may only be slow, so
// then it asks only if no whole frame came either, or it refused one.
// A newer chiaki asks again by itself (VIDEO_IDR_RETRY_INTERVAL_MS): this goes when chiaki is updated.
static void ask_if_still(OltvSession *s)
{
	ChiakiStreamConnection *connection = &s->session.stream_connection;
	if(!s->video.codec || chiaki_mutex_lock(&connection->feedback_sender_mutex) != CHIAKI_ERR_SUCCESS)
		return; // no surface: nothing can show
	if(connection->feedback_sender_active) // see request_keyframe
	{
		const ChiakiVideoReceiver *receiver = connection->video_receiver;
		const long long shown = atomic_load(&s->video.frames);
		const uint64_t now = chiaki_time_now_monotonic_ms();
		const bool still = shown == s->still_shown;
		if(!still || now - s->still_ms >= 1000)
		{
			if(still && receiver->frame_index_cur != s->still_arrived
				&& (shown != s->shown_before_surface || receiver->frame_index_prev_complete == s->still_whole || atomic_load(&s->video.refused)))
				chiaki_session_request_idr(&s->session);
			s->still_shown = shown;
			s->still_arrived = receiver->frame_index_cur;
			s->still_whole = receiver->frame_index_prev_complete;
			s->still_ms = now;
		}
	}
	chiaki_mutex_unlock(&connection->feedback_sender_mutex);
}

// The decoder's codec_failed.
static void decoder_died(void *user)
{
	send_event(user, EVENT_DECODER_FAILED, 0, 0);
}

JNIEXPORT jlong JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionCreate(JNIEnv *env, jobject thiz,
	jstring host, jboolean ps5, jbyteArray regist_key, jbyteArray rp_key, jint width, jint height, jint fps,
	jint bitrate_kbps, jint codec, jobject listener)
{
	(void)thiz;
	if((*env)->GetArrayLength(env, regist_key) != CHIAKI_SESSION_AUTH_SIZE || (*env)->GetArrayLength(env, rp_key) != 0x10)
	{
		throw_io(env, "registration keys must be 16 bytes");
		return 0;
	}
	OltvSession *s = calloc(1, sizeof(*s));
	if(!s)
	{
		throw_io(env, "out of memory");
		return 0;
	}
	ChiakiLog *log = oltv_chiaki_log();
	(*env)->GetJavaVM(env, &s->vm);
	atomic_init(&s->connected, false);
	chiaki_controller_state_set_idle(&s->touch);
	chiaki_opus_encoder_init(&s->mic, log); // allocates nothing

	ChiakiConnectInfo info;
	memset(&info, 0, sizeof(info));
	info.ps5 = ps5;
	info.video_profile.width = (unsigned int)width;
	info.video_profile.height = (unsigned int)height;
	info.video_profile.max_fps = (unsigned int)fps;
	info.video_profile.bitrate = (unsigned int)bitrate_kbps;
	// A PS4 only streams H.264 (as chiaki-ng's Android client); Kotlin already resolves this, the check stays here too.
	info.video_profile.codec = ps5 ? (ChiakiCodec)codec : CHIAKI_CODEC_H264;
	info.video_profile_auto_downgrade = true;
	info.enable_keyboard = false;
	info.enable_dualsense = false; // D10: every controller is announced as a DualShock 4
	info.auto_regist = false;
	info.packet_loss_max = 0.05; // OrbisLink's value, validated on a PS5
	info.enable_idr_on_fec_failure = true;
	(*env)->GetByteArrayRegion(env, regist_key, 0, CHIAKI_SESSION_AUTH_SIZE, (jbyte *)info.regist_key);
	(*env)->GetByteArrayRegion(env, rp_key, 0, 0x10, (jbyte *)info.morning);
	const char *host_chars = (*env)->GetStringUTFChars(env, host, NULL);
	if(!host_chars)
	{
		oltv_wipe(&info, sizeof(info));
		free(s);
		return 0;
	}
	info.host = host_chars;

	ChiakiErrorCode err = oltv_video_decoder_init(&s->video, log, width, height, chiaki_codec_is_h265(info.video_profile.codec));
	if(err == CHIAKI_ERR_SUCCESS)
	{
		err = oltv_audio_decoder_init(&s->audio, log, env);
		if(err != CHIAKI_ERR_SUCCESS)
			oltv_video_decoder_fini(&s->video);
	}
	if(err == CHIAKI_ERR_SUCCESS)
	{
		oltv_refusal_log_init(&s->refusal, log);
		err = chiaki_session_init(&s->session, &info, &s->refusal.log);
		if(err != CHIAKI_ERR_SUCCESS)
		{
			oltv_audio_decoder_fini(&s->audio, env);
			oltv_video_decoder_fini(&s->video);
		}
	}
	(*env)->ReleaseStringUTFChars(env, host, host_chars);
	oltv_wipe(&info, sizeof(info)); // chiaki keeps its own copy of the keys
	if(err != CHIAKI_ERR_SUCCESS)
	{
		free_session(s);
		throw_io(env, chiaki_error_string(err));
		return 0;
	}

	s->listener = (*env)->NewGlobalRef(env, listener);
	jclass listener_class = (*env)->GetObjectClass(env, listener);
	s->on_event = (*env)->GetMethodID(env, listener_class, "onNativeEvent", "(III)V");
	(*env)->DeleteLocalRef(env, listener_class);
	if(!s->on_event)
	{
		chiaki_session_fini(&s->session);
		oltv_audio_decoder_fini(&s->audio, env);
		oltv_video_decoder_fini(&s->video);
		(*env)->DeleteGlobalRef(env, s->listener);
		free_session(s);
		return 0; // NoSuchMethodError pending
	}

	chiaki_session_set_event_cb(&s->session, event_cb, s);
	chiaki_session_set_video_sample_cb(&s->session, oltv_video_decoder_sample, &s->video);
	s->video.codec_starting = request_keyframe;
	s->video.codec_starting_user = s;
	s->video.codec_failed = decoder_died;
	s->video.codec_failed_user = s;
	ChiakiAudioSink audio_sink;
	oltv_audio_decoder_get_sink(&s->audio, &audio_sink);
	chiaki_session_set_audio_sink(&s->session, &audio_sink);
	ChiakiCtrlDisplaySink display_sink = { .user = s, .cantdisplay_cb = cant_display_cb };
	chiaki_session_ctrl_set_display_sink(&s->session, &display_sink);
	return (jlong)(intptr_t)s;
}

JNIEXPORT jint JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionStart(JNIEnv *env, jobject thiz, jlong ptr)
{
	(void)env;
	(void)thiz;
	return (jint)chiaki_session_start(&session_of(ptr)->session);
}

// Stops, joins and frees: after this the pointer is gone. Also for a session whose start failed.
JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionClose(JNIEnv *env, jobject thiz, jlong ptr,
	jboolean started)
{
	(void)thiz;
	OltvSession *s = session_of(ptr);
	if(started)
	{
		chiaki_session_stop(&s->session);
		chiaki_session_join(&s->session);
	}
	chiaki_session_fini(&s->session);
	chiaki_opus_encoder_fini(&s->mic);
	oltv_audio_decoder_fini(&s->audio, env);
	oltv_video_decoder_fini(&s->video);
	(*env)->DeleteGlobalRef(env, s->listener);
	free_session(s);
}

// Answers a login-PIN request (CHIAKI_EVENT_LOGIN_PIN_REQUEST) with the digits in `pin`. chiaki copies them, so our
// stack buffer is wiped before returning; the PIN never touches a log. The Kotlin side wipes its own byte array.
JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionSetLoginPin(JNIEnv *env, jobject thiz, jlong ptr,
	jbyteArray pin)
{
	(void)thiz;
	const jsize len = (*env)->GetArrayLength(env, pin);
	if(len < 1 || len > 16) // a login PIN is 4 ASCII digits; anything else is a caller bug, not sent
		return;
	uint8_t buf[16];
	(*env)->GetByteArrayRegion(env, pin, 0, len, (jbyte *)buf);
	chiaki_session_set_login_pin(&session_of(ptr)->session, buf, (size_t)len);
	oltv_wipe(buf, sizeof(buf));
}

JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionSetSurface(JNIEnv *env, jobject thiz, jlong ptr,
	jobject surface)
{
	(void)thiz;
	OltvSession *s = session_of(ptr);
	ANativeWindow *window = surface ? ANativeWindow_fromSurface(env, surface) : NULL;
	if(surface && !window)
		return;
	oltv_video_decoder_set_window(&s->video, window); // a new codec asks for its keyframe (request_keyframe)
	s->shown_before_surface = atomic_load(&s->video.frames);
	s->still_shown = -1;
	if(surface && atomic_load(&s->video.failed))
		send_event(s, EVENT_DECODER_FAILED, 0, 0);
}

JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionSetControllerState(JNIEnv *env, jobject thiz,
	jlong ptr, jint buttons, jint l2, jint r2, jint left_x, jint left_y, jint right_x, jint right_y, jint touch_x,
	jint touch_y)
{
	(void)env;
	(void)thiz;
	OltvSession *s = session_of(ptr);
	ChiakiControllerTouch *finger = &s->touch.touches[0];
	if(touch_x < 0)
	{
		if(finger->id >= 0)
			chiaki_controller_state_stop_touch(&s->touch, (uint8_t)finger->id);
	}
	else if(finger->id < 0)
		chiaki_controller_state_start_touch(&s->touch, (uint16_t)touch_x, (uint16_t)touch_y);
	else
		chiaki_controller_state_set_touch_pos(&s->touch, (uint8_t)finger->id, (uint16_t)touch_x, (uint16_t)touch_y);
	ChiakiControllerState state;
	chiaki_controller_state_set_idle(&state); // motion at rest
	state.touch_id_next = s->touch.touch_id_next;
	memcpy(state.touches, s->touch.touches, sizeof(state.touches));
	state.buttons = (uint32_t)buttons;
	state.l2_state = (uint8_t)l2;
	state.r2_state = (uint8_t)r2;
	state.left_x = (int16_t)left_x;
	state.left_y = (int16_t)left_y;
	state.right_x = (int16_t)right_x;
	state.right_y = (int16_t)right_y;
	chiaki_session_set_controller_state(&s->session, &state);
}

// Asks the console to enter rest mode. chiaki only queues the message for its ctrl thread, which sends queued
// messages before it honours a stop, so the caller may stop the session right after. Kotlin calls this under the
// same lock and "not closed" check as every other call on the pointer.
JNIEXPORT jboolean JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionGotoBed(JNIEnv *env, jobject thiz, jlong ptr)
{
	(void)env;
	(void)thiz;
	OltvSession *s = session_of(ptr);
	if(!atomic_load(&s->connected))
		return JNI_FALSE;
	const ChiakiErrorCode err = chiaki_session_goto_bed(&s->session);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		CHIAKI_LOGW(s->session.log, "Could not ask the console to enter rest mode: %s", chiaki_error_string(err));
		return JNI_FALSE;
	}
	CHIAKI_LOGI(s->session.log, "Asked the console to enter rest mode");
	return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionSetMuted(JNIEnv *env, jobject thiz, jlong ptr,
	jboolean muted)
{
	(void)env;
	(void)thiz;
	atomic_store(&session_of(ptr)->audio.muted, muted);
}

// Turns the TV's microphone on or off for the console; Kotlin calls it only while streaming, with the capture already
// running (on) or stopped (off). As chiaki-ng's GUI: the encoder for 2 channels, 48 kHz, 480-sample frames, then
// MIC_CONNECT once, then MIC_TOGGLE. Both messages go through chiaki_ctrl_send_message, which queues them for chiaki's
// ctrl thread as goto_bed does: chiaki_session_connect/toggle_microphone build the same ones (ctrl.c) but write the
// ctrl socket and its crypt counter from the calling thread, racing that thread. Only state changes are logged.
JNIEXPORT jboolean JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionSetMicrophone(JNIEnv *env, jobject thiz,
	jlong ptr, jboolean on)
{
	(void)env;
	(void)thiz;
	OltvSession *s = session_of(ptr);
	s->mic_on = false; // no frame goes out until the console has been told
	if(!atomic_load(&s->connected))
		return JNI_FALSE;
	if(on && !s->mic.opus_encoder)
	{
		ChiakiAudioHeader header;
		chiaki_audio_header_set(&header, OLTV_MIC_CHANNELS, 16, OLTV_MIC_RATE, OLTV_MIC_FRAME_SAMPLES);
		chiaki_opus_encoder_header(&header, &s->mic, &s->session); // logs its own failure
		if(!s->mic.opus_encoder)
			return JNI_FALSE;
	}
	if(on && !s->mic_connected)
	{
		static const uint8_t connect[2] = { 0, 0 };
		if(chiaki_ctrl_send_message(&s->session.ctrl, OLTV_MIC_CTRL_CONNECT, connect, sizeof(connect)) != CHIAKI_ERR_SUCCESS)
			return JNI_FALSE;
		s->mic_connected = true;
	}
	if(!s->mic_connected)
		return JNI_TRUE; // off, and never on in this session: nothing to tell the console
	uint8_t toggle[4];
	oltv_mic_toggle_payload(on, toggle);
	if(chiaki_ctrl_send_message(&s->session.ctrl, OLTV_MIC_CTRL_TOGGLE, toggle, sizeof(toggle)) != CHIAKI_ERR_SUCCESS)
		return JNI_FALSE;
	s->mic_on = on;
	CHIAKI_LOGI(s->session.log, on ? "Microphone on" : "Microphone off");
	return JNI_TRUE;
}

// One 10 ms frame from session.MicCapture: OLTV_MIC_FRAME_SAMPLES of 48 kHz mono 16-bit PCM in a direct buffer. Made
// stereo, encoded and sent by chiaki (opusencoder.c, audiosender.c) only while the stream is open: the guard of
// request_keyframe, since takion is closed (and its mutexes gone) once feedback_sender_active is false. The samples
// are never logged or kept.
JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionMicFrame(JNIEnv *env, jobject thiz, jlong ptr,
	jobject pcm)
{
	(void)thiz;
	OltvSession *s = session_of(ptr);
	const int16_t *mono = (*env)->GetDirectBufferAddress(env, pcm);
	if(!s->mic_on || !mono || (*env)->GetDirectBufferCapacity(env, pcm) < OLTV_MIC_FRAME_SAMPLES * (jlong)sizeof(int16_t))
		return;
	if(oltv_mic_silent(mono, OLTV_MIC_FRAME_SAMPLES))
		return;
	int16_t stereo[OLTV_MIC_FRAME_SAMPLES * OLTV_MIC_CHANNELS];
	oltv_mic_to_stereo(mono, OLTV_MIC_FRAME_SAMPLES, stereo);
	ChiakiStreamConnection *connection = &s->session.stream_connection;
	if(chiaki_mutex_lock(&connection->feedback_sender_mutex) != CHIAKI_ERR_SUCCESS)
		return;
	if(connection->feedback_sender_active)
		chiaki_opus_encoder_frame(stereo, &s->mic);
	chiaki_mutex_unlock(&connection->feedback_sender_mutex);
}

// out = { frames rendered, measured Mbit/s, packet loss 0..1, connect RTT ms }; -1 where there is no measurement.
// Read without chiaki's locks, as OrbisLink does: a stale number only shows for a second. Read once a second while
// streaming, so it is also where a picture that stands still is noticed.
JNIEXPORT void JNICALL
Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_ChiakiNative_sessionStats(JNIEnv *env, jobject thiz, jlong ptr,
	jdoubleArray out)
{
	(void)thiz;
	OltvSession *s = session_of(ptr);
	ask_if_still(s);
	const bool connected = atomic_load(&s->connected);
	const double mbps = s->session.stream_connection.measured_bitrate;
	const double loss = s->session.stream_connection.congestion_control.packet_loss;
	const uint64_t rtt = s->session.rtt_us;
	jdouble values[4] = {
		(jdouble)atomic_load(&s->video.frames),
		connected && mbps > 0 && mbps < 10000 ? mbps : -1,
		connected && loss >= 0 && loss <= 1 ? loss : -1,
		// chiaki puts exactly 1 ms when senkusha could not measure (OrbisLink, session.cpp).
		connected && rtt > 0 && rtt != 1000 && rtt < 10000000 ? (double)rtt / 1000.0 : -1,
	};
	(*env)->SetDoubleArrayRegion(env, out, 0, 4, values);
}
