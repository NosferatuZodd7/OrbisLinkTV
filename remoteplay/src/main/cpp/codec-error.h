// SPDX-License-Identifier: AGPL-3.0-or-later
#ifndef OLTV_CODEC_ERROR_H
#define OLTV_CODEC_ERROR_H

#include <media/NdkMediaCodec.h>

#include <stdbool.h>

// Whether what AMediaCodec_dequeueOutputBuffer gave says that the codec died, not "nothing yet" (-1 to -3). It then
// says so at once each time it is asked. Two of the NDK's errors are positive (1100, 1101), where no buffer's index is.
static inline bool oltv_codec_died(ssize_t index)
{
	return index < AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED || index >= AMEDIACODEC_ERROR_INSUFFICIENT_RESOURCE;
}

#endif
