// SPDX-License-Identifier: AGPL-3.0-or-later

#include "registration.h"

#include <chiaki/discovery.h>
#include <chiaki/thread.h>

#include <stdlib.h>
#include <string.h>

void oltv_wipe(void *data, size_t size)
{
	volatile unsigned char *p = data;
	while(size--)
		*p++ = 0;
}

ChiakiTarget oltv_target_for(bool ps5, const char *system_version)
{
	ChiakiDiscoveryHost host = { 0 };
	host.system_version = system_version;
	host.device_discovery_protocol_version =
		ps5 ? CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS5 : CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS4;
	return chiaki_discovery_host_system_version_target(&host);
}

typedef struct
{
	ChiakiMutex mutex;
	ChiakiCond finished;
	bool done;
	OltvRegistResult *result;
	ChiakiLog sniffer;
	ChiakiLog *forward;
} Attempt;

static bool attempt_done(void *user)
{
	return ((Attempt *)user)->done;
}

// chiaki says why the console refused only in its log (regist.c, "Reported
// Application Reason"), so the attempt's own log reads it there and passes
// every line on to the real log. Per attempt, unlike OrbisLink's global.
static void sniff(ChiakiLogLevel level, const char *message, void *user)
{
	Attempt *attempt = user;
	static const char prefix[] = "Reported Application Reason: ";
	if(strncmp(message, prefix, sizeof(prefix) - 1) == 0)
		attempt->result->reason = (uint32_t)strtoul(message + sizeof(prefix) - 1, NULL, 16);
	if(attempt->forward && attempt->forward->cb && (attempt->forward->level_mask & level))
		attempt->forward->cb(level, message, attempt->forward->user);
}

static void finished(ChiakiRegistEvent *event, void *user)
{
	Attempt *attempt = user;
	chiaki_mutex_lock(&attempt->mutex);
	switch(event->type)
	{
		case CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS:
			attempt->result->outcome = OLTV_REGIST_OK;
			attempt->result->host = *event->registered_host;
			break;
		case CHIAKI_REGIST_EVENT_TYPE_FINISHED_CANCELED:
			attempt->result->outcome = OLTV_REGIST_CANCELED;
			break;
		case CHIAKI_REGIST_EVENT_TYPE_FINISHED_FAILED:
		default:
			attempt->result->outcome = OLTV_REGIST_REJECTED;
			break;
	}
	attempt->done = true;
	chiaki_cond_signal(&attempt->finished);
	chiaki_mutex_unlock(&attempt->mutex);
}

void oltv_register(ChiakiLog *log, const char *address, ChiakiTarget target,
	const uint8_t account_id[CHIAKI_PSN_ACCOUNT_ID_SIZE], uint32_t pin, int timeout_ms, OltvRegistResult *result)
{
	memset(result, 0, sizeof(*result));
	result->outcome = OLTV_REGIST_START_FAILED;

	Attempt attempt = { 0 };
	attempt.result = result;
	attempt.forward = log;
	// ERROR always: that is the level the reason comes at.
	chiaki_log_init(&attempt.sniffer, (log ? log->level_mask : 0) | CHIAKI_LOG_ERROR, sniff, &attempt);
	chiaki_mutex_init(&attempt.mutex, false);
	chiaki_cond_init(&attempt.finished);

	ChiakiRegistInfo info = { 0 };
	info.target = target;
	info.host = address;
	info.broadcast = false;
	info.psn_online_id = NULL; // the account ID is used (PS4 >= 7.0, PS5)
	memcpy(info.psn_account_id, account_id, CHIAKI_PSN_ACCOUNT_ID_SIZE);
	info.pin = pin;

	ChiakiRegist regist;
	result->error = chiaki_regist_start(&regist, &attempt.sniffer, &info, finished, &attempt);
	oltv_wipe(&info, sizeof(info));
	if(result->error == CHIAKI_ERR_SUCCESS)
	{
		chiaki_mutex_lock(&attempt.mutex);
		chiaki_cond_timedwait_pred(&attempt.finished, &attempt.mutex,
			(uint64_t)(timeout_ms > 0 ? timeout_ms : 30000), attempt_done, &attempt);
		const bool timed_out = !attempt.done;
		chiaki_mutex_unlock(&attempt.mutex);
		if(timed_out)
			chiaki_regist_stop(&regist);
		// Joins chiaki's thread: after this, nothing writes to result.
		chiaki_regist_fini(&regist);
		if(timed_out && result->outcome != OLTV_REGIST_OK)
			result->outcome = OLTV_REGIST_TIMEOUT;
	}
	oltv_wipe(&regist, sizeof(regist));
	chiaki_cond_fini(&attempt.finished);
	chiaki_mutex_fini(&attempt.mutex);
}

ChiakiErrorCode oltv_wakeup(ChiakiLog *log, const char *address,
	const char regist_key[CHIAKI_SESSION_AUTH_SIZE], bool ps5)
{
	char text[CHIAKI_SESSION_AUTH_SIZE + 1];
	memcpy(text, regist_key, CHIAKI_SESSION_AUTH_SIZE);
	text[CHIAKI_SESSION_AUTH_SIZE] = '\0';
	char *end = NULL;
	const uint64_t credential = strtoull(text, &end, 16);
	const bool hex = end != text && *end == '\0';
	oltv_wipe(text, sizeof(text));
	if(!hex || credential == 0)
		return CHIAKI_ERR_INVALID_DATA;
	return chiaki_discovery_wakeup(log, NULL, address, credential, ps5);
}
