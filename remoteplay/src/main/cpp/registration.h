// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Registration and wake-up on chiaki-lib, ported from OrbisLink (beta)
// src/orbislink/stream/registration.cpp and StreamDiscovery::wakeup. No JNI
// here, so the host test can run it. chiaki's behaviour is only called, never
// changed.
#ifndef OLTV_REGISTRATION_H
#define OLTV_REGISTRATION_H

#include <chiaki/log.h>
#include <chiaki/regist.h>

#include <stdbool.h>
#include <stdint.h>

// chiaki says why the console refused a registration or a session only in its
// log ("Reported Application Reason"): this one keeps that code and passes every
// line on to `forward`. One per registration or session, unlike OrbisLink's global.
typedef struct
{
	ChiakiLog log; // for chiaki; the struct stays where it is while chiaki uses it
	ChiakiLog *forward;
	uint32_t reason; // RP-Application-Reason; CHIAKI_RP_APPLICATION_REASON_UNKNOWN: refused without one; 0: no refusal
} OltvRefusalLog;

void oltv_refusal_log_init(OltvRefusalLog *refusal, ChiakiLog *forward);

typedef enum
{
	OLTV_REGIST_OK = 0,
	OLTV_REGIST_REJECTED = 1,      // the console said no; reason as in OltvRefusalLog
	OLTV_REGIST_TIMEOUT = 2,       // the console said nothing, or not within the time given
	OLTV_REGIST_START_FAILED = 3,  // chiaki_regist_start failed; error holds its ChiakiErrorCode
	OLTV_REGIST_CANCELED = 4,
} OltvRegistOutcome;

typedef struct
{
	OltvRegistOutcome outcome;
	uint32_t reason;
	ChiakiErrorCode error;
	// Only with OLTV_REGIST_OK. Holds the keys: the caller wipes it (oltv_wipe).
	ChiakiRegisteredHost host;
} OltvRegistResult;

// The ChiakiTarget discovery would give for a console with this system version.
ChiakiTarget oltv_target_for(bool ps5, const char *system_version);

// Registers on the console at `address` with the 8-digit PIN it shows and the
// PSN account ID (8 bytes, little-endian). Blocks for at most timeout_ms.
void oltv_register(ChiakiLog *log, const char *address, ChiakiTarget target,
	const uint8_t account_id[CHIAKI_PSN_ACCOUNT_ID_SIZE], uint32_t pin, int timeout_ms, OltvRegistResult *result);

// Wakes a console in rest mode. The credential is rp_regist_key read as a
// hexadecimal number, as chiaki sends it. CHIAKI_ERR_INVALID_DATA if it is not one.
ChiakiErrorCode oltv_wakeup(ChiakiLog *log, const char *address,
	const char regist_key[CHIAKI_SESSION_AUTH_SIZE], bool ps5);

// memset the compiler may not drop.
void oltv_wipe(void *data, size_t size);

#endif
