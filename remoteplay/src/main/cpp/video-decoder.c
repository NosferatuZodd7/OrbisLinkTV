// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// Adapted from chiaki-ng's android/app/src/main/cpp/video-decoder.c (LicenseRef-AGPL-3.0-only-OpenSSL, the chiaki-ng and Chiaki authors; upstream licence kept).
// Differences: no deadlock when the surface goes away (upstream locks its non-recursive mutex twice), the output
// thread polls with a timeout and a shutdown flag instead of waiting for an EOS that may never come, samples without
// a codec are dropped instead of failing (the session asks for a keyframe once a codec exists), the codec header is
// kept and fed to every codec started (chiaki sends it once, and the stream's surface may come later), low-latency
// hints, and a rendered-frame counter for the overlay.

#include "video-decoder.h"
#include "codec-error.h"

#include <media/NdkMediaFormat.h>

#include <string.h>

#define INPUT_TIMEOUT_US 10000
#define OUTPUT_TIMEOUT_US 50000

static void *output_thread_func(void *user);

ChiakiErrorCode oltv_video_decoder_init(OltvVideoDecoder *decoder, ChiakiLog *log, int32_t width, int32_t height, bool hevc)
{
	memset(decoder, 0, sizeof(*decoder));
	decoder->log = log;
	decoder->width = width;
	decoder->height = height;
	decoder->hevc = hevc;
	atomic_init(&decoder->shutdown, false);
	atomic_init(&decoder->frames, 0);
	atomic_init(&decoder->refused, false);
	atomic_init(&decoder->failed, false);
	return chiaki_mutex_init(&decoder->mutex, false);
}

// Caller holds the mutex. The output thread never takes it, so joining here cannot deadlock.
static void stop_codec(OltvVideoDecoder *decoder)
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
	if(decoder->window)
	{
		ANativeWindow_release(decoder->window);
		decoder->window = NULL;
	}
}

void oltv_video_decoder_fini(OltvVideoDecoder *decoder)
{
	chiaki_mutex_lock(&decoder->mutex);
	stop_codec(decoder);
	oltv_video_header_fini(&decoder->header);
	chiaki_mutex_unlock(&decoder->mutex);
	chiaki_mutex_fini(&decoder->mutex);
}

// Caller holds the mutex and a codec exists. False when no input buffer was free.
static bool queue_input(OltvVideoDecoder *decoder, const uint8_t *buf, size_t buf_size)
{
	while(buf_size > 0)
	{
		ssize_t index = AMediaCodec_dequeueInputBuffer(decoder->codec, INPUT_TIMEOUT_US);
		if(index < 0)
		{
			CHIAKI_LOGW(decoder->log, "No video input buffer free, frame dropped");
			return false;
		}
		size_t capacity = 0;
		uint8_t *input = AMediaCodec_getInputBuffer(decoder->codec, (size_t)index, &capacity);
		size_t size = buf_size < capacity ? buf_size : capacity;
		if(!input || size == 0)
			return false;
		memcpy(input, buf, size);
		// The timestamp only grows by one: the frame is shown as soon as it is decoded.
		AMediaCodec_queueInputBuffer(decoder->codec, (size_t)index, 0, size, decoder->timestamp++, 0);
		buf += size;
		buf_size -= size;
	}
	return true;
}

static bool start_codec(OltvVideoDecoder *decoder)
{
	atomic_store(&decoder->refused, false);
	if(decoder->codec_starting)
		decoder->codec_starting(decoder->codec_starting_user);
	const char *mime = decoder->hevc ? "video/hevc" : "video/avc";
	decoder->codec = AMediaCodec_createDecoderByType(mime);
	if(!decoder->codec)
	{
		CHIAKI_LOGE(decoder->log, "No MediaCodec decoder for %s", mime);
		return false;
	}
	AMediaFormat *format = AMediaFormat_new();
	AMediaFormat_setString(format, AMEDIAFORMAT_KEY_MIME, mime);
	AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_WIDTH, decoder->width);
	AMediaFormat_setInt32(format, AMEDIAFORMAT_KEY_HEIGHT, decoder->height);
	// MediaFormat.KEY_LOW_LATENCY (API 30) and KEY_PRIORITY 0 = realtime (API 23): hints, ignored where unsupported.
	AMediaFormat_setInt32(format, "low-latency", 1);
	AMediaFormat_setInt32(format, "priority", 0);
	media_status_t r = AMediaCodec_configure(decoder->codec, format, decoder->window, NULL, 0);
	AMediaFormat_delete(format);
	if(r == AMEDIA_OK)
		r = AMediaCodec_start(decoder->codec);
	if(r != AMEDIA_OK)
	{
		CHIAKI_LOGE(decoder->log, "MediaCodec %s could not start: %d", mime, (int)r);
		AMediaCodec_delete(decoder->codec);
		decoder->codec = NULL;
		return false;
	}
	// The header goes first, as when the codec already ran when chiaki sent it; the keyframe follows.
	// Some decoders free their first input buffer only after start returns: then it goes before the next sample.
	decoder->header_pending = decoder->header.buf && !queue_input(decoder, decoder->header.buf, decoder->header.size);
	if(decoder->header_pending)
		CHIAKI_LOGW(decoder->log, "Video codec header not queued yet, retried with the next sample");
	if(chiaki_thread_create(&decoder->output_thread, output_thread_func, decoder) != CHIAKI_ERR_SUCCESS)
	{
		CHIAKI_LOGE(decoder->log, "Video output thread could not start");
		AMediaCodec_stop(decoder->codec);
		AMediaCodec_delete(decoder->codec);
		decoder->codec = NULL;
		return false;
	}
	CHIAKI_LOGI(decoder->log, "Video decoder started: %s %dx%d", mime, (int)decoder->width, (int)decoder->height);
	return true;
}

void oltv_video_decoder_set_window(OltvVideoDecoder *decoder, ANativeWindow *window)
{
	chiaki_mutex_lock(&decoder->mutex);
	if(!window)
	{
		stop_codec(decoder);
	}
	else if(decoder->codec)
	{
		// Same decoder, new surface (API 23+).
		if(AMediaCodec_setOutputSurface(decoder->codec, window) == AMEDIA_OK)
		{
			if(decoder->window)
				ANativeWindow_release(decoder->window);
			decoder->window = window;
		}
		else
		{
			stop_codec(decoder);
			decoder->window = window;
			start_codec(decoder);
		}
	}
	else
	{
		decoder->window = window;
		start_codec(decoder);
	}
	if(window && !decoder->codec)
	{
		atomic_store(&decoder->failed, true);
		if(decoder->window)
		{
			ANativeWindow_release(decoder->window);
			decoder->window = NULL;
		}
	}
	chiaki_mutex_unlock(&decoder->mutex);
}

bool oltv_video_decoder_sample(uint8_t *buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void *user)
{
	(void)frames_lost;
	(void)frame_recovered;
	OltvVideoDecoder *decoder = user;
	chiaki_mutex_lock(&decoder->mutex);
	if(oltv_video_header_keep(&decoder->header, buf, buf_size, decoder->hevc))
		decoder->header_pending = false; // this sample is the header itself
	if(decoder->codec && decoder->header_pending)
		decoder->header_pending = !queue_input(decoder, decoder->header.buf, decoder->header.size);
	// No surface yet: dropped (the header is kept above); a keyframe is requested when a codec starts.
	// Still no header in the codec: dropped too, as a frame without it decodes to nothing.
	// A false return makes chiaki report a corrupt frame and ask for a new keyframe.
	const bool ok = !decoder->codec || (!decoder->header_pending && queue_input(decoder, buf, buf_size));
	if(!ok)
		atomic_store(&decoder->refused, true);
	chiaki_mutex_unlock(&decoder->mutex);
	return ok;
}

static void *output_thread_func(void *user)
{
	OltvVideoDecoder *decoder = user;
	AMediaCodec *codec = decoder->codec; // fixed for this thread's life: replaced only after it is joined
	while(!atomic_load(&decoder->shutdown))
	{
		AMediaCodecBufferInfo info;
		ssize_t index = AMediaCodec_dequeueOutputBuffer(codec, &info, OUTPUT_TIMEOUT_US);
		if(oltv_codec_died(index))
		{
			CHIAKI_LOGE(decoder->log, "The video decoder died: %d", (int)index);
			atomic_store(&decoder->failed, true);
			if(decoder->codec_failed)
				decoder->codec_failed(decoder->codec_failed_user);
			break;
		}
		if(index < 0)
			continue; // timeout, format or buffers changed
		bool render = info.size > 0;
		AMediaCodec_releaseOutputBuffer(codec, (size_t)index, render);
		// Debug builds only: with the session's own lines (request, ctrl, Senkusha, streaminfo, decoder started), the
		// logcat times show where the time to the first picture goes.
		if(render && atomic_fetch_add(&decoder->frames, 1) == 0)
			CHIAKI_LOGD(decoder->log, "First video frame rendered");
		if(info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM)
			break;
	}
	return NULL;
}
