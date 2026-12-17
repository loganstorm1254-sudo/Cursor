#ifndef QUIETOS_OPUS_MIN_H
#define QUIETOS_OPUS_MIN_H

#include <stdint.h>

typedef int16_t opus_int16;
typedef int32_t opus_int32;
typedef struct OpusDecoder OpusDecoder;

OpusDecoder *opus_decoder_create(opus_int32 Fs, int channels, int *error);
int opus_decode(OpusDecoder *st, const unsigned char *data, opus_int32 len,
                opus_int16 *pcm, int frame_size, int decode_fec);
void opus_decoder_destroy(OpusDecoder *st);

#endif
