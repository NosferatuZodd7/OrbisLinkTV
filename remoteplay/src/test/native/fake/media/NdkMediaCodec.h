// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The part of the NDK's MediaCodec that our decoders use, with its values; fake_codec.c answers it.
#pragma once
#include <android/native_window.h>
#include <media/NdkMediaFormat.h>
#include <stdbool.h>
#include <stdint.h>
#include <sys/types.h>
typedef enum { AMEDIA_OK = 0, AMEDIACODEC_ERROR_INSUFFICIENT_RESOURCE = 1100, AMEDIACODEC_ERROR_RECLAIMED = 1101, AMEDIA_ERROR_UNKNOWN = -10000 } media_status_t;
enum { AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM = 4, AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED = -3, AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED = -2, AMEDIACODEC_INFO_TRY_AGAIN_LATER = -1 };
typedef struct AMediaCodec AMediaCodec;
typedef struct AMediaCodecBufferInfo { int32_t offset; int32_t size; int64_t presentationTimeUs; uint32_t flags; } AMediaCodecBufferInfo;
AMediaCodec *AMediaCodec_createDecoderByType(const char *mime);
media_status_t AMediaCodec_delete(AMediaCodec *codec);
media_status_t AMediaCodec_configure(AMediaCodec *codec, const AMediaFormat *format, ANativeWindow *surface, void *crypto, uint32_t flags);
media_status_t AMediaCodec_start(AMediaCodec *codec);
media_status_t AMediaCodec_stop(AMediaCodec *codec);
ssize_t AMediaCodec_dequeueInputBuffer(AMediaCodec *codec, int64_t timeout_us);
uint8_t *AMediaCodec_getInputBuffer(AMediaCodec *codec, size_t index, size_t *size);
media_status_t AMediaCodec_queueInputBuffer(AMediaCodec *codec, size_t index, off_t offset, size_t size, uint64_t time, uint32_t flags);
ssize_t AMediaCodec_dequeueOutputBuffer(AMediaCodec *codec, AMediaCodecBufferInfo *info, int64_t timeout_us);
uint8_t *AMediaCodec_getOutputBuffer(AMediaCodec *codec, size_t index, size_t *size);
media_status_t AMediaCodec_releaseOutputBuffer(AMediaCodec *codec, size_t index, bool render);
media_status_t AMediaCodec_setOutputSurface(AMediaCodec *codec, ANativeWindow *surface);
