// SPDX-License-Identifier: AGPL-3.0-or-later
//
// This TV's microphone to the console (voice chat): the frame format and chiaki's ctrl messages, the parts that need no
// JNI and no session. Pure C: host-tested. session-jni.c does the rest with chiaki's own encoder and audio sender.
#ifndef OLTV_MIC_H
#define OLTV_MIC_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// What chiaki-ng's GUI encodes (gui/src/streamsession.cpp: chiaki_audio_header_set(2, 16, MICROPHONE_SAMPLES * 100,
// MICROPHONE_SAMPLES), MICROPHONE_SAMPLES 480): 48 kHz stereo in 10 ms frames, each one 40-byte Opus packet
// (lib/src/opusencoder.c; lib/src/audiosender.c sends only packets of that size).
#define OLTV_MIC_RATE 48000
#define OLTV_MIC_CHANNELS 2
#define OLTV_MIC_FRAME_SAMPLES 480

// chiaki's ctrl message types for the microphone (lib/src/ctrl.c: CTRL_MESSAGE_TYPE_MIC_CONNECT, _MIC_TOGGLE).
#define OLTV_MIC_CTRL_CONNECT 0x30
#define OLTV_MIC_CTRL_TOGGLE 0x36

// The TV records mono and the console takes stereo: each sample goes to both channels. stereo holds 2 * frames.
void oltv_mic_to_stereo(const int16_t *mono, size_t frames, int16_t *stereo);

// True when every sample is 0. Such a frame encodes to fewer than 40 bytes, which chiaki's encoder drops (and logs, per
// frame), so session-jni.c does not encode it.
bool oltv_mic_silent(const int16_t *mono, size_t frames);

// The MIC_TOGGLE payload that turns the console's microphone input on or off, as ctrl_message_toggle_microphone builds
// it (lib/src/ctrl.c). Byte 2 is 0 for on: chiaki's toggle_microphone(muted) takes the state it toggles from.
void oltv_mic_toggle_payload(bool on, uint8_t payload[4]);

#endif
