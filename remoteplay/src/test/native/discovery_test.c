// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Discovery against a fake console on 127.0.0.1 (an unprivileged port: 987
// needs root), as OrbisLink's tests/test_stream_discovery.cpp does. Needs a
// host build of chiaki-lib. Also feeds chiaki's real hexdump to the log filter.

#include "../../main/cpp/discovery.h"
#include "../../main/cpp/log-filter.h"
#include "check.h"

#include <arpa/inet.h>
#include <netinet/in.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

typedef struct
{
	int socket;
	uint16_t port;
	const char *response;
	int loses; // the first requests, as a network that drops them
	char last_request[1024];
	pthread_t thread;
} FakeConsole;

// Answers one request, then ends (the test closes the socket).
static void *fake_console_loop(void *user)
{
	FakeConsole *console = user;
	char buffer[1024];
	struct sockaddr_in from;
	socklen_t from_len = sizeof(from);
	ssize_t n;
	do
		n = recvfrom(console->socket, buffer, sizeof(buffer) - 1, 0, (struct sockaddr *)&from, &from_len);
	while(n > 0 && console->loses-- > 0);
	if(n <= 0)
		return NULL;
	buffer[n] = '\0';
	strcpy(console->last_request, buffer);
	sendto(console->socket, console->response, strlen(console->response), 0, (struct sockaddr *)&from, from_len);
	return NULL;
}

static void fake_console_open(FakeConsole *console, const char *response)
{
	memset(console, 0, sizeof(*console));
	console->response = response;
	console->socket = socket(AF_INET, SOCK_DGRAM, 0);
	struct sockaddr_in addr = { 0 };
	addr.sin_family = AF_INET;
	addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
	bind(console->socket, (struct sockaddr *)&addr, sizeof(addr));
	socklen_t len = sizeof(addr);
	getsockname(console->socket, (struct sockaddr *)&addr, &len);
	console->port = ntohs(addr.sin_port);
}

static void fake_console_start(FakeConsole *console)
{
	pthread_create(&console->thread, NULL, fake_console_loop, console);
}

static void fake_console_finish(FakeConsole *console)
{
	pthread_join(console->thread, NULL);
	close(console->socket);
}

static const char ready[] = "HTTP/1.1 200 Ok\r\n"
	"host-id:1122334455AA\r\n"
	"host-type:PS5\r\n"
	"host-name:Sala \xF0\x9F\x8E\xAE PS5\r\n" // a 4-byte UTF-8 character, which NewStringUTF would break
	"host-request-port:997\r\n"
	"device-discovery-protocol-version:00030010\r\n"
	"system-version:09000000\r\n"
	"running-app-name:Astro Bot\r\n"
	"running-app-titleid:PPSA01325\r\n";

static const char standby[] = "HTTP/1.1 620 Server Standby\r\n"
	"host-id:1122334455AA\r\n"
	"host-type:PS4\r\n"
	"host-name:Living room PS4\r\n"
	"host-request-port:997\r\n"
	"device-discovery-protocol-version:00020020\r\n"
	"system-version:09000000\r\n";

static void reads_a_ready_console(ChiakiLog *log)
{
	FakeConsole console;
	fake_console_open(&console, ready);
	fake_console_start(&console);
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	CHECK(oltv_discovery_probe(log, "127.0.0.1", 2000, console.port, &result) == CHIAKI_ERR_SUCCESS);
	fake_console_finish(&console);

	CHECK(result.count == 1);
	if(result.count == 1)
	{
		const OltvConsole *c = &result.hosts[0];
		CHECK(c->state == CHIAKI_DISCOVERY_HOST_STATE_READY);
		CHECK(c->ps5);
		CHECK(strcmp(c->id, "1122334455AA") == 0);
		CHECK(strcmp(c->name, "Sala \xF0\x9F\x8E\xAE PS5") == 0);
		CHECK(strcmp(c->address, "127.0.0.1") == 0);
		CHECK(strcmp(c->system_version, "09000000") == 0);
		CHECK(strcmp(c->running_app_name, "Astro Bot") == 0);
		CHECK(strcmp(c->running_app_titleid, "PPSA01325") == 0);
	}
	// What the console received must be a PS4-protocol SRCH (the test port replaces 987).
	CHECK(strstr(console.last_request, "SRCH") != NULL);
	CHECK(strstr(console.last_request, "device-discovery-protocol-version:00020020") != NULL);
	oltv_discovery_result_fini(&result);
}

static void tells_apart_a_console_in_rest_mode(ChiakiLog *log)
{
	FakeConsole console;
	fake_console_open(&console, standby);
	fake_console_start(&console);
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	CHECK(oltv_discovery_probe(log, "127.0.0.1", 2000, console.port, &result) == CHIAKI_ERR_SUCCESS);
	fake_console_finish(&console);
	CHECK(result.count == 1);
	if(result.count == 1)
	{
		CHECK(result.hosts[0].state == CHIAKI_DISCOVERY_HOST_STATE_STANDBY);
		CHECK(!result.hosts[0].ps5);
		CHECK(result.hosts[0].running_app_name == NULL);
	}
	oltv_discovery_result_fini(&result);
}

static void asks_again_after_a_lost_packet(ChiakiLog *log)
{
	FakeConsole console;
	fake_console_open(&console, ready);
	console.loses = 2;
	const struct timeval patience = { 3, 0 }; // past the probe's own: one that asks only once must not hang the test
	setsockopt(console.socket, SOL_SOCKET, SO_RCVTIMEO, &patience, sizeof(patience));
	fake_console_start(&console);
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	struct timespec began, ended;
	clock_gettime(CLOCK_MONOTONIC, &began);
	CHECK(oltv_discovery_probe(log, "127.0.0.1", 2000, console.port, &result) == CHIAKI_ERR_SUCCESS);
	clock_gettime(CLOCK_MONOTONIC, &ended);
	fake_console_finish(&console);
	CHECK(result.count == 1);
	CHECK(ended.tv_sec - began.tv_sec < 3); // within the time it was given
	oltv_discovery_result_fini(&result);
}

static void with_nobody_answering_it_times_out_empty(ChiakiLog *log)
{
	FakeConsole console;
	fake_console_open(&console, ready); // bound, never answers
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	CHECK(oltv_discovery_probe(log, "127.0.0.1", 300, console.port, &result) == CHIAKI_ERR_SUCCESS);
	CHECK(result.count == 0);
	oltv_discovery_result_fini(&result);
	close(console.socket);
}

static void an_unresolvable_address_is_refused(ChiakiLog *log)
{
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	CHECK(oltv_discovery_probe(log, "not an address!", 300, 0, &result) == CHIAKI_ERR_PARSE_ADDR);
	oltv_discovery_result_fini(&result);
}

static void scan_sweeps_the_targets(ChiakiLog *log)
{
	// scan uses the real ports, so only its plumbing is checked: it ends on time and finds nothing here.
	const char *broadcasts[] = { "127.255.255.255" };
	const char *hosts[] = { "127.0.0.2", "bogus" };
	OltvDiscoveryResult result;
	oltv_discovery_result_init(&result);
	CHECK(oltv_discovery_scan(log, broadcasts, 1, hosts, 2, 300, &result) == CHIAKI_ERR_SUCCESS);
	CHECK(result.count == 0);
	oltv_discovery_result_fini(&result);
}

// chiaki's own hexdump of a registration reply, through the filter.
static int leaked;
static void filtered_sink(ChiakiLogLevel level, const char *message, void *user)
{
	(void)user;
	char *out = oltv_log_filter(level, CHIAKI_LOG_ALL, message);
	if(out && strstr(out, "00 11 22 33"))
		leaked++;
	free(out);
}

static void real_hexdump_never_passes(void)
{
	ChiakiLog log;
	chiaki_log_init(&log, CHIAKI_LOG_ALL, filtered_sink, NULL);
	const uint8_t key[] = { 0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88, 0x99, 0xaa, 0xbb, 0xcc, 0xdd, 0xee,
		0xff, 0x00, 0x11, 0x22, 0x33 };
	chiaki_log_hexdump(&log, CHIAKI_LOG_VERBOSE, key, sizeof(key));
	CHECK(leaked == 0);
}

static void quiet(ChiakiLogLevel level, const char *message, void *user)
{
	(void)level;
	(void)message;
	(void)user;
}

int main(void)
{
	ChiakiLog log;
	chiaki_log_init(&log, CHIAKI_LOG_ALL, quiet, NULL);
	reads_a_ready_console(&log);
	tells_apart_a_console_in_rest_mode(&log);
	asks_again_after_a_lost_packet(&log);
	with_nobody_answering_it_times_out_empty(&log);
	an_unresolvable_address_is_refused(&log);
	scan_sweeps_the_targets(&log);
	real_hexdump_never_passes();
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("discovery_test: all checks passed\n");
	return failures ? 1 : 0;
}
