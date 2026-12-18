// SPDX-License-Identifier: AGPL-3.0-or-later

#include "mic.h"

void oltv_mic_to_stereo(const int16_t *mono, size_t frames, int16_t *stereo)
{
	for(size_t i = 0; i < frames; i++)
		stereo[2 * i] = stereo[2 * i + 1] = mono[i];
}

bool oltv_mic_silent(const int16_t *mono, size_t frames)
{
	for(size_t i = 0; i < frames; i++)
		if(mono[i])
			return false;
	return true;
}

void oltv_mic_toggle_payload(bool on, uint8_t payload[4])
{
	payload[0] = 0;
	payload[1] = 1;
	payload[2] = on ? 0 : 1;
	payload[3] = 89;
}
