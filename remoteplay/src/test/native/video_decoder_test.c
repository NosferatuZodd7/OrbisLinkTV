// SPDX-License-Identifier: AGPL-3.0-or-later
//
// A picture decoder that dies while it runs: said once, whatever the error, and nobody goes on asking it.

#include "../../main/cpp/video-decoder.h"
#include "check.h"
#include "fake_codec.h"

#include <string.h>

static const uint8_t header[] = { 0, 0, 0, 1, 0x67, 0x4d, 0x40, 0x32 };
static const uint8_t frame[] = { 0, 0, 0, 1, 0x65, 0x88, 0x80, 0x82 };
static ANativeWindow *const window = (ANativeWindow *)frame; // never looked into
static atomic_int failed;

static void codec_failed(void *user)
{
	(void)user;
	failed++;
}

static bool feed(OltvVideoDecoder *decoder, const uint8_t *buf)
{
	uint8_t copy[sizeof(frame)];
	memcpy(copy, buf, sizeof(copy));
	return oltv_video_decoder_sample(copy, sizeof(copy), 0, false, decoder);
}

static void dies_with(ChiakiLog *log, int error)
{
	OltvVideoDecoder decoder;
	CHECK(oltv_video_decoder_init(&decoder, log, 1280, 720, false) == CHIAKI_ERR_SUCCESS);
	decoder.codec_failed = codec_failed;
	failed = 0;
	oltv_video_decoder_set_window(&decoder, window);
	CHECK(feed(&decoder, header) && feed(&decoder, frame));
	EVENTUALLY(atomic_load(&decoder.frames) == 1);

	// "Nothing yet", another format, other buffers: it goes on.
	for(int info = -3; info < 0; info++)
	{
		fake_codec_answer = info;
		usleep(20000);
	}
	fake_codec_answer = 0;
	CHECK(feed(&decoder, frame));
	EVENTUALLY(atomic_load(&decoder.frames) == 2);
	CHECK(failed == 0 && !atomic_load(&decoder.failed));

	fake_codec_answer = error;
	EVENTUALLY(failed == 1);
	CHECK(atomic_load(&decoder.failed));
	const int asked = fake_codec_asked;
	usleep(50000);
	CHECK(fake_codec_asked == asked);
	CHECK(failed == 1);
	CHECK(atomic_load(&decoder.frames) == 2); // an error is no picture
	CHECK(!feed(&decoder, frame));

	oltv_video_decoder_set_window(&decoder, NULL);
	oltv_video_decoder_fini(&decoder);
	CHECK(failed == 1);
}

int main(void)
{
	ChiakiLog log;
	chiaki_log_init(&log, 0, NULL, NULL);
	dies_with(&log, AMEDIA_ERROR_UNKNOWN);
	dies_with(&log, AMEDIACODEC_ERROR_RECLAIMED); // the system took it: the NDK gives this one as a positive number
	return failures ? 1 : 0;
}
