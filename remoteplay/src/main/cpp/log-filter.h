// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Which chiaki log lines may leave the process. Pure C, no Android or chiaki
// headers, so the host test (src/test/native) compiles it as is.
#ifndef OLTV_LOG_FILTER_H
#define OLTV_LOG_FILTER_H

#include <stdint.h>

// `level` is a ChiakiLogLevel bit, `allowed_levels` a mask of them.
// Returns the line as it may be logged, secrets in key=value form masked, in a
// malloc'd string the caller frees; or NULL to drop it: levels outside the mask
// and any hexdump line (SEC-01/SEC-04).
char *oltv_log_filter(uint32_t level, uint32_t allowed_levels, const char *message);

#endif
