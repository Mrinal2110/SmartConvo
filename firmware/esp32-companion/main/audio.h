// Microphone capture and answer playback through the ES8311 codec, 16 kHz mono.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include "esp_err.h"

/** Called from the capture task with one encoded frame: [turn][seq][ADPCM block]. */
typedef void (*audio_frame_cb_t)(const uint8_t *frame, size_t len);

esp_err_t audio_init(audio_frame_cb_t on_frame);

/** Start streaming the microphone for `turn` in blocks of `block_data_bytes` ADPCM bytes. */
void audio_record_start(uint16_t turn, size_t block_data_bytes);
/** Stop and wait until the last frame was handed to the callback. Returns frames sent. */
uint16_t audio_record_stop(uint32_t *duration_ms);
bool audio_recording(void);

/** Answer playback. Safe to call from the BLE host task; frames for other turns are ignored. */
void audio_play_begin(uint16_t turn, uint32_t total_samples);
void audio_play_frame(const uint8_t *frame, size_t len);
void audio_play_end(uint16_t turn);
void audio_play_stop(void);
bool audio_playing(void);
