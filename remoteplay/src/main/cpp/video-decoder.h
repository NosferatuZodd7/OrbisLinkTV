// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// H.264/HEVC through the NDK's MediaCodec onto the stream's Surface.
// Adapted from chiaki-ng's android/app/src/main/cpp/video-decoder.{c,h}
// (LicenseRef-AGPL-3.0-only-OpenSSL, Copyright (c) the chiaki-ng and Chiaki authors; upstream licence kept), see docs/licenses.md.
#ifndef OLTV_VIDEO_DECODER_H
#define OLTV_VIDEO_DECODER_H

#include <chiaki/log.h>
#include <chiaki/thread.h>

#include "video-header.h"

#include <android/native_window.h>
#include <media/NdkMediaCodec.h>

#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>

typedef struct oltv_video_decoder_t
{
	ChiakiLog *log;
	ChiakiMutex mutex; // guards codec, window, timestamp and header
	AMediaCodec *codec;
	ANativeWindow *window;
	int32_t width;
	int32_t height;
	bool hevc;
	uint64_t timestamp;
	OltvVideoHeader header; // the latest codec header, fed first to every codec started
	bool header_pending; // the running codec has not had the header yet (no input buffer was free at start)
	// Called with the mutex held before a codec starts, so samples wait meanwhile: the session asks for a keyframe
	// there. It may take chiaki's feedback_sender_mutex (lock order: this mutex, then chiaki's).
	void (*codec_starting)(void *user);
	void *codec_starting_user;
	void (*codec_failed)(void *user); // on the output thread, once, when a codec that ran died (failed is set)
	void *codec_failed_user;
	ChiakiThread output_thread;
	atomic_bool shutdown;
	atomic_llong frames; // frames rendered since init: the measured fps comes from it
	atomic_bool refused; // the running codec did not take a sample
	atomic_bool failed; // the codec could not be created or configured on this device, or died
} OltvVideoDecoder;

ChiakiErrorCode oltv_video_decoder_init(OltvVideoDecoder *decoder, ChiakiLog *log, int32_t width, int32_t height, bool hevc);
void oltv_video_decoder_fini(OltvVideoDecoder *decoder);

// Takes ownership of window (already acquired) or, with NULL, stops the codec and lets go of the old one before
// returning: the Surface may be destroyed right after.
void oltv_video_decoder_set_window(OltvVideoDecoder *decoder, ANativeWindow *window);

// ChiakiVideoSampleCallback.
bool oltv_video_decoder_sample(uint8_t *buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void *user);

#endif
