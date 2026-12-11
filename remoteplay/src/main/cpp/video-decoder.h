// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// H.264/HEVC through the NDK's MediaCodec onto the stream's Surface.
// Adapted from chiaki-ng's android/app/src/main/cpp/video-decoder.{c,h}
// (LicenseRef-AGPL-3.0-only-OpenSSL, Copyright (c) the chiaki-ng and Chiaki authors; upstream licence kept), see docs/licenses.md.
#ifndef OLTV_VIDEO_DECODER_H
#define OLTV_VIDEO_DECODER_H

#include <chiaki/log.h>
#include <chiaki/thread.h>

#include <android/native_window.h>
#include <media/NdkMediaCodec.h>

#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>

typedef struct oltv_video_decoder_t
{
	ChiakiLog *log;
	ChiakiMutex mutex; // guards codec, window and timestamp
	AMediaCodec *codec;
	ANativeWindow *window;
	int32_t width;
	int32_t height;
	bool hevc;
	uint64_t timestamp;
	ChiakiThread output_thread;
	atomic_bool shutdown;
	atomic_llong frames; // frames rendered since init: the measured fps comes from it
	atomic_bool failed; // the codec could not be created or configured on this device
} OltvVideoDecoder;

ChiakiErrorCode oltv_video_decoder_init(OltvVideoDecoder *decoder, ChiakiLog *log, int32_t width, int32_t height, bool hevc);
void oltv_video_decoder_fini(OltvVideoDecoder *decoder);

// Takes ownership of window (already acquired) or, with NULL, stops the codec and lets go of the old one before
// returning: the Surface may be destroyed right after. Returns true when a codec is now running on a new window.
bool oltv_video_decoder_set_window(OltvVideoDecoder *decoder, ANativeWindow *window);

// ChiakiVideoSampleCallback.
bool oltv_video_decoder_sample(uint8_t *buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void *user);

#endif
