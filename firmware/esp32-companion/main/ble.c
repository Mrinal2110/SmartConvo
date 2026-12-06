#include <stdio.h>
#include <string.h>

#include "ble.h"

#include "app.h"
#include "audio.h"
#include "esp_log.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "host/ble_hs.h"
#include "host/util/util.h"
#include "nimble/nimble_port.h"
#include "nimble/nimble_port_freertos.h"
#include "proto.h"
#include "services/gap/ble_svc_gap.h"
#include "services/gatt/ble_svc_gatt.h"

static const char *TAG = "ble";

#define PAIRING_WINDOW_US (120LL * 1000 * 1000)

static const ble_uuid128_t UUID_SERVICE = SC_UUID128(SC_UUID_SERVICE);
static const ble_uuid128_t UUID_CONTROL = SC_UUID128(SC_UUID_CONTROL);
static const ble_uuid128_t UUID_AUDIO_UP = SC_UUID128(SC_UUID_AUDIO_UP);
static const ble_uuid128_t UUID_AUDIO_DOWN = SC_UUID128(SC_UUID_AUDIO_DOWN);
static const ble_uuid128_t UUID_INFO = SC_UUID128(SC_UUID_INFO);

static uint16_t s_ctrl_handle, s_up_handle;
static uint16_t s_conn = BLE_HS_CONN_HANDLE_NONE;
static uint8_t s_own_addr_type;
static volatile bool s_secure, s_ready, s_ctrl_sub, s_up_sub;
static volatile int64_t s_pairing_until;
static volatile bool s_new_pairing;
static char s_name[24] = "SmartConvo";

static void advertise(void);

// ------------------------------------------------------------------ helpers

static bool link_secure(uint16_t conn)
{
    struct ble_gap_conn_desc d;
    if (ble_gap_conn_find(conn, &d) != 0) return false;
    return d.sec_state.encrypted && d.sec_state.authenticated && d.sec_state.bonded;
}

static int bond_count(void)
{
    int n = 0;
    ble_addr_t peers[CONFIG_BT_NIMBLE_MAX_BONDS];
    if (ble_store_util_bonded_peers(peers, &n, CONFIG_BT_NIMBLE_MAX_BONDS) != 0) return 0;
    return n;
}

bool ble_link_has_bond(void) { return bond_count() > 0; }

static bool pairing_allowed(void)
{
    return bond_count() == 0 || esp_timer_get_time() < s_pairing_until;
}

void ble_link_pairing_mode(void)
{
    s_pairing_until = esp_timer_get_time() + PAIRING_WINDOW_US;
    ESP_LOGI(TAG, "pairing mode for 2 minutes");
}

/** After a new phone pairs, it becomes the only one this device talks to. */
static void keep_only_peer(const ble_addr_t *keep)
{
    int n = 0;
    ble_addr_t peers[CONFIG_BT_NIMBLE_MAX_BONDS];
    if (ble_store_util_bonded_peers(peers, &n, CONFIG_BT_NIMBLE_MAX_BONDS) != 0) return;
    for (int i = 0; i < n; i++) {
        if (ble_addr_cmp(&peers[i], keep) != 0) ble_store_util_delete_peer(&peers[i]);
    }
}

bool ble_link_ready(void) { return s_conn != BLE_HS_CONN_HANDLE_NONE && s_secure && s_ready; }

size_t ble_link_block_bytes(void)
{
    if (s_conn == BLE_HS_CONN_HANDLE_NONE) return 0;
    int mtu = ble_att_mtu(s_conn);
    int bytes = mtu - 3 - SC_AUDIO_HEADER - 4;
    if (bytes > 236) bytes = 236;
    return bytes > 0 ? (size_t)bytes : 0;
}

const char *ble_link_name(void) { return s_name; }

static int notify(uint16_t handle, const uint8_t *data, size_t len)
{
    for (int attempt = 0; attempt < 40; attempt++) {
        const uint16_t conn = s_conn;
        if (conn == BLE_HS_CONN_HANDLE_NONE || !s_secure) return BLE_HS_ENOTCONN;
        struct os_mbuf *om = ble_hs_mbuf_from_flat(data, len);
        if (om == NULL) {
            vTaskDelay(pdMS_TO_TICKS(5));
            continue;
        }
        int rc = ble_gatts_notify_custom(conn, handle, om); // consumes om
        if (rc == 0) return 0;
        if (rc != BLE_HS_ENOMEM && rc != BLE_HS_EBUSY) return rc;
        vTaskDelay(pdMS_TO_TICKS(5));
    }
    return BLE_HS_ENOMEM;
}

int ble_link_send_ctrl(uint8_t type, uint16_t turn, const uint8_t *payload, size_t len)
{
    if (!s_ctrl_sub) return BLE_HS_ENOTCONN;
    uint8_t buf[SC_CTRL_HEADER + SC_CTRL_MAX_PAYLOAD];
    if (len > SC_CTRL_MAX_PAYLOAD) len = SC_CTRL_MAX_PAYLOAD;
    buf[0] = type;
    sc_put_u16(buf + 1, turn);
    if (len) memcpy(buf + SC_CTRL_HEADER, payload, len);
    return notify(s_ctrl_handle, buf, SC_CTRL_HEADER + len);
}

int ble_link_send_audio(const uint8_t *frame, size_t len)
{
    if (!s_up_sub) return BLE_HS_ENOTCONN;
    return notify(s_up_handle, frame, len);
}

// ------------------------------------------------------------------ GATT

static int read_flat(struct os_mbuf *om, uint8_t *buf, size_t cap, uint16_t *out_len)
{
    uint16_t len = OS_MBUF_PKTLEN(om);
    if (len > cap) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
    return ble_hs_mbuf_to_flat(om, buf, cap, out_len) == 0 ? 0 : BLE_ATT_ERR_UNLIKELY;
}

/** Messages that must be handled in order with the audio frames are applied here, in the host task. */
static void handle_control(const uint8_t *msg, size_t len)
{
    const uint8_t type = msg[0];
    const uint16_t turn = sc_get_u16(msg + 1);
    switch (type) {
    case SC_MSG_READY:
        s_ready = true;
        app_post(EV_LINK_UP, 0, NULL, 0);
        return;
    case SC_MSG_UNPAIR: {
        struct ble_gap_conn_desc d;
        if (ble_gap_conn_find(s_conn, &d) == 0) {
            ble_store_util_delete_peer(&d.peer_id_addr);
            ble_gap_terminate(s_conn, BLE_ERR_REM_USER_CONN_TERM);
        }
        app_post(EV_UNPAIRED, 0, NULL, 0);
        return;
    }
    case SC_MSG_AUDIO_START:
        if (turn == app_current_turn() && len >= SC_CTRL_HEADER + 4) {
            audio_play_begin(turn, sc_get_u32(msg + SC_CTRL_HEADER));
        }
        break;
    case SC_MSG_AUDIO_END:
        audio_play_end(turn);
        break;
    default:
        break;
    }
    app_post(EV_CTRL, 0, msg, len);
}

static int gatt_access(uint16_t conn, uint16_t attr, struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    const uint16_t which = (uint16_t)(uintptr_t)arg;
    if (!link_secure(conn)) return BLE_ATT_ERR_INSUFFICIENT_AUTHEN;

    switch (ctxt->op) {
    case BLE_GATT_ACCESS_OP_READ_CHR:
        if (which == SC_UUID_INFO) {
            uint8_t info[2 + sizeof(FW_VERSION)] = {SC_PROTOCOL_VERSION, SC_MAX_QUESTION_SECONDS};
            memcpy(info + 2, FW_VERSION, sizeof(FW_VERSION) - 1);
            return os_mbuf_append(ctxt->om, info, 2 + sizeof(FW_VERSION) - 1) == 0 ? 0 : BLE_ATT_ERR_INSUFFICIENT_RES;
        }
        return BLE_ATT_ERR_READ_NOT_PERMITTED;

    case BLE_GATT_ACCESS_OP_WRITE_CHR: {
        uint8_t buf[SC_CTRL_HEADER + SC_CTRL_MAX_PAYLOAD + 8];
        uint16_t len = 0;
        int rc = read_flat(ctxt->om, buf, sizeof(buf), &len);
        if (rc) return rc;
        if (which == SC_UUID_AUDIO_DOWN) {
            audio_play_frame(buf, len);
            return 0;
        }
        if (which == SC_UUID_CONTROL) {
            if (len < SC_CTRL_HEADER) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
            handle_control(buf, len);
            return 0;
        }
        return BLE_ATT_ERR_WRITE_NOT_PERMITTED;
    }
    default:
        return BLE_ATT_ERR_UNLIKELY;
    }
}

static const struct ble_gatt_svc_def SERVICES[] = {
    {
        .type = BLE_GATT_SVC_TYPE_PRIMARY,
        .uuid = &UUID_SERVICE.u,
        .characteristics = (struct ble_gatt_chr_def[]){
            {
                .uuid = &UUID_CONTROL.u,
                .access_cb = gatt_access,
                .arg = (void *)(uintptr_t)SC_UUID_CONTROL,
                .flags = BLE_GATT_CHR_F_WRITE | BLE_GATT_CHR_F_WRITE_ENC | BLE_GATT_CHR_F_WRITE_AUTHEN | BLE_GATT_CHR_F_NOTIFY,
                .val_handle = &s_ctrl_handle,
            },
            {
                .uuid = &UUID_AUDIO_UP.u,
                .access_cb = gatt_access,
                .arg = (void *)(uintptr_t)SC_UUID_AUDIO_UP,
                .flags = BLE_GATT_CHR_F_NOTIFY,
                .val_handle = &s_up_handle,
            },
            {
                .uuid = &UUID_AUDIO_DOWN.u,
                .access_cb = gatt_access,
                .arg = (void *)(uintptr_t)SC_UUID_AUDIO_DOWN,
                .flags = BLE_GATT_CHR_F_WRITE_NO_RSP | BLE_GATT_CHR_F_WRITE_ENC | BLE_GATT_CHR_F_WRITE_AUTHEN,
            },
            {
                .uuid = &UUID_INFO.u,
                .access_cb = gatt_access,
                .arg = (void *)(uintptr_t)SC_UUID_INFO,
                .flags = BLE_GATT_CHR_F_READ | BLE_GATT_CHR_F_READ_ENC | BLE_GATT_CHR_F_READ_AUTHEN,
            },
            {0},
        },
    },
    {0},
};

// ------------------------------------------------------------------ GAP

static void link_lost(void)
{
    const bool was = s_conn != BLE_HS_CONN_HANDLE_NONE;
    s_conn = BLE_HS_CONN_HANDLE_NONE;
    s_secure = s_ready = s_ctrl_sub = s_up_sub = false;
    if (was) app_post(EV_LINK_DOWN, 0, NULL, 0);
}

static int gap_event(struct ble_gap_event *event, void *arg)
{
    switch (event->type) {
    case BLE_GAP_EVENT_CONNECT:
        if (event->connect.status != 0) {
            advertise();
            return 0;
        }
        s_conn = event->connect.conn_handle;
        s_secure = s_ready = s_ctrl_sub = s_up_sub = false;
        s_new_pairing = false;
        // Ask for encryption at once: a bonded phone resumes silently, a new one gets the passkey.
        ble_gap_security_initiate(s_conn);
        return 0;

    case BLE_GAP_EVENT_DISCONNECT:
        ESP_LOGI(TAG, "disconnected, reason 0x%x", event->disconnect.reason);
        link_lost();
        advertise();
        return 0;

    case BLE_GAP_EVENT_ADV_COMPLETE:
        if (s_conn == BLE_HS_CONN_HANDLE_NONE) advertise();
        return 0;

    case BLE_GAP_EVENT_PASSKEY_ACTION: {
        if (!pairing_allowed()) {
            ESP_LOGW(TAG, "pairing refused: not in pairing mode");
            ble_gap_terminate(event->passkey.conn_handle, BLE_ERR_AUTH_FAIL);
            app_post(EV_PAIRING_DONE, 0, NULL, 0);
            return 0;
        }
        if (event->passkey.params.action == BLE_SM_IOACT_DISP) {
            struct ble_sm_io io = {.action = BLE_SM_IOACT_DISP, .passkey = esp_random() % 1000000};
            s_new_pairing = true;
            app_post(EV_PASSKEY, io.passkey, NULL, 0);
            ble_sm_inject_io(event->passkey.conn_handle, &io);
        } else {
            // Only passkey display is offered; anything else would skip MITM protection.
            ble_gap_terminate(event->passkey.conn_handle, BLE_ERR_AUTH_FAIL);
        }
        return 0;
    }

    case BLE_GAP_EVENT_ENC_CHANGE: {
        s_secure = event->enc_change.status == 0 && link_secure(event->enc_change.conn_handle);
        if (s_new_pairing) {
            app_post(EV_PAIRING_DONE, s_secure ? 1 : 0, NULL, 0);
            if (s_secure) {
                struct ble_gap_conn_desc d;
                if (ble_gap_conn_find(event->enc_change.conn_handle, &d) == 0) keep_only_peer(&d.peer_id_addr);
                s_pairing_until = 0;
            }
            s_new_pairing = false;
        }
        if (!s_secure) {
            ESP_LOGW(TAG, "link not secure (status %d), dropping", event->enc_change.status);
            ble_gap_terminate(event->enc_change.conn_handle, BLE_ERR_AUTH_FAIL);
        }
        return 0;
    }

    case BLE_GAP_EVENT_REPEAT_PAIRING: {
        // The phone lost its keys (app reinstalled or "forget device"): pair again from scratch.
        struct ble_gap_conn_desc d;
        if (!pairing_allowed()) return BLE_GAP_REPEAT_PAIRING_IGNORE;
        if (ble_gap_conn_find(event->repeat_pairing.conn_handle, &d) == 0) ble_store_util_delete_peer(&d.peer_id_addr);
        return BLE_GAP_REPEAT_PAIRING_RETRY;
    }

    case BLE_GAP_EVENT_SUBSCRIBE:
        if (event->subscribe.attr_handle == s_ctrl_handle) s_ctrl_sub = event->subscribe.cur_notify;
        if (event->subscribe.attr_handle == s_up_handle) s_up_sub = event->subscribe.cur_notify;
        return 0;

    case BLE_GAP_EVENT_MTU:
        ESP_LOGI(TAG, "mtu %d", event->mtu.value);
        return 0;

    default:
        return 0;
    }
}

static void advertise(void)
{
    struct ble_hs_adv_fields adv = {0};
    adv.flags = BLE_HS_ADV_F_DISC_GEN | BLE_HS_ADV_F_BREDR_UNSUP;
    adv.uuids128 = &UUID_SERVICE;
    adv.num_uuids128 = 1;
    adv.uuids128_is_complete = 1;
    int rc = ble_gap_adv_set_fields(&adv);
    if (rc) ESP_LOGE(TAG, "adv fields %d", rc);

    struct ble_hs_adv_fields rsp = {0};
    rsp.name = (const uint8_t *)s_name;
    rsp.name_len = strlen(s_name);
    rsp.name_is_complete = 1;
    rc = ble_gap_adv_rsp_set_fields(&rsp);
    if (rc) ESP_LOGE(TAG, "scan response %d", rc);

    struct ble_gap_adv_params params = {0};
    params.conn_mode = BLE_GAP_CONN_MODE_UND;
    params.disc_mode = BLE_GAP_DISC_MODE_GEN;
    params.itvl_min = BLE_GAP_ADV_ITVL_MS(100);
    params.itvl_max = BLE_GAP_ADV_ITVL_MS(150);
    rc = ble_gap_adv_start(s_own_addr_type, NULL, BLE_HS_FOREVER, &params, gap_event, NULL);
    if (rc && rc != BLE_HS_EALREADY) ESP_LOGE(TAG, "adv start %d", rc);
}

static void on_sync(void)
{
    ble_hs_util_ensure_addr(0);
    ble_hs_id_infer_auto(0, &s_own_addr_type);
    uint8_t addr[6] = {0};
    ble_hs_id_copy_addr(s_own_addr_type, addr, NULL);
    snprintf(s_name, sizeof(s_name), "SmartConvo-%02X%02X", addr[1], addr[0]);
    ble_svc_gap_device_name_set(s_name);
    ESP_LOGI(TAG, "advertising as %s", s_name);
    advertise();
}

static void on_reset(int reason) { ESP_LOGW(TAG, "host reset %d", reason); }

static void host_task(void *param)
{
    nimble_port_run();
    nimble_port_freertos_deinit();
}

void ble_store_config_init(void);

void ble_link_init(void)
{
    ESP_ERROR_CHECK(nimble_port_init());
    ble_hs_cfg.sync_cb = on_sync;
    ble_hs_cfg.reset_cb = on_reset;
    ble_hs_cfg.store_status_cb = ble_store_util_status_rr;
    ble_hs_cfg.sm_io_cap = BLE_SM_IO_CAP_DISP_ONLY;
    ble_hs_cfg.sm_bonding = 1;
    ble_hs_cfg.sm_mitm = 1;
    ble_hs_cfg.sm_sc = 1;
    ble_hs_cfg.sm_our_key_dist = BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID;
    ble_hs_cfg.sm_their_key_dist = BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID;

    ble_svc_gap_init();
    ble_svc_gatt_init();
    ESP_ERROR_CHECK(ble_gatts_count_cfg(SERVICES));
    ESP_ERROR_CHECK(ble_gatts_add_svcs(SERVICES));
    ble_att_set_preferred_mtu(247);
    ble_store_config_init();
    nimble_port_freertos_init(host_task);
}
