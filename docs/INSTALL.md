# Installing Cockpit on the head unit

Cockpit is an ordinary Android app that offers itself as a Home (launcher) app. Installing it changes nothing on the unit's
system, and removing it brings the stock launcher straight back. **No root, no flashing, no firmware change.**

## 1. Build the APK

    tools/release.sh            # runs all unit tests, builds the minified release APK, prints path, size, sha256, signer

The result is `app/build/outputs/apk/release/app-release.apk` (about 2 MB). It is signed with the personal debug key:
fine for sideloading onto your own unit, not for any store. CI also builds a (larger, unminified) debug APK on every push;
download it from the workflow run's *Artifacts* if you do not want to build locally.

## 2. Get it onto the unit (pick what the unit allows)

- **USB stick / SD card:** copy the APK, open it with the unit's file manager, allow "install from this source" when asked.
- **adb over USB or Wi-Fi** (needs Developer options and USB debugging on the unit; whether the Palm Bay exposes them is
  still unknown, see "What I need from you" below):

      adb connect <unit-ip>:5555        # or plug in USB
      adb install -r app/build/outputs/apk/release/app-release.apk

Check that the checksum on the unit (or on the stick) matches the one `tools/release.sh` printed.

**Compile it ahead of time (adb only, one command, recommended):** a sideloaded APK is installed in the `verify` state, so the first
runs are interpreted and JIT-compiled while you watch (slow first frames, jank in the first minutes). Compile it once:

      adb shell cmd package compile -m speed -f dev.kuntal.cockpit

On the emulator this cut cold start from 364 ms to 281 ms (`tools/perf/coldstart.py`); a slow unit gains more. Repeat it after every
update (an install resets it). Without adb the system does the same on its own, but only during idle maintenance while charging, which a
head unit that switches off with the ignition may rarely reach.

## 3. Make it the Home app

Press the unit's Home button. Android asks which launcher to use: choose **Cockpit** and **Always**. Until you do, the stock
launcher stays the default and Cockpit is just an app in the app list.

**Going back to the stock launcher:** Android Settings > Apps > Cockpit > *Clear defaults* (or Uninstall). On the next Home
press the unit asks again. Nothing else was touched, so this always works.

**Untested on your unit:** on some head units the vendor launcher also takes part in the reversing-camera switch or the
hardware buttons. Those normally run in the unit's own services, not in the launcher, but if the camera or a button misbehaves
while Cockpit is Home, clear the default as above and tell me what happened.

## 4. First run on the unit

1. Open **Settings > About**. Note the version line, switch **Frame-time overlay** on.
2. Go to **Drive** and **Home** and watch the line along the bottom of the screen for a minute each:
   `p50 .. p99 .. max .. ms  >12 ms ..%  missed ..%  PASS|FAIL  Full|Light`.
   The gate is **p99 at or under 10 ms and no missed frames**. If more than 2 % of frames run over 12 ms for two separate 5 s windows in a
   row, the app drops live updates from 20 Hz to 10 Hz and animates the gauges at 30 fps by itself (`Light`) and returns when it recovers. Write the numbers
   into `docs/PERF.md`: they decide whether Compose is enough or the NDK path is needed.
3. **Settings > Display / Vehicle:** theme, 24 h clock, units, redline and shift-light settings.
   Themes has a look by day, one after sunset, or a new one each day. To use a picture of your own: tap **My picture** there, or in a browser or
   gallery press Share, choose Cockpit and tap **Make it my theme**. The picture stays on the unit.
4. Everything on the Drive screen is the built-in simulator until you pick a real source (next section).

## 5. Connect to the car

The app only ever sends the adapter's own `AT` setup commands and standard OBD-II **mode 01 reads**. A guard in the code
and its tests refuse anything else, so the app cannot write to the car's modules.

**Settings > Connections:**

- **OBD adapter, Bluetooth:** pair the ELM327 adapter in Android's Bluetooth settings first (button on the page), then choose
  it in the list. Classic Bluetooth (SPP) adapters only; BLE-only adapters are not supported yet.
- **OBD adapter, Wi-Fi:** join the adapter's own Wi-Fi network, then enter its address (most answer on `192.168.0.10`,
  port `35000`). While the unit is on that network it has no internet.
- The status line shows *Connected*, *Connecting...*, *Connection lost, retrying* (amber, retries after 1, 2, 4, 8, then every
  10 s) or *Simulated drive*. The top bar shows `OBD sim` while the simulator runs and plain `OBD` for a real adapter.

Idle-engine and parked checks first; do not fiddle with settings while driving.

## What works and what is not verified

| Area | State |
| --- | --- |
| UI, Settings, themes, units | Built and tested on the emulator |
| ELM327 over TCP, loss and automatic recovery | **Verified** against the ELM327 emulator from the Android emulator |
| ELM327 over Bluetooth | Built, **not verified** (needs a real adapter and unit) |
| Frame-time gate on the unit | **Not measured** (emulator timings do not apply) |
| Canbox data (doors, climate, steering wheel, radar) | **Not built**: the protocol dialect of this unit is unknown |
| Stock apps (Radio, Phone, Camera, CarPlay/Android Auto) | Launched from the dock by intent; not tried on the unit |

## What I need from you to continue

- A photo of the unit's **Settings > About** page, the **Canbox version string**, and whether **adb** can be enabled
  (Developer options). That decides the Canbox dialect, which gates the Car screen, doors/climate and the radar.
- The first on-unit frame-time numbers from step 4.

## Media access (Media card and screen)

Android lists other apps' media sessions only to an app with notification access. Grant it once, either on the unit
(Media screen -> "Allow access", or Settings -> Apps -> Special access -> Notification access -> Cockpit) or over adb:

    adb shell cmd notification allow_listener dev.kuntal.cockpit/dev.kuntal.cockpit.source.MediaListener

Cockpit reads no notifications; the listener only unlocks the session list.

## Songs and videos (YouTube Music and YouTube)

**Songs play behind Cockpit.** "Hey Meg, play Kesariya", or a search on the Media screen, ends on Cockpit's own Media screen (or
stays on Maps and music) with YouTube Music playing behind it. When YouTube Music is already the player and takes the search, nothing
opens at all. Otherwise its screen comes up for the few seconds it needs to find the song, and Cockpit comes back once it plays. Two
things to know:

- Cockpit may come back by itself only as the home app, or with "Display over other apps" allowed (Cockpit offers it once; later in
  Android's Settings -> Apps -> Cockpit). Without it YouTube Music stays in front until you go back.
- YouTube Music plays in the background with Premium only; the free version stops when its screen is hidden.

**Videos and "show YouTube Music"** are things to look at, so they open full screen, or in a window over Cockpit's content area with the
status bar and the dock still around it: Settings -> Display -> "Open videos in a window" (off by default). Samsung phones have such
windows (pop-up view). Android 11 on a head unit has them too (freeform) but leaves them off. Switch them on once, over adb (no root
needed), then reboot:

    adb shell settings put global enable_freeform_support 1
    adb shell settings put global force_resizable_activities 1     # lets apps that do not declare themselves resizable open in a window
    adb reboot

Without them, or when the system refuses the window for any reason, the apps open full screen. To undo: set both values back to 0 and
reboot.

**Nothing floats over Cockpit.** Every app and system page Cockpit opens (a dock or Home shortcut, Wi-Fi and Bluetooth from the quick
panel, a route or a call Meg hands over, an access page) asks for full screen, so one last used in a pop-up does not come back floating
over Cockpit. Only the window you switched on above, and side by side, are windows.

**Switch off picture-in-picture for YouTube and Maps.** When you go back to Cockpit, YouTube (a video playing) and Google Maps (while
navigating) shrink into a small picture-in-picture window that stays on top of Cockpit and of Meg. Cockpit cannot close it. Switch it
off once per app:

- On the unit or phone: Settings -> Apps -> (the three-dot menu or "Special access") -> Picture-in-picture -> YouTube: off, Maps: off.
  On a Samsung phone: Settings -> Apps -> the sort/filter icon or the three dots -> Special access -> Picture-in-picture.
- In YouTube itself: Settings -> General -> Picture-in-picture: off. In Maps: Settings -> Navigation settings -> Picture-in-picture: off.
- Over adb (no root), the same switches:

      adb shell appops set com.google.android.youtube PICTURE_IN_PICTURE ignore
      adb shell appops set com.google.android.apps.maps PICTURE_IN_PICTURE ignore

  `allow` instead of `ignore` turns it back on.

The Media screen also shows:

- **Video**: brings YouTube Music to the front (in the window when that is on). Switch Song / Video there; another app's
  video cannot be drawn inside Cockpit.
- **Get YouTube Music** (only while it is not installed): opens its Play Store page (the web page if there is no store).
  Cockpit never bundles or sideloads Google's apps.
- **Library** (a tab next to "Up next"): YouTube Music's playlists, mixes and downloads, read through its media browser
  service. YouTube Music decides which apps it shares this with (Google allowlists Android Auto and its own apps); if it
  refuses Cockpit, the tab is simply not there.

## Maps and music (the split screen)

The Maps button in the dock, Home's "Side by side" tile and shortcut, and "Hey Meg, split screen" (or "maps and music", "drive
mode") open Cockpit's own Maps and music screen. Nothing is opened in a window: both halves are drawn by Cockpit.

- **Map (left)**: a minimal grey map (Esri's free basemap, dark at night) that follows the car, turning so the road ahead points
  up once you move. The first time, tap "Allow location". Tiles are kept on the phone, so roads you have driven show with no
  signal. +/− zoom; "Google Maps" opens Maps itself.
- **Next turn**: while Google Maps navigates, its next turn shows on top: the arrow, the distance, the street and the ETA. It is
  read from the notification Maps shows while navigating, so it needs the same notification access the Media screen uses
  (Settings -> Apps -> Special access -> Notification access -> Cockpit). Maps keeps its own voice guidance and traffic.
- **Starting a route**: "Hey Meg, navigate to Indiranagar". Maps opens to start the route, and about 6 seconds later Cockpit
  comes back to the split screen while Maps guides in the background. Tapping the turn card opens Maps.
- **Music (right)**: what YouTube Music is playing, its progress, previous / play-pause / next, and the next song. "Open YouTube
  Music" starts it when nothing plays.

## Any two apps side by side

Other pairs (Spotify, Waze, …) still open as two apps.
Any two installed apps can share the screen: the left one gets 60 % of the content area (usually the map), the right one the rest,
and Cockpit's status bar and dock stay around them.

- **By touch**: Apps -> "Side by side", tap the left app (it is marked "Left"), then the right one. Tapping the left one again
  un-picks it; "Cancel" leaves without opening anything. The last pair is remembered and shown as one button ("Maps + YouTube
  Music") the next time, to open it again in one tap.
- **By voice**: "Open Maps and Spotify
  side by side", "split YouTube Music and Waze", "maps aur youtube music saath mein kholo" open those two; Meg finds them by the
  name on their icon.

How the system shows them depends on the device:

- **Head unit with freeform windows** (the two adb settings in "Songs and videos" above): two windows, exactly in the two halves.
- **Phones and tablets without freeform** (the S24 demo): the left app opens full screen and Android is asked to put the right one
  beside it (its own split screen). One UI and Android 12L+ usually honour that; if the system ignores it, the right app simply
  opens full screen, and the phone's own Recents -> split screen still works.
- An app that refuses to be resized, or whose task is already open full screen, may stay full screen until it is closed once.

## Your own Home screen

Home's three big tiles, its five shortcuts and its two small readings are yours to choose: Home -> "Edit Home" (or Settings ->
Home), tap a slot, pick what goes there. "Original layout" puts the design back.

- **Big tiles**: Maps, Radio, Climate, Service (from the service log), Mileage (from the fuel log), Last trip, Drive score,
  Side by side (opens the Maps and music screen).
- **Shortcuts**: Trips, Parking, Diagnostics, Sound, Dash cam, Car, Media, Drive, Apps, Settings, Side by side, Phone, or any
  installed app (it shows with its own icon).
- **Readings**: Coolant, Engine load, Battery, Oil temp, Intake air, Outside.

## Night colours

Settings -> Display -> "Night colours" dims text, data and the background glows at night so the screen does not glare:

- **Sunset** (default): from sunset to sunrise. No location permission is used: the time zone stands in for the position
  (India: the centre of the country), which puts the change within about half an hour of the real sunset.
- **Lights**: while the low or high beam is on (from the Canbox; parking lights do not count). A car that does not report its
  lights falls back to sunset.
- **Always** / **Never**.

The quick panel's "Night" button still darkens the whole screen on top of this, for a very dark road.

## Drive score

Every trip recorded from the OBD adapter gets a score out of 100 (Trips -> pick a trip: the score is at the top right, and its
breakdown sits under the chart; tap the score to see the trip's events instead). Everyone starts at 100 and loses points for:

- **Braking**: hard stops, slowing by more than 12.5 km/h in a second (about 3.5 m/s²). Counted per 10 km.
- **Pull-aways**: hard starts, more than 11 km/h faster in a second. Counted per 10 km.
- **Idling**: standing with the engine running, beyond the first tenth of the trip (start-stop with the engine off does not count,
  and neither does the final stop).
- **Over 120 km/h**: the share of the moving time above it.

Each habit has a cap, so one cannot take the whole score. 90 and up is Smooth, 75 Good, 60 Fair, below that Rough. The card's
line of advice names the habit that cost the most. Ask Meg "how was my drive?" for the same in a sentence, with the week's average,
or put the "Drive score" tile on Home. Trips recorded before this version have no counts and show no score.

## Meg's memory

- **Keys**: Meg's chat, voice and hearing use one OpenRouter key in the git-ignored `.env` at the repository root (template:
  `.env.example`), compiled into the build; nothing is typed or pasted on the phone. Settings → Meg says when the build has none.
  A key inside an APK can be extracted: set a spending limit on it and do not share an APK built with yours.
- **Meg's voice**: Settings → Meg → Voice. Priya (the default), Kavya, English and Leda are online voices through
  OpenRouter; "Phone" is the phone's own voice. With no key, no network, or a key OpenRouter turns down, she speaks with the phone's voice. Ask "what's your name?" and she says she is Meg.
- **Chat with Meg**: on by default (Settings → Meg → Chat) when the build has an OpenRouter key. Anything that is not a command
  ("I'm bored in this traffic", "yaar bura din tha", "will I make it to Mysore?") is answered by a small model through OpenRouter
  (`tencent/hy4-flash`), with the car's readings, the trip and her notes in mind. The model acts only through Meg's own commands,
  and a reply that claims something it did not do is never spoken. After she answers she keeps listening, so you can talk back; stay quiet
  and she stops. Commands still work offline and instantly.
- **Notes**: "remember I parked on level 3", then "where did I park?". "What did I tell you about the locker?", "forget that",
  "forget everything". Notes stay on the unit (at most 50); Settings → Meg lists them, each with a delete button.
- **Usual trips**: Meg learns from the navigations she starts. When a place has been driven to on at least three working days (or
  weekends) at about the same time, she offers it in the first five minutes of a drive: "Heading to Office? You usually leave
  around 9:10. Shall I start navigation?". Once a day per place; Settings → Meg → "Usual trips" turns it off. She knows nothing
  about traffic: that would need an online traffic service and a key.
- **Messages**: "tell Mom we'll be late" opens the text to Mom's mobile number with the words filled in; tap send.
- **Several at once**: "navigate to the office and call Rahul", "call Mom and then tell her I'm on the way" (up to three).

## Engine sound

Sound -> "Engine sound" plays a synthetic engine note through the car speakers, made live from the adapter's rpm, throttle, load
and boost: **Sport 4** (a raspy inline-four), **V8** (a cross-plane burble) or **Rally** (a turbo four with a strong whistle,
a blow-off "pssh" when you lift on boost, and pops on the overrun). Off by default; "Level" sets it against the music.

- It plays only while the engine runs (rpm from a live adapter or the simulator) and fades out when the data stops or the car is
  switched off. It takes no audio focus: music keeps playing and the engine mixes over it on the media volume.
- The whistle follows boost (silent on vacuum); pops come only when the throttle snaps shut at high rpm while the revs fall.
- Listening samples of a scripted drive: `./gradlew :app:testDebugUnitTest --tests '*EngineSoundSamples*' -PengineWav=<absolute dir>`.

## Recording a drive for replay

    adb shell am start -n dev.kuntal.cockpit/.MainActivity --es set "record=true"        # debug builds; stored until set false
    adb pull /data/data/dev.kuntal.cockpit/files/sessions/                                # run-as needed on a release build
    adb shell am start -n dev.kuntal.cockpit/.MainActivity --es replay session-20261209-183000.csv   # debug: replay instead of the simulator

## Phone demo (Cockpit Demo)

A demo build to try Cockpit and Meg on an Android phone (tested layout: Galaxy S24, landscape). It is the optimised release build
under its own name and id (`dev.kuntal.cockpit.demo`): it installs next to the phone's own launcher and never replaces it (no HOME).
Demo data and the simulated drive are on, as on a fresh install.

    ./gradlew :app:assembleDemo        # app/build/outputs/apk/demo/app-demo.apk (64-bit ARM, signed with the debug key)

On the phone: open the APK, allow installs from that app when asked, install (Play Protect may say it was built for an older Android:
choose to install anyway). First start: allow the microphone, contacts and phone (Meg), and notifications (her mic notification).

- **Meg**: tap **Meg** in the status bar and speak, or say "Hey Meg" once her wake-word model (about 40 MB) has downloaded on the
  first start (needs internet once). What the microphone hears while she listens goes to Microsoft's MAI-Transcribe through OpenRouter, passengers and radio included; Settings → Meg → Hearing → Phone uses the phone's own recognition instead (docs/SPEECH.md).
- **"Hey Meg" not waking her?** Settings → Meg → "Answer when called" shows what the listener is doing (downloading the model, microphone
  held by another app, listening), a live microphone level, and the words it last heard, with "Try again".
- What she does on a phone is real: "call Aarav" calls from your contacts, "navigate to the airport" opens Google Maps, volume
  commands change the phone's media volume. Screens, music and car data are the demo's.
- Music is the demo player. The demo declares no notification listener: Play Protect's fraud protection (India and other regions)
  blocks a sideloaded app that does, and without one Android does not let an app see or control other apps' players.
- **Your own YouTube Music (and Google Maps' turn card)**: build `./gradlew :app:assembleDemo -PdemoListener` instead. It is the
  same demo (version name ends in `-demo-media`) with the notification listener kept. Pause Play Protect (Play Store → profile →
  Play Protect → settings → "Scan apps with Play Protect" off), install, then App info → ⋮ → "Allow restricted settings", then on
  Media or the split screen tap "Allow access" and switch Cockpit Demo on. Turn Play Protect back on afterwards; the app keeps working.
- **Car alerts**: about 8 s after the first start Meg announces the three demo fault codes (once; they are remembered). Ask "how's
  the car?" for a check of the simulated readings. Settings → Meg → "Car alerts" turns the announcements off.
- **Fuel log**: say "filled 30 litres for 3,200", or open Trips → Trip B → "Fuel log" and log one by touch. "What's my mileage?"
  answers from the log (two demo fills are in it while Demo data is on).
- **Service reminders**: the demo records have the PUC certificate overdue, insurance due in 14 days and the oil change in
  about 290 km. Meg says so once a day, after the fault codes. Ask "what's due?", say "oil change done", or open Diagnostics →
  Service and tap Done twice.
- **Drive score**: the demo trips are scored (one of them is a Fair 74). Ask "how was my drive?", or open Trips and tap a trip.
- **Engine sound**: Sound -> "Engine sound" -> pick Sport 4, V8 or Rally and the simulated drive gets an engine note (through
  the phone's speaker, over any music): Rally whistles on boost and blows off when the drive stops accelerating. The simulator
  never snaps the throttle shut at high rpm, so the overrun pops need a real car. Off turns it off.
- **Home and night colours**: Home -> "Edit Home" changes the tiles, shortcuts and readings. Settings -> Display -> "Night
  colours" -> Always shows the night look at once.
- **Meg's memory**: about 12 s after the start (once a day) Meg asks "Heading to Office? ..." from a made-up week of trips;
  say "yes" to start navigation. "Remember I parked on level 3", then "where did I park?"; "tell Mom we'll be late" opens the
  text ready to send.
- The design is 16:10; on a 19.5:9 phone it is centred with dark bars at the sides.

## Cockpit Lite (no OBD adapter)

The same app without anything that needs the car: no gauges, fault codes, climate, radar or simulated drive. Music, maps, phone, apps,
Meg, the split screen, the fuel log and the service dates are all there, and the speed, Trip A, the trip history and the drive score
come from the GPS. Why and how: [ADR-0017](adr/0017-cockpit-lite.md).

    ./gradlew :app:assembleLite              # for a phone: app/build/outputs/apk/lite/app-lite.apk (64-bit ARM, not a launcher)
    ./gradlew :app:assembleLite -PliteHome   # for the head unit: can be the Home app, for both ARM types

- It installs beside Cockpit and Cockpit Demo as "Cockpit Lite", with its own settings and trips. Both apps listen for "Hey Meg", so
  keep only one open.
- It has the notification listener and screen control, like the `-demo-media` build: pause Play Protect to install it, then allow
  Notification access, and "Display over other apps" so that it can come back after starting a song.
- **Location** must be allowed ("While using the app" is enough): tap the Speed card. "Finding GPS" needs a view of the sky and can take
  a minute the first time.
- **Trips**: open Cockpit Lite when you set off. It goes on recording behind Maps and your music, with a notice while it does. Ten
  minutes after you leave the app with no drive on, it rests the GPS.

## API keys: one .env file

Every key the app uses lives in one git-ignored file at the repository root, `.env`. Copy the template and fill it in:

```
cp .env.example .env
```

```
OPENROUTER_API_KEY=sk-or-v1-...     # Meg's chat and actions, her voice and her hearing
```

Then build (`./gradlew :app:assembleDemo`). The build compiles the key in and the app reads them through `config/ApiKeys.kt`, so
nothing is pasted or copied on the phone. An environment variable of the same name overrides the file (handy in CI). A key that is
missing builds as empty and the feature says so: Settings › Meg › Voice says so, and Meg says
she cannot chat. Anyone with the APK can pull the key out of it, so set a spending limit on it and do not share the APK.
