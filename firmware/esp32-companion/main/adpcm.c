#include "adpcm.h"

static const int16_t STEP[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230,
    253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
    1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327,
    3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442,
    11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
    32767};

static const int8_t INDEX_ADJ[16] = {-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8};

static inline int32_t clamp16(int32_t v) { return v > 32767 ? 32767 : (v < -32768 ? -32768 : v); }
static inline int32_t clamp_index(int32_t i) { return i < 0 ? 0 : (i > 88 ? 88 : i); }

static uint8_t encode_sample(adpcm_state_t *s, int16_t sample)
{
    int32_t step = STEP[s->index];
    int32_t diff = (int32_t)sample - s->predictor;
    uint8_t code = 0;
    if (diff < 0) { code = 8; diff = -diff; }
    int32_t delta = step >> 3;
    if (diff >= step) { code |= 4; diff -= step; delta += step; }
    step >>= 1;
    if (diff >= step) { code |= 2; diff -= step; delta += step; }
    step >>= 1;
    if (diff >= step) { code |= 1; delta += step; }
    s->predictor = clamp16((code & 8) ? s->predictor - delta : s->predictor + delta);
    s->index = clamp_index(s->index + INDEX_ADJ[code]);
    return code;
}

static int16_t decode_sample(adpcm_state_t *s, uint8_t code)
{
    int32_t step = STEP[s->index];
    int32_t delta = step >> 3;
    if (code & 4) delta += step;
    if (code & 2) delta += step >> 1;
    if (code & 1) delta += step >> 2;
    s->predictor = clamp16((code & 8) ? s->predictor - delta : s->predictor + delta);
    s->index = clamp_index(s->index + INDEX_ADJ[code]);
    return (int16_t)s->predictor;
}

void adpcm_encode_block(adpcm_state_t *state, const int16_t *pcm, size_t data_bytes, uint8_t *out)
{
    state->predictor = pcm[0];
    state->index = clamp_index(state->index);
    out[0] = (uint8_t)(pcm[0] & 0xff);
    out[1] = (uint8_t)((uint16_t)pcm[0] >> 8);
    out[2] = (uint8_t)state->index;
    out[3] = 0;
    for (size_t i = 0; i < data_bytes; i++) {
        uint8_t lo = encode_sample(state, pcm[1 + 2 * i]);
        uint8_t hi = encode_sample(state, pcm[2 + 2 * i]);
        out[ADPCM_HEADER_BYTES + i] = (uint8_t)(lo | (hi << 4));
    }
}

size_t adpcm_decode_block(const uint8_t *in, size_t len, int16_t *pcm, size_t max_samples)
{
    if (len < ADPCM_HEADER_BYTES || in[2] > 88) return 0;
    size_t data_bytes = len - ADPCM_HEADER_BYTES;
    size_t total = adpcm_samples_for(data_bytes);
    if (total > max_samples) return 0;
    adpcm_state_t s = {
        .predictor = (int16_t)(in[0] | (in[1] << 8)),
        .index = in[2],
    };
    pcm[0] = (int16_t)s.predictor;
    for (size_t i = 0; i < data_bytes; i++) {
        uint8_t b = in[ADPCM_HEADER_BYTES + i];
        pcm[1 + 2 * i] = decode_sample(&s, b & 0x0f);
        pcm[2 + 2 * i] = decode_sample(&s, b >> 4);
    }
    return total;
}
