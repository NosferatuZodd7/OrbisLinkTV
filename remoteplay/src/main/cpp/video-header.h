// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The codec header (H.264 SPS/PPS, HEVC VPS/SPS/PPS) that chiaki passes to the video sample callback once per
// profile, kept so that a decoder started later can be fed it first. Pure C: host-tested.
#ifndef OLTV_VIDEO_HEADER_H
#define OLTV_VIDEO_HEADER_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef struct oltv_video_header_t
{
	uint8_t *buf; // NULL until a header was seen
	size_t size;
} OltvVideoHeader;

// Whether buf's first Annex-B NAL unit (3- or 4-byte start code, or more leading zeros) is a parameter set: SPS
// (H.264), VPS or SPS (HEVC).
bool oltv_video_is_header(const uint8_t *buf, size_t size, bool hevc);

// Keeps a copy of buf, replacing the one kept before, when it is a header. Returns whether it was one.
bool oltv_video_header_keep(OltvVideoHeader *header, const uint8_t *buf, size_t size, bool hevc);

void oltv_video_header_fini(OltvVideoHeader *header);

#endif
