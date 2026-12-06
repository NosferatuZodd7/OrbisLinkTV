// SPDX-License-Identifier: AGPL-3.0-or-later
#ifndef OLTV_CHIAKI_LOG_H
#define OLTV_CHIAKI_LOG_H

#include <chiaki/log.h>

// The one ChiakiLog every chiaki object gets: filtered (log-filter.h), then logcat.
ChiakiLog *oltv_chiaki_log(void);

#endif
