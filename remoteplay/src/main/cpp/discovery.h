// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Console discovery on chiaki-lib, ported from OrbisLink's
// src/orbislink/stream/discovery.cpp. No JNI here, so the host test can run it.
#ifndef OLTV_DISCOVERY_H
#define OLTV_DISCOVERY_H

#include <chiaki/discovery.h>
#include <chiaki/log.h>
#include <chiaki/thread.h>

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// More consoles than this on one network is not a home network.
#define OLTV_DISCOVERY_MAX_HOSTS 32

typedef struct
{
	ChiakiDiscoveryHostState state;
	bool ps5;
	// Heap copies (chiaki's strings die with its callback); NULL when absent.
	char *id;
	char *name;
	char *address;
	char *system_version;
	char *running_app_name;
	char *running_app_titleid;
} OltvConsole;

typedef struct
{
	ChiakiMutex mutex;
	ChiakiCond answered;
	OltvConsole hosts[OLTV_DISCOVERY_MAX_HOSTS];
	size_t count;
} OltvDiscoveryResult;

void oltv_discovery_result_init(OltvDiscoveryResult *result);
void oltv_discovery_result_fini(OltvDiscoveryResult *result);

// Asks one address (IPv4, IPv6 or a name) on the PS4 and PS5 ports, a few times
// in timeout_ms, until the first answer. ps4_port != 0 replaces 987 and skips
// the PS5 port: only for tests (a fake console on an unprivileged port).
// CHIAKI_ERR_SUCCESS with result->count == 0 means nobody answered;
// CHIAKI_ERR_PARSE_ADDR, the address does not resolve; anything else, no socket.
ChiakiErrorCode oltv_discovery_probe(ChiakiLog *log, const char *address, int timeout_ms, uint16_t ps4_port,
	OltvDiscoveryResult *result);

// Sweeps IPv4 targets for timeout_ms: three rounds, broadcasts in each, hosts
// in the first and last (UDP is lossy, a console just woken is slow).
ChiakiErrorCode oltv_discovery_scan(ChiakiLog *log, const char *const *broadcasts, size_t broadcast_count,
	const char *const *hosts, size_t host_count, int timeout_ms, OltvDiscoveryResult *result);

#endif
