// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
//
// The console's Opus audio: decoded by the NDK's MediaCodec ("audio/opus") and played through an AudioTrack
// (session.PcmSink, called over JNI from the output thread). Adapted from chiaki-ng's
// android/app/src/main/cpp/audio-decoder.{c,h} (AGPL-3.0, the chiaki-ng and Chiaki authors), see docs/licenses.md.
// The platform AudioTrack replaces upstream's Oboe submodule: it follows output device changes (Bluetooth
// headphones) by itself, with no C++ runtime or extra dependency.
#ifndef OLTV_AUDIO_DECODER_H
#define OLTV_AUDIO_DECODER_H

#include <chiaki/audioreceiver.h>
#include <chiaki/log.h>
#include <chiaki/thread.h>

#include <jni.h>
#include <media/NdkMediaCodec.h>

#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>

typedef struct oltv_audio_decoder_t
{
	ChiakiLog *log;
	ChiakiMutex mutex; // guards codec, timestamp and started_ms
	AMediaCodec *codec;
	JavaVM *vm;
	jclass sink_class; // global ref to PcmSink, or NULL: then the audio is decoded but not played
	jmethodID sink_init, sink_open, sink_write, sink_close;
	uint32_t channels;
	uint32_t rate;
	uint64_t timestamp;
	uint64_t started_ms; // when the codec was last made, or tried
	ChiakiThread output_thread;
	atomic_bool shutdown;
	atomic_bool died; // the codec ran and broke: the next sound makes another
	atomic_bool muted; // decoded audio is dropped instead of played
} OltvAudioDecoder;

// Both from a Java thread: init looks PcmSink up with the app's class loader, fini drops the class ref.
ChiakiErrorCode oltv_audio_decoder_init(OltvAudioDecoder *decoder, ChiakiLog *log, JNIEnv *env);
void oltv_audio_decoder_fini(OltvAudioDecoder *decoder, JNIEnv *env);
void oltv_audio_decoder_get_sink(OltvAudioDecoder *decoder, ChiakiAudioSink *sink);

#endif
