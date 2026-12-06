// SPDX-License-Identifier: AGPL-3.0-or-later

#include "chiaki-log.h"
#include "log-filter.h"

#include <android/log.h>
#include <pthread.h>
#include <stdlib.h>

// Release builds never produce VERBOSE/DEBUG lines (docs/architecture.md §8).
#ifdef OLTV_DEBUG_LOG
#define LEVELS CHIAKI_LOG_ALL
#else
#define LEVELS (CHIAKI_LOG_INFO | CHIAKI_LOG_WARNING | CHIAKI_LOG_ERROR)
#endif

static ChiakiLog log_instance;
static pthread_once_t log_once = PTHREAD_ONCE_INIT;

static void forward(ChiakiLogLevel level, const char *message, void *user)
{
	(void)user;
	char *line = oltv_log_filter(level, LEVELS, message);
	if(!line)
		return;
	int priority = ANDROID_LOG_INFO;
	switch(level)
	{
		case CHIAKI_LOG_DEBUG: priority = ANDROID_LOG_DEBUG; break;
		case CHIAKI_LOG_VERBOSE: priority = ANDROID_LOG_VERBOSE; break;
		case CHIAKI_LOG_INFO: priority = ANDROID_LOG_INFO; break;
		case CHIAKI_LOG_WARNING: priority = ANDROID_LOG_WARN; break;
		case CHIAKI_LOG_ERROR: priority = ANDROID_LOG_ERROR; break;
	}
	__android_log_write(priority, "chiaki", line);
	free(line);
}

static void init_log(void)
{
	chiaki_log_init(&log_instance, LEVELS, forward, NULL);
}

ChiakiLog *oltv_chiaki_log(void)
{
	pthread_once(&log_once, init_log);
	return &log_instance;
}
