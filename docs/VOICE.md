# Meg: the cockpit voice assistant

Status: design, not built yet. The decision record is [ADR-0015](adr/0015-meg-voice-assistant.md).

Meg is the voice of the cockpit. Anything you can tap, you can say. She answers in one or two short sentences, she never sends
anything to the car (the [CommandGuard](adr/0003-read-only-command-guard.md) stays the only path to the OBD adapter), and the
everyday controls (media, volume, screens, settings) work with no network at all.

## 1. Goals and non-goals

| Goal | How |
| --- | --- |
| Every control can be reached by voice | One action registry used by the screens *and* by Meg. A coverage test fails the build when a control has no voice action (section 5). |
| Fast for common commands | A local grammar handles "next song", "volume 12", "open trips" on the device in well under a second, with no cloud call. |
| Smart for everything else | Free-form requests ("it's too bright and play something", "why is my boost low?") go to Claude, which calls the same actions as tools. |
| Safe while driving | Short spoken replies, no reading of long lists, a confirmation before anything destructive, nothing that writes to the car. |
| Works offline | The grammar, the on-device speech recogniser and Android TTS need no network. Only the free-form path needs one. |
| No secrets in the APK | Cloud keys stay on a small gateway. The head unit holds only a per-device token in the Android Keystore. |

Non-goals: clearing fault codes (mode 04) or any other write to the car, placing calls or sending messages (the unit's own phone
app does that), and an always-open microphone stream to the cloud.

## 2. Model choice, from vals.ai

vals.ai could not be opened from the build environment (the host is not allowed by the session's network), so the numbers below
come from vals.ai pages as quoted by search results. Check the live leaderboards before you commit to a model.

### 2.1 Speech to text: VoiceCodeBench

[VoiceCodeBench](https://www.vals.ai/benchmarks/voice-code-bench) (updated 24 Sep 2026) is a better match for Meg than WER-only
benchmarks. It scores whether *every* structured value in a recording (names, numbers, addresses) comes out right. That is exactly
what "set the port to 35000", "volume 14" or "redline 6200" need.

| Model | Task success | Latency (vals) | Cost / task | Fit for Meg |
| --- | --- | --- | --- | --- |
| GPT Live Transcribe | 67.67 % (#1) | ~70 s | | Too slow on this benchmark's latency measure for a turn-by-turn assistant |
| Grok Voice Transcribe 2.0 | 65.33 % | ~67 s | | Same |
| Cartesia Ink 2 | 62.00 % | ~69 s | | Same |
| GPT 4o Transcribe | 59.67 % | 2.66 s | $0.0031 | Good, batch only |
| Deepgram Nova-3 Streaming | 59.3 % (#4) | first partial 2.17 s | | **Cloud pick:** vals calls it "the fastest of the accurate models", and it streams |
| Reson8 Resonant-1 | 59.00 % | 1.45 s | $0.0077 | Runner-up if its streaming API fits |
| Whisper Large-v3 Turbo | 57.00 % | 2.95 s | $0.0007 | Cheapest; vals puts its price at about 1/25 of the leader's |

Decision: **hybrid STT**.
- **On the device:** a small streaming recogniser (Vosk English model, about 40 MB; or Android's offline `SpeechRecognizer` if the unit
  ships one). It runs in grammar mode against Meg's command phrases, so it is accurate for the closed set and gives live captions.
- **In the cloud:** **Deepgram Nova-3 Streaming**, used only when the local grammar does not match with high confidence. Keyterm
  prompting carries "Meg", "EcoSport", "EcoBoost", the installed app names and the fault-code alphabet (P0, U0...).
- Watch: GPT Live Transcribe leads on accuracy. If a streaming endpoint makes its latency usable, swap it in behind the same `Stt` interface.

### 2.2 The brain: the Vals Index

| Model | Vals Index | Cost / test | Time / test | Source |
| --- | --- | --- | --- | --- |
| Claude Fable 5.2 | 70.06 % (#1) | | | [Vals Index](https://www.vals.ai/benchmarks/vals_index), 8 Dec 2026 |
| Claude Sonnet 5.5 | 69.45 % (#2) | $16.18 | 1 h 26 m | [model page](https://www.vals.ai/models/anthropic_claude-sonnet-5-5) |
| Gemini 4 Neon | 69.23 % (#3) | | | Vals Index |
| Claude Haiku 5.5 | 57.04 % | $3.18 | 50 m | [model page](https://www.vals.ai/models/anthropic_claude-haiku-5-5) |

The Vals Index measures long agentic work (finance, legal, coding). Meg's turns are short: one utterance, one to three tool calls,
a small context. So the index sets the quality ceiling, and latency and price decide the default.

Decision: **two tiers, both Claude**, picked by the router on the device:
- **Haiku 5.5 for command turns** (most turns): mapping speech to one or a few tool calls. It costs $0.10 / $0.50 per million tokens
  and takes about half the time of Sonnet on vals' runs. Vals warns that Haiku 5.5's price **rises 5x above 100k tokens of context**.
  Meg's requests stay far below that: tool schemas plus system prompt are about 6k tokens, cached, and the history is cut to the last
  6 turns.
- **Sonnet 5.5 for "explain and advise" turns**: fault-code explanations, trip analysis, "is this boost reading normal?". It is #2 on
  the index, within 0.6 points of #1, at $2 / $10 per million tokens.
- Not chosen as a default: Fable 5.2 (#1). Its gain over Sonnet is 0.6 points and it is a slower, costlier tier, which a car voice
  turn cannot afford. Keep it as a config value for experiments.

Request shape (both tiers): streaming Messages API with client tools (`strict: true`, `eager_input_streaming: true`),
`tool_choice: auto`, `effort: low`, prompt caching on the stable prefix (tools then system prompt), and the server-side model
fallback for refusals. The tool loop runs in the app, because the tools act on the app.

### 2.3 Text to speech

The vals.ai results found cover no TTS leaderboard. Decision: **Android `TextToSpeech`** with an on-device English (India) female
voice. It is offline, costs nothing and starts speaking within a few hundred ms. A cloud voice can come later behind the `Tts`
interface, if the unit's voice sounds too robotic for "Meg".

## 3. Architecture

```
 trigger                     listen                      understand                          act               answer
 ───────                     ──────                      ──────────                          ───               ──────
 "Hey Meg" (on-device)  ┐    AudioRecord 16 kHz mono     Local grammar ──match──────────────► ActionRegistry ─► Reply ─► TTS
 steering key (hold)    ├──► AEC + noise suppression ─►  (Vosk grammar, ~150 phrases)         (one entry per    (≤ 2 short
 mic button / dock      ┘    Silero VAD (end of speech)       │ no confident match            control; same      sentences)
                             audio focus: duck media          ▼                               code the UI calls)
                                                         Deepgram Nova-3 (stream) ─► Router ─► Claude (tools) ───┘
                                                                                     Haiku 5.5 │ Sonnet 5.5
                                                                    via meg-gateway (keys live there, not in the APK)
```

### 3.1 States

`Idle → Listening → Understanding → Acting → Speaking → FollowUp (5 s) → Idle`

- A barge-in (the trigger again, or speech during `Speaking`) stops TTS and goes back to `Listening`.
- "Cancel", "stop" or "never mind" go straight to `Idle` from any state.
- `FollowUp` keeps the mic open for 5 s after a question ("Which trip?"), so the driver does not say "Hey Meg" again.
- The state machine is pure Kotlin (no Android types), so every transition is a JVM test, like `MediaReducer`.

### 3.2 Triggers

| Trigger | Detail |
| --- | --- |
| Mic button | A new status-bar icon and a dock long-press. Always present; the first build ships with this. |
| Steering wheel | The unit has no dedicated voice key in the Raise Ford key map. Use **hold PICKUP (0x52, state 2) when no call is active**. This depends on the Canbox→Android link, which is still unverified on this car. |
| Wake word "Hey Meg" | On-device only: openWakeWord custom model (ONNX Runtime, Apache-2.0, no account), about 1–2 % of a core. Off by default; a Settings switch turns it on. No audio leaves the unit before the wake word fires. |

### 3.3 Audio

- `AudioRecord` at 16 kHz mono, with `AcousticEchoCanceler` and `NoiseSuppressor` when the unit has them, so Meg hears the driver over the music.
- Audio focus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` while listening and speaking: the music ducks and is never paused.
- Silero VAD (ONNX) ends the utterance after 600 ms of silence, with a 8 s cap.

### 3.4 Understanding

1. **Local grammar (fast path).** The phrase grammar is generated from the action registry: each action lists its phrases and slots
   ("volume {0..30}", "{next|skip} {song|track}", "open {screen}"). On a match above the confidence threshold the action runs at once.
   This path needs no network and no key.
2. **Router.** On no match it decides between tiers with plain rules: words such as *why, explain, what does, normal, should I, fault,
   code, trip summary* pick Sonnet; everything else picks Haiku. The rules are a pure function with tests. If the gateway cannot be
   reached, Meg says "I can only do quick commands offline" and lists three examples.
3. **Claude.** It gets the same actions as tools (section 4), a short system prompt (who Meg is, the safety rules, reply length) and
   a small live context block: current screen, link state, speed, media now playing, and whether demo data is on. It returns tool
   calls and one short spoken reply.

### 3.5 Acting: one registry

```kotlin
// pure Kotlin, voice/core: no Android imports (enforced by ArchitectureRulesTest, like data/)
data class VoiceAction(
    val name: String,                  // tool name, e.g. "media_control"
    val summary: String,               // tool description
    val params: List<Param>,           // -> JSON schema and grammar slots
    val phrases: List<String>,         // local grammar templates
    val risk: Risk,                    // Read, Change, Confirm
    val drivingOk: Boolean = true,     // false: refused above walking speed (e.g. typing a Wi-Fi host)
)
fun interface ActionHandler { suspend fun run(args: Args, ctx: CockpitActions): ActionResult }
```

`CockpitActions` is the one place that changes app state. It wraps `vm.settings.update`, `MediaSource`, `AudioSettings`,
`SystemVolume`, `Brightness`, the screen state holder, `TripStore`, `TripExport` and `AppLauncher`. The screens' buttons are
moved onto the same calls, so a tap and a voice command can never drift apart. Every result carries a short spoken text and what
changed ("Volume 12"); Meg shows it as a caption toast too.

`Risk.Confirm` actions (delete a trip, change the data source, reset the trip, turn off demo data while the link is down) ask
"Delete Tuesday's trip to the airport?" and wait for yes/no in `FollowUp`. "Undo" restores the last settings snapshot.

### 3.6 Answering

- At most two sentences, and no lists of more than three items while moving. "You have 3 fault codes, the first is P0299, turbo
  under-boost. Want the others?"
- Numbers in the driver's units (`Units`, `Fmt`) and spoken forms ("one point two bar").
- Demo data is always said: "That's demo data, the adapter isn't connected." This matches ADR-0012's labelling rule.

### 3.7 Where the code lives

Following ADR-0010 (no new Gradle modules, layering by package rules):

| Package | Contents | Rules |
| --- | --- | --- |
| `voice/core` | `VoiceAction` registry, grammar generator, router, state machine, reply formatting, tool-schema export | Pure Kotlin, no Android, no `Dispatchers` (added to ArchitectureRulesTest) |
| `voice/brain` | Claude client (Anthropic Java SDK, `baseUrl` = meg-gateway), the tool loop, history trimming | No Android UI imports |
| `voice/android` | `AudioRecord`, VAD, wake word, Vosk, Deepgram socket, `TextToSpeech`, audio focus, Keystore token | Adapters only |
| `ui/voice` | Meg orb, captions, confirmation sheet, settings page | Must not import `voice/android` (same rule as `source/`) |

### 3.8 meg-gateway

A small HTTPS service (for example a Cloudflare Worker) that holds the Anthropic and Deepgram keys. It forwards
`/v1/messages` and mints short-lived Deepgram tokens. It authenticates the unit by a per-device token kept in the Android Keystore,
limits requests per day, and keeps no audio or transcripts. The APK never contains a cloud key (SECURITY.md).

## 4. Every control, as a voice action

Inventory of the controls in the app today, from `Dest`, `Settings`, `AudioSettings`, `MediaSource`, `QuickPanel`, the screens'
buttons and `AppLauncher`. Actions take enum parameters instead of being one tool per button: about 40 tools cover every control, which
keeps Claude's tool choice accurate and the cached prefix small.

### 4.1 Navigation and system

| Action | Parameters | Example phrases | Covers |
| --- | --- | --- | --- |
| `open_screen` | `screen`: home, drive, car, media, phone, maps, apps, settings, trips, parking, diagnostics, sound, radio, projection | "open trips", "show the car", "go home" | every `Dest` except Boot |
| `open_settings_page` | `page`: display, connections, vehicle, about | "connection settings" | `SettingsPage` |
| `drive_view` | `variant`: cluster, boost, cruise | "boost view" | `DriveVariant` |
| `go_back` | | "back" | back handling |
| `screen_off` | | "screen off", "standby" | Quick panel, Standby |
| `night_mode` | `on`: true / false / toggle | "night mode on" | Quick panel Night |
| `brightness` | `level` 0–100 or `step` ±1 | "brighter", "brightness 40" | Quick panel brightness |
| `open_system_settings` | `what`: wifi, bluetooth, hotspot | "open Bluetooth" | Quick panel tiles (a launcher cannot switch these, so Meg says so and opens the page) |
| `meg_settings` | `wake_word` on/off, `speech_rate`, `voice` | "turn off hey Meg" | Meg's own settings |
| `help` | `topic` optional | "what can you do?" | |
| `cancel`, `undo`, `repeat` | | "never mind", "undo that", "say again" | |

### 4.2 Media and sound

| Action | Parameters | Example phrases | Covers |
| --- | --- | --- | --- |
| `media_control` | `action`: play, pause, toggle, next, previous, restart; `seek_to_sec`; `skip_sec` ±; `select_index` | "pause", "next song", "skip 30 seconds", "play track 3" | `MediaSource` play/pause/next/prev/seek/select |
| `media_mode` | `shuffle` on/off, `repeat` cycle | "shuffle on" | shuffle/repeat (real players: Meg says it is not supported, as the screen does) |
| `media_source` | `kind`: bluetooth, usb, radio, streaming (`MediaKind`) | "switch to radio" | `setKind` |
| `now_playing` | | "what's playing?" | read |
| `volume` | `level` 0–max, `step` ±n, `mute` on/off/toggle | "volume 12", "louder", "mute" | `SystemVolume` |
| `equaliser` | `preset`: flat, bass, punch, vocal; or `band` (60 Hz..8 kHz) + `db` −12..12 | "bass preset", "more treble" | `applyPreset`, `setBand` |
| `sound_balance` | `balance` −10..10, `fader` −10..10, `subwoofer_db` −10..10 | "fade to the front", "more sub" | balance, fader, subwoofer |
| `sound_switch` | `loudness`, `speed_volume`: on/off | "loudness on" | loudness, speed volume |
| `open_player` | `app` optional | "open Spotify" | Media "open player" |
| `grant_media_access` | | "connect my music app" | opens notification-listener settings |

### 4.3 Vehicle, trips and diagnostics (read only toward the car)

| Action | Parameters | Example phrases | Covers |
| --- | --- | --- | --- |
| `vehicle_status` | `fields`: speed, rpm, boost, coolant, intake, load, throttle, fuel_trim, voltage, gear, link, outside_temp, doors, climate, radar | "what's my coolant temperature?", "are the doors shut?" | read of `VehicleUiState` and Canbox |
| `read_faults` | `kind`: stored, pending, all | "any fault codes?" | Diagnostics fault card (mode 03/07, through CommandGuard) |
| `explain_fault` | `code` e.g. P0299 | "what is P0299?" | `DtcText` plus Sonnet |
| `trip_info` | `which`: current, last, week, by date | "how far today?", "last trip's average speed" | Trips read |
| `trip_reset` | | "reset the trip" | `TripTracker.reset` (Confirm) |
| `trip_delete` | `which` | "delete the last trip" | `TripStore.delete` (Confirm) |
| `trips_export` | | "export my trips" | export (opens the save dialog, then finishes by touch, parked only) |
| `parking_view` | `camera`: open | "show parking sensors", "open camera" | Parking screen, camera intent |

There is deliberately **no** action that clears fault codes, sends a raw OBD command, or touches `CommandGuard`. Asked to "clear the
codes", Meg says: "I can read codes but never clear them. A garage tool can."

### 4.4 Settings (every field of `Settings`)

| Action | Parameters | Covers |
| --- | --- | --- |
| `set_display` | `theme` ford/midnight, `clock` 24h/12h, `motion` full/reduced, `perf_overlay`, `boot_splash`, `standby_min` (`Standby.CHOICES`) | Display page |
| `set_units` | `speed` km/h / mph, `pressure` bar / psi / kPa, `temp` °C / °F | Units |
| `set_thresholds` | `redline_rpm`, `tach_max_rpm`, `shift_rpm`, `speed_scale` (absolute or step; clamped by `Settings.sanitized`, and Meg says the clamped value) | Vehicle page |
| `set_data_source` | `source` simulator / wifi / bluetooth, `host`, `port`, `bluetooth_device` (by paired name) | Connections page (Confirm; host and port parked only) |
| `set_data_options` | `demo_data`, `record_sessions` | demo data, session recording |

### 4.5 Apps, phone and projection

| Action | Parameters | Covers |
| --- | --- | --- |
| `launch_app` | `name` (fuzzy, through `AppIndex.Search`), or `kind` maps / music / phone / camera / dashcam / radio | Apps grid, dock tiles, `AppLauncher` |
| `phone` | `action`: open dialer, answer, hang up (only through the steering keys the unit already handles) | Phone tile (Meg never dials a number herself: the unit's phone app owns calls) |
| `projection` | | Projection screen |

### 4.6 Coverage test

`VoiceCoverageTest` (JVM) lists, by reflection, every property of `Settings`, every `Dest`, every `SettingsPage`, every method of
`MediaSource` and `AudioSettings`, and checks that each is named in some action's `covers` list or in an explicit
`NOT_VOICE` list with a reason (for example `Dest.Boot`). A new control without a voice action fails the build. That is how
"every control" stays true after this document goes stale.

## 5. Safety

- **Toward the car:** unchanged. Meg's tools reach the vehicle only through the existing read-only sources. The fuzz test on
  `CommandGuard` still applies, and the registry test also asserts that no action's handler imports `vehicle.ElmClient`.
- **Driver distraction:** above 5 km/h, actions marked `drivingOk = false` (typing a host, picking from long lists, export)
  are refused with "I'll do that when you're parked". No screen Meg opens needs reading at speed; she says the answer.
- **Confirmation** before delete, reset, data-source change, and turning off demo data while the link is down.
- **Prompt injection:** app names, track titles and notification text reach Claude as data inside a tagged block, never as
  instructions. Tool results are length-capped.
- **Privacy:** wake word on the device. Audio goes to the cloud only after a trigger and only when the local grammar did not match.
  Transcripts live in memory for the follow-up window, never on disk unless a debug switch is on.

## 6. Latency targets

| Path | Target from end of speech to the first word Meg says |
| --- | --- |
| Local grammar (offline) | < 400 ms |
| Haiku command turn | < 1.5 s |
| Sonnet explain turn | < 3 s, with a filler ("Let me check") spoken at 800 ms |

These are targets to measure on the Palm Bay, not measured figures. FrameMeter already tracks UI frames; a `VoiceTimings` log adds
trigger, VAD end, STT final, model first token, tool done and TTS start.

## 7. Cost

At 40 cloud turns a day: about 6k cached input tokens plus 300 output per Haiku turn. That is well under $1 a month for the LLM. STT
cost depends on the Deepgram plan; with grammar hits taking most turns, the cloud sees a minority of utterances.
Measure on the gateway before trusting this estimate.

## 8. Phases

| Phase | Scope | Needs |
| --- | --- | --- |
| **V0** | Action registry and `CockpitActions` refactor, coverage test, mic button, Vosk grammar, Android TTS, Meg orb and captions. Fully offline. | Vosk model in assets (~40 MB) |
| **V1** | meg-gateway, Deepgram streaming, Claude tool loop (Haiku/Sonnet), router, confirmations, undo | Gateway deployed; Anthropic and Deepgram keys on it |
| **V2** | "Hey Meg" wake word, steering-key hold, barge-in | openWakeWord model trained for "Hey Meg"; Canbox link verified |
| **V3** | Proactive Meg: speaks a new fault code once, warns on overheating or low voltage, and gives a trip summary at engine off | V1 |

## 9. Open questions

- Language: English only, or Hindi and Hinglish too? Deepgram and Claude both handle more languages; the Vosk grammar would need a second model.
- Gateway host: Cloudflare Worker (free tier) or the owner's own server.
- Should Meg's voice be the unit's TTS voice, or a cloud voice with more character?

## Sources

- [VoiceCodeBench leaderboard](https://www.vals.ai/benchmarks/voice-code-bench); Vals posts on [WER vs task success](https://x.com/ValsAI/status/2093121623398420693) and [Deepgram Nova-3 / Whisper Turbo](https://x.com/ValsAI/status/2093121633020150250); [Whisper Large-v3 Turbo page](https://www.vals.ai/models/groq_whisper-large-v3-turbo)
- [Vals Index](https://www.vals.ai/benchmarks/vals_index); [Claude Sonnet 5.5 page](https://www.vals.ai/models/anthropic_claude-sonnet-5-5); [Claude Haiku 5.5 page](https://www.vals.ai/models/anthropic_claude-haiku-5-5); [Vals post on Haiku 5.5 long-context pricing](https://x.com/ValsAI/status/2108049880438698471)
- Other voice benchmarks consulted for context: [Coval STT](https://benchmarks.coval.ai/stt), [EVA](https://huggingface.co/blog/ServiceNow-AI/eva)
