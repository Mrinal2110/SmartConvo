// Events flowing into the companion state machine (main.c).
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include "proto.h"

#define FW_VERSION "0.1.0"

typedef enum {
    EV_PTT_DOWN,        // touch or BOOT button pressed
    EV_PTT_UP,          // released
    EV_LINK_UP,         // phone connected over an encrypted, authenticated link and said READY
    EV_LINK_DOWN,       // phone gone
    EV_CTRL,            // control message from the phone (data = whole message)
    EV_PLAYBACK_DONE,   // value = turn
    EV_PASSKEY,         // value = 6-digit code to show
    EV_PAIRING_DONE,    // value = 1 success, 0 failure
    EV_UNPAIRED,        // phone asked us to forget it
} app_event_type_t;

typedef struct {
    app_event_type_t type;
    uint32_t value;
    uint16_t len;
    uint8_t data[SC_CTRL_HEADER + SC_CTRL_MAX_PAYLOAD + 1];
} app_event_t;

/** Queue an event for the state machine. Safe from any task; never blocks. */
void app_post(app_event_type_t type, uint32_t value, const void *data, size_t len);

/** The turn the device is on now (0 before the first press). */
uint16_t app_current_turn(void);
