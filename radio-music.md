# Radio Music mk2 firmware

Firmware: [radio_music_v1.0.1.uf2](https://www.plus-minus.co.uk/radio_music_firmware/firmware_binaries/radio_music_v1.0.1.uf2)
SHA-256: `3add240067322dfef7f75dc70c185598a19332b7db50eb9d905feb80a91be847`

The binary isn't included here. To look at it yourself:

```
python3 scripts/uf2bin.py radio_music_v1.0.1.uf2 rm.bin   # 0x10000000..0x1003bd00
pip install capstone
python3 scripts/disasm.py rm.bin 0x10002a60 0x10002be0
```

It runs on an RP2040 using TinyUSB, with the native USB controller in host mode.

## No device filter

The mount callback at `0x10002a28` boils down to:

```c
if (!dev) { dev = addr; connected = 1; }
```

There are no vendor/product ID or name checks. The only USB ID in the binary is the module's own (`2e8a:10d8`, "Music Thing" / "Radio Music"). The `MusicTh` string is the SCSI inquiry for the SD card drive, not a device filter.

## Handshake

From rodata at `0x1002dfe8`:

```
F0 7D 00 00 21 F7   heartbeat (sent from ~0x10035038)
F0 7D 00 00 12 F7   request fader positions
```

- The reply is only checked for byte 4 being `0x20`; device index and version are ignored.
- The first `0x20` reply triggers the `0x12` request (`0x1000321c`).
- Every `0x20` resets a counter to 1200, probably a 1.2 s disconnect timeout.
- The `0x12` reply needs at least 13 bytes; bytes 5–12 are faders 1–8.

## Message parser (`0x10002a60`)

The status byte is masked with `0xF0`, so any MIDI channel works.

| Message | Effect |
|---|---|
| CC 34–41 | Faders: speed, speed range, start, end, mode, loop, tuner, pulse |
| CC 42–45 | Lift front/back/right/left. Only used while note 60 is held; computes front−back and right−left with smoothing. |
| CC 46–49 | Ignored |
| Note 36 | Sets a flag on note on, clears it on note off (pause) |
| Note 48 | Sets a flag and fires a trigger on note on, clears on note off (reset/play) |
| Note 60 | Enables motion while held (gyro) |
| Note 72 | Toggles on note on; note off is ignored (pulse) |
| Everything else | Ignored |

The behaviour of each note is clear from the code. The names in brackets are my reading of the Radio Remote panel.

## Emulator

`scripts/emulate.py` runs the real parser in Unicorn and feeds it the app's messages, printing what changes in the module's state and what it sends back:

```
pip install unicorn
python3 scripts/emulate.py rm.bin
```

`ProtocolTest.matches8muDefaults` checks that the app's bytes match the 8mu firmware's defaults, so together they cover app → 8mu → Radio Music.

Notable results: the parser never checks the heartbeat, so a plain MIDI controller sending these CCs and notes is accepted. When the 1.2 s timeout runs out, the module only releases pause and gyro.
