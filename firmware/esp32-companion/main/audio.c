#include <string.h>

#include "audio.h"

#include "adpcm.h"
#include "app.h"
#include "bsp/esp-bsp.h"
#include "driver/i2s_std.h"
#include "esp_check.h"
#include "esp_codec_dev.h"
#include "esp_codec_dev_defaults.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "proto.h"

static const char *TAG = "audio";

#define SPEAKER_VOLUME 80
#define MIC_GAIN_DB 30.0f
#define MAX_BLOCK_DATA 236
#define MAX_BLOCK_SAMPLES (1 + 2 * MAX_BLOCK_DATA)
// Answer audio is kept as received (ADPCM, 4:1) with a 2-byte length per block.
// 640 KB holds about 80 s of speech at 16 kHz.
#define PLAY_BUF_BYTES (640 * 1024)
#define PREBUFFER_SAMPLES (SC_SAMPLE_RATE / 4)

static esp_codec_dev_handle_t s_codec;
static i2s_chan_handle_t s_tx, s_rx;
static audio_frame_cb_t s_on_frame;

// ---- capture state (app task writes, capture task reads)
static volatile bool s_rec_on;
static volatile uint16_t s_rec_turn;
static volatile size_t s_rec_block;
static volatile uint16_t s_rec_frames;
static int64_t s_rec_started_us;
static SemaphoreHandle_t s_rec_idle;    // given by the capture task when it is not inside a block
static TaskHandle_t s_capture_task;

// ---- playback state (BLE host task produces, playback task consumes)
static uint8_t *s_play_buf;
static volatile uint32_t s_play_write;  // bytes appended
static volatile uint32_t s_play_read;   // bytes consumed
static volatile uint32_t s_play_samples_in;
static volatile bool s_play_complete;
static volatile bool s_play_active;
static volatile uint16_t s_play_turn;
static volatile uint16_t s_play_next_seq;
static volatile uint32_t s_play_gen;
static TaskHandle_t s_play_task;

static esp_err_t codec_init(void)
{
    ESP_RETURN_ON_ERROR(bsp_i2c_init(), TAG, "i2c");

    i2s_chan_config_t chan_cfg = I2S_CHANNEL_DEFAULT_CONFIG(CONFIG_BSP_I2S_NUM, I2S_ROLE_MASTER);
    chan_cfg.auto_clear = true;
    ESP_RETURN_ON_ERROR(i2s_new_channel(&chan_cfg, &s_tx, &s_rx), TAG, "i2s channel");
    const i2s_std_config_t i2s_cfg = {
        .clk_cfg = I2S_STD_CLK_DEFAULT_CONFIG(SC_SAMPLE_RATE),
        .slot_cfg = I2S_STD_PHILIP_SLOT_DEFAULT_CONFIG(I2S_DATA_BIT_WIDTH_16BIT, I2S_SLOT_MODE_MONO),
        .gpio_cfg = {
            .mclk = BSP_I2S_MCLK,
            .bclk = BSP_I2S_SCLK,
            .ws = BSP_I2S_LCLK,
            .dout = BSP_I2S_DOUT,
            .din = BSP_I2S_DSIN,
        },
    };
    ESP_RETURN_ON_ERROR(i2s_channel_init_std_mode(s_tx, &i2s_cfg), TAG, "i2s tx");
    ESP_RETURN_ON_ERROR(i2s_channel_init_std_mode(s_rx, &i2s_cfg), TAG, "i2s rx");

    audio_codec_i2s_cfg_t data_cfg = {.port = CONFIG_BSP_I2S_NUM, .tx_handle = s_tx, .rx_handle = s_rx};
    const audio_codec_data_if_t *data_if = audio_codec_new_i2s_data(&data_cfg);
    const audio_codec_gpio_if_t *gpio_if = audio_codec_new_gpio();
    audio_codec_i2c_cfg_t i2c_cfg = {.port = BSP_I2C_NUM, .addr = ES8311_CODEC_DEFAULT_ADDR, .bus_handle = bsp_i2c_get_handle()};
    const audio_codec_ctrl_if_t *ctrl_if = audio_codec_new_i2c_ctrl(&i2c_cfg);
    ESP_RETURN_ON_FALSE(data_if && gpio_if && ctrl_if, ESP_ERR_NO_MEM, TAG, "codec interfaces");

    // One ES8311 device for both directions, as in Waveshare's own firmware for this board.
    es8311_codec_cfg_t es_cfg = {
        .ctrl_if = ctrl_if,
        .gpio_if = gpio_if,
        .codec_mode = ESP_CODEC_DEV_WORK_MODE_BOTH,
        .pa_pin = BSP_POWER_AMP_IO,
        .pa_reverted = false,
        .master_mode = false,
        .use_mclk = true,
        .digital_mic = false,
        .hw_gain = {.pa_voltage = 5.0, .codec_dac_voltage = 3.3},
    };
    const audio_codec_if_t *es = es8311_codec_new(&es_cfg);
    ESP_RETURN_ON_FALSE(es, ESP_ERR_NO_MEM, TAG, "es8311");
    esp_codec_dev_cfg_t dev_cfg = {.dev_type = ESP_CODEC_DEV_TYPE_IN_OUT, .codec_if = es, .data_if = data_if};
    s_codec = esp_codec_dev_new(&dev_cfg);
    ESP_RETURN_ON_FALSE(s_codec, ESP_ERR_NO_MEM, TAG, "codec dev");

    esp_codec_dev_sample_info_t fs = {.sample_rate = SC_SAMPLE_RATE, .channel = 1, .bits_per_sample = 16};
    ESP_RETURN_ON_FALSE(esp_codec_dev_open(s_codec, &fs) == ESP_CODEC_DEV_OK, ESP_FAIL, TAG, "codec open");
    esp_codec_dev_set_in_gain(s_codec, MIC_GAIN_DB);
    esp_codec_dev_set_out_vol(s_codec, SPEAKER_VOLUME);
    esp_codec_dev_set_out_mute(s_codec, false);
    return ESP_OK;
}

// ------------------------------------------------------------------ capture

static void capture_task(void *arg)
{
    static int16_t pcm[MAX_BLOCK_SAMPLES];
    static uint8_t frame[SC_AUDIO_HEADER + ADPCM_HEADER_BYTES + MAX_BLOCK_DATA];
    adpcm_state_t st = {0};
    for (;;) {
        if (!s_rec_on) {
            xSemaphoreGive(s_rec_idle);
            ulTaskNotifyTake(pdTRUE, portMAX_DELAY);
            xSemaphoreTake(s_rec_idle, 0);
            st.index = 0;
            continue;
        }
        const size_t data = s_rec_block;
        const size_t n = adpcm_samples_for(data);
        if (esp_codec_dev_read(s_codec, pcm, n * sizeof(int16_t)) != ESP_CODEC_DEV_OK) {
            vTaskDelay(pdMS_TO_TICKS(5));
            continue;
        }
        if (!s_rec_on) continue; // released while reading: drop the partial block
        sc_put_u16(frame, s_rec_turn);
        sc_put_u16(frame + 2, s_rec_frames);
        adpcm_encode_block(&st, pcm, data, frame + SC_AUDIO_HEADER);
        s_on_frame(frame, SC_AUDIO_HEADER + ADPCM_HEADER_BYTES + data);
        s_rec_frames++;
    }
}

void audio_record_start(uint16_t turn, size_t block_data_bytes)
{
    audio_play_stop();
    if (block_data_bytes > MAX_BLOCK_DATA) block_data_bytes = MAX_BLOCK_DATA;
    if (block_data_bytes < 16) block_data_bytes = 16;
    s_rec_turn = turn;
    s_rec_block = block_data_bytes;
    s_rec_frames = 0;
    s_rec_started_us = esp_timer_get_time();
    s_rec_on = true;
    xTaskNotifyGive(s_capture_task);
}

uint16_t audio_record_stop(uint32_t *duration_ms)
{
    if (s_rec_on) {
        s_rec_on = false;
        // Wait for the capture task to finish the block in flight, so every frame
        // goes out before TALK_END.
        if (xSemaphoreTake(s_rec_idle, pdMS_TO_TICKS(200)) == pdTRUE) xSemaphoreGive(s_rec_idle);
    }
    if (duration_ms) *duration_ms = (uint32_t)((esp_timer_get_time() - s_rec_started_us) / 1000);
    return s_rec_frames;
}

bool audio_recording(void) { return s_rec_on; }

// ------------------------------------------------------------------ playback

void audio_play_begin(uint16_t turn, uint32_t total_samples)
{
    (void)total_samples;
    s_play_active = false;
    s_play_gen++;
    s_play_turn = turn;
    s_play_next_seq = 0;
    s_play_write = 0;
    s_play_read = 0;
    s_play_samples_in = 0;
    s_play_complete = false;
    s_play_active = true;
    xTaskNotifyGive(s_play_task);
}

void audio_play_frame(const uint8_t *frame, size_t len)
{
    if (!s_play_active || s_play_complete || len < SC_AUDIO_HEADER + ADPCM_HEADER_BYTES) return;
    if (sc_get_u16(frame) != s_play_turn) return;
    const size_t block = len - SC_AUDIO_HEADER;
    if (block > ADPCM_HEADER_BYTES + MAX_BLOCK_DATA) return;
    const uint32_t w = s_play_write;
    if (w + 2 + block > PLAY_BUF_BYTES) return; // answer longer than the buffer: the rest is dropped
    s_play_buf[w] = (uint8_t)(block & 0xff);
    s_play_buf[w + 1] = (uint8_t)(block >> 8);
    memcpy(s_play_buf + w + 2, frame + SC_AUDIO_HEADER, block);
    s_play_next_seq = sc_get_u16(frame + 2) + 1;
    s_play_samples_in += adpcm_samples_for(block - ADPCM_HEADER_BYTES);
    __atomic_store_n(&s_play_write, w + 2 + block, __ATOMIC_RELEASE);
}

void audio_play_end(uint16_t turn)
{
    if (s_play_active && turn == s_play_turn) s_play_complete = true;
}

void audio_play_stop(void)
{
    s_play_active = false;
    s_play_gen++;
}

bool audio_playing(void) { return s_play_active; }

static void play_task(void *arg)
{
    static int16_t pcm[MAX_BLOCK_SAMPLES];
    for (;;) {
        ulTaskNotifyTake(pdTRUE, portMAX_DELAY);
        const uint32_t gen = s_play_gen;
        const uint16_t turn = s_play_turn;
        // Prebuffer a quarter second (or the whole answer if it is shorter).
        while (s_play_active && gen == s_play_gen && !s_play_complete && s_play_samples_in < PREBUFFER_SAMPLES) {
            vTaskDelay(pdMS_TO_TICKS(10));
        }
        bool finished = false;
        while (s_play_active && gen == s_play_gen) {
            const uint32_t w = __atomic_load_n(&s_play_write, __ATOMIC_ACQUIRE);
            uint32_t r = s_play_read;
            if (r + 2 > w) {
                if (s_play_complete) { finished = true; break; }
                vTaskDelay(pdMS_TO_TICKS(5)); // waiting for the phone
                continue;
            }
            const size_t block = s_play_buf[r] | (s_play_buf[r + 1] << 8);
            const size_t n = adpcm_decode_block(s_play_buf + r + 2, block, pcm, MAX_BLOCK_SAMPLES);
            s_play_read = r + 2 + block;
            if (n) esp_codec_dev_write(s_codec, pcm, n * sizeof(int16_t));
        }
        if (finished && gen == s_play_gen) {
            // Flush the DMA tail with a little silence so the last word is not clipped.
            memset(pcm, 0, sizeof(pcm));
            esp_codec_dev_write(s_codec, pcm, sizeof(pcm));
            s_play_active = false;
            app_post(EV_PLAYBACK_DONE, turn, NULL, 0);
        }
    }
}

esp_err_t audio_init(audio_frame_cb_t on_frame)
{
    s_on_frame = on_frame;
    s_play_buf = heap_caps_malloc(PLAY_BUF_BYTES, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    ESP_RETURN_ON_FALSE(s_play_buf, ESP_ERR_NO_MEM, TAG, "playback buffer");
    s_rec_idle = xSemaphoreCreateBinary();
    ESP_RETURN_ON_ERROR(codec_init(), TAG, "codec");
    xTaskCreatePinnedToCore(capture_task, "mic", 6144, NULL, 6, &s_capture_task, 1);
    xTaskCreatePinnedToCore(play_task, "spk", 6144, NULL, 6, &s_play_task, 1);
    ESP_LOGI(TAG, "audio ready, %d Hz mono", SC_SAMPLE_RATE);
    return ESP_OK;
}
