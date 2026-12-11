# ADR-0015: Meg, a voice assistant built on one action registry, a local grammar and Claude tool use

Status: Proposed (model picks pending the bake-off in docs/VOICE.md section 2.4)

## Context
The owner wants a voice assistant named Meg that can reach every control in the cockpit. The head unit is often offline (phone
hotspot), the app must stay read-only toward the car (ADR-0003), and the APK must hold no cloud secrets (SECURITY.md).
The screens change app state through many separate lambdas, so a voice layer built beside them would drift from the UI.
Full design and benchmark notes: [docs/VOICE.md](../VOICE.md).

## Decision
- One `VoiceAction` registry (pure Kotlin, `voice/core`) and one `CockpitActions` facade. The screens and Meg call the same facade.
  `VoiceCoverageTest` fails the build when a `Settings` field, `Dest`, `SettingsPage`, `MediaSource` or `AudioSettings` method has
  no action and is not listed in `NOT_VOICE` with a reason.
- Voice only: "Hey Meg" (on-device wake word, on by default) is the trigger, with a steering-key hold as backup. No on-screen
  button. Meg shows up as a glow line and captions at the bottom of the screen, also as an overlay over other apps.
- Tasks run end to end in the app that owns them: navigation starts in Google Maps from the current location (place found
  through Places, called from the unit, ambiguity settled by voice), calls go through the paired phone, music starts through the music
  app's media session. Choices and yes/no are answered by voice.
- Languages: English, Hindi and Hinglish (Bengali out of scope); Meg replies in the language she was spoken to.
- A cascade: speech to text, then Claude doing the work through the registry as tools, then text to speech. A local grammar,
  generated from the registry and run by an on-device recogniser, handles common English and Hindi/Hinglish commands offline.
  Anything else goes to cloud STT: ElevenLabs Scribe v2 Realtime, so one vendor and one key cover hearing and speaking; it writes
  Hinglish naturally and numbers as digits in a first check. Deepgram Nova-3 multilingual (#5 on vals.ai VoiceCodeBench) is retested
  once its key is verified.
- Claude tiers picked by an on-device router: Sonnet 5.5 (#2 on the Vals Index) for Hindi, Hinglish and explain turns;
  Haiku 5.5 for English command turns.
- ElevenLabs Eleven v4 Turbo for replies (#2 on the Artificial Analysis TTS arena, Hindi supported, audio tags for emotion), with Android TextToSpeech as the offline fallback; a short reply policy; confirmation for destructive actions; refusals of typing-heavy actions above 5 km/h.
- No gateway: the unit calls Anthropic, ElevenLabs and Google directly. Their keys are entered on the unit and stored encrypted under
  an Android Keystore key, never in the APK or the repository. This is a one-car personal project, so a hosted proxy (Modal was
  considered) would add cost, latency and a service to run without protecting anyone; revisit if Meg ships to a second car.
- No action clears fault codes or sends OBD commands. CommandGuard is unchanged.
- Code lives in `voice/*` packages of `:app` with package rules in ArchitectureRulesTest (ADR-0010), not in a new Gradle module.

## Consequences
+ "Every control" is enforced by a test rather than by a list in a document.
+ Media, volume, screens and settings work with no network and no key.
+ The UI refactor onto `CockpitActions` also removes duplicate state-changing code from the screens.
- A ~40 MB speech model in the APK and cloud vendors to manage (Anthropic, ElevenLabs, Google Maps Platform; Deepgram if it wins the retest).
- Keys sit on the unit: root access to it exposes them. Mitigated by spend caps in each vendor console, a Google key restricted to
  the app's signature, and rotation if the unit changes hands.
- An always-armed wake word costs 1–2 % of a core and needs a custom-trained model before the first build.
- Overlay, `CALL_PHONE` and location permissions on the unit; Meg only knows routes she started (she cannot read Google Maps' screen).
- Model and STT picks follow benchmark snapshots from late 2026; revisit them when the leaderboards move.
