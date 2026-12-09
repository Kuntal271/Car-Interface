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
- Languages: English, Hindi and Hinglish (Bengali out of scope); Meg replies in the language she was spoken to.
- A cascade: speech to text, then Claude doing the work through the registry as tools, then text to speech. A local grammar,
  generated from the registry and run by an on-device recogniser, handles common English and Hindi/Hinglish commands offline.
  Anything else goes to cloud STT: Deepgram Nova-3 multilingual (Hindi-English code-switching, measured on vals.ai VoiceCodeBench),
  with Sarvam Saaras as the runner-up for Hindi-heavy speech. vals.ai has no Indian-language speech
  benchmark, so a bake-off on recordings from the car confirms the pick before V1.
- Claude tiers picked by an on-device router: Sonnet 5.5 (#2 on the Vals Index) for Hindi, Hinglish and explain turns;
  Haiku 5.5 for English command turns.
- ElevenLabs Eleven v4 Turbo for replies (#2 on the Artificial Analysis TTS arena, Hindi supported, audio tags for emotion), with Android TextToSpeech as the offline fallback; a short reply policy; confirmation for destructive actions; refusals of typing-heavy actions above 5 km/h.
- Cloud keys live on a small gateway (meg-gateway), a Modal web endpoint with one warm container (not a Modal Sandbox). The unit holds a per-device token in the Android Keystore.
- No action clears fault codes or sends OBD commands. CommandGuard is unchanged.
- Code lives in `voice/*` packages of `:app` with package rules in ArchitectureRulesTest (ADR-0010), not in a new Gradle module.

## Consequences
+ "Every control" is enforced by a test rather than by a list in a document.
+ Media, volume, screens and settings work with no network and no key.
+ The UI refactor onto `CockpitActions` also removes duplicate state-changing code from the screens.
- A ~40 MB speech model in the APK, a gateway to run, and cloud vendors to manage (Anthropic, Deepgram, Sarvam, ElevenLabs, Modal).
- Model and STT picks follow benchmark snapshots from late 2026; revisit them when the leaderboards move.
