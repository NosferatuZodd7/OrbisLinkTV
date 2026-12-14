// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// The console's Opus audio: decoded by the NDK's MediaCodec ("audio/opus") and played through AAudio.
// Adapted from chiaki-ng's android/app/src/main/cpp/audio-decoder.{c,h} (AGPL-3.0, the chiaki-ng and Chiaki
// authors), see docs/licenses.md. AAudio (the platform library Oboe wraps on API 27+) replaces upstream's Oboe
// submodule: no C++ runtime or extra dependency for a single blocking-free PCM stream.
#ifndef OLTV_AUDIO_DECODER_H
#define OLTV_AUDIO_DECODER_H

#include <chiaki/audioreceiver.h>
#include <chiaki/log.h>
#include <chiaki/thread.h>

#include <aaudio/AAudio.h>
#include <media/NdkMediaCodec.h>

#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>

typedef struct oltv_audio_decoder_t
{
	ChiakiLog *log;
	ChiakiMutex mutex; // guards codec, stream and timestamp; while the output thread runs, it alone uses stream
	AMediaCodec *codec;
	AAudioStream *stream;
	uint32_t channels;
	uint32_t rate;
	uint64_t timestamp;
	ChiakiThread output_thread;
	atomic_bool shutdown;
	atomic_bool muted; // decoded audio is dropped instead of played
} OltvAudioDecoder;

ChiakiErrorCode oltv_audio_decoder_init(OltvAudioDecoder *decoder, ChiakiLog *log);
void oltv_audio_decoder_fini(OltvAudioDecoder *decoder);
void oltv_audio_decoder_get_sink(OltvAudioDecoder *decoder, ChiakiAudioSink *sink);

#endif
