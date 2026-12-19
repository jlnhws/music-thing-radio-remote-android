# 8mu protocol

Taken from the [8mu firmware source](https://github.com/TomWhitwell/8mu_Public) (`Firmware_v1/8mu`, v1.5.2). The v2 (RP2040) source isn't public yet, but v1.5.2 is described as a port of it with the same protocol.

## USB

Class-compliant USB MIDI 1.0 with one cable in and out. The device name is "Music Thing 8mu" and the serial number ends in `-8MU`. The 16n editor auto-selects devices matching `/16n|8mu|Music Thing/i`; anything else can be picked by hand.

## Output

| Control | Index | Default | Notes |
|---|---|---|---|
| Faders 1–8 | 0–7 | ch 1, CC 34–41 | 0–127, sent on change. "Rotated" mode reverses order and value. |
| Gestures | 8–15 | ch 1, CC 42–49 | Lift front, lift back, lift right, lift left, rotate CW, rotate CCW, turn over, right way up |
| Buttons 1–4 | 0–3 | notes 36/48/60/72, velocity 64 | Note mode sends on/off. CC mode sends one CC on press. |

Gestures are sent continuously whenever they change. Lift gestures use the accelerometer (1 g = 127), rotation uses the gyro's Z axis (250 °/s = 127).

## Input

- Program change on ch 1 (0–7) switches bank and sends the config (`0x0F`).
- Note on/off on ch 1, notes 0–7, controls the LEDs.
- Everything else is passed through to the TRS output.

## SysEx

Format: `F0 7D 00 00 <cmd> ... F7`

| Cmd | Reply | Purpose |
|---|---|---|
| `1F` | `0F` + 116 bytes | Get config |
| `0E` + config | – | Write current bank and save |
| `21` | `20 06 01 05 02 20` | Heartbeat; also locks to bank 0 defaults |
| `12` | `12` + 8 bytes | Fader positions |
| `1D` | – | Bank 0 defaults and lock |
| `1A` | – | Factory reset |
| `30` / `31` | – | LED blink off / on |

The `0F` payload is `06 01 05 02` (version), 16 device bytes (0 fader LED, 1 accel LED, 2 rotated, 7 thru, 8 TRS A/B, 9–12 `SAMD` on v1, 15 bank), then 96 bank bytes (USB channels ×16, USB CCs ×16, TRS channels ×16, TRS CCs ×16, 4 USB buttons as channel/mode/a/b, 4 TRS buttons).

The editor also sends short messages `0D`/`0C`/`0B`, which the firmware ignores.
