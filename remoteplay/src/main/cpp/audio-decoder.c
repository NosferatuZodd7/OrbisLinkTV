// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// Adapted from chiaki-ng's android/app/src/main/cpp/audio-decoder.c (LicenseRef-AGPL-3.0-only-OpenSSL, the chiaki-ng and Chiaki authors; upstream licence kept).
// Differences: the Opus header goes in as MediaCodec's csd-0/1/2 (the documented way) instead of as input frames,
// no early return with the mutex held (upstream bug), the output thread polls with a shutdown flag, and PCM goes to
// an AudioTrack (session.PcmSink) with non-blocking writes: a full buffer drops audio instead of adding latency.

#include "audio-decoder.h"
#include "codec-error.h"

#include <chiaki/time.h>

#include <media/NdkMediaFormat.h>

#include <string.h>

#define INPUT_TIMEOUT_US 10000
#define OUTPUT_TIMEOUT_US 50000
#define RESTART_MS 1000 // a codec that dies each time is made again at most this often: chiaki's receive thread waits for it
#define PCM_SINK_CLASS "io/github/nosferatuzodd7/orbislinktv/remoteplay/session/PcmSink"

static void *output_thread_func(void *user);

ChiakiErrorCode oltv_audio_decoder_init(OltvAudioDecoder *decoder, ChiakiLog *log, JNIEnv *env)
{
	memset(decoder, 0, sizeof(*decoder));
	decoder->log = log;
	atomic_init(&decoder->shutdown, false);
	atomic_init(&decoder->died, false);
	atomic_init(&decoder->muted, false);
	(*env)->GetJavaVM(env, &decoder->vm);
	// Looked up here: the output thread's FindClass would only see the system class loader.
	jclass sink_class = (*env)->FindClass(env, PCM_SINK_CLASS);
	if(sink_class)
	{
		decoder->sink_init = (*env)->GetMethodID(env, sink_class, "<init>", "()V");
		decoder->sink_open = (*env)->GetMethodID(env, sink_class, "open", "(II)V");
		decoder->sink_write = (*env)->GetMethodID(env, sink_class, "write", "(Ljava/nio/ByteBuffer;I)V");
		decoder->sink_close = (*env)->GetMethodID(env, sink_class, "close", "()V");
		if(decoder->sink_init && decoder->sink_open && decoder->sink_write && decoder->sink_close)
			decoder->sink_class = (*env)->NewGlobalRef(env, sink_class);
		(*env)->DeleteLocalRef(env, sink_class);
	}
	if(!decoder->sink_class)
	{
		(*env)->ExceptionClear(env);
		CHIAKI_LOGE(log, "PcmSink not found: the stream will have no sound");
	}
	return chiaki_mutex_init(&decoder->mutex, false);
}

// Caller holds the mutex; the output thread never takes it.
static void teardown(OltvAudioDecoder *decoder)
{
	if(decoder->codec)
	{
		atomic_store(&decoder->shutdown, true);
		chiaki_thread_join(&decoder->output_thread, NULL);
		AMediaCodec_stop(decoder->codec);
		AMediaCodec_delete(decoder->codec);
		decoder->codec = NULL;
		atomic_store(&decoder->shutdown, false);
	}
}

void oltv_audio_decoder_fini(OltvAudioDecoder *decoder, JNIEnv *env)
{
	chiaki_mutex_lock(&decoder->mutex);
	teardown(decoder);
	chiaki_mutex_unlock(&decoder->mutex);
	chiaki_mutex_fini(&decoder->mutex);
	if(decoder->sink_class)
		(*env)->DeleteGlobalRef(env, decoder->sink_class);
}

static void put_le64(uint8_t *at, uint64_t value)
{
	for(int i = 0; i < 8; i++)
		at[i] = (uint8_t)(value >> (8 * i));
}

static AMediaCodec *open_codec(OltvAudioDecoder *decoder, uint32_t channels, uint32_t rate)
{
	const char *mime = "audio/opus";
	AMediaCodec *codec = AMediaCodec_createDecoderByType(mime);
	if(!codec)
	{
		CHIAKI_LOGE(decoder->log, "No MediaCodec decoder for %s", mime);
		return NULL;
	}
	// RFC 7845 identification header, as chiaki-ng builds it (pre-skip 3840 samples, gain 0, mapping family 0).
	uint8_t head[19];
	memcpy(head, "OpusHead", 8);
	head[8] = 1;
	head[9] = (uint8_t)channels;
	const uint16_t pre_skip = 3840;
	head[10] = (uint8_t)pre_skip;
	head[11] = (uint8_t)(pre_skip >> 8);
	head[12] = (uint8_t)rate;
	head[13] = (uint8_t)(rate >> 8);
	head[14] = (uint8_t)(rate >> 16);
	head[15] = (uint8_t)(rate >> 24);
	head[16] = 0;
	head[17] = 0;
	head[18] = 0;
	// MediaCodec's Opus CSDs: #0 the header, #1 pre-skip and #2 seek pre-roll, both in nanoseconds (0 here: no seeking).
	uint8_t zero_ns[8];
	put_le64(zero_ns, 0);
	AMediaFormat *format = AMediaFormat_new();
	AMediaFormat_setString(format, AMEDIAFORMAT_KEY_MIME, mime);
	AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, (int32_t)channels);
	AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_SAMPLE_RATE, (int32_t)rate);
	AMediaFormat_setBuffer(format, "csd-0", head, sizeof(head));
	AMediaFormat_setBuffer(format, "csd-1", zero_ns, sizeof(zero_ns));
	AMediaFormat_setBuffer(format, "csd-2", zero_ns, sizeof(zero_ns));
	media_status_t r = AMediaCodec_configure(codec, format, NULL, NULL, 0);
	AMediaFormat_delete(format);
	if(r == AMEDIA_OK)
		r = AMediaCodec_start(codec);
	if(r != AMEDIA_OK)
	{
		CHIAKI_LOGE(decoder->log, "Opus decoder could not start: %d", (int)r);
		AMediaCodec_delete(codec);
		return NULL;
	}
	return codec;
}

// Caller holds the mutex: a codec for decoder's channels and rate, in place of the one there is.
static void start(OltvAudioDecoder *decoder)
{
	teardown(decoder);
	decoder->started_ms = chiaki_time_now_monotonic_ms();
	decoder->codec = open_codec(decoder, decoder->channels, decoder->rate);
	if(!decoder->codec)
		return; // no sound, the stream goes on
	atomic_store(&decoder->died, false);
	if(chiaki_thread_create(&decoder->output_thread, output_thread_func, decoder) != CHIAKI_ERR_SUCCESS)
	{
		AMediaCodec_stop(decoder->codec);
		AMediaCodec_delete(decoder->codec);
		decoder->codec = NULL;
		return;
	}
	CHIAKI_LOGI(decoder->log, "Audio started: %u channels, %u Hz", (unsigned)decoder->channels, (unsigned)decoder->rate);
}

static void header_cb(ChiakiAudioHeader *header, void *user)
{
	OltvAudioDecoder *decoder = user;
	chiaki_mutex_lock(&decoder->mutex);
	decoder->channels = header->channels;
	decoder->rate = header->rate;
	start(decoder); // a new header replaces the old pipeline
	chiaki_mutex_unlock(&decoder->mutex);
}

static void frame_cb(uint8_t *buf, size_t buf_size, void *user)
{
	OltvAudioDecoder *decoder = user;
	chiaki_mutex_lock(&decoder->mutex);
	if(atomic_load(&decoder->died) && chiaki_time_now_monotonic_ms() - decoder->started_ms >= RESTART_MS)
		start(decoder);
	if(decoder->codec)
	{
		ssize_t index = AMediaCodec_dequeueInputBuffer(decoder->codec, INPUT_TIMEOUT_US);
		size_t capacity = 0;
		uint8_t *input = index >= 0 ? AMediaCodec_getInputBuffer(decoder->codec, (size_t)index, &capacity) : NULL;
		if(input && buf_size <= capacity)
		{
			memcpy(input, buf, buf_size);
			AMediaCodec_queueInputBuffer(decoder->codec, (size_t)index, 0, buf_size, decoder->timestamp++, 0);
		}
		else if(index >= 0)
		{
			AMediaCodec_queueInputBuffer(decoder->codec, (size_t)index, 0, 0, decoder->timestamp++, 0);
		}
		// else: no input buffer free; this 10 ms packet is dropped
	}
	chiaki_mutex_unlock(&decoder->mutex);
}

void oltv_audio_decoder_get_sink(OltvAudioDecoder *decoder, ChiakiAudioSink *sink)
{
	sink->user = decoder;
	sink->header_cb = header_cb;
	sink->frame_cb = frame_cb;
}

// The output thread owns the PcmSink: it opens, writes and closes it, so the sink needs no lock. header_cb and
// teardown join the thread before they replace or free the codec.
static void *output_thread_func(void *user)
{
	OltvAudioDecoder *decoder = user;
	AMediaCodec *codec = decoder->codec; // fixed for this thread's life
	JNIEnv *env = NULL;
	jobject sink = NULL;
	if(decoder->sink_class && (*decoder->vm)->AttachCurrentThread(decoder->vm, &env, NULL) == JNI_OK)
	{
		sink = (*env)->NewObject(env, decoder->sink_class, decoder->sink_init);
		if(sink)
			(*env)->CallVoidMethod(env, sink, decoder->sink_open, (jint)decoder->channels, (jint)decoder->rate);
		(*env)->ExceptionClear(env); // a Kotlin bug costs the sound, not the thread
	}
	else
		env = NULL;
	while(!atomic_load(&decoder->shutdown))
	{
		AMediaCodecBufferInfo info;
		ssize_t index = AMediaCodec_dequeueOutputBuffer(codec, &info, OUTPUT_TIMEOUT_US);
		if(oltv_codec_died(index))
		{
			CHIAKI_LOGE(decoder->log, "The Opus decoder died: %d", (int)index);
			atomic_store(&decoder->died, true);
			break;
		}
		if(index < 0)
			continue;
		size_t size = 0;
		uint8_t *pcm = AMediaCodec_getOutputBuffer(codec, (size_t)index, &size);
		// Muted or no sink: still decoded (the codec keeps its state), just not played.
		if(sink && pcm && info.size > 0 && !atomic_load(&decoder->muted))
		{
			jobject buffer = (*env)->NewDirectByteBuffer(env, pcm + info.offset, info.size);
			if(buffer)
			{
				(*env)->CallVoidMethod(env, sink, decoder->sink_write, buffer, (jint)info.size); // copies, never blocks
				(*env)->DeleteLocalRef(env, buffer);
			}
			(*env)->ExceptionClear(env);
		}
		AMediaCodec_releaseOutputBuffer(codec, (size_t)index, false);
	}
	if(sink)
	{
		(*env)->CallVoidMethod(env, sink, decoder->sink_close);
		(*env)->ExceptionClear(env);
		(*env)->DeleteLocalRef(env, sink);
	}
	if(env)
		(*decoder->vm)->DetachCurrentThread(decoder->vm);
	return NULL;
}
