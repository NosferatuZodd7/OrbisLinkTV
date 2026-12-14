// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The throttle on reopening a lost audio stream (a Bluetooth headset came or went).

#include "../../main/cpp/audio-reopen.h"
#include "check.h"

int main(void)
{
	const int64_t ms = 1000000;
	CHECK(oltv_audio_reopen_due(0, -1)); // first try right away, even at time 0
	CHECK(oltv_audio_reopen_due(5 * ms, -1));
	CHECK(!oltv_audio_reopen_due(1000 * ms, 1000 * ms)); // just tried
	CHECK(!oltv_audio_reopen_due(1199 * ms, 1000 * ms));
	CHECK(oltv_audio_reopen_due(1200 * ms, 1000 * ms));
	CHECK(oltv_audio_reopen_due(9000 * ms, 1000 * ms));
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("audio_reopen_test: all checks passed\n");
	return failures ? 1 : 0;
}
