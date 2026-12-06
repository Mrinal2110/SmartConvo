// Host test: builds the firmware ADPCM codec with gcc and prints golden vectors that the
// phone-side Kotlin tests (companion module) must reproduce byte for byte.
//   gcc -O2 -I../main adpcm_golden.c ../main/adpcm.c -o /tmp/adpcm_golden && /tmp/adpcm_golden
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "adpcm.h"

#define DATA_BYTES 236
#define BLOCKS 6

// Integer-only test signal so Kotlin can regenerate it exactly.
static void signal(int16_t *out, int n)
{
    uint32_t lcg = 12345;
    int32_t tri = 0, dir = 1;
    for (int i = 0; i < n; i++) {
        lcg = lcg * 1103515245u + 12345u;
        int32_t noise = (int32_t)((lcg >> 16) & 0x7ff) - 1024;
        tri += dir * 600;
        if (tri > 20000 || tri < -20000) dir = -dir;
        int32_t v = tri + noise + ((i / 400) % 2 ? 8000 : -8000);
        if (v > 32767) v = 32767;
        if (v < -32768) v = -32768;
        out[i] = (int16_t)v;
    }
}

int main(void)
{
    const int per = (int)adpcm_samples_for(DATA_BYTES);
    int16_t *pcm = malloc(sizeof(int16_t) * per * BLOCKS);
    int16_t *dec = malloc(sizeof(int16_t) * per);
    signal(pcm, per * BLOCKS);
    adpcm_state_t st = {0};
    uint8_t block[ADPCM_HEADER_BYTES + DATA_BYTES];
    long err = 0;
    for (int b = 0; b < BLOCKS; b++) {
        adpcm_encode_block(&st, pcm + b * per, DATA_BYTES, block);
        for (size_t i = 0; i < sizeof(block); i++) printf("%02x", block[i]);
        printf("\n");
        size_t n = adpcm_decode_block(block, sizeof(block), dec, per);
        if ((int)n != per) { fprintf(stderr, "decode size mismatch\n"); return 1; }
        long sum = 0;
        for (int i = 0; i < per; i++) {
            long d = dec[i] - pcm[b * per + i];
            err += d < 0 ? -d : d;
            sum += dec[i];
        }
        printf("sum %ld\n", sum);
    }
    fprintf(stderr, "mean abs error %ld\n", err / (per * BLOCKS));
    return 0;
}
