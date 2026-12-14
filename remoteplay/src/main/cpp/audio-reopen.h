// SPDX-License-Identifier: AGPL-3.0-or-later
//
// When the audio output thread may try to reopen a lost AAudio stream. Pure C, no Android
// headers, so the host test (src/test/native) includes it as is.
#ifndef OLTV_AUDIO_REOPEN_H
#define OLTV_AUDIO_REOPEN_H

#include <stdbool.h>
#include <stdint.h>

#define OLTV_AUDIO_REOPEN_INTERVAL_NS 200000000LL // at most one try per 200 ms: a failing device cannot spin

// `last_try_ns` is the monotonic time of the previous try, or negative if there was none.
static inline bool oltv_audio_reopen_due(int64_t now_ns, int64_t last_try_ns)
{
	return last_try_ns < 0 || now_ns - last_try_ns >= OLTV_AUDIO_REOPEN_INTERVAL_NS;
}

#endif
