// SPDX-License-Identifier: AGPL-3.0-or-later

#include "discovery.h"

#include <arpa/inet.h>
#include <netdb.h>
#include <netinet/in.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>

#define PROBE_TRIES 4 // UDP is lossy: every 500 ms of the usual 2 s, as chiaki's own apps ask

static char *copy(const char *text)
{
	return text ? strdup(text) : NULL;
}

static void console_fini(OltvConsole *console)
{
	free(console->id);
	free(console->name);
	free(console->address);
	free(console->system_version);
	free(console->running_app_name);
	free(console->running_app_titleid);
	memset(console, 0, sizeof(*console));
}

void oltv_discovery_result_init(OltvDiscoveryResult *result)
{
	memset(result, 0, sizeof(*result));
	chiaki_mutex_init(&result->mutex, false);
	chiaki_cond_init(&result->answered);
}

void oltv_discovery_result_fini(OltvDiscoveryResult *result)
{
	for(size_t i = 0; i < result->count; i++)
		console_fini(&result->hosts[i]);
	result->count = 0;
	chiaki_cond_fini(&result->answered);
	chiaki_mutex_fini(&result->mutex);
}

// Runs on chiaki's discovery thread.
static void collect(ChiakiDiscoveryHost *host, void *user)
{
	OltvDiscoveryResult *result = user;
	chiaki_mutex_lock(&result->mutex);
	OltvConsole *slot = NULL;
	// The same console answers more than one request: keep its latest answer.
	for(size_t i = 0; i < result->count && host->host_id; i++)
	{
		if(result->hosts[i].id && strcmp(result->hosts[i].id, host->host_id) == 0)
		{
			slot = &result->hosts[i];
			console_fini(slot);
			break;
		}
	}
	if(!slot && result->count < OLTV_DISCOVERY_MAX_HOSTS)
		slot = &result->hosts[result->count++];
	if(slot)
	{
		slot->state = host->state;
		slot->ps5 = chiaki_discovery_host_is_ps5(host);
		slot->id = copy(host->host_id);
		slot->name = copy(host->host_name);
		slot->address = copy(host->host_addr);
		slot->system_version = copy(host->system_version);
		slot->running_app_name = copy(host->running_app_name);
		slot->running_app_titleid = copy(host->running_app_titleid);
	}
	chiaki_cond_signal(&result->answered);
	chiaki_mutex_unlock(&result->mutex);
}

static bool has_answer(void *user)
{
	return ((OltvDiscoveryResult *)user)->count > 0;
}

static void set_port(struct sockaddr_storage *addr, uint16_t port)
{
	if(addr->ss_family == AF_INET)
		((struct sockaddr_in *)addr)->sin_port = htons(port);
	else
		((struct sockaddr_in6 *)addr)->sin6_port = htons(port);
}

static void send_srch(ChiakiDiscovery *discovery, struct sockaddr_storage *addr, socklen_t len, uint16_t port,
	const char *version)
{
	ChiakiDiscoveryPacket packet = { 0 };
	packet.cmd = CHIAKI_DISCOVERY_CMD_SRCH;
	packet.protocol_version = (char *)version;
	set_port(addr, port);
	chiaki_discovery_send(discovery, &packet, (struct sockaddr *)addr, len);
}

ChiakiErrorCode oltv_discovery_probe(ChiakiLog *log, const char *address, int timeout_ms, uint16_t ps4_port,
	OltvDiscoveryResult *result)
{
	struct addrinfo hints = { 0 };
	hints.ai_socktype = SOCK_DGRAM;
	hints.ai_family = strchr(address, ':') ? AF_INET6 : AF_INET;
	struct addrinfo *found = NULL;
	// Bounded by the system resolver's own timeout; an IP literal returns at once.
	if(getaddrinfo(address, NULL, &hints, &found) != 0 || !found)
		return CHIAKI_ERR_PARSE_ADDR;
	struct sockaddr_storage addr = { 0 };
	const socklen_t addr_len = (socklen_t)found->ai_addrlen;
	memcpy(&addr, found->ai_addr, found->ai_addrlen);
	freeaddrinfo(found);

	ChiakiDiscovery discovery;
	ChiakiErrorCode err = chiaki_discovery_init(&discovery, log, addr.ss_family);
	if(err != CHIAKI_ERR_SUCCESS)
		return err;
	ChiakiDiscoveryThread thread;
	err = chiaki_discovery_thread_start(&thread, &discovery, collect, result);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		chiaki_discovery_fini(&discovery);
		return err;
	}

	// Not chiaki_thread_timedjoin: on Android it leaves a helper thread joining
	// after a timeout, and the stop below would then join the same thread twice.
	chiaki_mutex_lock(&result->mutex);
	for(int i = 0; i < PROBE_TRIES && !has_answer(result); i++)
	{
		send_srch(&discovery, &addr, addr_len, ps4_port ? ps4_port : CHIAKI_DISCOVERY_PORT_PS4,
			CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS4);
		if(!ps4_port)
			send_srch(&discovery, &addr, addr_len, CHIAKI_DISCOVERY_PORT_PS5, CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS5);
		chiaki_cond_timedwait_pred(&result->answered, &result->mutex,
			(uint64_t)(timeout_ms > 0 ? timeout_ms : 2000) / PROBE_TRIES, has_answer, result);
	}
	chiaki_mutex_unlock(&result->mutex);
	chiaki_discovery_thread_stop(&thread);
	chiaki_discovery_fini(&discovery);
	return CHIAKI_ERR_SUCCESS;
}

static void sleep_ms(long ms)
{
	struct timespec span = { ms / 1000, (ms % 1000) * 1000000L };
	while(nanosleep(&span, &span) != 0)
		;
}

static void ask(ChiakiDiscovery *discovery, const char *address)
{
	struct sockaddr_storage addr = { 0 };
	struct sockaddr_in *in = (struct sockaddr_in *)&addr;
	in->sin_family = AF_INET;
	if(inet_pton(AF_INET, address, &in->sin_addr) != 1)
		return;
	send_srch(discovery, &addr, sizeof(*in), CHIAKI_DISCOVERY_PORT_PS4, CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS4);
	send_srch(discovery, &addr, sizeof(*in), CHIAKI_DISCOVERY_PORT_PS5, CHIAKI_DISCOVERY_PROTOCOL_VERSION_PS5);
}

static void round_trip(ChiakiDiscovery *discovery, const char *const *broadcasts, size_t broadcast_count,
	const char *const *hosts, size_t host_count)
{
	for(size_t i = 0; i < broadcast_count; i++)
		ask(discovery, broadcasts[i]);
	for(size_t i = 0; i < host_count; i++)
	{
		ask(discovery, hosts[i]);
		// A breath now and then: a burst of hundreds can overflow a Wi-Fi queue.
		if(i % 32 == 31)
			sleep_ms(2);
	}
}

ChiakiErrorCode oltv_discovery_scan(ChiakiLog *log, const char *const *broadcasts, size_t broadcast_count,
	const char *const *hosts, size_t host_count, int timeout_ms, OltvDiscoveryResult *result)
{
	ChiakiDiscovery discovery;
	ChiakiErrorCode err = chiaki_discovery_init(&discovery, log, AF_INET);
	if(err != CHIAKI_ERR_SUCCESS)
		return err;
	ChiakiDiscoveryThread thread;
	err = chiaki_discovery_thread_start(&thread, &discovery, collect, result);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		chiaki_discovery_fini(&discovery);
		return err;
	}

	const long third = (timeout_ms > 0 ? timeout_ms : 3000) / 3;
	round_trip(&discovery, broadcasts, broadcast_count, hosts, host_count);
	sleep_ms(third);
	round_trip(&discovery, broadcasts, broadcast_count, NULL, 0);
	sleep_ms(third);
	round_trip(&discovery, broadcasts, broadcast_count, hosts, host_count);
	sleep_ms(third);

	chiaki_discovery_thread_stop(&thread);
	chiaki_discovery_fini(&discovery);
	return CHIAKI_ERR_SUCCESS;
}
