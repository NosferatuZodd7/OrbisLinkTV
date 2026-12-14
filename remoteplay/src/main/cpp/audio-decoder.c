// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// Adapted from chiaki-ng's android/app/src/main/cpp/audio-decoder.c (LicenseRef-AGPL-3.0-only-OpenSSL, the chiaki-ng and Chiaki authors; upstream licence kept).
// Differences: the Opus header goes in as MediaCodec's csd-0/1/2 (the documented way) instead of as input frames,
// no early return with the mutex held (upstream bug), the output thread polls with a shutdown flag, and PCM goes to
// AAudio with non-blocking writes (a full buffer drops audio instead of adding latency), and a stream disconnected by
// an output device change (a Bluetooth headset) is reopened on the new default device.

#include "audio-decoder.h"
#include "audio-reopen.h"

#include <media/NdkMediaFormat.h>

#include <string.h>
#include <time.h>

#define INPUT_TIMEOUT_US 10000
#define OUTPUT_TIMEOUT_US 50000

static void *output_thread_func(void *user);

ChiakiErrorCode oltv_audio_decoder_init(OltvAudioDecoder *decoder, ChiakiLog *log)
{
	memset(decoder, 0, sizeof(*decoder));
	decoder->log = log;
	atomic_init(&decoder->shutdown, false);
	atomic_init(&decoder->muted, false);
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
	if(decoder->stream)
	{
		AAudioStream_requestStop(decoder->stream);
		AAudioStream_close(decoder->stream);
		decoder->stream = NULL;
	}
}

void oltv_audio_decoder_fini(OltvAudioDecoder *decoder)
{
	chiaki_mutex_lock(&decoder->mutex);
	teardown(decoder);
	chiaki_mutex_unlock(&decoder->mutex);
	chiaki_mutex_fini(&decoder->mutex);
}

static AAudioStream *open_stream(OltvAudioDecoder *decoder, uint32_t channels, uint32_t rate)
{
	AAudioStreamBuilder *builder = NULL;
	if(AAudio_createStreamBuilder(&builder) != AAUDIO_OK)
		return NULL;
	AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
	AAudioStreamBuilder_setChannelCount(builder, (int32_t)channels);
	AAudioStreamBuilder_setSampleRate(builder, (int32_t)rate);
	AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_GAME);
	// Low latency first; it is unreliable over Bluetooth A2DP on older Android, so then the default mode.
	const aaudio_performance_mode_t modes[] = { AAUDIO_PERFORMANCE_MODE_LOW_LATENCY, AAUDIO_PERFORMANCE_MODE_NONE };
	AAudioStream *stream = NULL;
	aaudio_result_t r = AAUDIO_ERROR_INTERNAL;
	for(size_t i = 0; i < sizeof(modes) / sizeof(modes[0]) && r != AAUDIO_OK; i++)
	{
		AAudioStreamBuilder_setPerformanceMode(builder, modes[i]);
		r = AAudioStreamBuilder_openStream(builder, &stream);
		if(r != AAUDIO_OK)
			CHIAKI_LOGW(decoder->log, "AAudio stream could not open in performance mode %d: %s",
				(int)modes[i], AAudio_convertResultToText(r));
	}
	AAudioStreamBuilder_delete(builder);
	if(r != AAUDIO_OK)
		return NULL;
	r = AAudioStream_requestStart(stream);
	if(r != AAUDIO_OK)
	{
		CHIAKI_LOGE(decoder->log, "AAudio stream could not start: %s", AAudio_convertResultToText(r));
		AAudioStream_close(stream);
		return NULL;
	}
	return stream;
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

static void header_cb(ChiakiAudioHeader *header, void *user)
{
	OltvAudioDecoder *decoder = user;
	chiaki_mutex_lock(&decoder->mutex);
	teardown(decoder); // a new header replaces the old pipeline
	decoder->channels = header->channels;
	decoder->rate = header->rate;
	decoder->stream = open_stream(decoder, header->channels, header->rate);
	if(decoder->stream)
		decoder->codec = open_codec(decoder, header->channels, header->rate);
	if(decoder->codec && chiaki_thread_create(&decoder->output_thread, output_thread_func, decoder) != CHIAKI_ERR_SUCCESS)
	{
		AMediaCodec_stop(decoder->codec);
		AMediaCodec_delete(decoder->codec);
		decoder->codec = NULL;
	}
	if(!decoder->codec)
		teardown(decoder); // no sound, the stream goes on
	else
		CHIAKI_LOGI(decoder->log, "Audio started: %u channels, %u Hz", (unsigned)header->channels, (unsigned)header->rate);
	chiaki_mutex_unlock(&decoder->mutex);
}

static void frame_cb(uint8_t *buf, size_t buf_size, void *user)
{
	OltvAudioDecoder *decoder = user;
	chiaki_mutex_lock(&decoder->mutex);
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

static int64_t now_ns(void)
{
	struct timespec ts;
	clock_gettime(CLOCK_MONOTONIC, &ts);
	return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

// The output device changed (a Bluetooth headset came or went): AAudio disconnects the stream, and only a new one
// plays on the new default device. The output thread reopens it.
static void drop_lost_stream(OltvAudioDecoder *decoder)
{
	CHIAKI_LOGI(decoder->log, "Audio output device changed, reopening the stream");
	AAudioStream_close(decoder->stream);
	decoder->stream = NULL;
}

static void *output_thread_func(void *user)
{
	OltvAudioDecoder *decoder = user;
	// The codec is fixed for this thread's life. decoder->stream belongs to this thread while it runs: header_cb
	// and teardown touch it only before the thread starts or after it is joined, so no lock is needed here.
	AMediaCodec *codec = decoder->codec;
	const int32_t frame_bytes = (int32_t)(decoder->channels * sizeof(int16_t));
	int64_t last_reopen_ns = -1;
	while(!atomic_load(&decoder->shutdown))
	{
		if(decoder->stream && AAudioStream_getState(decoder->stream) == AAUDIO_STREAM_STATE_DISCONNECTED)
			drop_lost_stream(decoder); // also seen while muted, when nothing is written
		if(!decoder->stream && oltv_audio_reopen_due(now_ns(), last_reopen_ns))
		{
			last_reopen_ns = now_ns();
			decoder->stream = open_stream(decoder, decoder->channels, decoder->rate);
			if(decoder->stream)
				CHIAKI_LOGI(decoder->log, "Audio stream reopened on the current output device");
		}
		AMediaCodecBufferInfo info;
		ssize_t index = AMediaCodec_dequeueOutputBuffer(codec, &info, OUTPUT_TIMEOUT_US);
		if(index < 0)
			continue;
		size_t size = 0;
		uint8_t *pcm = AMediaCodec_getOutputBuffer(codec, (size_t)index, &size);
		// Muted or no stream: still decoded (the codec keeps its state), just not played.
		if(decoder->stream && pcm && info.size > 0 && frame_bytes > 0 && !atomic_load(&decoder->muted))
		{
			aaudio_result_t r = AAudioStream_write(decoder->stream, pcm + info.offset, info.size / frame_bytes, 0); // non-blocking
			if(r == AAUDIO_ERROR_DISCONNECTED)
				drop_lost_stream(decoder);
		}
		AMediaCodec_releaseOutputBuffer(codec, (size_t)index, false);
	}
	return NULL;
}
