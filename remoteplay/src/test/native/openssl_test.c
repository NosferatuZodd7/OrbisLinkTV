// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The OpenSSL this links is the pinned one (../../main/cpp/openssl.cmake), and what chiaki does with it gives, byte
// for byte, what OpenSSL 1.1.1w gave: openssl-1.1.1w.txt was written by this same program linked to 1.1.1w, the
// version the app had when the consoles of today were registered, with `openssl_test --write`. Made-up data only.
//
//   - registration, the session keys, the key exchange and the stream's encryption and GMAC, for a PS4 and a PS5;
//   - a session opened with a registration that was already saved, against a fake console on 127.0.0.1 that sends the
//     bytes 1.1.1w wrote and checks every byte the app sends, up to chiaki's "connected". Only the stream is missing.
//
// A console decides what it accepts by these bytes: when one changes, fix the cause, never write the file again.

#include "check.h"
#include "loopback.h"

#include <chiaki/base64.h>
#include <chiaki/ecdh.h>
#include <chiaki/gkcrypt.h>
#include <chiaki/random.h>
#include <chiaki/regist.h>
#include <chiaki/senkusha.h>
#include <chiaki/session.h>
#include <chiaki/takion.h>

#include <openssl/bn.h>
#include <openssl/crypto.h>
#include <openssl/ec.h>
#include <openssl/opensslv.h>

#include <takion.pb.h>
#include <pb_utils.h>

#include <arpa/inet.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>

// ---- Vectors: "name hex" lines. ----

static bool writing;
static char *recorded; // the file's text

static int hex_digit(char c)
{
	return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1;
}

// Checks buf against what 1.1.1w gave and leaves 1.1.1w's bytes in it, so what goes on from here is what it wrote.
static void vector(const char *target, const char *name, void *data, size_t size)
{
	uint8_t *buf = data;
	if(writing)
	{
		printf("%s.%s ", target, name);
		for(size_t i = 0; i < size; i++)
			printf("%02x", buf[i]);
		printf("\n");
		return;
	}
	char key[96];
	const int key_len = snprintf(key, sizeof(key), "\n%s.%s ", target, name);
	const char *hex = strstr(recorded, key);
	bool same = hex != NULL;
	if(hex)
	{
		hex += key_len;
		same = strcspn(hex, "\n") == size * 2;
		for(size_t i = 0; same && i < size; i++)
			same = buf[i] == (hex_digit(hex[i * 2]) << 4 | hex_digit(hex[i * 2 + 1]));
		for(size_t i = 0; i < size && hex_digit(hex[i * 2]) >= 0; i++)
			buf[i] = (uint8_t)(hex_digit(hex[i * 2]) << 4 | hex_digit(hex[i * 2 + 1]));
	}
	if(!same)
	{
		fprintf(stderr, "%s.%s is not what OpenSSL 1.1.1w gave\n", target, name);
		failures++;
	}
}

static bool read_recorded(void)
{
	FILE *file = fopen(OLTV_VECTORS, "r");
	if(!file)
		return false;
	recorded = calloc(1, 1 << 20);
	const size_t size = fread(recorded, 1, (1 << 20) - 1, file);
	fclose(file);
	return size > 0;
}

// ---- Random: real, unless a vector needs known keys (linked with --wrap, CMakeLists.txt). ----

static bool fixed_random;
static const uint8_t *fixed_private_key; // of the next chiaki_ecdh_init

ChiakiErrorCode __real_chiaki_random_bytes_crypt(uint8_t *buf, size_t buf_size);
ChiakiErrorCode __wrap_chiaki_random_bytes_crypt(uint8_t *buf, size_t buf_size)
{
	if(!fixed_random)
		return __real_chiaki_random_bytes_crypt(buf, buf_size);
	for(size_t i = 0; i < buf_size; i++)
		buf[i] = (uint8_t)(0x31 + i);
	return CHIAKI_ERR_SUCCESS;
}

#define APP_TAG 0x4f4c5456 // Takion's tag and first sequence number

uint32_t __real_chiaki_random_32(void);
uint32_t __wrap_chiaki_random_32(void)
{
	return fixed_random ? APP_TAG : __real_chiaki_random_32();
}

int __real_EC_KEY_generate_key(EC_KEY *key);
int __wrap_EC_KEY_generate_key(EC_KEY *key)
{
	if(!fixed_private_key)
		return __real_EC_KEY_generate_key(key);
	const EC_GROUP *group = EC_KEY_get0_group(key);
	BIGNUM *d = BN_bin2bn(fixed_private_key, 32, NULL);
	EC_POINT *q = EC_POINT_new(group);
	const int ok = EC_POINT_mul(group, q, d, NULL, NULL, NULL) && EC_KEY_set_private_key(key, d) && EC_KEY_set_public_key(key, q);
	EC_POINT_free(q);
	BN_free(d);
	return ok;
}

// chiaki's bandwidth test: no cipher in it, and 5 s of waiting without a console. A session goes on when it fails.
ChiakiErrorCode __wrap_chiaki_senkusha_run(ChiakiSenkusha *senkusha, uint32_t *mtu_in, uint32_t *mtu_out, uint64_t *rtt_us, chiaki_socket_t *sock)
{
	(void)senkusha, (void)mtu_in, (void)mtu_out, (void)rtt_us, (void)sock;
	return CHIAKI_ERR_UNKNOWN;
}

static void init_ecdh(ChiakiECDH *ecdh, const uint8_t *private_key)
{
	fixed_private_key = private_key;
	CHECK(chiaki_ecdh_init(ecdh) == CHIAKI_ERR_SUCCESS);
	fixed_private_key = NULL;
}

// ---- What a saved registration holds, and what the console answers. ----

// The same keys as the registrations in CredentialStoreTest.kt's file.
static const char regist_key[CHIAKI_SESSION_AUTH_SIZE] = "0a1b2c3d";
static const uint8_t rp_key[0x10] = { 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1a, 0x1b, 0x1c, 0x1d, 0x1e, 0x1f };
static const uint8_t nonce[0x10] = { 0xa0, 0xa1, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xab, 0xac, 0xad, 0xae, 0xaf };
static const uint8_t account_id[CHIAKI_PSN_ACCOUNT_ID_SIZE] = { 0x15, 0x81, 0xE9, 0x7D, 0xF4, 0x10, 0x22, 0x11 };
static const uint8_t app_private_key[32] = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32 };
static const uint8_t console_private_key[32] = { 0x7f, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 0x7f };

typedef struct
{
	const char *name;
	ChiakiTarget target;
} Target;

static const Target ps4_9 = { "ps4_9", CHIAKI_TARGET_PS4_9 }; // system software 7 to 7.55
static const Target ps4 = { "ps4", CHIAKI_TARGET_PS4_10 };
static const Target ps5 = { "ps5", CHIAKI_TARGET_PS5_1 };

// ---- The pinned OpenSSL, and what it does for chiaki. ----

static void the_linked_openssl_is_the_pinned_one(void)
{
	static const char pinned[] = "OpenSSL " OLTV_OPENSSL_VERSION " ";
	CHECK(strncmp(OPENSSL_VERSION_TEXT, pinned, strlen(pinned)) == 0);             // the headers
	CHECK(strncmp(OpenSSL_version(OPENSSL_VERSION), pinned, strlen(pinned)) == 0); // the code that runs
}

// First in main(): nothing has set OpenSSL up yet, as when the app's first session starts.
static void random_works_before_anything_else(void)
{
	uint8_t a[32] = { 0 }, b[32] = { 0 };
	CHECK(chiaki_random_bytes_crypt(a, sizeof(a)) == CHIAKI_ERR_SUCCESS);
	CHECK(chiaki_random_bytes_crypt(b, sizeof(b)) == CHIAKI_ERR_SUCCESS);
	CHECK(memcmp(a, b, sizeof(a)) != 0);
	CHECK(chiaki_random_32() != chiaki_random_32());
}

static void registration_and_session_keys(const Target *t)
{
	ChiakiRPCrypt crypt;
	uint8_t payload[0x400];
	size_t payload_size = sizeof(payload);
	CHECK(chiaki_regist_request_payload_format(t->target, nonce, payload, &payload_size, &crypt, NULL, account_id, 12345678, NULL) == CHIAKI_ERR_SUCCESS);
	vector(t->name, "regist_request", payload, payload_size);

	chiaki_rpcrypt_init_auth(&crypt, t->target, nonce, rp_key);
	vector(t->name, "session_key", crypt.bright, sizeof(crypt.bright));
	static const uint64_t counters[] = { 0, 1, 0x100000005 };
	for(size_t i = 0; i < 3; i++)
	{
		uint8_t plain[37], data[37], back[37];
		for(size_t j = 0; j < sizeof(plain); j++)
			plain[j] = (uint8_t)j;
		CHECK(chiaki_rpcrypt_encrypt(&crypt, counters[i], plain, data, sizeof(data)) == CHIAKI_ERR_SUCCESS);
		char name[32];
		snprintf(name, sizeof(name), "session_encrypt_%zu", i);
		vector(t->name, name, data, sizeof(data));
		CHECK(chiaki_rpcrypt_decrypt(&crypt, counters[i], data, back, sizeof(back)) == CHIAKI_ERR_SUCCESS);
		CHECK(memcmp(plain, back, sizeof(plain)) == 0);
	}
}

static void key_exchange(uint8_t *secret)
{
	static const uint8_t handshake_key[CHIAKI_HANDSHAKE_KEY_SIZE] = { 9, 8, 7, 6, 5, 4, 3, 2, 1 };
	ChiakiECDH side[2];
	uint8_t pub[2][128], sig[2][32], secrets[2][CHIAKI_ECDH_SECRET_SIZE];
	size_t pub_size[2] = { sizeof(pub[0]), sizeof(pub[1]) }, sig_size[2] = { sizeof(sig[0]), sizeof(sig[1]) };
	for(int i = 0; i < 2; i++)
	{
		init_ecdh(&side[i], i ? console_private_key : app_private_key);
		CHECK(chiaki_ecdh_get_local_pub_key(&side[i], pub[i], &pub_size[i], handshake_key, sig[i], &sig_size[i]) == CHIAKI_ERR_SUCCESS);
		CHECK(pub_size[i] == 65 && sig_size[i] == 32);
		vector(i ? "console" : "app", "ecdh_public", pub[i], pub_size[i]);
		vector(i ? "console" : "app", "ecdh_signature", sig[i], sig_size[i]);
	}
	for(int i = 0; i < 2; i++)
		CHECK(chiaki_ecdh_derive_secret(&side[i], secrets[i], pub[!i], pub_size[!i], handshake_key, sig[!i], sig_size[!i]) == CHIAKI_ERR_SUCCESS);
	CHECK(memcmp(secrets[0], secrets[1], sizeof(secrets[0])) == 0);
	vector("app", "ecdh_secret", secrets[0], sizeof(secrets[0]));
	memcpy(secret, secrets[0], CHIAKI_ECDH_SECRET_SIZE);

	// The other point formats: a compressed key is read as in 1.1.1w; a point off the curve and a cut key are refused.
	uint8_t remote[65];
	memcpy(remote, pub[1], sizeof(remote));
	remote[0] = (uint8_t)(2 + (remote[64] & 1));
	CHECK(chiaki_ecdh_derive_secret(&side[0], secrets[1], remote, 33, handshake_key, sig[1], 32) == CHIAKI_ERR_SUCCESS);
	CHECK(memcmp(secrets[0], secrets[1], sizeof(secrets[0])) == 0);
	remote[0] = 4;
	CHECK(chiaki_ecdh_derive_secret(&side[0], secrets[1], remote, 64, handshake_key, sig[1], 32) != CHIAKI_ERR_SUCCESS);
	remote[64] ^= 1;
	CHECK(chiaki_ecdh_derive_secret(&side[0], secrets[1], remote, 65, handshake_key, sig[1], 32) != CHIAKI_ERR_SUCCESS);

	// chiaki's other way in, a key given to it.
	CHECK(chiaki_ecdh_set_local_key(&side[1], app_private_key, 32, pub[0], pub_size[0]) == CHIAKI_ERR_SUCCESS);
	CHECK(chiaki_ecdh_derive_secret(&side[1], secrets[1], pub[1], pub_size[1], handshake_key, sig[1], 32) == CHIAKI_ERR_SUCCESS);
	CHECK(memcmp(secrets[0], secrets[1], sizeof(secrets[0])) == 0);
	chiaki_ecdh_fini(&side[0]);
	chiaki_ecdh_fini(&side[1]);

	// Keys OpenSSL makes, as in a real session.
	for(int round = 0; round < 20; round++)
	{
		for(int i = 0; i < 2; i++)
		{
			CHECK(chiaki_ecdh_init(&side[i]) == CHIAKI_ERR_SUCCESS);
			pub_size[i] = sizeof(pub[i]);
			sig_size[i] = sizeof(sig[i]);
			CHECK(chiaki_ecdh_get_local_pub_key(&side[i], pub[i], &pub_size[i], handshake_key, sig[i], &sig_size[i]) == CHIAKI_ERR_SUCCESS);
		}
		for(int i = 0; i < 2; i++)
			CHECK(chiaki_ecdh_derive_secret(&side[i], secrets[i], pub[!i], pub_size[!i], handshake_key, sig[!i], sig_size[!i]) == CHIAKI_ERR_SUCCESS);
		CHECK(memcmp(secrets[0], secrets[1], sizeof(secrets[0])) == 0);
		CHECK(memcmp(pub[0], pub[1], 65) != 0);
		chiaki_ecdh_fini(&side[0]);
		chiaki_ecdh_fini(&side[1]);
	}
}

static void stream_encryption(ChiakiLog *log, const uint8_t *secret)
{
	static const uint8_t handshake_key[CHIAKI_HANDSHAKE_KEY_SIZE] = { 9, 8, 7, 6, 5, 4, 3, 2, 1 };
	// The app's direction (2) and the console's (3). GMAC keys change every 45000 bytes, and an old one can come back.
	static const uint64_t key_positions[] = { 0, 0x10, 1000, 45001, 90010, 0x100000010, 1000 };
	static const size_t sizes[] = { 1, 16, 1454 };
	for(uint8_t index = 2; index <= 3; index++)
	{
		const char *who = index == 2 ? "app" : "console";
		ChiakiGKCrypt crypt, buffered;
		CHECK(chiaki_gkcrypt_init(&crypt, log, 0, index, handshake_key, secret) == CHIAKI_ERR_SUCCESS);
		CHECK(chiaki_gkcrypt_init(&buffered, log, CHIAKI_GKCRYPT_KEY_BUF_BLOCKS_DEFAULT, index, handshake_key, secret) == CHIAKI_ERR_SUCCESS);
		vector(who, "stream_key", crypt.key_base, sizeof(crypt.key_base));
		vector(who, "stream_iv", crypt.iv, sizeof(crypt.iv));
		for(size_t i = 0; i < sizeof(key_positions) / sizeof(*key_positions); i++)
			for(size_t j = 0; j < 3; j++)
			{
				uint8_t packet[1454], again[1454], gmac[CHIAKI_GKCRYPT_GMAC_SIZE];
				for(size_t k = 0; k < sizeof(packet); k++)
					packet[k] = again[k] = (uint8_t)(k * 7 + i);
				char name[48];
				CHECK(chiaki_gkcrypt_encrypt(&crypt, key_positions[i], packet, sizes[j]) == CHIAKI_ERR_SUCCESS);
				snprintf(name, sizeof(name), "stream_packet_%zu_%zu", i, sizes[j]);
				if(sizes[j] <= 16) // of the whole packet the GMAC, made over the encrypted bytes, says enough
					vector(who, name, packet, sizes[j]);
				CHECK(chiaki_gkcrypt_gmac(&crypt, key_positions[i], packet, sizes[j], gmac) == CHIAKI_ERR_SUCCESS);
				snprintf(name, sizeof(name), "stream_gmac_%zu_%zu", i, sizes[j]);
				vector(who, name, gmac, sizeof(gmac));
				// The key stream chiaki makes ahead, on its own thread, is the same one.
				CHECK(chiaki_gkcrypt_encrypt(&buffered, key_positions[i], again, sizes[j]) == CHIAKI_ERR_SUCCESS);
				CHECK(memcmp(packet, again, sizes[j]) == 0);
			}
		chiaki_gkcrypt_fini(&crypt);
		chiaki_gkcrypt_fini(&buffered);
	}
}

// ---- The fake console. ----

#define SESSION_PORT 9295
#define STREAM_PORT 9296
#define CONSOLE_TAG 0x434f4e53
#define HEADER_SIZE 0x11 // the type, then Takion's message header

enum { DATA = 0, INIT = 1, INIT_ACK = 2, DATA_ACK = 3, COOKIE = 0xa, COOKIE_ACK = 0xb };

typedef struct
{
	const Target *target;
	int tcp;
	int udp;
	struct sockaddr_in app;
	ChiakiECDH ecdh;
	ChiakiGKCrypt from_app;
	ChiakiGKCrypt to_app;
	bool encrypted;
	uint64_t key_pos;
	atomic_bool acknowledged_stream_info;
	atomic_bool announced_controller;
	atomic_bool sent_controller_state;
} FakeConsole;

static uint32_t read_32(const uint8_t *buf)
{
	uint32_t v;
	memcpy(&v, buf, sizeof(v));
	return ntohl(v);
}

static void write_32(uint8_t *buf, uint32_t v)
{
	v = htonl(v);
	memcpy(buf, &v, sizeof(v));
}

static void write_16(uint8_t *buf, uint16_t v)
{
	v = htons(v);
	memcpy(buf, &v, sizeof(v));
}

static bool readable(int fd)
{
	struct pollfd in = { fd, POLLIN, 0 };
	return poll(&in, 1, 3000) > 0;
}

// Reads exactly size bytes, or up to the end of an HTTP header (http).
static size_t receive(int fd, uint8_t *buf, size_t size, bool http)
{
	size_t got = 0;
	while(got < size && !(http && got >= 4 && memcmp(buf + got - 4, "\r\n\r\n", 4) == 0) && readable(fd))
	{
		if(recv(fd, buf + got, 1, 0) != 1)
			break;
		got++;
	}
	return got;
}

static int accepted(const FakeConsole *console)
{
	return readable(console->tcp) ? accept(console->tcp, NULL, NULL) : -1;
}

// Sends one of the console's Takion messages, with the app's tag and, once the keys are agreed, the console's GMAC.
static void send_message(FakeConsole *console, const char *name, uint8_t type, uint8_t flags, const uint8_t *payload, size_t size)
{
	uint8_t packet[1500] = { 0 };
	write_32(packet + 1, APP_TAG);
	packet[0xd] = type;
	packet[0xe] = flags;
	write_16(packet + 0xf, (uint16_t)(size + 4));
	memcpy(packet + HEADER_SIZE, payload, size);
	const uint64_t key_pos = console->key_pos;
	if(console->encrypted)
	{
		console->key_pos += (size + 31) / 16 * 16;
		write_32(packet + 9, (uint32_t)key_pos);
	}
	CHECK(chiaki_takion_packet_mac(console->encrypted ? &console->to_app : NULL, packet, HEADER_SIZE + size, key_pos, NULL, NULL) == CHIAKI_ERR_SUCCESS);
	if(name)
		vector(console->target->name, name, packet, HEADER_SIZE + size);
	if(name && console->encrypted)
	{
		packet[5] ^= 1; // first the same message with a wrong GMAC: the app must drop it
		sendto(console->udp, packet, HEADER_SIZE + size, 0, (struct sockaddr *)&console->app, sizeof(console->app));
		packet[5] ^= 1;
	}
	sendto(console->udp, packet, HEADER_SIZE + size, 0, (struct sockaddr *)&console->app, sizeof(console->app));
}

static void send_protobuf(FakeConsole *console, const char *name, uint32_t seq, const tkproto_TakionMessage *msg)
{
	uint8_t payload[1024] = { 0 };
	write_32(payload, seq);
	write_16(payload + 4, 1); // channel
	pb_ostream_t stream = pb_ostream_from_buffer(payload + 9, sizeof(payload) - 9);
	CHECK(pb_encode(&stream, tkproto_TakionMessage_fields, msg));
	send_message(console, name, DATA, 1, payload, 9 + stream.bytes_written);
}

static void send_bang(FakeConsole *console)
{
	uint8_t pub[128], sig[32];
	ChiakiPBBuf pub_buf = { sizeof(pub), pub }, sig_buf = { sizeof(sig), sig };
	uint8_t handshake_key[CHIAKI_HANDSHAKE_KEY_SIZE];
	chiaki_random_bytes_crypt(handshake_key, sizeof(handshake_key)); // fixed_random: the one the app made
	CHECK(chiaki_ecdh_get_local_pub_key(&console->ecdh, pub, &pub_buf.size, handshake_key, sig, &sig_buf.size) == CHIAKI_ERR_SUCCESS);
	tkproto_TakionMessage msg = { 0 };
	msg.type = tkproto_TakionMessage_PayloadType_BANG;
	msg.has_bang_payload = true;
	msg.bang_payload.server_version = 9;
	msg.bang_payload.encrypted_key_accepted = true;
	msg.bang_payload.version_accepted = true;
	msg.bang_payload.session_key.arg = "session";
	msg.bang_payload.session_key.funcs.encode = chiaki_pb_encode_string;
	msg.bang_payload.ecdh_pub_key.arg = &pub_buf;
	msg.bang_payload.ecdh_pub_key.funcs.encode = chiaki_pb_encode_buf;
	msg.bang_payload.ecdh_sig.arg = &sig_buf;
	msg.bang_payload.ecdh_sig.funcs.encode = chiaki_pb_encode_buf;
	send_protobuf(console, "bang", CONSOLE_TAG, &msg);
}

static void send_stream_info(FakeConsole *console)
{
	ChiakiAudioHeader audio;
	chiaki_audio_header_set(&audio, 2, 16, 48000, 480);
	uint8_t audio_header[CHIAKI_AUDIO_HEADER_SIZE];
	chiaki_audio_header_save(&audio, audio_header);
	ChiakiPBBuf audio_buf = { sizeof(audio_header), audio_header };
	tkproto_TakionMessage msg = { 0 };
	msg.type = tkproto_TakionMessage_PayloadType_STREAMINFO;
	msg.has_stream_info_payload = true;
	msg.stream_info_payload.audio_header.arg = &audio_buf;
	msg.stream_info_payload.audio_header.funcs.encode = chiaki_pb_encode_buf;
	send_protobuf(console, "stream_info", CONSOLE_TAG + 1, &msg);
}

// The app's "big": its launch specification (encrypted with the session key), public key and signature.
static void agree_on_keys(FakeConsole *console, const uint8_t *big, size_t size)
{
	uint8_t pub[128], sig[32], secret[CHIAKI_ECDH_SECRET_SIZE], handshake_key[CHIAKI_HANDSHAKE_KEY_SIZE];
	ChiakiPBDecodeBuf pub_buf = { sizeof(pub), 0, pub }, sig_buf = { sizeof(sig), 0, sig };
	tkproto_TakionMessage msg = { 0 };
	msg.big_payload.ecdh_pub_key.arg = &pub_buf;
	msg.big_payload.ecdh_pub_key.funcs.decode = chiaki_pb_decode_buf;
	msg.big_payload.ecdh_sig.arg = &sig_buf;
	msg.big_payload.ecdh_sig.funcs.decode = chiaki_pb_decode_buf;
	pb_istream_t stream = pb_istream_from_buffer(big, size);
	CHECK(pb_decode(&stream, tkproto_TakionMessage_fields, &msg) && msg.type == tkproto_TakionMessage_PayloadType_BIG);
	chiaki_random_bytes_crypt(handshake_key, sizeof(handshake_key));
	CHECK(chiaki_ecdh_derive_secret(&console->ecdh, secret, pub, pub_buf.size, handshake_key, sig, sig_buf.size) == CHIAKI_ERR_SUCCESS);
	CHECK(chiaki_gkcrypt_init(&console->from_app, NULL, 0, 2, handshake_key, secret) == CHIAKI_ERR_SUCCESS);
	CHECK(chiaki_gkcrypt_init(&console->to_app, NULL, 0, 3, handshake_key, secret) == CHIAKI_ERR_SUCCESS);
	vector(console->target->name, "session_stream_key", console->from_app.key_base, sizeof(console->from_app.key_base));
}

static void app_data(FakeConsole *console, const uint8_t *packet, size_t size)
{
	uint8_t ack[0xc] = { 0 };
	memcpy(ack, packet + HEADER_SIZE, 4); // the sequence number
	write_32(ack + 4, 0x19000);
	send_message(console, NULL, DATA_ACK, 0, ack, sizeof(ack));

	uint8_t proto[1500];
	const size_t proto_size = size - HEADER_SIZE - 9;
	memcpy(proto, packet + HEADER_SIZE + 9, proto_size);
	if(!console->encrypted)
	{
		vector(console->target->name, "big", proto, proto_size);
		agree_on_keys(console, proto, proto_size);
		send_bang(console);
		console->encrypted = true;
		send_stream_info(console);
		return;
	}
	tkproto_TakionMessage msg = { 0 };
	pb_istream_t stream = pb_istream_from_buffer(proto, proto_size);
	CHECK(pb_decode(&stream, tkproto_TakionMessage_fields, &msg));
	console->acknowledged_stream_info |= msg.type == tkproto_TakionMessage_PayloadType_STREAMINFOACK;
	console->announced_controller |= msg.type == tkproto_TakionMessage_PayloadType_CONTROLLERCONNECTION;
}

// The controller's state: encrypted, 16 bytes after the key position its GMAC is made with.
static void app_controller_state(FakeConsole *console, uint8_t *packet, size_t size)
{
	uint8_t sent[CHIAKI_GKCRYPT_GMAC_SIZE], gmac[CHIAKI_GKCRYPT_GMAC_SIZE];
	const uint64_t key_pos = read_32(packet + 4);
	memcpy(sent, packet + 8, sizeof(sent));
	memset(packet + 8, 0, sizeof(sent));
	CHECK(chiaki_gkcrypt_gmac(&console->from_app, key_pos, packet, size, gmac) == CHIAKI_ERR_SUCCESS);
	CHECK(memcmp(gmac, sent, sizeof(sent)) == 0);
	CHECK(chiaki_gkcrypt_decrypt(&console->from_app, key_pos + 0x10, packet + 0xc, size - 0xc) == CHIAKI_ERR_SUCCESS);
	if(!console->sent_controller_state) // sticks centred, nothing pressed
		vector(console->target->name, "controller_state", packet + 0xc, size - 0xc);
	console->sent_controller_state = true;
}

static bool satisfied(const FakeConsole *console)
{
	return console->acknowledged_stream_info && console->announced_controller && console->sent_controller_state;
}

static void stream_connection(FakeConsole *console)
{
	uint8_t packet[1500];
	while(!satisfied(console) && readable(console->udp))
	{
		socklen_t app_size = sizeof(console->app);
		const ssize_t size = recvfrom(console->udp, packet, sizeof(packet), 0, (struct sockaddr *)&console->app, &app_size);
		const uint8_t type = packet[0] & 0xf;
		if(size < 0xc)
			continue;
		if(type == 6)
			app_controller_state(console, packet, (size_t)size);
		if(type != 0 || size < HEADER_SIZE)
			continue;
		// Every message of the app's from here on; not one it sent (and may send again) before it had the keys.
		if(console->encrypted && (read_32(packet + 5) || read_32(packet + 9)))
		{
			uint8_t sent[CHIAKI_GKCRYPT_GMAC_SIZE], gmac[CHIAKI_GKCRYPT_GMAC_SIZE];
			CHECK(chiaki_takion_packet_mac(&console->from_app, packet, (size_t)size, read_32(packet + 9), gmac, sent) == CHIAKI_ERR_SUCCESS);
			CHECK(memcmp(gmac, sent, sizeof(sent)) == 0);
		}
		switch(packet[0xd])
		{
			case INIT:
			{
				uint8_t reply[0x30] = { 0 };
				write_32(reply, CONSOLE_TAG);
				write_32(reply + 4, 0x19000);
				write_16(reply + 8, 0x64);
				write_16(reply + 0xa, 0x64);
				write_32(reply + 0xc, CONSOLE_TAG);
				memcpy(reply + 0x10, "a cookie the app has to give back", 0x20);
				send_message(console, NULL, INIT_ACK, 0, reply, sizeof(reply));
				break;
			}
			case COOKIE:
				CHECK(memcmp(packet + HEADER_SIZE, "a cookie the app has to give back", 0x20) == 0);
				send_message(console, NULL, COOKIE_ACK, 0, packet, 0);
				break;
			case DATA:
				app_data(console, packet, (size_t)size);
				break;
			default:
				break;
		}
	}
}

static void *console_loop(void *user)
{
	FakeConsole *console = user;
	const char *name = console->target->name;
	uint8_t request[1024];
	char b64[64], reply[256];

	// "I am registered here": answered with the nonce every key of the session comes from.
	int fd = accepted(console);
	size_t size = receive(fd, request, sizeof(request), true);
	vector(name, "session_request", request, size);
	chiaki_base64_encode(nonce, sizeof(nonce), b64, sizeof(b64));
	int len = snprintf(reply, sizeof(reply), "HTTP/1.1 200 OK\r\nRP-Nonce: %s\r\nContent-Length: 0\r\n\r\n", b64);
	send(fd, reply, (size_t)len, 0);
	close(fd);

	// The control connection: RP-Auth is the saved key, encrypted with that nonce. What a console lets in, or not.
	fd = accepted(console);
	size = receive(fd, request, sizeof(request) - 1, true);
	vector(name, "ctrl_request", request, size);
	request[size] = '\0';
	ChiakiRPCrypt crypt;
	chiaki_rpcrypt_init_auth(&crypt, console->target->target, nonce, rp_key);
	const char *auth_b64 = strstr((char *)request, "RP-Auth: ");
	uint8_t auth[0x20];
	size_t auth_size = sizeof(auth);
	CHECK(auth_b64 && chiaki_base64_decode(auth_b64 + 9, strcspn(auth_b64 + 9, "\r"), auth, &auth_size) == CHIAKI_ERR_SUCCESS && auth_size == 0x10);
	CHECK(chiaki_rpcrypt_decrypt(&crypt, 0, auth, auth, 0x10) == CHIAKI_ERR_SUCCESS && memcmp(auth, regist_key, 0x10) == 0);

	uint8_t server_type[0x10] = { chiaki_target_is_ps5(console->target->target) ? 2 : 1 }; // a PS5, or a PS4 Pro
	chiaki_rpcrypt_encrypt(&crypt, 0, server_type, server_type, sizeof(server_type));
	vector(name, "server_type", server_type, sizeof(server_type));
	chiaki_base64_encode(server_type, sizeof(server_type), b64, sizeof(b64));
	len = snprintf(reply, sizeof(reply), "HTTP/1.1 200 OK\r\nRP-Server-Type: %s\r\nContent-Length: 0\r\n\r\n", b64);
	send(fd, reply, (size_t)len, 0);
	uint8_t session_id[8 + 0x21] = { 0, 0, 0, 0x21, 0, 0x33 };
	memcpy(session_id + 8, "\x4a" "0123456789abcdefghijABCDEFGHIJ00", 0x21);
	chiaki_rpcrypt_encrypt(&crypt, 1, session_id + 8, session_id + 8, 0x21);
	vector(name, "session_id", session_id, sizeof(session_id));
	send(fd, session_id, sizeof(session_id), 0);
	// The microphone (off, twice) and the display: what the app says once it has the session's id.
	size = receive(fd, request, 36, false);
	vector(name, "ctrl_messages", request, size);

	stream_connection(console);
	readable(fd); // the app hangs up when the session ends
	close(fd);
	return NULL;
}

// ---- The app's side, as session-jni.c. ----

static atomic_int wrong_macs;

static void app_log(ChiakiLogLevel level, const char *msg, void *user)
{
	(void)level, (void)user;
	if(strstr(msg, "MAC mismatch"))
		wrong_macs++;
	fprintf(stderr, "chiaki: %s\n", msg);
}

typedef struct
{
	pthread_mutex_t mutex;
	pthread_cond_t cond;
	bool connected;
	bool quit;
} AppSession;

static void app_event(ChiakiEvent *event, void *user)
{
	AppSession *app = user;
	pthread_mutex_lock(&app->mutex);
	app->connected |= event->type == CHIAKI_EVENT_CONNECTED;
	app->quit |= event->type == CHIAKI_EVENT_QUIT;
	pthread_cond_signal(&app->cond);
	pthread_mutex_unlock(&app->mutex);
}

static void a_saved_registration_opens_a_session(ChiakiLog *log, const Target *t)
{
	FakeConsole console = { .target = t };
	console.tcp = bound_socket(SOCK_STREAM, SESSION_PORT);
	console.udp = bound_socket(SOCK_DGRAM, STREAM_PORT);
	CHECK(console.tcp >= 0 && console.udp >= 0);
	listen(console.tcp, 2);
	init_ecdh(&console.ecdh, console_private_key);

	ChiakiConnectInfo info = { 0 };
	info.ps5 = chiaki_target_is_ps5(t->target);
	info.host = "127.0.0.1";
	memcpy(info.regist_key, regist_key, sizeof(info.regist_key));
	memcpy(info.morning, rp_key, sizeof(info.morning));
	chiaki_connect_video_profile_preset(&info.video_profile, CHIAKI_VIDEO_RESOLUTION_PRESET_720p, CHIAKI_VIDEO_FPS_PRESET_60);
	info.video_profile.codec = CHIAKI_CODEC_H264;
	info.video_profile_auto_downgrade = true;
	info.packet_loss_max = 0.05;

	wrong_macs = 0;
	AppSession app = { PTHREAD_MUTEX_INITIALIZER, PTHREAD_COND_INITIALIZER, false, false };
	static ChiakiSession session;
	pthread_t thread;
	fixed_random = true;
	fixed_private_key = app_private_key;
	pthread_create(&thread, NULL, console_loop, &console);
	CHECK(chiaki_session_init(&session, &info, log) == CHIAKI_ERR_SUCCESS);
	chiaki_session_set_event_cb(&session, app_event, &app);
	CHECK(chiaki_session_start(&session) == CHIAKI_ERR_SUCCESS);
	pthread_mutex_lock(&app.mutex);
	while(!app.connected && !app.quit)
		pthread_cond_wait(&app.cond, &app.mutex);
	CHECK(app.connected);
	pthread_mutex_unlock(&app.mutex);
	for(int i = 0; i < 100 && app.connected && !satisfied(&console); i++)
		usleep(20000);
	chiaki_session_stop(&session);
	chiaki_session_join(&session);
	CHECK(session.quit_reason == CHIAKI_QUIT_REASON_STOPPED);
	chiaki_session_fini(&session);
	pthread_join(thread, NULL);
	fixed_random = false;
	fixed_private_key = NULL;

	CHECK(console.acknowledged_stream_info); // the app read a message with 1.1.1w's GMAC
	CHECK(wrong_macs == 1);                  // and not the one with another
	CHECK(console.announced_controller);
	CHECK(console.sent_controller_state);
	chiaki_ecdh_fini(&console.ecdh);
	close(console.tcp);
	close(console.udp);
}

int main(int argc, char **argv)
{
	random_works_before_anything_else();
	writing = argc > 1 && strcmp(argv[1], "--write") == 0;
	if(writing)
		printf("# Written by openssl_test.c linked to %s. Made-up keys only.\n", OpenSSL_version(OPENSSL_VERSION));
	else
	{
		the_linked_openssl_is_the_pinned_one();
		if(!read_recorded())
		{
			perror(OLTV_VECTORS);
			return 1;
		}
	}
	ChiakiLog log;
	chiaki_log_init(&log, CHIAKI_LOG_ERROR, app_log, NULL);
	registration_and_session_keys(&ps4_9);
	registration_and_session_keys(&ps4);
	registration_and_session_keys(&ps5);
	uint8_t secret[CHIAKI_ECDH_SECRET_SIZE];
	key_exchange(secret);
	stream_encryption(&log, secret);
	a_saved_registration_opens_a_session(&log, &ps4);
	a_saved_registration_opens_a_session(&log, &ps5);
	free(recorded);
	if(failures)
		fprintf(stderr, "%d check(s) failed\n", failures);
	else if(!writing)
		printf("openssl_test: all checks passed with OpenSSL %s\n", OLTV_OPENSSL_VERSION);
	return failures ? 1 : 0;
}
