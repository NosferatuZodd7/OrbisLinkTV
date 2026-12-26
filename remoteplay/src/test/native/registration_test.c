// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Registration and wake-up against a fake console on 127.0.0.1. chiaki's
// registration ports are fixed (UDP and TCP 9295, unprivileged), so the fake
// listens there; wake-up goes to the PS5 port 9302. A successful registration
// would need the console side of chiaki's crypto, so only refusal, silence and
// the wake-up packet are checked. OrbisLink has no registration mock to port.

#include "../../main/cpp/log-filter.h"
#include "../../main/cpp/registration.h"
#include "check.h"
#include "loopback.h"

#include <chiaki/discovery.h>

#include <arpa/inet.h>
#include <netinet/in.h>
#include <poll.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

#define REGIST_PORT 9295

typedef struct
{
	int udp;
	int tcp;
	bool answer_search;
	const char *reply; // HTTP answer to the registration request
	char search[16];
	size_t request_size;
} FakeConsole;

static void *console_loop(void *user)
{
	FakeConsole *console = user;
	struct pollfd udp = { console->udp, POLLIN, 0 };
	if(poll(&udp, 1, 3000) <= 0)
		return NULL;
	struct sockaddr_in from;
	socklen_t from_len = sizeof(from);
	const ssize_t n = recvfrom(console->udp, console->search, sizeof(console->search) - 1, 0, (struct sockaddr *)&from, &from_len);
	if(n <= 0 || !console->answer_search)
		return NULL;
	console->search[n] = '\0';
	sendto(console->udp, "RES3", 4, 0, (struct sockaddr *)&from, from_len);

	struct pollfd tcp = { console->tcp, POLLIN, 0 };
	if(poll(&tcp, 1, 3000) <= 0)
		return NULL;
	const int client = accept(console->tcp, NULL, NULL);
	if(client < 0)
		return NULL;
	// Read the request until chiaki stops sending (header and encrypted payload).
	char buffer[4096];
	struct pollfd in = { client, POLLIN, 0 };
	while(poll(&in, 1, 300) > 0)
	{
		const ssize_t got = recv(client, buffer, sizeof(buffer), 0);
		if(got <= 0)
			break;
		console->request_size += (size_t)got;
	}
	send(client, console->reply, strlen(console->reply), 0);
	close(client);
	return NULL;
}

// Everything chiaki logs, through the app's filter, collected to check it.
static char logged[16384];
static void collect_log(ChiakiLogLevel level, const char *message, void *user)
{
	(void)user;
	char *out = oltv_log_filter(level, CHIAKI_LOG_ALL, message);
	if(out && strlen(logged) + strlen(out) + 2 < sizeof(logged))
	{
		strcat(logged, out);
		strcat(logged, "\n");
	}
	free(out);
}

static const uint8_t account_id[CHIAKI_PSN_ACCOUNT_ID_SIZE] = { 0x15, 0x81, 0xE9, 0x7D, 0xF4, 0x10, 0x22, 0x11 };

static void run(FakeConsole *console, int timeout_ms, OltvRegistResult *result, ChiakiLog *log)
{
	pthread_t thread;
	pthread_create(&thread, NULL, console_loop, console);
	oltv_register(log, "127.0.0.1", CHIAKI_TARGET_PS5_1, account_id, 12345678, timeout_ms, result);
	pthread_join(thread, NULL);
}

static void a_refusal_carries_the_console_reason(ChiakiLog *log)
{
	FakeConsole console = { 0 };
	console.udp = bound_socket(SOCK_DGRAM, REGIST_PORT);
	console.tcp = bound_socket(SOCK_STREAM, REGIST_PORT);
	CHECK(console.udp >= 0 && console.tcp >= 0);
	listen(console.tcp, 1);
	console.answer_search = true;
	console.reply = "HTTP/1.1 403 Forbidden\r\nRP-Application-Reason: 80108b09\r\nContent-Length: 0\r\n\r\n";

	logged[0] = '\0';
	OltvRegistResult result;
	run(&console, 15000, &result, log);
	close(console.udp);
	close(console.tcp);

	CHECK(strcmp(console.search, "SRC3") == 0); // PS5 search
	CHECK(console.request_size > 0x1e0);         // the request reached the console
	CHECK(result.outcome == OLTV_REGIST_REJECTED);
	CHECK(result.reason == 0x80108b09);
	// The reason still reaches the app's log; the request dump does not.
	CHECK(strstr(logged, "Reported Application Reason: 0x80108b09") != NULL);
	CHECK(strstr(logged, "offset 0  1  2") == NULL);
}

static void a_silent_console_times_out_on_time(ChiakiLog *log)
{
	FakeConsole console = { 0 };
	console.udp = bound_socket(SOCK_DGRAM, REGIST_PORT); // receives the search, never answers
	console.tcp = -1;
	CHECK(console.udp >= 0);
	struct timespec start, end;
	clock_gettime(CLOCK_MONOTONIC, &start);
	OltvRegistResult result;
	run(&console, 500, &result, log);
	clock_gettime(CLOCK_MONOTONIC, &end);
	close(console.udp);
	const long elapsed_ms = (end.tv_sec - start.tv_sec) * 1000 + (end.tv_nsec - start.tv_nsec) / 1000000;
	CHECK(result.outcome == OLTV_REGIST_TIMEOUT);
	CHECK(elapsed_ms < 2000); // stopped, not waiting out chiaki's own 3 s
}

// chiaki's own search gives up long before the app's limit: a console that says nothing is not one that says no.
static void a_silence_is_not_a_refusal(ChiakiLog *log)
{
	FakeConsole console = { 0 };
	console.udp = bound_socket(SOCK_DGRAM, REGIST_PORT);
	console.tcp = -1;
	CHECK(console.udp >= 0);
	OltvRegistResult result;
	run(&console, 20000, &result, log);
	close(console.udp);
	CHECK(result.outcome == OLTV_REGIST_TIMEOUT);

	console.udp = bound_socket(SOCK_DGRAM, REGIST_PORT);
	console.tcp = bound_socket(SOCK_STREAM, REGIST_PORT);
	CHECK(console.udp >= 0 && console.tcp >= 0);
	listen(console.tcp, 1);
	console.answer_search = true;
	console.reply = "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n"; // it says no, and not why
	run(&console, 20000, &result, log);
	close(console.udp);
	close(console.tcp);
	CHECK(result.outcome == OLTV_REGIST_REJECTED);
}

static void wakeup_sends_the_key_read_as_hex(ChiakiLog *log)
{
	const int udp = bound_socket(SOCK_DGRAM, CHIAKI_DISCOVERY_PORT_PS5);
	CHECK(udp >= 0);
	char key[CHIAKI_SESSION_AUTH_SIZE] = "0a1b2c3d"; // as chiaki stores it: text, \0-padded
	CHECK(oltv_wakeup(log, "127.0.0.1", key, true) == CHIAKI_ERR_SUCCESS);
	char packet[512] = { 0 };
	struct pollfd in = { udp, POLLIN, 0 };
	if(poll(&in, 1, 2000) > 0)
		recv(udp, packet, sizeof(packet) - 1, 0);
	close(udp);
	CHECK(strncmp(packet, "WAKEUP * HTTP/1.1", 17) == 0);
	CHECK(strstr(packet, "user-credential:169552957\n") != NULL); // 0x0a1b2c3d
	CHECK(strstr(packet, "device-discovery-protocol-version:00030010") != NULL);

	char bad[CHIAKI_SESSION_AUTH_SIZE] = "not hex";
	CHECK(oltv_wakeup(log, "127.0.0.1", bad, true) == CHIAKI_ERR_INVALID_DATA);
	char empty[CHIAKI_SESSION_AUTH_SIZE] = { 0 };
	CHECK(oltv_wakeup(log, "127.0.0.1", empty, true) == CHIAKI_ERR_INVALID_DATA);
}

static void target_follows_discovery(void)
{
	CHECK(oltv_target_for(true, "09000000") == CHIAKI_TARGET_PS5_1);
	CHECK(oltv_target_for(false, "09000000") == CHIAKI_TARGET_PS4_10);
	CHECK(oltv_target_for(false, "07500000") == CHIAKI_TARGET_PS4_9);
}

int main(void)
{
	ChiakiLog log;
	chiaki_log_init(&log, CHIAKI_LOG_ALL, collect_log, NULL);
	target_follows_discovery();
	a_refusal_carries_the_console_reason(&log);
	a_silent_console_times_out_on_time(&log);
	a_silence_is_not_a_refusal(&log);
	wakeup_sends_the_key_read_as_hex(&log);
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("registration_test: all checks passed\n");
	return failures ? 1 : 0;
}
