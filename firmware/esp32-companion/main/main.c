// SmartConvo companion: the voice end of the phone app.
// The phone does all the thinking (documents, search, answers, speech recognition and
// synthesis, offline). This device only listens, streams, plays and shows short text.

#include <stdio.h>
#include <string.h>

#include "app.h"
#include "audio.h"
#include "ble.h"
#include "bsp/esp-bsp.h"
#include "driver/gpio.h"
#include "esp_log.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/task.h"
#include "nvs_flash.h"
#include "ui.h"

static const char *TAG = "companion";

#define BOOT_BUTTON GPIO_NUM_0
#define MIN_PRESS_MS 300
#define ANSWER_TIMEOUT_MS 30000

typedef enum { ST_OFFLINE, ST_IDLE, ST_RECORDING, ST_WAITING, ST_PLAYING } state_t;

static QueueHandle_t s_events;
static volatile uint16_t s_turn;
static state_t s_state = ST_OFFLINE;
static int64_t s_state_since_us;
static bool s_swallow_release;
static uint32_t s_pairing_shown_until_ms;

void app_post(app_event_type_t type, uint32_t value, const void *data, size_t len)
{
    app_event_t ev = {.type = type, .value = value};
    if (data && len) {
        if (len > sizeof(ev.data) - 1) len = sizeof(ev.data) - 1;
        memcpy(ev.data, data, len);
        ev.len = (uint16_t)len;
    }
    if (xQueueSend(s_events, &ev, 0) != pdTRUE) ESP_LOGW(TAG, "event queue full, dropped %d", type);
}

uint16_t app_current_turn(void) { return s_turn; }

static uint32_t now_ms(void) { return (uint32_t)(esp_timer_get_time() / 1000); }

static void enter(state_t st)
{
    s_state = st;
    s_state_since_us = esp_timer_get_time();
    switch (st) {
    case ST_OFFLINE:
        ui_set_button(now_ms() < s_pairing_shown_until_ms ? UI_BTN_PAIRING : UI_BTN_OFFLINE);
        break;
    case ST_IDLE: ui_set_button(UI_BTN_IDLE); break;
    case ST_RECORDING: ui_set_button(UI_BTN_LISTENING); break;
    case ST_WAITING: ui_set_button(UI_BTN_THINKING); break;
    case ST_PLAYING: ui_set_button(UI_BTN_SPEAKING); break;
    }
}

static void show_link(void)
{
    char text[48];
    if (ble_link_ready()) {
        snprintf(text, sizeof(text), "Connected  -  %s", ble_link_name());
        ui_set_link(text, true);
    } else {
        snprintf(text, sizeof(text), "%s  -  %s", ble_link_has_bond() ? "Waiting for phone" : "Not paired", ble_link_name());
        ui_set_link(text, false);
    }
}

static void on_mic_frame(const uint8_t *frame, size_t len) { ble_link_send_audio(frame, len); }

static void start_recording(void)
{
    size_t block = ble_link_block_bytes();
    if (block < 16) {
        ui_set_answer("The Bluetooth link is too slow for audio. Reconnect from the phone.", true);
        return;
    }
    s_turn = (uint16_t)(s_turn + 1);
    if (s_turn == 0) s_turn = 1;
    const uint8_t start[3] = {SC_CODEC_IMA_ADPCM, SC_SAMPLE_RATE & 0xff, SC_SAMPLE_RATE >> 8};
    if (ble_link_send_ctrl(SC_MSG_TALK_START, s_turn, start, sizeof(start)) != 0) {
        ui_set_answer("Could not reach the phone.", true);
        return;
    }
    audio_record_start(s_turn, block);
    ui_set_question("");
    ui_set_answer("", false);
    enter(ST_RECORDING);
}

static void finish_recording(bool limit_reached)
{
    uint32_t ms = 0;
    uint16_t frames = audio_record_stop(&ms);
    if (ms < MIN_PRESS_MS || frames == 0) {
        ble_link_send_ctrl(SC_MSG_TALK_CANCEL, s_turn, NULL, 0);
        ui_set_answer("Hold the button while you speak.", true);
        enter(ST_IDLE);
        return;
    }
    uint8_t end[4];
    sc_put_u16(end, frames);
    sc_put_u16(end + 2, (uint16_t)(ms > 65535 ? 65535 : ms));
    ble_link_send_ctrl(SC_MSG_TALK_END, s_turn, end, sizeof(end));
    if (limit_reached) ui_set_question("(15 second limit reached)");
    enter(ST_WAITING);
}

static void ptt_down(void)
{
    switch (s_state) {
    case ST_OFFLINE:
        ble_link_pairing_mode();
        s_pairing_shown_until_ms = now_ms() + 120000;
        ui_set_answer("Pairing is open for 2 minutes. On the phone open SmartConvo, tap the companion icon and choose Pair.", false);
        enter(ST_OFFLINE);
        s_swallow_release = true;
        break;
    case ST_PLAYING:
        // A tap while speaking stops the answer.
        audio_play_stop();
        ble_link_send_ctrl(SC_MSG_STOP, s_turn, NULL, 0);
        enter(ST_IDLE);
        s_swallow_release = true;
        break;
    case ST_IDLE:
    case ST_WAITING: // asking again abandons the pending answer: its turn is now stale
        start_recording();
        break;
    case ST_RECORDING:
        break;
    }
}

static void ptt_up(void)
{
    if (s_swallow_release) {
        s_swallow_release = false;
        return;
    }
    if (s_state == ST_RECORDING) finish_recording(false);
}

static void on_control(const uint8_t *msg, size_t len)
{
    const uint8_t type = msg[0];
    const uint16_t turn = sc_get_u16(msg + 1);
    char text[SC_CTRL_MAX_PAYLOAD + 1];
    size_t tlen = len - SC_CTRL_HEADER;
    memcpy(text, msg + SC_CTRL_HEADER, tlen);
    text[tlen] = 0;

    if (type == SC_MSG_ERROR && turn == 0) {
        ui_set_answer(text, true);
        return;
    }
    if (turn != s_turn) {
        ESP_LOGI(TAG, "dropping message 0x%02x for old turn %u (now %u)", type, turn, s_turn);
        return;
    }
    switch (type) {
    case SC_MSG_STATUS:
        if (s_state == ST_WAITING && tlen > 0) ui_set_question(text + 1);
        break;
    case SC_MSG_ANSWER_TEXT:
        ui_set_answer(text, false);
        if (s_state == ST_WAITING) enter(ST_IDLE);
        break;
    case SC_MSG_AUDIO_START:
        if (s_state == ST_WAITING || s_state == ST_IDLE) enter(ST_PLAYING);
        break;
    case SC_MSG_ERROR:
        ui_set_answer(text, true);
        if (s_state == ST_WAITING || s_state == ST_PLAYING) {
            audio_play_stop();
            enter(ST_IDLE);
        }
        break;
    default:
        break;
    }
}

static void handle(const app_event_t *ev)
{
    switch (ev->type) {
    case EV_PTT_DOWN: ptt_down(); break;
    case EV_PTT_UP: ptt_up(); break;
    case EV_LINK_UP:
        ui_hide_passkey();
        s_pairing_shown_until_ms = 0;
        show_link();
        ui_set_answer("Ready. Hold the button and ask about your documents.", false);
        enter(ST_IDLE);
        break;
    case EV_LINK_DOWN:
        // Stop the stream at once and say so; the phone offers its own microphone meanwhile.
        if (audio_recording()) audio_record_stop(NULL);
        audio_play_stop();
        ui_hide_passkey();
        show_link();
        if (s_state != ST_OFFLINE) ui_set_answer("Phone disconnected. You can still ask on the phone.", true);
        enter(ST_OFFLINE);
        break;
    case EV_CTRL: on_control(ev->data, ev->len); break;
    case EV_PLAYBACK_DONE:
        if (s_state == ST_PLAYING && ev->value == s_turn) {
            ble_link_send_ctrl(SC_MSG_PLAYBACK_DONE, s_turn, NULL, 0);
            enter(ST_IDLE);
        }
        break;
    case EV_PASSKEY: ui_show_passkey(ev->value); break;
    case EV_PAIRING_DONE:
        ui_hide_passkey();
        if (!ev->value) {
            ui_set_answer(ble_link_has_bond() ? "This device is paired with another phone. Tap the button to allow a new phone."
                                              : "Pairing failed. Try again from the phone.",
                          true);
        }
        show_link();
        break;
    case EV_UNPAIRED:
        ui_set_answer("The phone removed this device. Tap to pair again.", true);
        show_link();
        break;
    }
}

static void tick(void)
{
    const uint32_t in_state_ms = (uint32_t)((esp_timer_get_time() - s_state_since_us) / 1000);
    if (s_state == ST_RECORDING && in_state_ms >= SC_MAX_QUESTION_SECONDS * 1000) {
        s_swallow_release = true; // the person is still holding the button
        finish_recording(true);
    } else if (s_state == ST_WAITING && in_state_ms >= ANSWER_TIMEOUT_MS) {
        ui_set_answer("No answer from the phone. Check SmartConvo is open, then try again.", true);
        enter(ST_IDLE);
    } else if (s_state == ST_OFFLINE && s_pairing_shown_until_ms && now_ms() >= s_pairing_shown_until_ms) {
        s_pairing_shown_until_ms = 0;
        enter(ST_OFFLINE);
        show_link();
    }
}

/** The BOOT button works as a second talk button (handy with wet or gloved hands). */
static void button_task(void *arg)
{
    gpio_config_t io = {
        .pin_bit_mask = 1ULL << BOOT_BUTTON,
        .mode = GPIO_MODE_INPUT,
        .pull_up_en = GPIO_PULLUP_ENABLE,
    };
    gpio_config(&io);
    bool down = false;
    int stable = 0;
    for (;;) {
        bool now = gpio_get_level(BOOT_BUTTON) == 0;
        if (now != down) {
            if (++stable >= 3) { // 30 ms debounce
                down = now;
                stable = 0;
                app_post(down ? EV_PTT_DOWN : EV_PTT_UP, 0, NULL, 0);
            }
        } else {
            stable = 0;
        }
        vTaskDelay(pdMS_TO_TICKS(10));
    }
}

void app_main(void)
{
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    ESP_ERROR_CHECK(err);

    s_events = xQueueCreate(24, sizeof(app_event_t));
    // Start from a random turn so replies meant for an earlier boot never match.
    s_turn = (uint16_t)(esp_random() | 1);

    if (bsp_display_start() == NULL) {
        ESP_LOGE(TAG, "display init failed");
    }
    bsp_display_brightness_set(80);
    ui_init();
    ui_set_question("");
    ui_set_answer("Starting...", false);

    if (audio_init(on_mic_frame) != ESP_OK) {
        ui_set_answer("Audio codec not found. Check the board and reflash.", true);
    }
    ble_link_init();
    vTaskDelay(pdMS_TO_TICKS(300)); // let the host sync so the name is known
    show_link();
    enter(ST_OFFLINE);
    ui_set_answer(ble_link_has_bond() ? "Open SmartConvo on your phone to connect."
                                      : "Open SmartConvo on your phone, tap the companion icon and choose Pair.",
                  false);

    xTaskCreate(button_task, "button", 3072, NULL, 5, NULL);

    app_event_t ev;
    for (;;) {
        if (xQueueReceive(s_events, &ev, pdMS_TO_TICKS(100)) == pdTRUE) handle(&ev);
        tick();
    }
}
