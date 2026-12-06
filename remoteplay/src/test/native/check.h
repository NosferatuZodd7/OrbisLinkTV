// SPDX-License-Identifier: AGPL-3.0-or-later
#ifndef OLTV_CHECK_H
#define OLTV_CHECK_H

#include <stdio.h>

static int failures;

#define CHECK(cond) \
	do { \
		if(!(cond)) { \
			fprintf(stderr, "%s:%d: CHECK failed: %s\n", __FILE__, __LINE__, #cond); \
			failures++; \
		} \
	} while(0)

#endif
