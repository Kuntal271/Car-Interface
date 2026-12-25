# Cockpit (Car-Interface)

A replacement launcher and live dashboard for a **Blaupunkt Palm Bay 1000** Android head unit (1280x800, Android 11) in a
**2015 Ford EcoSport 1.0 EcoBoost (India)**. It has a voice assistant, **Meg**, and its own map with music beside it. A phone build,
**Cockpit Demo**, runs the whole thing on an Android phone (tested on a Galaxy S24) next to the phone's own launcher.

Vendor apps (radio, camera, CarPlay / Android Auto, EQ) stay stock and open from the dock. Nothing on the unit is rooted,
flashed or replaced: removing the app brings the stock launcher back.

![Home](docs/shots/m3-home.png)
![Drive](docs/shots/m3-drive.png)

## What it does

**Screens.** All of them are in the 1280x800 design and run on the phone in landscape.

| Screen | What it does |
| --- | --- |
| Home | Customisable: tiles for maps, radio, climate, next service, mileage, last trip, drive score and any two apps side by side; the vitals and shortcuts you choose |
| Drive | Speed, rpm, boost, coolant and battery gauges, with Cruise and Boost faces and a shift light |
| Car, Parking | Doors, climate and parking sensors from the Canbox (the decoder is built; the link to this unit waits for access to it) |
| Media | Whatever plays on the device, through its media session (YouTube Music, Spotify, ...): controls, queue, cover, library and search |
| Maps & music | Its own map (MapLibre with OpenFreeMap tiles), place search (Nominatim) and routes (OSRM) through up to three stops, with music beside it. Areas can be kept for driving without signal; arrival times learn from your own drives. It has no live traffic of its own: a button opens Google Maps' traffic view |
| Trips | Trip log and a fuel log, with mileage from your fill-ups |
| Diagnostics | Fault codes (OBD modes 03 and 07, read only) and service reminders |
| Sound | Music volume, louder with speed, an optional engine sound made from the live rpm and load, and the way to the unit's own equaliser |
| Apps, Phone, Settings, Standby | App grid, contacts and a keypad that also finds names (a call never covers Cockpit), settings, and an idle clock |

Other features:
- speed and break reminders, off until you choose a limit;
- 35 themes: 15 hand-drawn worlds and 12 museum works, each a picture that fills Home, 6 plain looks, the Dial default, and one made from your own picture;
- automatic day and night colours;
- metric or imperial units;
- a simulated drive whenever no adapter is connected.

**Meg, the voice assistant** ([docs/VOICE.md](docs/VOICE.md), [docs/teams/meg-daily.md](docs/teams/meg-daily.md))

- **Waking her:** say "Hey Meg", "Meg", "Hey girl", "Girl" or "Hey AI". One switch covers them all: Settings > Meg > Answer when called.
- **Commands:** a local grammar in English, Hindi and Hinglish handles screens, volume, music, navigation, calls, messages, notes,
  the car's readings, the fuel log and settings. These work offline and answer at once.
- **Chat:** anything that isn't a command goes to a small chat model through OpenRouter (`tencent/hy4-flash`). The model can act
  only through Meg's own commands, and a reply that claims something it didn't do is never spoken.
- **Voice:** Leda by default (Gemini, through OpenRouter; the Microsoft MAI voices Priya, Kavya and English in Settings), falling back to the phone's own voice when offline or without a key.
- **Hearing:** Microsoft MAI-Transcribe through OpenRouter by default, which gets what the microphone hears from "Hey Meg" (or a tap, or her question) to the end of the
  sentence, passengers and radio included. The phone's own
  recogniser takes over without internet, or for good with Settings > Meg > Hearing > Phone.
- **Listening:** she listens through a pause of up to 1.5 s. If a sentence is clearly unfinished ("set the destination to …"),
  she keeps the microphone open for the rest.
- **Honest replies:** she says only what really happened:
  - "Starting navigation" only once the map has found the place;
  - "Volume 12" with the real level, and "already at full volume" when nothing moved;
  - a near-match contact is confirmed before calling.
- **Reminders:** "remind me in 20 minutes to call Rahul", "remind me at 6", in English and Hindi. She says them while Cockpit is
  running; one that came due while the unit was off is said at the next start, for up to 12 hours.
- **WhatsApp:** "WhatsApp Rahul I'm late" opens that chat with the words typed; the driver taps send. She never sends by herself.
- **Fuel by voice:** "2000 ka petrol" or "bees litre petrol dalwaya" goes into the fuel log, with "undo" for 30 seconds.
- **Her language:** car alerts and directions follow the language you last spoke to her in.
- **Memory:** notes ("remember I parked on level 3"), usual trips learned from her own navigations, and up to three commands in
  one sentence.

**Car data**

- **OBD:** an ELM327 adapter over Wi-Fi (TCP) or Bluetooth, read-only. Only `AT` setup commands and OBD-II mode 01, 03 and 07
  reads are ever sent; `CommandGuard` and its tests enforce this.
- **Canbox:** a frame decoder for the Raise/Hiworld family, in Kotlin and Python, sharing one set of golden frames.
- **Recording:** drives can be recorded to CSV and replayed in debug builds.

## Status

| Part | State |
| --- | --- |
| App: every screen, the themes, units, Meg and the map | Built. Over 3,500 JVM tests, detekt and Android lint run before every build is sent out |
| Phone demo (Galaxy S24) | In daily use; everyday journeys tested end to end in seven areas ([docs/teams](docs/teams)) |
| ELM327 over Wi-Fi, loss and automatic recovery | Verified against the ELM327 emulator |
| ELM327 over Bluetooth | Built, **not verified** (needs a real adapter) |
| Frame-time gate (p99 <= 10 ms, no missed frames) | Meter and governor built; **not yet measured on the real unit** |
| Canbox link from the unit to Android | Waiting for access to the unit (the dialect and adb availability are unknown) |
| Root | Optional, last, and only after stock firmware recovery is proven |

The decisions are recorded in [docs/adr](docs/adr) and the plan in [docs/PLAN.md](docs/PLAN.md).

## Safety

The app is **read-only toward the car**. Clearing fault codes (mode 04) and every other write are blocked in code and in tests.
Meg answers in one or two short sentences, and asks before resetting a trip or calling a contact she isn't sure of. This is not
safety-certified, so don't operate the screen while driving.

## API keys

Meg's chat, her online voice and her online hearing need one key. Keys are never typed or pasted on the phone; they come from a git-ignored `.env`
file at the repository root, which the build compiles into the app:

    cp .env.example .env      # then fill in the value
    # OPENROUTER_API_KEY=   Meg's chat, voice and hearing (OpenRouter)

An environment variable of the same name overrides the file, which suits CI. A missing key isn't an error: commands still work,
chat stays off, and she speaks and hears with the phone's own. Settings > Meg says so.

**Keys compiled into an APK can be extracted from it.** Set a spending limit on each key, and don't share an APK built with your
keys. `.env` must never be committed; the repository's `.gitignore` covers it.

## Try it on a phone (Cockpit Demo)

    ./gradlew :app:assembleDemo                  # app/build/outputs/apk/demo/app-demo.apk
    ./gradlew :app:assembleDemo -PdemoListener   # the same, and it can see YouTube Music and Google Maps' turn card

**Cockpit Lite** (`:app:assembleLite`) is a second app for a car with no OBD adapter: speed, trips and drive score from the GPS, and nothing
simulated ([docs/INSTALL.md](docs/INSTALL.md#cockpit-lite-no-obd-adapter)).

The demo installs as `dev.kuntal.cockpit.demo` next to the phone's own launcher, with demo data and the simulated drive on. It is a
64-bit ARM build signed with the debug key.

The plain build declares no notification listener, so Play Protect accepts it. In that build the media screen controls the phone's
player through media keys. The `-PdemoListener` build (version name ends in `-demo-media`) keeps the listener: pause Play Protect to
install it, then allow access when the media screen asks.

Install steps and first-run permissions are in [docs/INSTALL.md](docs/INSTALL.md#phone-demo-cockpit-demo).

## Install on the head unit

    tools/release.sh          # all unit tests, then the minified release APK; prints path, size, sha256 and signer

Sideload it by USB stick or adb, press Home, and choose **Cockpit**, **Always**. [docs/INSTALL.md](docs/INSTALL.md) covers:
- ahead-of-time compiling;
- going back to the stock launcher;
- connecting the OBD adapter;
- media access;
- music in a window.

## Develop

You need JDK 17 and the Android SDK (`tools/env.sh` sets the paths; edit them for your machine).

    ./gradlew --max-workers=1 :app:testDebugUnitTest :vehicle:test      # all JVM tests (Robolectric included)
    ./gradlew :app:detektDebug :vehicle:detektMain :app:lintDebug :app:lintRelease
    ./gradlew :app:assembleDebug :app:assembleDemo

Running the unit tests on their own, with one worker, gives the most reliable result. Some Robolectric Compose tests depend on
ordering when they share a JVM with a parallel build.

Rules the gates hold:
- **No new detekt or lint baseline entries.** The existing findings are frozen in `config/detekt` and `config/lint` (ADR 0014),
  so fix new ones instead.
- **Architecture:**
  - `data/` and `voice/core/` are pure Kotlin;
  - `ui/` doesn't import `source/`;
  - colours live only in the theme.
- **Compose test hosts:** a test that starts one calls `ComposeMain.unstick()` and, when it builds `MainActivity`,
  `FreshViewModels.reset()`.

**Everyday QA.** Each area has a list of what a driver does with it every day, with an end-to-end test for each one:
voice text → grammar → planner → effects → screen or source, or tap → state → source. The tests start from real device states:
- another screen in front;
- no GPS or internet;
- permissions refused;
- first launch;
- process death.

They run against **recorded real service answers** in `app/src/test/resources`:
- Nominatim and OSRM for Bengaluru;
- OpenRouter replies;
- YouTube Music and Spotify session shapes.

The recordings contain no keys and no personal data. See `docs/teams/*-daily.md`.

CI ([.github/workflows/ci.yml](.github/workflows/ci.yml)) runs the vehicle and app tests, detekt, lint and both builds on every
push to `main` and on every pull request.

**Design site and helpers** (needs Python 3; Chrome only for screenshots and QA):

    tools/design.sh serve                              # http://127.0.0.1:8750/prototype.html
    python3 tools/design-check.py                      # links, registry, one-Ford-mark rule
    cd tools && python3 -m unittest test_canbox_decode # Canbox decoder
    tools/design.sh verify                             # layout QA and design probes for all screens
    tools/elm-emu.sh                                   # ELM327 emulator; set ELM_TCP=host:port to run the integration test

## Layout

    app/src/main/java/dev/kuntal/cockpit/
      data/          pure logic: state, reducers, stores, routing (ShellNav), media and map models
      source/        Android sources: media sessions, the open map (MapLibre, Nominatim, OSRM), location, vehicle link
      voice/core/    Meg's pure core: grammar, planner, replies, claim checks (JVM-tested)
      voice/android/ Meg on Android: speech in, voice out, wake phrase, effects, chat client
      ui/            theme, components, shell (status bar, dock, overlays), screens
      config/        ApiKeys: the one place keys are read
      perf/, sound/  frame meter and governor; engine sound
    vehicle/         pure-Kotlin vehicle layer: ELM327 client, OBD parsers, CommandGuard, simulator, Canbox decoder
    docs/            plan, architecture, voice, install, security, perf, ADRs, team reports (docs/teams)
    docs/design/     design site, critique reports and the review spec
    tools/           release, emulator and design scripts, Canbox decoder (Python), perf and CI helpers

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the data flow, threading, lifecycle and the invariants never to break.

## Trademarks and licence

Ford, the Ford Blue Oval and related marks are registered trademarks of Ford Motor Company. This is an independent, non-commercial
personal project, **not affiliated with, authorised by or endorsed by Ford Motor Company, Blaupunkt or any other manufacturer**.
The logo appears only to show the interface as it looks on the author's own car; no trademark right is granted. See `NOTICE.md`;
rights holders can open an issue to have it removed.

Code and documentation: MIT, see `LICENSE`. Bundled fonts: SIL OFL 1.1 (`docs/design/site/assets/fonts/OFL-*.txt`).
