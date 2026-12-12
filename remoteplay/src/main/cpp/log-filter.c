// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Port of OrbisLink (beta) isHexdumpLine (src/orbislink/stream/chiaki_log_bridge.cpp)
// and redactSensitive (src/orbislink/common/log.cpp). This is the single sink every
// app log passes through (chiaki-log.c forward() calls it for the native callback,
// and no Kotlin code logs), so the masking below is the app's one redaction point.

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

// OrbisLink's pattern, POSIX ERE, with " " and "-" also allowed between the
// words so "Account ID: ..." and HTTP-style names (RP-RegistKey, RP-Key) match
// too. Group 3 is the value.
#define SEP "[ _-]?"
static const char secret_pattern[] =
	"\"?(account" SEP "id|psn" SEP "account" SEP "id|user" SEP "id|rp" SEP "key|rp" SEP "regist" SEP "key|regist" SEP "key"
	"|remote" SEP "play" SEP "pin|login" SEP "pin|morning|apssid|ap" SEP "bssid|ap" SEP "key|ap" SEP "name"
	"|user" SEP "credential|password|token)(\"?[[:space:]]*[:=][[:space:]]*\"?)([^\",}[:space:]]+)";

// Addresses and host IDs are masked wherever they appear, not only after a key
// word: chiaki logs them in free text (e.g. "connecting to <ip>", "host <mac>").
// An Account ID in bare text is left to the key-word pattern above (item 5 scope).
static const char ipv4_pattern[] = "([0-9]{1,3}\\.){3}[0-9]{1,3}";
// MAC-style host ID and non-compressed IPv6: >=4 hex groups joined by ':' or '-'
// (so a "hh:mm:ss" time, only 3 groups, is left alone), OR any token with "::".
static const char ipv6_mac_pattern[] =
	"[0-9a-fA-F]{1,4}([-:][0-9a-fA-F]{1,4}){3,}"
	"|([0-9a-fA-F]{1,4}(:[0-9a-fA-F]{1,4})*)?::([0-9a-fA-F]{1,4}(:[0-9a-fA-F]{1,4})*)?";
// A 12-hex-digit host ID (the MAC without separators, as Console.id). Explicit
// non-hex (or string-end) context on both sides keeps it off the 16-/32-hex forms
// and off longer hex runs; \b is a glibc-only extension and is a literal 'b' on
// Android's bionic regex, so it must not be used here. Group 2 is the host ID.
// shortcut: also masks a bare 12-digit decimal; tighten if logs ever carry one that matters.
static const char hostid_pattern[] = "(^|[^0-9a-fA-F])([0-9a-fA-F]{12})([^0-9a-fA-F]|$)";
static const char mask[] = "[REDACTED]";

static regex_t secret_regex, ipv4_regex, ipv6_mac_regex, hostid_regex;
static bool regexes_ok;
static pthread_once_t regexes_once = PTHREAD_ONCE_INIT;

static void compile_regexes(void)
{
	regexes_ok =
		regcomp(&secret_regex, secret_pattern, REG_EXTENDED | REG_ICASE) == 0
		&& regcomp(&ipv4_regex, ipv4_pattern, REG_EXTENDED) == 0
		&& regcomp(&ipv6_mac_regex, ipv6_mac_pattern, REG_EXTENDED) == 0
		&& regcomp(&hostid_regex, hostid_pattern, REG_EXTENDED) == 0;
}

// Replace, in `message`, every match of `re` with `mask`. With value_group >= 0 only
// that subexpression of each match is replaced (the key before it is kept); otherwise
// the whole match is. Returns a malloc'd string the caller frees, or NULL out of memory.
static char *mask_with(const char *message, const regex_t *re, int value_group)
{
	const size_t length = strlen(message);
	// Each match turns at least 1 character into sizeof(mask) - 1.
	char *out = malloc(length * sizeof(mask) + 1);
	if(!out)
		return NULL;
	char *end = out;
	const char *rest = message;
	regmatch_t match[8];
	while(*rest && regexec(re, rest, 8, match, rest == message ? 0 : REG_NOTBOL) == 0)
	{
		// A zero-width match cannot advance the scan: copy one char and carry on (our patterns never do this).
		if(match[0].rm_so == match[0].rm_eo)
		{
			*end++ = *rest++;
			continue;
		}
		const regmatch_t span = value_group >= 0 ? match[value_group] : match[0];
		memcpy(end, rest, (size_t)span.rm_so);
		end += span.rm_so;
		memcpy(end, mask, sizeof(mask) - 1);
		end += sizeof(mask) - 1;
		rest += span.rm_eo;
	}
	strcpy(end, rest);
	return out;
}

// Masks secrets (value after a key word), then addresses and host IDs anywhere.
// NULL if out of memory or a pattern did not compile: then the line is dropped, never sent raw.
static char *redact(const char *message)
{
	pthread_once(&regexes_once, compile_regexes);
	if(!regexes_ok)
		return NULL;
	char *a = mask_with(message, &secret_regex, 3);
	if(!a)
		return NULL;
	char *b = mask_with(a, &ipv4_regex, -1);
	free(a);
	if(!b)
		return NULL;
	char *c = mask_with(b, &ipv6_mac_regex, -1);
	free(b);
	if(!c)
		return NULL;
	char *d = mask_with(c, &hostid_regex, 2);
	free(c);
	return d;
}

char *oltv_log_filter(uint32_t level, uint32_t allowed_levels, const char *message)
{
	if(!message || !(level & allowed_levels) || is_hexdump_line(message) || is_raw_hex_line(message))
		return NULL;
	return redact(message);
}
