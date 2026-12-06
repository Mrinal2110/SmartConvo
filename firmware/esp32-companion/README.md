# SmartConvo voice companion firmware

Firmware for the **Waveshare ESP32-S3-Touch-AMOLED-1.8** (ESP32-S3R8, 16 MB flash,
8 MB PSRAM, ES8311 codec with onboard mic and speaker, CO5300 AMOLED, CST820/FT3168 touch).

The phone is the brain. The device is only the voice:

* hold the on-screen button (or the BOOT button) and speak, release to send;
* the question streams to the phone over encrypted Bluetooth LE;
* the phone transcribes it, answers from your documents and speaks the answer back;
* the device plays the answer and shows a short version of it. Tap to stop it.

Sources, calculations and the full answer stay on the phone's Ask screen. Nothing needs
Wi-Fi or the internet. See [`docs/companion-protocol.md`](../../docs/companion-protocol.md).

## Flash a ready-made build (no tools to install)

1. Open the latest **ESP32 companion firmware** run in the repository's *Actions* tab
   and download the `smartconvo-companion-firmware` artifact. Unzip it.
2. Connect the board to your computer with a USB-C data cable.
3. Put it in download mode if the flasher can't find it: hold **BOOT**, tap **PWR**
   (or unplug and replug USB), then release **BOOT**.
4. In Chrome or Edge open <https://espressif.github.io/esptool-js/>, set the baud
   rate to 921600 and click **Connect**, then pick the board's serial port.
5. Add `smartconvo-companion-full.bin` at address **0x0** and click **Program**.
6. When it finishes, press **PWR** (or replug). The screen shows *Not paired* and the
   device name, for example `SmartConvo-1A2B`.

With Python instead of the browser:

```sh
pip install esptool
esptool.py --chip esp32s3 --baud 921600 write_flash 0x0 smartconvo-companion-full.bin
```

## Build from source

Needs ESP-IDF 5.5 ([install guide](https://docs.espressif.com/projects/esp-idf/en/v5.5/esp32s3/get-started/)).
The Waveshare board support package, LVGL and the codec driver are fetched by the
component manager on the first build.

```sh
cd firmware/esp32-companion
idf.py set-target esp32s3
idf.py build
idf.py -p <PORT> flash monitor      # PORT is e.g. COM5 or /dev/ttyACM0
```

## Pair with the phone

1. Install the SmartConvo APK (Android 13 or newer is needed for spoken questions)
   and open it.
2. Tap the Bluetooth icon at the top, then **Pair a companion**, and allow Bluetooth
   and microphone access. The microphone permission is for the phone's speech
   recognizer; nothing is recorded or kept.
3. Pick `SmartConvo-XXXX`. The device shows a 6-digit code; type it into the Android
   pairing dialog.
4. The device says *Connected* and *Hold to talk*. Ask a question.

To pair a different phone, tap the device screen while no phone is connected: pairing is
open for two minutes and the new phone replaces the old one. *Forget this companion* on
the phone removes the pairing on both sides.

## Using it

| On the device                         | What happens                                         |
|---------------------------------------|------------------------------------------------------|
| Hold the button, speak, release       | The question goes to the phone (15 s limit)          |
| Press while it is thinking            | Starts a new question; the old answer is dropped     |
| Tap while it is speaking              | Stops the answer                                     |
| Phone out of range                    | *Phone disconnected*; it reconnects by itself        |

The phone needs an **offline speech-recognition pack** and an **offline TTS voice** for
English. If the voice is missing, the device still shows the answer text.

## What to test on the real board

This firmware was written against the Waveshare board support package and built in CI,
but it has not yet run on hardware. Check, in order:

1. Screen and touch respond; BOOT also works as the talk button.
2. Pairing code appears and pairing succeeds; reconnect after power cycling both sides.
3. Mic level: speak at arm's length; if the transcript is poor, change `MIC_GAIN_DB`
   in `main/audio.c` (default 30 dB).
4. Speaker volume: `SPEAKER_VOLUME` in `main/audio.c` (0-100, default 80).
5. Phone side: confirm the recognizer uses the companion's audio, not the phone's own
   microphone (ask with the phone face down in another room).
6. Airplane mode on the phone with Bluetooth on: the whole loop still works.

## Layout

| File            | Role                                                       |
|-----------------|------------------------------------------------------------|
| `main/main.c`   | State machine: offline, idle, recording, waiting, playing   |
| `main/ble.c`    | NimBLE peripheral, GATT service, passkey pairing, bonds     |
| `main/audio.c`  | ES8311 at 16 kHz mono, mic capture, answer playback buffer  |
| `main/adpcm.c`  | IMA ADPCM, bit-exact with the phone (checked in CI)         |
| `main/ui.c`     | LVGL screen: status, question, answer, talk button, code    |
| `main/proto.h`  | Protocol constants shared with the phone                    |
