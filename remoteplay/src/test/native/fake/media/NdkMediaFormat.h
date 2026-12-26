// SPDX-License-Identifier: AGPL-3.0-or-later
#pragma once
#include <stddef.h>
#include <stdint.h>
typedef struct AMediaFormat AMediaFormat;
#define AMEDIAFORMAT_KEY_MIME "mime"
#define AMEDIAFORMAT_KEY_WIDTH "width"
#define AMEDIAFORMAT_KEY_HEIGHT "height"
#define AMEDIAFORMAT_KEY_CHANNEL_COUNT "channel-count"
#define AMEDIAFORMAT_KEY_SAMPLE_RATE "sample-rate"
AMediaFormat *AMediaFormat_new(void);
void AMediaFormat_delete(AMediaFormat *format);
void AMediaFormat_setString(AMediaFormat *format, const char *name, const char *value);
void AMediaFormat_setInt32(AMediaFormat *format, const char *name, int32_t value);
void AMediaFormat_setBuffer(AMediaFormat *format, const char *name, const void *data, size_t size);
