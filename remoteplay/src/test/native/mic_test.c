// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The microphone's frame and ctrl message: mono goes to both stereo channels in order, silent frames are spotted, and the
// toggle payload has chiaki's inverted byte (0 turns the console's microphone input on).

#include "../../main/cpp/mic.h"
#include "check.h"

#include <string.h>

int main(void)
{
	// The frame session-jni.c hands to chiaki's encoder: 480 frames of 2 channels.
	CHECK(OLTV_MIC_RATE == 48000 && OLTV_MIC_CHANNELS == 2 && OLTV_MIC_FRAME_SAMPLES == 480);

	int16_t mono[OLTV_MIC_FRAME_SAMPLES];
	for(int i = 0; i < OLTV_MIC_FRAME_SAMPLES; i++)
		mono[i] = (int16_t)(i * 67 - 16000);
	mono[0] = INT16_MIN;
	mono[OLTV_MIC_FRAME_SAMPLES - 1] = INT16_MAX;
	int16_t stereo[OLTV_MIC_FRAME_SAMPLES * OLTV_MIC_CHANNELS + 1];
	stereo[OLTV_MIC_FRAME_SAMPLES * OLTV_MIC_CHANNELS] = 0x5a5a; // nothing written past the frame
	oltv_mic_to_stereo(mono, OLTV_MIC_FRAME_SAMPLES, stereo);
	for(int i = 0; i < OLTV_MIC_FRAME_SAMPLES; i++)
		CHECK(stereo[2 * i] == mono[i] && stereo[2 * i + 1] == mono[i]);
	CHECK(stereo[OLTV_MIC_FRAME_SAMPLES * OLTV_MIC_CHANNELS] == 0x5a5a);

	// Silence is skipped; one sample of sound anywhere is not.
	CHECK(!oltv_mic_silent(mono, OLTV_MIC_FRAME_SAMPLES));
	memset(mono, 0, sizeof(mono));
	CHECK(oltv_mic_silent(mono, OLTV_MIC_FRAME_SAMPLES));
	mono[OLTV_MIC_FRAME_SAMPLES - 1] = -1;
	CHECK(!oltv_mic_silent(mono, OLTV_MIC_FRAME_SAMPLES));

	// chiaki_session_toggle_microphone(session, true) (chiaki-ng's GUI unmuting) sends { 0, 1, 0, 89 }; false { 0, 1, 1, 89 }.
	static const uint8_t on[4] = { 0, 1, 0, 89 }, off[4] = { 0, 1, 1, 89 };
	uint8_t payload[4];
	oltv_mic_toggle_payload(true, payload);
	CHECK(memcmp(payload, on, 4) == 0);
	oltv_mic_toggle_payload(false, payload);
	CHECK(memcmp(payload, off, 4) == 0);

	return failures ? 1 : 0;
}
