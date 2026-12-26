// SPDX-License-Identifier: AGPL-3.0-or-later
#pragma once
#include <media/NdkMediaCodec.h>
#include <stdatomic.h>
#include <unistd.h>

// One codec at a time, as the decoders have: a picture or a piece of sound comes out for each one put in.
extern atomic_int fake_codec_answer; // instead of a buffer or "nothing yet", until a new codec is made; 0: none
extern atomic_int fake_codec_stillborn; // each new codec answers this from its start
extern atomic_bool fake_codec_shows_nothing; // takes what comes and gives nothing out
extern atomic_int fake_codec_made;
extern atomic_int fake_codec_asked; // times the output was asked for
extern atomic_int fake_codec_queued, fake_codec_given; // still to come out, and what came out

// Up to 2 s for what the output thread does.
#define EVENTUALLY(cond) \
	do { \
		for(int i_ = 0; i_ < 2000 && !(cond); i_++) \
			usleep(1000); \
		CHECK(cond); \
	} while(0)
