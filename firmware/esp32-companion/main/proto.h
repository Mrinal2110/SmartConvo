// SmartConvo companion protocol v1. Keep in sync with docs/companion-protocol.md
// and companion/src/main/kotlin/app/smartconvo/companion/Protocol.kt.
#pragma once

#include <stdint.h>

#define SC_PROTOCOL_VERSION 1
#define SC_MAX_QUESTION_SECONDS 15
#define SC_SAMPLE_RATE 16000
#define SC_CODEC_IMA_ADPCM 1

// Base UUID 2b1exxxx-dec7-4409-b184-cf86134507f5, bytes little-endian for NimBLE.
#define SC_UUID128(short_id)                                                                    \
    BLE_UUID128_INIT(0xf5, 0x07, 0x45, 0x13, 0x86, 0xcf, 0x84, 0xb1, 0x09, 0x44, 0xc7, 0xde, \
                     (short_id) & 0xff, ((short_id) >> 8) & 0xff, 0x1e, 0x2b)

#define SC_UUID_SERVICE 0x0001
#define SC_UUID_CONTROL 0x0002
#define SC_UUID_AUDIO_UP 0x0003
#define SC_UUID_AUDIO_DOWN 0x0004
#define SC_UUID_INFO 0x0005

// Control header: [type u8][turn u16 LE]
#define SC_CTRL_HEADER 3
#define SC_CTRL_MAX_PAYLOAD 240
// Audio header: [turn u16 LE][seq u16 LE]
#define SC_AUDIO_HEADER 4

// Device -> phone
#define SC_MSG_TALK_START 0x01
#define SC_MSG_TALK_END 0x02
#define SC_MSG_TALK_CANCEL 0x03
#define SC_MSG_PLAYBACK_DONE 0x04
#define SC_MSG_STOP 0x05

// Phone -> device
#define SC_MSG_READY 0x80
#define SC_MSG_STATUS 0x81
#define SC_MSG_ANSWER_TEXT 0x82
#define SC_MSG_AUDIO_START 0x83
#define SC_MSG_AUDIO_END 0x84
#define SC_MSG_ERROR 0x85
#define SC_MSG_UNPAIR 0x86

#define SC_STATUS_THINKING 1

static inline uint16_t sc_get_u16(const uint8_t *p) { return (uint16_t)(p[0] | (p[1] << 8)); }
static inline uint32_t sc_get_u32(const uint8_t *p)
{
    return (uint32_t)p[0] | ((uint32_t)p[1] << 8) | ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}
static inline void sc_put_u16(uint8_t *p, uint16_t v)
{
    p[0] = (uint8_t)(v & 0xff);
    p[1] = (uint8_t)(v >> 8);
}
