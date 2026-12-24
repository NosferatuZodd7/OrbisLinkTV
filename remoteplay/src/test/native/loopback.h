// SPDX-License-Identifier: AGPL-3.0-or-later
#ifndef OLTV_LOOPBACK_H
#define OLTV_LOOPBACK_H

#include <netinet/in.h>
#include <stdint.h>
#include <stdio.h>
#include <sys/socket.h>
#include <unistd.h>

// Where a fake console listens: chiaki's ports are fixed, and every address is 127.0.0.1.
static int bound_socket(int type, uint16_t port)
{
	const int sock = socket(AF_INET, type, 0);
	const int on = 1;
	setsockopt(sock, SOL_SOCKET, SO_REUSEADDR, &on, sizeof(on));
	struct sockaddr_in addr = { 0 };
	addr.sin_family = AF_INET;
	addr.sin_port = htons(port);
	addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
	if(bind(sock, (struct sockaddr *)&addr, sizeof(addr)) != 0)
	{
		perror("bind");
		close(sock);
		return -1;
	}
	return sock;
}

#endif
