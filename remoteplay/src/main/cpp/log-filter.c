// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Port of OrbisLink (beta) isHexdumpLine (src/orbislink/stream/chiaki_log_bridge.cpp)
// and redactSensitive (src/orbislink/common/log.cpp).

#include "log-filter.h"

#include <pthread.h>
#include <regex.h>
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>

#define HEXDUMP_WIDTH 16
// chiaki_log_hexdump_raw: one line of hex only. 32 digits = a 16-byte key.
#define RAW_HEX_MIN 32

static bool is_hex_digit(char c)
{
	return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
}

// A line of chiaki_log_hexdump (lib/src/log.c): its header, or a row made with
// "%6zx %s%s": a 6-wide offset, 16 "hh " cells (blank past the end) and 16
// characters of text. Registration replies and session requests are dumped
// this way with the RP-RegistKey and RP-Key inside (regist.c:808-809), cut into
// rows no pattern can recognise, so no row is logged at all.
static bool is_hexdump_line(const char *message)
{
	static const char header[] = "offset 0  1  2  3  4  5  6  7  8  9  a  b  c  d  e  f";
	if(strncmp(message, header, sizeof(header) - 1) == 0)
		return true;
	if(strlen(message) != 6 + 1 + HEXDUMP_WIDTH * 3 + HEXDUMP_WIDTH || message[6] != ' '
		|| !is_hex_digit(message[5]))
		return false;
	for(size_t i = 0; i < 5; i++)
	{
		if(message[i] != ' ' && !is_hex_digit(message[i]))
			return false;
	}
	for(size_t i = 0; i < HEXDUMP_WIDTH; i++)
	{
		const char *cell = message + 7 + i * 3;
		const bool byte = is_hex_digit(cell[0]) && is_hex_digit(cell[1]);
		const bool blank = cell[0] == ' ' && cell[1] == ' ';
		if((!byte && !blank) || cell[2] != ' ')
			return false;
	}
	return true;
}

static bool is_raw_hex_line(const char *message)
{
	size_t n = 0;
	for(; message[n]; n++)
	{
		if(!is_hex_digit(message[n]))
			return false;
	}
	return n >= RAW_HEX_MIN;
}

// OrbisLink's pattern, POSIX ERE, with "-" also allowed between the words so
// HTTP-style names (RP-RegistKey, RP-Key) match too.
#define SEP "[_-]?"
static const char secret_pattern[] =
	"\"?(account" SEP "id|psn" SEP "account" SEP "id|rp" SEP "key|rp" SEP "regist" SEP "key|regist" SEP "key"
	"|remote" SEP "play" SEP "pin|login" SEP "pin|morning|apssid|ap" SEP "bssid|ap" SEP "key|ap" SEP "name"
	"|user" SEP "credential|password|token)(\"?[[:space:]]*[:=][[:space:]]*\"?)([^\",}[:space:]]+)";
static const char mask[] = "[REDACTED]";

static regex_t secret_regex;
static bool secret_regex_ok;
static pthread_once_t secret_once = PTHREAD_ONCE_INIT;

static void compile_secret_regex(void)
{
	secret_regex_ok = regcomp(&secret_regex, secret_pattern, REG_EXTENDED | REG_ICASE) == 0;
}

// Each value after a secret's name becomes [REDACTED]. NULL if out of memory
// or the pattern did not compile: then the line is dropped, never sent raw.
static char *redact(const char *message)
{
	pthread_once(&secret_once, compile_secret_regex);
	if(!secret_regex_ok)
		return NULL;
	// Each match turns at least 1 character into sizeof(mask) - 1.
	const size_t length = strlen(message);
	char *out = malloc(length * sizeof(mask) + 1);
	if(!out)
		return NULL;
	char *end = out;
	const char *rest = message;
	regmatch_t match[4];
	while(*rest && regexec(&secret_regex, rest, 4, match, rest == message ? 0 : REG_NOTBOL) == 0)
	{
		memcpy(end, rest, (size_t)match[3].rm_so);
		end += match[3].rm_so;
		memcpy(end, mask, sizeof(mask) - 1);
		end += sizeof(mask) - 1;
		rest += match[3].rm_eo;
	}
	strcpy(end, rest);
	return out;
}

char *oltv_log_filter(uint32_t level, uint32_t allowed_levels, const char *message)
{
	if(!message || !(level & allowed_levels) || is_hexdump_line(message) || is_raw_hex_line(message))
		return NULL;
	return redact(message);
}
