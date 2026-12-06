#include <stdio.h>

#include "ui.h"

#include "app.h"
#include "bsp/esp-bsp.h"
#include "lvgl.h"

#define COLOR_BG 0x000000
#define COLOR_TEXT 0xf5f5f5
#define COLOR_MUTED 0x9ca3af
#define COLOR_WARN 0xfbbf24

static lv_obj_t *s_link, *s_question, *s_answer_box, *s_answer, *s_btn, *s_btn_label, *s_btn_hint;
static lv_obj_t *s_pair, *s_pair_code;

static void btn_event(lv_event_t *e)
{
    switch (lv_event_get_code(e)) {
    case LV_EVENT_PRESSED:
        app_post(EV_PTT_DOWN, 0, NULL, 0);
        break;
    case LV_EVENT_RELEASED:
    case LV_EVENT_PRESS_LOST:
        app_post(EV_PTT_UP, 0, NULL, 0);
        break;
    default:
        break;
    }
}

static lv_obj_t *label(lv_obj_t *parent, const lv_font_t *font, uint32_t color)
{
    lv_obj_t *l = lv_label_create(parent);
    lv_obj_set_style_text_font(l, font, 0);
    lv_obj_set_style_text_color(l, lv_color_hex(color), 0);
    lv_label_set_text(l, "");
    return l;
}

void ui_init(void)
{
    bsp_display_lock(0);
    lv_obj_t *scr = lv_screen_active();
    lv_obj_set_style_bg_color(scr, lv_color_hex(COLOR_BG), 0);
    lv_obj_clear_flag(scr, LV_OBJ_FLAG_SCROLLABLE);

    s_link = label(scr, &lv_font_montserrat_16, COLOR_MUTED);
    lv_obj_align(s_link, LV_ALIGN_TOP_MID, 0, 20);

    s_question = label(scr, &lv_font_montserrat_16, COLOR_MUTED);
    lv_obj_set_width(s_question, 320);
    lv_label_set_long_mode(s_question, LV_LABEL_LONG_DOT);
    lv_obj_set_height(s_question, 42);
    lv_obj_align(s_question, LV_ALIGN_TOP_MID, 0, 52);

    s_answer_box = lv_obj_create(scr);
    lv_obj_set_size(s_answer_box, 336, 220);
    lv_obj_align(s_answer_box, LV_ALIGN_TOP_MID, 0, 98);
    lv_obj_set_style_bg_opa(s_answer_box, LV_OPA_TRANSP, 0);
    lv_obj_set_style_border_width(s_answer_box, 0, 0);
    lv_obj_set_style_pad_all(s_answer_box, 4, 0);
    lv_obj_set_scroll_dir(s_answer_box, LV_DIR_VER);

    s_answer = label(s_answer_box, &lv_font_montserrat_24, COLOR_TEXT);
    lv_obj_set_width(s_answer, 320);
    lv_label_set_long_mode(s_answer, LV_LABEL_LONG_WRAP);

    s_btn = lv_button_create(scr);
    lv_obj_set_size(s_btn, 320, 100);
    lv_obj_align(s_btn, LV_ALIGN_BOTTOM_MID, 0, -20);
    lv_obj_set_style_radius(s_btn, 50, 0);
    lv_obj_set_style_shadow_width(s_btn, 0, 0);
    lv_obj_add_event_cb(s_btn, btn_event, LV_EVENT_ALL, NULL);

    s_btn_label = label(s_btn, &lv_font_montserrat_24, 0xffffff);
    lv_obj_align(s_btn_label, LV_ALIGN_CENTER, 0, -12);
    s_btn_hint = label(s_btn, &lv_font_montserrat_16, 0xe5e7eb);
    lv_obj_align(s_btn_hint, LV_ALIGN_CENTER, 0, 18);

    // Pairing code overlay
    s_pair = lv_obj_create(scr);
    lv_obj_set_size(s_pair, LV_PCT(100), LV_PCT(100));
    lv_obj_set_style_bg_color(s_pair, lv_color_hex(0x0b1220), 0);
    lv_obj_set_style_border_width(s_pair, 0, 0);
    lv_obj_set_style_radius(s_pair, 0, 0);
    lv_obj_t *t = label(s_pair, &lv_font_montserrat_24, COLOR_TEXT);
    lv_label_set_text(t, "Pairing code");
    lv_obj_align(t, LV_ALIGN_CENTER, 0, -80);
    s_pair_code = label(s_pair, &lv_font_montserrat_40, 0x60a5fa);
    lv_obj_align(s_pair_code, LV_ALIGN_CENTER, 0, -20);
    lv_obj_t *h = label(s_pair, &lv_font_montserrat_16, COLOR_MUTED);
    lv_label_set_text(h, "Type this code on your phone\nwhen Android asks for it.");
    lv_obj_set_style_text_align(h, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_align(h, LV_ALIGN_CENTER, 0, 50);
    lv_obj_add_flag(s_pair, LV_OBJ_FLAG_HIDDEN);
    bsp_display_unlock();
}

void ui_set_link(const char *text, bool connected)
{
    bsp_display_lock(0);
    lv_label_set_text(s_link, text);
    lv_obj_set_style_text_color(s_link, lv_color_hex(connected ? 0x34d399 : COLOR_MUTED), 0);
    bsp_display_unlock();
}

void ui_set_button(ui_button_t state)
{
    static const struct {
        uint32_t color;
        const char *title;
        const char *hint;
    } LOOK[] = {
        [UI_BTN_OFFLINE] = {0x374151, "No phone", "Tap to pair a new phone"},
        [UI_BTN_PAIRING] = {0x1d4ed8, "Pairing on", "Open SmartConvo > Companion"},
        [UI_BTN_IDLE] = {0x2563eb, "Hold to talk", "Release to send"},
        [UI_BTN_LISTENING] = {0xdc2626, "Listening...", "Release to send"},
        [UI_BTN_THINKING] = {0xb45309, "Thinking...", "Hold to ask again"},
        [UI_BTN_SPEAKING] = {0x047857, "Speaking...", "Tap to stop"},
    };
    bsp_display_lock(0);
    lv_obj_set_style_bg_color(s_btn, lv_color_hex(LOOK[state].color), 0);
    lv_obj_set_style_bg_color(s_btn, lv_color_hex(LOOK[state].color), LV_STATE_PRESSED);
    lv_label_set_text(s_btn_label, LOOK[state].title);
    lv_label_set_text(s_btn_hint, LOOK[state].hint);
    bsp_display_unlock();
}

void ui_set_question(const char *text)
{
    bsp_display_lock(0);
    lv_label_set_text(s_question, text);
    bsp_display_unlock();
}

void ui_set_answer(const char *text, bool warn)
{
    bsp_display_lock(0);
    lv_label_set_text(s_answer, text);
    lv_obj_set_style_text_color(s_answer, lv_color_hex(warn ? COLOR_WARN : COLOR_TEXT), 0);
    lv_obj_scroll_to_y(s_answer_box, 0, LV_ANIM_OFF);
    bsp_display_unlock();
}

void ui_show_passkey(uint32_t passkey)
{
    char code[12];
    snprintf(code, sizeof(code), "%03lu %03lu", (unsigned long)(passkey / 1000), (unsigned long)(passkey % 1000));
    bsp_display_lock(0);
    lv_label_set_text(s_pair_code, code);
    lv_obj_clear_flag(s_pair, LV_OBJ_FLAG_HIDDEN);
    bsp_display_unlock();
}

void ui_hide_passkey(void)
{
    bsp_display_lock(0);
    lv_obj_add_flag(s_pair, LV_OBJ_FLAG_HIDDEN);
    bsp_display_unlock();
}
