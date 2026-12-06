// AMOLED screen: link status, the question, a short answer and one big talk button.
#pragma once

#include <stdbool.h>
#include <stdint.h>

typedef enum {
    UI_BTN_OFFLINE,   // no phone: tap to allow pairing
    UI_BTN_PAIRING,   // pairing window open
    UI_BTN_IDLE,      // hold to talk
    UI_BTN_LISTENING, // recording
    UI_BTN_THINKING,  // waiting for the phone
    UI_BTN_SPEAKING,  // playing the answer, tap to stop
} ui_button_t;

void ui_init(void);
void ui_set_link(const char *text, bool connected);
void ui_set_button(ui_button_t state);
void ui_set_question(const char *text);
/** Shows the answer; `warn` colours it as a notice instead of an answer. */
void ui_set_answer(const char *text, bool warn);
void ui_show_passkey(uint32_t passkey);
void ui_hide_passkey(void);
