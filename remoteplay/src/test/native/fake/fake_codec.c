// SPDX-License-Identifier: AGPL-3.0-or-later
#include "fake_codec.h"

#include <stdlib.h>
#include <string.h>

atomic_int fake_codec_answer, fake_codec_stillborn, fake_codec_made, fake_codec_asked, fake_codec_queued, fake_codec_given;
atomic_bool fake_codec_shows_nothing;
static uint8_t input[1 << 16], output[1 << 16];

void ANativeWindow_release(ANativeWindow *window) { (void)window; }
AMediaFormat *AMediaFormat_new(void) { return malloc(1); }
void AMediaFormat_delete(AMediaFormat *format) { free(format); }
void AMediaFormat_setString(AMediaFormat *format, const char *name, const char *value) { (void)format; (void)name; (void)value; }
void AMediaFormat_setInt32(AMediaFormat *format, const char *name, int32_t value) { (void)format; (void)name; (void)value; }
void AMediaFormat_setBuffer(AMediaFormat *format, const char *name, const void *data, size_t size) { (void)format; (void)name; (void)data; (void)size; }

AMediaCodec *AMediaCodec_createDecoderByType(const char *mime)
{
	(void)mime;
	fake_codec_made++;
	fake_codec_answer = fake_codec_stillborn;
	fake_codec_queued = 0;
	return malloc(1);
}

media_status_t AMediaCodec_delete(AMediaCodec *codec) { free(codec); return AMEDIA_OK; }
media_status_t AMediaCodec_configure(AMediaCodec *codec, const AMediaFormat *format, ANativeWindow *surface, void *crypto, uint32_t flags)
{
	(void)codec; (void)format; (void)surface; (void)crypto; (void)flags;
	return AMEDIA_OK;
}
media_status_t AMediaCodec_start(AMediaCodec *codec) { (void)codec; return AMEDIA_OK; }
media_status_t AMediaCodec_stop(AMediaCodec *codec) { (void)codec; return AMEDIA_OK; }
media_status_t AMediaCodec_setOutputSurface(AMediaCodec *codec, ANativeWindow *surface) { (void)codec; (void)surface; return AMEDIA_OK; }

ssize_t AMediaCodec_dequeueInputBuffer(AMediaCodec *codec, int64_t timeout_us) { (void)codec; (void)timeout_us; return fake_codec_answer; }
uint8_t *AMediaCodec_getInputBuffer(AMediaCodec *codec, size_t index, size_t *size)
{
	(void)codec;
	*size = sizeof(input);
	return index == 0 ? input : NULL;
}

media_status_t AMediaCodec_queueInputBuffer(AMediaCodec *codec, size_t index, off_t offset, size_t size, uint64_t time, uint32_t flags)
{
	(void)codec; (void)index; (void)offset; (void)size; (void)time; (void)flags;
	const bool header = size > 4 && input[4] == 0x67; // H.264's SPS: nothing comes out for it
	if(!header && !fake_codec_shows_nothing)
		fake_codec_queued++;
	return AMEDIA_OK;
}

ssize_t AMediaCodec_dequeueOutputBuffer(AMediaCodec *codec, AMediaCodecBufferInfo *info, int64_t timeout_us)
{
	(void)codec; (void)timeout_us;
	fake_codec_asked++;
	const int answer = fake_codec_answer; // read once: the test may set it back meanwhile
	if(answer)
		return answer; // at once, as an error does
	if(fake_codec_queued == 0)
	{
		usleep(1000);
		return AMEDIACODEC_INFO_TRY_AGAIN_LATER;
	}
	fake_codec_given++;
	fake_codec_queued--;
	memset(info, 0, sizeof(*info));
	info->size = 1920;
	return 0;
}

uint8_t *AMediaCodec_getOutputBuffer(AMediaCodec *codec, size_t index, size_t *size) { (void)codec; (void)index; *size = sizeof(output); return output; }
media_status_t AMediaCodec_releaseOutputBuffer(AMediaCodec *codec, size_t index, bool render)
{
	(void)codec; (void)render;
	return index == 0 ? AMEDIA_OK : AMEDIA_ERROR_UNKNOWN;
}
