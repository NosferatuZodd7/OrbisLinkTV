// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The codec header kept for a decoder started late: only a sample whose first NAL unit is a parameter set is kept,
// a newer one replaces it, and slices or short buffers never touch it.

#include "../../main/cpp/video-header.h"
#include "check.h"

#include <string.h>

// Start code, then the NAL unit header: H.264 nal_unit_type in its low 5 bits, HEVC's in bits 1..6 of the first byte.
static const uint8_t h264_sps[] = { 0, 0, 0, 1, 0x67, 0x4d, 0x40, 0x32, 0, 0, 0, 1, 0x68, 0xee, 0x3c, 0x80 };
static const uint8_t h264_idr[] = { 0, 0, 0, 1, 0x65, 0x88, 0x80, 0x82 };
static const uint8_t h264_p[] = { 0, 0, 0, 1, 0x41, 0x9a, 0x04, 0x44 };
static const uint8_t h264_sps_3byte[] = { 0, 0, 1, 0x67, 0x4d, 0x40, 0x32 };
static const uint8_t hevc_vps[] = { 0, 0, 0, 1, 0x40, 0x01, 0x0c, 0x01, 0, 0, 0, 1, 0x42, 0x01, 0x01, 0x01 };
static const uint8_t hevc_sps[] = { 0, 0, 0, 1, 0x42, 0x01, 0x01, 0x01 };
static const uint8_t hevc_idr_n_lp[] = { 0, 0, 0, 1, 0x28, 0x01, 0xac, 0x25 };
static const uint8_t hevc_idr_w_radl[] = { 0, 0, 0, 1, 0x26, 0x01, 0xaf, 0x09 };
static const uint8_t hevc_p[] = { 0, 0, 0, 1, 0x02, 0x01, 0xd0, 0x97 };

static bool holds(const OltvVideoHeader *header, const uint8_t *buf, size_t size)
{
	return header->buf && header->size == size && memcmp(header->buf, buf, size) == 0;
}

int main(void)
{
	OltvVideoHeader header = { 0 };

	// H.264: SPS kept, IDR and P slices not.
	CHECK(oltv_video_header_keep(&header, h264_sps, sizeof(h264_sps), false));
	CHECK(holds(&header, h264_sps, sizeof(h264_sps)));
	CHECK(!oltv_video_header_keep(&header, h264_idr, sizeof(h264_idr), false));
	CHECK(!oltv_video_header_keep(&header, h264_p, sizeof(h264_p), false));
	CHECK(holds(&header, h264_sps, sizeof(h264_sps))); // slices leave it alone
	oltv_video_header_fini(&header);
	CHECK(header.buf == NULL && header.size == 0);

	// HEVC: VPS (and a bare SPS) kept, IDR and P slices not.
	CHECK(oltv_video_header_keep(&header, hevc_vps, sizeof(hevc_vps), true));
	CHECK(holds(&header, hevc_vps, sizeof(hevc_vps)));
	CHECK(oltv_video_is_header(hevc_sps, sizeof(hevc_sps), true));
	CHECK(!oltv_video_header_keep(&header, hevc_idr_n_lp, sizeof(hevc_idr_n_lp), true));
	CHECK(!oltv_video_header_keep(&header, hevc_idr_w_radl, sizeof(hevc_idr_w_radl), true));
	CHECK(!oltv_video_header_keep(&header, hevc_p, sizeof(hevc_p), true));
	CHECK(holds(&header, hevc_vps, sizeof(hevc_vps)));
	CHECK(!oltv_video_is_header(h264_sps, sizeof(h264_sps), true)); // the NAL byte is read per codec
	oltv_video_header_fini(&header);

	// A 3-byte start code, and one with an extra leading zero.
	CHECK(oltv_video_header_keep(&header, h264_sps_3byte, sizeof(h264_sps_3byte), false));
	CHECK(holds(&header, h264_sps_3byte, sizeof(h264_sps_3byte)));
	static const uint8_t h264_p_3byte[] = { 0, 0, 1, 0x41, 0x9a, 0x04 };
	CHECK(!oltv_video_header_keep(&header, h264_p_3byte, sizeof(h264_p_3byte), false));
	static const uint8_t hevc_vps_5byte[] = { 0, 0, 0, 0, 1, 0x40, 0x01, 0x0c };
	CHECK(oltv_video_is_header(hevc_vps_5byte, sizeof(hevc_vps_5byte), true));
	oltv_video_header_fini(&header);

	// Empty, too short or no start code: not a header, nothing kept.
	static const uint8_t start3[] = { 0, 0, 1 };
	static const uint8_t start4[] = { 0, 0, 0, 1 };
	static const uint8_t no_start[] = { 0x67, 0x4d, 0x40, 0x32 };
	static const uint8_t zeros[] = { 0, 0, 0, 0, 0x67 };
	static const uint8_t one_zero[] = { 0, 1, 0x67, 0x4d };
	static const uint8_t all_zero[16] = { 0 };
	CHECK(!oltv_video_header_keep(&header, NULL, 0, false));
	CHECK(!oltv_video_header_keep(&header, h264_sps, 0, false));
	CHECK(!oltv_video_header_keep(&header, h264_sps, 2, false));
	CHECK(!oltv_video_header_keep(&header, start3, sizeof(start3), false));
	CHECK(!oltv_video_header_keep(&header, start4, sizeof(start4), true));
	CHECK(!oltv_video_header_keep(&header, no_start, sizeof(no_start), false));
	CHECK(!oltv_video_header_keep(&header, zeros, sizeof(zeros), false));
	CHECK(!oltv_video_header_keep(&header, one_zero, sizeof(one_zero), false));
	CHECK(!oltv_video_header_keep(&header, all_zero, sizeof(all_zero), false));
	CHECK(header.buf == NULL && header.size == 0);

	// A new header (a new profile) replaces the old one, and the copy does not follow the caller's buffer.
	uint8_t first[sizeof(h264_sps)];
	memcpy(first, h264_sps, sizeof(first));
	CHECK(oltv_video_header_keep(&header, first, sizeof(first), false));
	memset(first, 0xff, sizeof(first));
	CHECK(holds(&header, h264_sps, sizeof(h264_sps)));
	CHECK(oltv_video_header_keep(&header, h264_sps_3byte, sizeof(h264_sps_3byte), false));
	CHECK(holds(&header, h264_sps_3byte, sizeof(h264_sps_3byte)));
	oltv_video_header_fini(&header);
	oltv_video_header_fini(&header); // twice is harmless

	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("video_header_test: all checks passed\n");
	return failures ? 1 : 0;
}
