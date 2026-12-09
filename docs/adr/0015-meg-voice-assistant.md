# ADR-0015: Meg, a voice assistant built on one action registry, a local grammar and Claude tool use

Status: Proposed

## Context
The owner wants a voice assistant named Meg that can reach every control in the cockpit. The head unit is often offline (phone
hotspot), the app must stay read-only toward the car (ADR-0003), and the APK must hold no cloud secrets (SECURITY.md).
The screens change app state through many separate lambdas, so a voice layer built beside them would drift from the UI.
Full design and benchmark notes: [docs/VOICE.md](../VOICE.md).

## Decision
- One `VoiceAction` registry (pure Kotlin, `voice/core`) and one `CockpitActions` facade. The screens and Meg call the same facade.
  `VoiceCoverageTest` fails the build when a `Settings` field, `Dest`, `SettingsPage`, `MediaSource` or `AudioSettings` method has
  no action and is not listed in `NOT_VOICE` with a reason.
- Two paths to understand speech. A local grammar, generated from the registry and run by on-device Vosk, handles common commands
  offline. Anything else goes to Deepgram Nova-3 streaming STT (chosen from vals.ai VoiceCodeBench as the fastest accurate streaming
  model), then to Claude with the registry as tools: Haiku 5.5 for command turns, Sonnet 5.5 (#2 on the Vals Index) for explain
  turns, picked by an on-device rule router.
- Android TextToSpeech for replies; a short reply policy; confirmation for destructive actions; refusals of typing-heavy actions above 5 km/h.
- Cloud keys live on a small gateway (meg-gateway). The unit holds a per-device token in the Android Keystore.
- No action clears fault codes or sends OBD commands. CommandGuard is unchanged.
- Code lives in `voice/*` packages of `:app` with package rules in ArchitectureRulesTest (ADR-0010), not in a new Gradle module.

## Consequences
+ "Every control" is enforced by a test rather than by a list in a document.
+ Media, volume, screens and settings work with no network and no key.
+ The UI refactor onto `CockpitActions` also removes duplicate state-changing code from the screens.
- A ~40 MB speech model in the APK, a gateway to run, and two cloud vendors (Deepgram, Anthropic).
- Model and STT picks follow benchmark snapshots from late 2026; revisit them when the leaderboards move.
