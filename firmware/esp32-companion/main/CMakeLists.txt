idf_component_register(
    SRCS "main.c" "ui.c" "audio.c" "ble.c" "adpcm.c"
    INCLUDE_DIRS "."
    PRIV_REQUIRES bt nvs_flash esp_driver_gpio esp_timer
)
