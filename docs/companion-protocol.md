# SmartConvo companion protocol (v1)

The phone is the brain: documents, search, answer building, speech recognition and
speech synthesis all run on the phone, offline. The ESP32 companion is only the voice
medium: it captures the question with its microphone, streams it to the phone, plays
the spoken answer on its speaker and shows a short answer text on its screen.

Transport is Bluetooth Low Energy only. It needs no router, no internet and no Wi-Fi
setup, so the device keeps working in a shop with no network. Audio is IMA ADPCM at
16 kHz mono (64 kbit/s), well inside what BLE carries with a 247-byte MTU.

## Security

* LE Secure Connections with MITM protection and bonding.
* The device has a display and no keyboard (`DisplayOnly`). During pairing it shows a
  random 6-digit code on the AMOLED; the person types it into the Android pairing
  dialog. A phone that does not know the code cannot pair.
* Every SmartConvo characteristic requires an encrypted, authenticated link. The
  firmware also checks link security itself before accepting audio or commands.
* A device that already has a paired phone only accepts a new phone in *pairing mode*
  (tap the screen while no phone is connected). A new pairing replaces the old one.
* "Forget companion" on the phone sends `UNPAIR`; the device deletes that bond.
* Neither side stores audio. Question audio is discarded once transcribed; answer audio
  lives in RAM until it has been played.

## GATT layout

Base UUID `2b1exxxx-dec7-4409-b184-cf86134507f5`.

| UUID suffix | Name        | Properties                 | Direction       |
|-------------|-------------|----------------------------|-----------------|
| `0001`      | Service     |                            |                 |
| `0002`      | Control     | write, notify              | both            |
| `0003`      | Audio up    | notify                     | device → phone  |
| `0004`      | Audio down  | write without response     | phone → device  |
| `0005`      | Info        | read                       | device → phone  |

The device advertises the service UUID and the name `SmartConvo-XXXX`
(last two bytes of its Bluetooth address).

`Info` is `[protocol u8 = 1][max question seconds u8][firmware version, UTF-8]`.

All integers are little-endian.

## Turns

Every press of the talk button starts a new *turn* with a 16-bit id
(wrapping, never 0). Every control message and audio frame carries the turn id.
Each side drops anything whose turn is not the current one. This is how delayed or
duplicate replies are suppressed after a reconnect or after the person asks again
before the previous answer arrived.

## Control messages

`[type u8][turn u16][payload]`, at most 3 + 240 bytes.

Device → phone (notify):

| Type | Name          | Payload                                      |
|------|---------------|----------------------------------------------|
| 0x01 | TALK_START    | `[codec u8 = 1 (IMA ADPCM)][rate u16 = 16000]` |
| 0x02 | TALK_END      | `[frames u16][duration ms u16]`              |
| 0x03 | TALK_CANCEL   | none (press too short, too long or link lost) |
| 0x04 | PLAYBACK_DONE | none                                         |
| 0x05 | STOP          | none (person tapped to stop the answer)      |

Phone → device (write with response):

| Type | Name        | Payload                                         |
|------|-------------|-------------------------------------------------|
| 0x80 | READY       | `[protocol u8 = 1]` (turn = 0); phone is listening |
| 0x81 | STATUS      | `[state u8][UTF-8 text]` 1 = thinking, shows the transcript |
| 0x82 | ANSWER_TEXT | UTF-8, at most 240 bytes, cut on a word boundary |
| 0x83 | AUDIO_START | `[samples u32][rate u16 = 16000]`               |
| 0x84 | AUDIO_END   | `[frames u16]`                                  |
| 0x85 | ERROR       | UTF-8 message to show                           |
| 0x86 | UNPAIR      | none (turn = 0); device forgets this phone      |

## Audio frames

`[turn u16][seq u16][IMA ADPCM block]` on *Audio up* (notify) and *Audio down*
(write without response). `seq` starts at 0 for each turn.

An ADPCM block is self-contained:
`[first sample i16][step index u8][0]` followed by packed 4-bit codes, low nibble first.
A block with `n` data bytes decodes to `1 + 2n` samples. With a 247-byte MTU the block
has 236 data bytes, 473 samples, about 30 ms of audio.

## Flow

```
device                                   phone
  | press  TALK_START(t)  ------------->  |  start collecting
  |        audio frames(t) ------------>  |
  | release TALK_END(t)   ------------->  |  speech recognition on the phone
  |  <-------------  STATUS(t, "You: …")  |  answer engine on the phone
  |  <-------------  ANSWER_TEXT(t, …)    |  shown on the AMOLED
  |  <-------------  AUDIO_START(t)       |  TTS on the phone, resampled to 16 kHz
  |  <-------------  audio frames(t)      |
  |  <-------------  AUDIO_END(t)         |
  | PLAYBACK_DONE(t) ------------------>  |
```

The full answer, its sources and any calculation stay on the phone's Ask screen.

On disconnect the device stops recording or playing at once and shows
"Phone disconnected"; the phone shows that the companion is gone and that the
phone's own microphone still works.
