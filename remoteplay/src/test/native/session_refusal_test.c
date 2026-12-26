// SPDX-License-Identifier: AGPL-3.0-or-later
//
// What chiaki's real session tells the app when a fake console on 127.0.0.1 (TCP 9295) does not start one: its quit
// reason, which is the same for a silence and for most refusals, and the console's own code beside it, as session-jni.c
// passes them on (EVENT_QUIT).

#include "../../main/cpp/registration.h"
#include "check.h"
#include "loopback.h"

#include <chiaki/session.h>

#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#define SESSION_PORT 9295
#define ACCEPTS "HTTP/1.1 200 OK\r\nRP-Nonce: AAECAwQFBgcICQoLDA0ODw==\r\nContent-Length: 0\r\n\r\n"
#define REFUSES(code) "HTTP/1.1 403 Forbidden\r\nRP-Application-Reason: " code "\r\nContent-Length: 0\r\n\r\n"

typedef struct
{
	const char *reply; // to the session request; NULL: closed without a word
	int listener;
} FakeConsole;

static void *console_loop(void *user)
{
	FakeConsole *console = user;
	const int client = accept(console->listener, NULL, NULL);
	close(console->listener); // whatever comes next is refused
	if(client < 0)
		return NULL;
	char request[1024];
	const ssize_t got = recv(client, request, sizeof(request), 0);
	if(got > 0 && console->reply)
		send(client, console->reply, strlen(console->reply), 0);
	close(client);
	return NULL;
}

typedef struct
{
	pthread_mutex_t mutex;
	pthread_cond_t cond;
	bool over;
	ChiakiQuitReason quit;
	uint32_t code;
	OltvRefusalLog log;
} Ending;

static void on_event(ChiakiEvent *event, void *user)
{
	Ending *ending = user;
	if(event->type != CHIAKI_EVENT_QUIT)
		return;
	pthread_mutex_lock(&ending->mutex);
	ending->quit = event->quit.reason;
	ending->code = ending->log.reason;
	ending->over = true;
	pthread_cond_signal(&ending->cond);
	pthread_mutex_unlock(&ending->mutex);
}

static void ends(const char *name, bool answers, const char *reply, ChiakiQuitReason quit, uint32_t code)
{
	const int before = failures;
	FakeConsole console = { reply, bound_socket(SOCK_STREAM, SESSION_PORT) };
	CHECK(console.listener >= 0);
	listen(console.listener, 1); // connected all the same when nobody accepts: silence
	pthread_t thread;
	if(answers)
		pthread_create(&thread, NULL, console_loop, &console);

	Ending ending = { .mutex = PTHREAD_MUTEX_INITIALIZER, .cond = PTHREAD_COND_INITIALIZER };
	oltv_refusal_log_init(&ending.log, NULL);
	ChiakiConnectInfo info;
	memset(&info, 0, sizeof(info));
	info.ps5 = true;
	info.host = "127.0.0.1";
	chiaki_connect_video_profile_preset(&info.video_profile, CHIAKI_VIDEO_RESOLUTION_PRESET_720p, CHIAKI_VIDEO_FPS_PRESET_60);
	memcpy(info.regist_key, "0a1b2c3d", 8);
	ChiakiSession *session = calloc(1, sizeof(*session));
	CHECK(chiaki_session_init(session, &info, &ending.log.log) == CHIAKI_ERR_SUCCESS);
	chiaki_session_set_event_cb(session, on_event, &ending);
	CHECK(chiaki_session_start(session) == CHIAKI_ERR_SUCCESS);
	pthread_mutex_lock(&ending.mutex);
	while(!ending.over)
		pthread_cond_wait(&ending.cond, &ending.mutex);
	pthread_mutex_unlock(&ending.mutex);
	chiaki_session_stop(session);
	chiaki_session_join(session);
	chiaki_session_fini(session);
	free(session);
	if(answers)
		pthread_join(thread, NULL);
	else
		close(console.listener);

	CHECK(ending.quit == quit);
	CHECK(ending.code == code);
	if(failures != before)
		fprintf(stderr, "  %s: quit reason %d, code %#x\n", name, (int)ending.quit, (unsigned int)ending.code);
}

int main(void)
{
	ends("Remote Play off", true, REFUSES("80108b12"), CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN, 0x80108b12);
	ends("TV not known", true, REFUSES("80108b26"), CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN, 0x80108b26);
	ends("in use", true, REFUSES("80108b10"), CHIAKI_QUIT_REASON_SESSION_REQUEST_RP_IN_USE, 0x80108b10);
	ends("refused without a code", true, "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n",
		CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN, CHIAKI_RP_APPLICATION_REASON_UNKNOWN);
	ends("closed without a word", true, NULL, CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN, 0);
	ends("silent", false, NULL, CHIAKI_QUIT_REASON_SESSION_REQUEST_UNKNOWN, 0);
	ends("control port closed", true, ACCEPTS, CHIAKI_QUIT_REASON_CTRL_CONNECT_FAILED, 0);
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("session_refusal_test: all checks passed\n");
	return failures ? 1 : 0;
}
