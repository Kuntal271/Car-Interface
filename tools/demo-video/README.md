# Demo video

A four-minute captioned video of Cockpit on a real drive: the car pulls away, Meg plays music, changes screens and volume, likes a song, seeks and shuffles. On the highway the coolant passes 105 °C and Cockpit warns. Meg finds a petrol pump, shows the music video, mutes and unmutes, and the car parks with the sensors showing.

The drive itself is scripted (`make_drive.py`): the app replays it through its debug replay hook, so every run looks the same.

## Record it

Run it with the head unit, or an Android Studio emulator at 1280x800 with hardware acceleration, connected over adb. It needs a debug build of Cockpit installed.

```bash
python3 tools/demo-video/record_demo.py
```

That writes `cockpit-demo.mp4` with the captions burned in, plus `cockpit-demo.srt`.

- **Sound:** with [scrcpy](https://github.com/Genymobile/scrcpy) installed, the recording is smooth and includes Meg's voice and the music (Android 11+). Without it, `adb shell screenrecord` records video only.
- **Phone scene:** `--call "Aarav"` adds a phone call. It places a real call to that contact and hangs up after about 8 s, so it is off by default.
- **Quick test:** `--limit 40` stops after 40 s.
- **Data source:** the script switches Cockpit to the simulator for the drive and puts your data source back afterwards.

Why not record it in a cloud container? The emulator needs hardware virtualization (KVM) to run at real speed. Without it, it draws about one frame per second.

## Without a device: the off-device film

`app/src/test/java/dev/kuntal/cockpit/film/DemoFilm.kt` renders the same tour frame by frame under Robolectric, from the
app's own code, replaying `drive.csv` (made by `make_drive.py`) and injecting Meg's lines as if heard. No sound, and other
apps (Maps, YouTube Music) are not shown. Needs ffmpeg on the PATH.

```bash
./gradlew :app:testDebugUnitTest --tests '*DemoFilm*' -PdemoFilm=/abs/path/film.mp4
```

`-PdemoFilmSeconds=20` renders only the start. It takes about 6 minutes for the full 236 s at 15 fps.
