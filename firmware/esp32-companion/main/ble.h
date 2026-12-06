// BLE link to the phone: one bonded phone, LE Secure Connections with a passkey shown on screen.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

void ble_link_init(void);

/** True when an authenticated phone is connected and has said READY. */
bool ble_link_ready(void);
/** ADPCM data bytes per audio frame for the negotiated MTU. */
size_t ble_link_block_bytes(void);
/** Short name shown on screen, e.g. "SmartConvo-1A2B". */
const char *ble_link_name(void);

int ble_link_send_ctrl(uint8_t type, uint16_t turn, const uint8_t *payload, size_t len);
int ble_link_send_audio(const uint8_t *frame, size_t len);

/** Accept a new phone for two minutes; it replaces the current pairing once it pairs. */
void ble_link_pairing_mode(void);
bool ble_link_has_bond(void);
