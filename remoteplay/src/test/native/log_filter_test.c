// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The log filter on the host: chiaki's hexdumps of registration and session
// keys never pass, secrets in key=value form are masked, ordinary lines pass.

#include "../../main/cpp/log-filter.h"
#include "check.h"

#include <stdbool.h>
#include <stdlib.h>
#include <string.h>

// ChiakiLogLevel bits (chiaki/log.h), copied so this test needs no chiaki.
enum { ERROR = 1 << 0, WARNING = 1 << 1, INFO = 1 << 2, VERBOSE = 1 << 3, DEBUG = 1 << 4, ALL = (1 << 5) - 1 };
#define RELEASE (INFO | WARNING | ERROR)

static const char hex_char[] = "0123456789abcdef";
static const char mask_text[] = "[REDACTED]";

// Same format as chiaki_log_hexdump (lib/src/log.c): every row it would log.
static int dump_rows(const unsigned char *buf, size_t size, char rows[][128])
{
	int n = 0;
	strcpy(rows[n++], "offset 0  1  2  3  4  5  6  7  8  9  a  b  c  d  e  f  0123456789abcdef");
	for(size_t offset = 0; offset < size; offset += 16)
	{
		char hex[16 * 3 + 1], ascii[17];
		for(size_t i = 0; i < 16; i++)
		{
			const size_t at = offset + i;
			hex[i * 3] = at < size ? hex_char[buf[at] >> 4] : ' ';
			hex[i * 3 + 1] = at < size ? hex_char[buf[at] & 0xf] : ' ';
			hex[i * 3 + 2] = ' ';
			ascii[i] = at >= size ? ' ' : (buf[at] > 0x20 && buf[at] < 0x7f ? (char)buf[at] : '.');
		}
		hex[48] = '\0';
		ascii[16] = '\0';
		snprintf(rows[n++], 128, "%6zx %s%s", offset, hex, ascii);
	}
	return n;
}

static bool passes(unsigned level, const char *line)
{
	char *out = oltv_log_filter(level, ALL, line);
	free(out);
	return out != NULL;
}

// The output for `line`, or "" if dropped; caller frees.
static char *filtered(const char *line)
{
	char *out = oltv_log_filter(INFO, ALL, line);
	return out ? out : calloc(1, 1);
}

static void drops_the_decrypted_registration_reply(void)
{
	// What regist.c:808-809 dumps: the decrypted reply with both keys (made-up values).
	const char payload[] = "AP-Ssid: 0123456789ab\r\nPS5-RegistKey: 1a2b3c4d5e6f7a8b\r\n"
		"PS5-Nickname: Living room\r\nRP-KeyType: 2\r\nRP-Key: 00112233445566778899aabbccddeeff\r\n";
	char rows[32][128];
	const int n = dump_rows((const unsigned char *)payload, sizeof(payload) - 1, rows);
	CHECK(n > 3);
	for(int i = 0; i < n; i++)
	{
		CHECK(!passes(VERBOSE, rows[i]));
		// Not even at a level the build allows: a hexdump at INFO/WARNING exists (ctrl.c:614).
		CHECK(!passes(INFO, rows[i]));
		CHECK(!passes(ERROR, rows[i]));
	}
}

static void drops_a_short_last_row(void)
{
	const unsigned char key[5] = { 0xde, 0xad, 0xbe, 0xef, 0x01 };
	char rows[4][128];
	const int n = dump_rows(key, sizeof(key), rows);
	CHECK(n == 2);
	CHECK(!passes(VERBOSE, rows[1]));
}

static void drops_a_raw_hex_dump(void)
{
	// chiaki_log_hexdump_raw: one line of hex, here a 16-byte key.
	CHECK(!passes(VERBOSE, "00112233445566778899aabbccddeeff"));
}

static void masks_secrets_in_key_value_form(void)
{
	char *json = filtered("{\"psn_account_id\":\"1234567890\",\"rp_key\":\"abcdef\",\"title\":\"Game\"}");
	CHECK(strstr(json, "1234567890") == NULL);
	CHECK(strstr(json, "abcdef") == NULL);
	CHECK(strstr(json, "[REDACTED]") != NULL);
	CHECK(strstr(json, "Game") != NULL);
	free(json);

	char *plain = filtered("account_id=AABBCCDD and password=secret");
	CHECK(strstr(plain, "AABBCCDD") == NULL);
	CHECK(strstr(plain, "secret") == NULL);
	free(plain);

	char *http = filtered("RP-RegistKey: 1a2b3c4d RP-Key: 0011223344");
	CHECK(strcmp(http, "RP-RegistKey: [REDACTED] RP-Key: [REDACTED]") == 0);
	free(http);
}

// Addresses and host IDs are masked wherever they appear (made-up values; IPs from 192.0.2.0/24 and 2001:db8::/32).
static void masks_addresses_and_host_ids(void)
{
	const struct { const char *in; const char *gone; } cases[] = {
		{ "Discovery sending probe to 192.0.2.20:9295", "192.0.2.20" },
		{ "Registered console at host a1:b2:c3:d4:e5:f6", "a1:b2:c3:d4:e5:f6" },
		{ "Registered console at host A1-B2-C3-D4-E5-F6", "A1-B2-C3-D4-E5-F6" },
		{ "Bound socket to fe80:0000:0000:0000:0204:61ff:fe9d:f156", "fe9d:f156" },
		{ "Peer 2001:db8::2:1 answered the probe", "2001:db8::2:1" },
		{ "Listening on ::1 for replies", "::1" },
		{ "Console A1B2C3D4E5F6 is ready", "A1B2C3D4E5F6" },
		{ "host=A1B2C3D4E5F6;port=9295", "A1B2C3D4E5F6" }, // non-hex context on both sides
		{ "A1B2C3D4E5F6 answered", "A1B2C3D4E5F6" }, // at the start of the line
	};
	for(size_t i = 0; i < sizeof(cases) / sizeof(cases[0]); i++)
	{
		char *out = filtered(cases[i].in);
		CHECK(strstr(out, cases[i].gone) == NULL);
		CHECK(strstr(out, mask_text) != NULL);
		free(out);
	}
}

// The patterns must use only POSIX ERE. glibc accepts \b, \w, \s, \d, \<, \> as GNU
// extensions, but Android's bionic regex (BSD-derived) treats them as literals, so a
// pattern using them would silently stop matching on a device. Reject them in the source:
// a regex escape in a C string literal is two backslashes then the letter.
static void patterns_avoid_glibc_only_regex_syntax(void)
{
	FILE *f = fopen(LOG_FILTER_SRC, "rb");
	CHECK(f != NULL);
	if(!f)
		return;
	int prev2 = 0, prev1 = 0, c;
	while((c = fgetc(f)) != EOF)
	{
		if(prev2 == '\\' && prev1 == '\\' && strchr("bBwWsSdD<>", c))
		{
			fprintf(stderr, "glibc-only regex escape \\%c in %s\n", (char)c, LOG_FILTER_SRC);
			CHECK(false);
		}
		prev2 = prev1;
		prev1 = c;
	}
	fclose(f);
}

static void ordinary_lines_pass_unchanged(void)
{
	const char *lines[] = {
		"Discovery failed to bind port 9303, trying one higher",
		"Regist received unknown key Foo in response payload",
		"Session has quit",
		"offset is fine", // starts like the header, is not it
		"Takion Send Buffer overflow 12 0x1f",
		"Session started at 12:34:56", // a time, not a host ID
		"Key fingerprint 0123456789abcdef", // 16 hex: an account-ID hex form, not a 12-hex host ID
		"",
	};
	for(size_t i = 0; i < sizeof(lines) / sizeof(lines[0]); i++)
	{
		char *out = filtered(lines[i]);
		CHECK(strcmp(out, lines[i]) == 0);
		free(out);
	}
}

static void release_levels_drop_verbose_and_debug(void)
{
	char *out;
	CHECK((out = oltv_log_filter(VERBOSE, RELEASE, "Session ctrl request")) == NULL);
	CHECK((out = oltv_log_filter(DEBUG, RELEASE, "Frame 12 complete")) == NULL);
	out = oltv_log_filter(WARNING, RELEASE, "Session ctrl request");
	CHECK(out != NULL);
	free(out);
	CHECK(oltv_log_filter(INFO, ALL, NULL) == NULL);
}

int main(void)
{
	drops_the_decrypted_registration_reply();
	drops_a_short_last_row();
	drops_a_raw_hex_dump();
	masks_secrets_in_key_value_form();
	masks_addresses_and_host_ids();
	patterns_avoid_glibc_only_regex_syntax();
	ordinary_lines_pass_unchanged();
	release_levels_drop_verbose_and_debug();
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else
		printf("log_filter_test: all checks passed\n");
	return failures ? 1 : 0;
}
