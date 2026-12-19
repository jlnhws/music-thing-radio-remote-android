# music-thing-radio-remote-android

An Android app that turns a phone into a Radio Remote (the 8mu-based controller) for Music Thing Radio Music mk2. No root needed.

Unofficial. Not affiliated with or endorsed by Music Thing Modular. "Music Thing", "8mu", "Radio Music" and "Radio Remote" are theirs.

Radio Music doesn't check which device is plugged in. It only needs something that speaks the 8mu protocol over USB MIDI, so the phone can act as one.

## Install

```
cd android && ./gradlew assembleDebug   # needs JDK 17
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Use

Plug the phone into the module. USB has to be in MIDI mode; if it isn't, the app tells you and takes you to the right settings screen. The top bar shows "connected" once the module is talking to the app.

The volume keys can trigger the panel buttons (play and gyro by default). Layout, haptics, volume keys and gyro sensitivity are under settings.

## More

- [8mu.md](8mu.md): what the 8mu sends and receives
- [radio-music.md](radio-music.md): what Radio Music mk2 actually reads, from the firmware
- `web/radio-music-sim.html`: a fake Radio Music for testing in Chrome on a computer
- Logs: `adb logcat -s 8mu`

Not tested on a real module yet. The phone will probably try to charge from the Eurorack 5V rail, so keep an eye on that.
