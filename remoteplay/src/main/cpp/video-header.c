// SPDX-License-Identifier: AGPL-3.0-or-later

#include "video-header.h"

#include <stdlib.h>
#include <string.h>

bool oltv_video_is_header(const uint8_t *buf, size_t size, bool hevc)
{
	// A start code is two or more zero bytes, then 1 (00 00 01, 00 00 00 01); the NAL unit header follows.
	size_t at = 0;
	while(at < size && buf[at] == 0)
		at++;
	if(at < 2 || at + 1 >= size || buf[at] != 1)
		return false;
	at++;
	if(!hevc)
		return (buf[at] & 0x1f) == 7;
	const unsigned type = (buf[at] >> 1) & 0x3f;
	return type == 32 || type == 33;
}

bool oltv_video_header_keep(OltvVideoHeader *header, const uint8_t *buf, size_t size, bool hevc)
{
	if(!oltv_video_is_header(buf, size, hevc))
		return false;
	uint8_t *copy = malloc(size);
	if(copy)
		memcpy(copy, buf, size);
	free(header->buf); // an older profile's header is never fed to a new codec, even when the copy failed
	header->buf = copy;
	header->size = copy ? size : 0;
	return true;
}

void oltv_video_header_fini(OltvVideoHeader *header)
{
	free(header->buf);
	header->buf = NULL;
	header->size = 0;
}
