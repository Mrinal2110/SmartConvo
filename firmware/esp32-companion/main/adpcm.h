// IMA ADPCM, 4 bits per sample, self-contained blocks.
// Block layout: [first sample i16 LE][step index u8][0] + packed codes, low nibble first.
// A block with n data bytes holds 1 + 2n samples. Must match the phone (ImaAdpcm.kt).
#pragma once

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define ADPCM_HEADER_BYTES 4

typedef struct {
    int32_t predictor;
    int32_t index;
} adpcm_state_t;

/** Samples held by a block with `data_bytes` data bytes. */
static inline size_t adpcm_samples_for(size_t data_bytes) { return 1 + 2 * data_bytes; }

/**
 * Encode 1 + 2*data_bytes samples into out (ADPCM_HEADER_BYTES + data_bytes bytes).
 * `state` carries the step index from block to block so quality stays steady;
 * the predictor restarts from each block's first sample.
 */
void adpcm_encode_block(adpcm_state_t *state, const int16_t *pcm, size_t data_bytes, uint8_t *out);

/** Decode one block. Returns the number of samples written (0 if the block is malformed). */
size_t adpcm_decode_block(const uint8_t *in, size_t len, int16_t *pcm, size_t max_samples);

#ifdef __cplusplus
}
#endif
