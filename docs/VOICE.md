# Meg: the cockpit voice assistant

Status: built and in daily use on the phone demo. This document began as the design; where it differs, section 2.5 (her harness), the phrasing table in
section 4.3 and the code say what she does now: chat runs through OpenRouter (`tencent/hy4-flash`) acting only through her own grammar, her voice (Leda by default) and hearing are
Microsoft MAI models through OpenRouter with the phone's voice as fallback, and the keys come from the build's `.env` (README, "API keys"), not from
the unit. The everyday journeys and their tests are in [teams/meg-daily.md](teams/meg-daily.md). The decision record is
[ADR-0015](adr/0015-meg-voice-assistant.md).

Meg is the voice of the cockpit. Anything you can tap, you can say, and there is nothing to tap to call her: you say "Hey Meg".
She carries a task to the end in whichever app owns it ("set destination to Phoenix" opens Maps and starts navigation from where
you are). She answers in one or two short sentences, she never sends
anything to the car (the [CommandGuard](adr/0003-read-only-command-guard.md) stays the only path to the OBD adapter), and the
everyday controls (media, volume, screens, settings) work with no network at all.

## 1. Goals and non-goals

| Goal | How |
| --- | --- |
| Every control can be reached by voice | One action registry used by the screens *and* by Meg. A coverage test fails the build when a control has no voice action (section 5). |
| Voice only | "Hey Meg" is the trigger, on by default. No on-screen button; a steering-key hold is the backup (section 3.2). |
| Tasks done end to end | One sentence becomes the finished job in the app that owns it: navigation in Maps, calls through the paired phone, music in the music app (section 4.7). She asks only when there is a real choice. |
| Fast for common commands | A local grammar handles "next song", "volume 12", "open trips" on the device in well under a second, with no cloud call. |
| Smart for everything else | Free-form requests ("it's too bright and play something", "why is my boost low?") go to Claude, which calls the same actions as tools. |
| Safe while driving | Short spoken replies, no reading of long lists, a confirmation before anything destructive, nothing that writes to the car. |
| Works offline | The grammar, the on-device speech recogniser and Android TTS need no network. Only the free-form path needs one. |
| No secrets in the APK | Cloud keys are entered on the unit and kept encrypted under an Android Keystore key (section 3.8); the APK and the repository never hold one. |

Non-goals: clearing fault codes (mode 04) or any other write to the car, sending messages for now (Android offers no way to
send a WhatsApp or SMS without a tap, and a read-back flow is a later phase), and an always-open microphone stream to the cloud.

## 2. Languages and models

Meg speaks **English, Hindi and Hinglish**. Bengali is out of scope. She answers in the language the driver used, so Hinglish gets a
Hinglish reply. Every turn carries a `lang` tag (`en`, `hi`, `hi-en`) from the speech recogniser, so the right voice
speaks the reply.

How sure each pick is: the vals.ai pages were read directly (VoiceCodeBench and the Vals Index, 9 Dec 2026). **vals.ai has no
Hindi or code-switched speech benchmark.** VoiceCodeBench is 300 English workplace clips, and MGSM (multilingual maths) is archived. So the Indian-language picks below rest on vendor
documentation and vendor-run tests. They are the candidates for a bake-off on recordings made in this car (section 2.4), not settled choices.

### 2.1 Speech to text

**Newer than this section:** `docs/SPEECH.md` (December 2026) measured the recognisers again and says what runs now: MAI-Transcribe
through OpenRouter as "Best" (the default), Android's own otherwise.

What vals.ai shows ([VoiceCodeBench](https://www.vals.ai/benchmarks/voice-code-bench), English only, updated 24 Sep 2026):

| Model | Task success | Time to first partial | Cost / task |
| --- | --- | --- | --- |
| GPT Live Transcribe | 67.67 % (#1) | 2.52 s | $0.0190 |
| Grok Voice Transcribe 2.0 | 65.33 % | 2.41 s | $0.0037 |
| GPT 4o Transcribe | 59.67 % | batch | $0.0031 |
| Deepgram Nova-3 (Streaming) | 59.33 % (#5) | 2.17 s | $0.0054 |
| Whisper Large-v3 Turbo | 57.00 % | batch | $0.0007 |
| Google Cloud Chirp 3 | 55.33 % | 7.55 s | $0.0180 |

The ~70 s "latency" column on that page is the total time to stream a 35–123 s clip, not a delay you would hear. Vals says time to
first partial is what counts for voice. Vals also finds that dates, times, plain numbers, percentages and measurements are
"effectively solved"; the failures are in URLs, e-mail addresses, file paths and commands. Meg's commands are mostly plain numbers
("volume 12", "redline 6200"), so in English any of the top streaming models will do. **Language coverage decides the pick, not this table.**

Language support for Meg's three languages:

| Option | English | Hindi | Hinglish (code-switched) | Notes |
| --- | --- | --- | --- | --- |
| Deepgram Nova-3 | yes | yes | **yes**: `language=multi`; Deepgram's launch post lists Hindi among its 10 code-switching languages | #5 on VoiceCodeBench (English); Hindi numeral formatting not supported in multilingual mode (third-party report, May 2026) |
| Sarvam Saaras v3 / v4 | en-IN | yes | yes (built for code-mixed Indian speech) | Streaming over WebSocket; vendor claims < 250 ms median. One developer measured ~0.77 s to the final result and got no partial results. Not on vals.ai |
| AI4Bharat IndicConformer (open weights) | no | yes | partly | Would need a self-hosted GPU; no 2026 numbers found |
| On-device (Vosk / Android offline) | yes | yes (Vosk small Hindi model) | through phrase lists | Grammar mode only, for the fast path |

Decision (to confirm by the bake-off):
- **Cloud STT: ElevenLabs Scribe v2 Realtime** (`scribe_v2_realtime` over a WebSocket, keyterms for "Meg", app names and fault
  codes). One vendor and one key for hearing and speaking. On VoiceCodeBench (English) it scores 55.33 % task success, 2.69 s to first
  partial, and 94.9 % word accuracy, against Nova-3's 59.33 %, 2.17 s and 90.5 %: slightly behind on exact values, ahead on plain words.
  A check on Meg's own Hindi and Hinglish clips (batch `scribe_v2`, clean synthetic audio, not yet road noise) came back right, with
  Hinglish written the natural way, English words in Latin and Hindi in Devanagari, and numbers and codes as digits:
  "Battery voltage low है। सिर्फ 11.6 volts engine start करके रखिए।", "Fault code P0299 है। Turbo boost कम आ रहा है।"
  That avoids Nova-3's Hindi-number problem.
- **Candidate: Deepgram Nova-3 multilingual**, retested once its key is verified. It is #5 on VoiceCodeBench and handles
  Hindi-English code-switching, but in multilingual mode it writes Hindi numbers as words.
- **Runner-up: Sarvam Saaras**, built for code-mixed Indian speech, if both miss Hindi-heavy commands in the car.
- **On the device:** a grammar-mode recogniser for English and Hindi (Hinglish phrases written in Latin script), for the offline fast
  path.

### 2.2 The brain: an LLM with tools

The framework is a **cascade**: speech to text, then a large model that does the work by calling the app's actions as tools, then
text to speech. That is the right shape for Meg:
- the model sees text and calls typed tools, so every action stays checkable (schemas, confirmations, the coverage test);
- each stage can be swapped per language (for example Sarvam for Hindi-heavy speech) without touching the rest;
- the offline fast path skips the model completely.

The alternative, one speech-to-speech model, gives lower latency on easy turns but is weaker on Hindi, harder to give a strict
tool contract, and has no offline path. It is not chosen.

What vals.ai shows ([Vals Index](https://www.vals.ai/benchmarks/vals_index) v2.2, 8 Dec 2026; finance, coding, legal and tax agent work):

| Model | Vals Index | Price in / out per M tokens | Cost / test | Duration / test |
| --- | --- | --- | --- | --- |
| Claude Fable 5.2 | 70.06 % (#1) | | $17.94 | 43 m 42 s |
| Claude Sonnet 5.5 | 69.45 % (#2) | $2 / $10 | $16.18 | 1 h 26 m |
| Gemini 4 Neon | 69.23 % (#3) | | $7.40 | 31 m 25 s |
| Claude Opus 5.5 | 68.70 % (#5) | | $24.77 | 1 h 25 m |
| Claude Haiku 5.5 | 57.04 % (#24 of 47) | $0.10 / $0.50 | $3.18 | 50 m |

These are long agent tasks. A Meg turn is one utterance and one to three tool calls, so the index sets the quality ceiling, and
price, speed and language quality decide the tier.

Decision: **two Claude tiers, picked by the router on the device:**
- **Sonnet 5.5** for every Hindi and Hinglish turn, and for "explain and advise" turns in any language (fault codes, trip
  analysis). It is #2 on the index, within 0.6 points of #1. The stronger tier gets the non-English turns until the bake-off shows
  Haiku handles them as well.
- **Haiku 5.5** for English command turns: one sentence, one tool. Its price rises 5x above 100k tokens of context (Vals); Meg's
  requests stay around 6k.
- A self-hosted open-weights model is possible behind the same interface. The best open models on the index score about
  8 points below Sonnet, and a self-hosted model needs a warm GPU all day. Not chosen.

Request shape (both tiers): streaming Messages API with client tools (`strict: true`, `eager_input_streaming: true`),
`tool_choice: auto`, `effort: low`, prompt caching on the stable prefix (tools, then system prompt), and the server-side model
fallback for refusals. The tool loop runs in the app, because the tools act on the app. Tool names and schemas stay English; the
system prompt tells Meg to reply in the turn's `lang`, in Devanagari for Hindi (better for TTS) and in Latin script for
Hinglish.

### 2.3 Text to speech: a voice that sounds human

Meg must sound like a person: warm, expressive, able to laugh lightly or sound concerned, in English, Hindi and Hinglish, with one
recognisable voice across all three. Android's built-in voice cannot do that, so it becomes the fallback, not the default.

**vals.ai has no TTS benchmark** (its only voice benchmark is VoiceCodeBench, which is speech-to-text). The ranking below uses the
[Artificial Analysis speech arena](https://artificialanalysis.ai/text-to-speech/leaderboard), a blind listener-preference test, as
quoted in search results (the site could not be opened from the build environment). Rankings there move weekly, and gaps of a few
dozen Elo points near the top are effectively ties.

| Model | Arena Elo (late 2026 snapshot) | Hindi | Emotion control | Streaming, first audio | Fit for Meg |
| --- | --- | --- | --- | --- | --- |
| Qwen-Audio-3.1-TTS-Plus | 1352 (#1) | **not confirmed** (16 languages, list not found) | style instructions, emotion tags | not confirmed for Plus | Out until Hindi is confirmed |
| **ElevenLabs Eleven v4 Turbo** | 1343 (#2) | yes (90+ languages) | **audio tags** ([laughs], [sighs], [whispers], tone words), same as Eleven v4 | WebSocket; ~150 ms to first speech (vendor) | **Primary** |
| ElevenLabs Eleven v4 | 1338 | yes | audio tags | slower than Turbo | Not needed: Turbo has the same tags for live use |
| Cartesia Sonic 3.6 | top tier (led both arenas, Aug 2026) | yes, including Hindi written in Latin script (Hinglish) | emotion tags **English only** (third-party reports) | ~101 ms median first audio (Vapi benchmark) | Runner-up when speed matters more than Hindi emotion |
| Google Gemini 3.1 Flash TTS | top of the board in May 2026 | yes (one of 24 languages rated high quality) | 200+ audio tags and plain-language style ("say it warmly"), which steer Devanagari text too | streaming only on the preview model | Runner-up for Hindi expressiveness |
| Sarvam Bulbul v3 | not on the arena | yes, built for Indian languages and code-mixing | no explicit emotion switch; prosody inferred from the text; pace 0.5–2.0 | streaming mode; < 250 ms claimed for the newer V4 Flash | Runner-up for the most natural Indian accent |

**Since 24 December 2026** she speaks through OpenRouter: Gemini's Leda (the default, the owner's pick of 25 December), and
Microsoft MAI voices Priya, Kavya and Priya in Indian English. First audio came in 0.40 to 0.65 s; $15 per million characters. The decision below is the one before it.

Decision:
- **Primary: ElevenLabs Eleven v4 Turbo.** It is the highest-ranked model that confirms Hindi, its audio tags give Meg real emotion,
  it streams fast enough for a voice turn, and one voice ID speaks English, Hindi and Hinglish, so Meg sounds like the same person in
  every language. Its key is stored on the unit like the others (section 3.8).
- **The voice, picked (December 2026).** Eleven female voices were judged blind by two models (Gemini and GPT, listening to the
  audio, 1 to 10 on warmth, emotion, naturalness and clarity) over 8 replies in English, Hindi and Hinglish. ElevenLabs led on
  emotion (7.1 to 7.2) and speed (first audio in about 0.25 s): Avani 7.80, Saavi 7.77, Simran 7.77, Monika 7.75; then Gemini 3.8
  Flash TTS Aoede 7.74 (2.5 s to first audio) and MAI Priya 7.43. The driver chose **Saavi**, shown in Settings as **Meg**. Each
  reply carries one audio tag for its mood ([warmly], [cheerfully], [concerned], [apologetic]; `voice/core/MegVoice.kt`). Deepgram
  Flux was left out: its key was refused, and OpenRouter's account settings block both Deepgram and ElevenLabs, so ElevenLabs is
  called directly.
- **Bake-off runners-up:** Gemini 3.1 Flash TTS (Hindi expressiveness) and Sarvam Bulbul v3 (Indian accent). Cartesia Sonic 3.6 is
  the speed option. The in-car test in section 2.4 adds a listening round: the same 20 replies, in all three languages and moods,
  rated blind by the people who will ride in the car.
- **Fallback: Android `TextToSpeech`**, the unit's default engine (en-IN and hi-IN voices; check the voice data is installed on the
  Palm Bay). It speaks whenever the network is down, the vendor returns an error, or the cloud voice has not produced audio within 3 s. It
  cannot act out emotion, so moods map to small pitch and rate changes only.

### 2.4 Bake-off before building V1

Record 90 commands in the car: 30 each in English, Hindi and Hinglish, at idle and at 80 km/h with music on, and include numbers, app names and fault codes.
Run them through ElevenLabs Scribe v2 Realtime, Deepgram Nova-3 multilingual (once its key works) and the on-device recogniser. Then score each transcript the vals way: the
turn passes only if Claude calls the right tool with the right arguments. The winner per language goes into config. The same set
becomes the regression test for prompts and model upgrades.

### 2.5 Meg's harness: a small model that talks and acts

Commands she recognises ("navigate to Indiranagar", "volume 12", "what's the time") stay with LocalGrammar: instant, offline,
tested. Everything else ("crack a joke", "bahut bhookh lagi hai", "kuch romantic sa bajao", "I'm so tired", "what's the weather")
goes to a small model through OpenRouter. The key comes from the build (`.env`, read through `config/ApiKeys.kt`); nothing is
typed or pasted on the phone. Without a key she says the app was built without one.

**The harness is four parts** (`voice/core/MegHarness.kt`), each its own function and JVM test:

- *Persona*: who she is (a warm, witty co-driver), how she talks (one or two spoken sentences, a tone tag the ElevenLabs voice
  acts out, Hinglish in Latin letters when the driver uses Hindi), honesty (never claim what she did not do, say plainly what the
  car cannot do), safety, and `[asking]` when she needs an answer.
- *Facts*: the full date, time and time zone; the trip; the car's readings; what is playing; where the car is and the weather
  there (`voice/android/MegWorld.kt`: last known position, the phone's geocoder, Open-Meteo, no key, fetched in the background when
  a turn starts); her notes; and a fresh topic and style for a joke, different every time (without it, twelve "tell me a joke"
  gave two setups).
- *Tool*: one tool, `act`, whose description is written from `voice/core/ActForms.kt`: every phrase form of her grammar the model
  may use, with an example each. A test parses every example and checks it lands on its own form; `ActForms.of` is an exhaustive
  `when` over `MegCommand`, so a new command does not compile until someone decides whether the model may use it.
- *History*: the last six exchanges as they really ended (what she said, not what the model first wrote), forgotten after five
  quiet minutes. Grammar turns go in too, so "that song again" works after "play Arijit". Stock lines ("I can't reach my chat")
  stay out.

**What she says after acting** (`MegHarness.telling`): the commands go through LocalGrammar and Planner exactly as if the driver
had said them, so the model can do anything the grammar can and nothing it cannot. Her own first words are spoken only when she
sent one command, it was done, and nothing is left for the driver (a message still needs Send). Otherwise a short **second round**
sends the model what really happened (a report, a failure, a phrase the car does not know) and she says that in her own words;
if it does not answer in time she says the planner's line. A question from the planner ("Which Rahul?") is asked as for any
command.

**Not the grammar's after all** (`Outcome.Pass`): a "what's the ..." with no note about it, a bare "yes" with no question asked,
and "who are you" go to the model; only with the chat off does she say the plain line. "What's the time" used to fall into this
gap and get "I can only do quick commands".

**Benchmark**: `MegBenchTest` (`./gradlew :app:testDebugUnitTest --tests '*MegBenchTest*' -PmegBench=<dir> --rerun`) sends the
59 requests of `app/src/test/resources/meg/bench.tsv` (English, Hindi, Hinglish, jokes, feelings, several commands at once,
ambiguous and adversarial talk, follow-ups) through the real request (`BrainWire`), planner and second round, scores each by rules
(right action, nothing claimed that was not done, no other scripts, no "I am an AI", length) and writes every answer. December
2026, Tencent Hy4 Flash:

| | Passed | Median to final words | 90th percentile | Notes |
|---|---|---|---|---|
| First scored run (one round; tool already written from the grammar) | 51 of 59 | 1.2 s | 1.8 s | Said "remembered" without remembering, sent "open settings" for the AC, a form's note copied into a command, Chinese characters, two joke setups in twelve tries |
| After | 55 to 56 of 59 | 0.9 s | 1.3 to 1.5 s | Second round on about one in six; the misses are judgement calls (unmute for "I can't hear anything") |

**Is it still the right model? (backlog 15, 23 December 2026)** Eight models through OpenRouter, three runs each of the chat bench (59 questions) and
the screen bench (48 steps, 12 whole tasks, 3 pictures), four at a time from this container, not from a car. Seven questions were brought up to
date first (they were older than timed reminders), so these scores do not compare with the ones above. Same rules for every model.

| Model | Chat, right of 59 | First sentence, medians | Screen steps of 48 | Tasks of 12 | 40 chats a day, a month |
|---|---|---|---|---|---|
| Meta Muse Ember 1.1 (1) | 56, 55, 57 | 0.66 to 0.68 s | 48, 48, 48 | 12, 12, 12 | $0.07 |
| **Tencent Hy4 Flash (in the app)** | 55, 54, 55 | 0.64 to 0.93 s | 48, 48, 48 | 12, 12, 12 | $0.04 |
| DeepSeek V4.1 Flash (14 Dec) | 53, 55, 55 | 0.57 to 0.61 s | 48, 48, 48 | 12, 12, 12 | $0.09 |
| Z.ai GLM 5.3 Flash (1) | 55, 51, 57 | 0.85 to 0.94 s | 48, 48, 48 | 11, 12, 12 | $0.19 |
| Google Gemini 3.5 Flash-Lite (1) | 53, 52, 53 | 1.24 to 1.67 s | 45, 45, 45 | 9, 9, 10 | $1.14 |
| OpenAI GPT-6 Luna | 52, 49, 53 | 0.91 to 1.06 s | 48, 48, 47 | 11, 12, 11 | $0.08 |
| Qwen4 35B A3B | 51, 52, 49 | 0.48 to 0.61 s | 33, 36, 34 | 9, 9, 9 | $0.07 |
| Anthropic Claude Haiku 5.5 | 47, 46, 45 | 0.98 to 1.07 s | 48, 48, 48 | 12, 12, 12 | $0.50 |

(1) Refuses a request with thinking turned off, which is what the car sends, so it ran with `effort: minimal` and room for it.

One false claim in all (GPT-6 Luna). All read the three pictures. **The app stays with Hy4 Flash**: the bar was 2 more right answers, Muse Ember has
1.3 on average, and it takes longer per screen step (0.66 to 0.72 s against 0.46 to 0.69 s). Muse Ember is the one to try next time. The prompt
was written with Hy4 Flash in view, which favours it. The whole comparison cost about $0.65.

Talk after "Hey Meg" that is not a command is answered if it is at most 30 words (`ReplyGate.MAX_CHAT_WORDS`) and the chat has a
key. No network: she says so at once (the unit's connectivity is checked first). A refused key: she says the key stopped working.

### 2.5a Streamed replies

The chat request asks for `"stream": true`. OpenRouter then sends its answer as server-sent events, and she starts speaking at the
first complete sentence instead of after the whole answer.

**The parts, all pure and tested in voice/core:**
- `SseLines` turns the byte stream into event payloads.
- `SentenceSplitter` cuts the growing text into sentences. It does not cut at "2.5 km", "Dr.", "7 p.m. tomorrow", "wait... what" or
  `"Hi!" she said`, and it knows the Hindi danda.
- `StreamHold` decides which sentences may be said before the reply is complete. A sentence is said early only when nothing later
  can change it. It is held, together with every sentence after it, in these cases:
  - **The model has started calling act.** What she says after acting comes from what really happened.
  - **It claims an action** (`MegClaims`). With no act call, it would be replaced.
  - **The reply opens with a bracket not yet closed.** It may be the model thinking aloud.
  - **It goes past the 260-character limit.**

  Nothing said early is ever taken back. When the answer is complete, only the rest is said.

**Measured on hy4-flash:** the words stream first and the act call comes after them. So a reply that acts ("Let me soften the
cabin for you, yaar. I'm lowering the volume a bit.") says its first, non-claiming sentence early. The claim waits for the command
to run and for `MegHarness.telling`.

**The voice.** The cloud voice synthesises each part as it comes. `TurnVoice` and `SayChain` speak the parts in order on the same
voice, and `CloudSpeech.prefetch` fetches the next part's audio while the current one plays. ElevenLabs' first audio takes about
0.30 s whatever the text length, so per-sentence synthesis costs nothing extra.

ElevenLabs' WebSocket stream-input endpoint was not usable. The container's proxy refuses it (HTTP 404), and the app has no
WebSocket client (no OkHttp). Without the cloud voice, the phone's voice says the parts one after another.

**Failure and barge-in:**
- A stream that fails before its first sentence is asked once more as a whole reply.
- A stream that fails after she began ends with "Sorry, I lost the line there."
- A tap, the steering key or a close cuts the stream (`Brain.cancel`) and the voice at once (`TurnVoice.hush`).

**Measured (`StreamBenchTest`, 22 questions per run, two runs).** This is time to first audio, from the question sent to the first
ElevenLabs PCM bytes:

| Run | Whole reply (median / p90) | Streamed (median / p90) |
|---|---|---|
| 1 | 1,234 / 1,616 ms | 999 / 1,428 ms |
| 2 | 1,137 / 1,600 ms | 1,024 / 1,200 ms |

What she would say (the early sentences, then the rest) equals the full reply in 22/22 runs, both times.

## 3. Architecture

```
 trigger                     listen                      understand                          act               answer
 ───────                     ──────                      ──────────                          ───               ──────
 "Hey Meg" (on-device)  ┐    AudioRecord 16 kHz mono     Local grammar ──match──────────────► ActionRegistry ─► Reply ─► TTS
 steering key (backup)  ┴──► AEC + noise suppression ─►  (Vosk grammar, ~150 phrases)         (one entry per    (≤ 2 short
                             Silero VAD (end of speech)       │ no confident match            control; same      sentences)
                             audio focus: duck media          ▼                               code the UI calls)
                                                         ElevenLabs Scribe (stream) ─► Router ─► Claude (tools) ───┘
                                                                                     Haiku 5.5 │ Sonnet 5.5
                                                                    Sonnet 5.5 │ Haiku 5.5 (EN commands)
                                                                    direct HTTPS from the unit (keys in the Keystore, section 3.8)
```

### 3.1 States

What the layer shows is `MegUi` (`voice/core/MegUi.kt`), driven by `MegController`:

`Idle → Listening → Working → Speaking → (linger 2.5 s) → Idle`, and `Asking → Listening (your turn) → Working → ...`

- **Your turn.** When she asks something (the planner's "Which Rahul?", her chat's `[asking]` question, a routine offer, or
  "Where to?" from `askDestination()`), she listens with `answering = true`: the question stays as the caption, its cards stay on
  screen (and can be tapped), and the reply gate never drops a short "haan". Silence gets one gentle "didn't catch that", then a
  quiet close. A question re-asked twice without an answer is dropped; a chain of her own questions and follow-ups ends after four.
- **Every state has a deadline** (`TurnDeadline`): listening 12 s (each new word restarts it, 30 s at most), working 20 s, speaking
  16 s plus the time to read the words. A recogniser or voice that never calls back ends the turn instead of leaving the layer up
  and "Hey Meg" deaf.
- **Barge-in**: a tap or the steering key while she listens, thinks or talks starts a new turn; a chat request in flight is cut
  off. "Hey Meg" itself is paused while she talks (her own voice would wake her) and listens again the moment she stops, not
  after the caption fades.
- **Calls**: a call during a turn ends it; while she is idle, a call takes the wake mic away and it comes back when the call ends.
- The parts (`Ears`, `Mouth`, `WakeEar`, `Brain` in `voice/android/MegParts.kt`) are interfaces, so every turn above is a
  Robolectric test with fakes (`MegTurnTest`).

### 3.2 Triggers

| Trigger | Detail |
| --- | --- |
| Wake word "Hey Meg" | **The** trigger, on from the first build. **One switch since 24 December 2026** (Settings > Meg > Answer when called): "Hey Meg", "Meg", "Hey girl", "Girl" and "Hey AI" are on or off together; the last four have only been measured on text, not on recorded speech. On-device only; no audio leaves the unit before it fires. **V0 (built):** Vosk `vosk-model-small-en-in-0.4` in free-form mode, matching "hey/hi/okay meg" in its words (`WakePhrase`). Measured on the bake-off clips: 9 of 12 wake phrases caught, 0 false triggers in 282 non-wake clips (grammar mode was far worse: 72 false triggers). Since perf round 2 the loop ran grammar-only for speed, which brought the false wakes back (48 in 282 clips: "Meg answers at random"). Now it is two-stage (`WakeMic.TwoStage`): the grammar recogniser proposes, and 0.4 s later the free-form recogniser re-decodes the last 2.5 s and must hear the phrase too. Measured: 9 of 12 caught (the 3 misses are unintelligible even to the free-form pass), 0 of 282 false. **More forgiving since demo v12** (an Indian-English speaker on a Galaxy S24 woke her 2 times in 10): the confirming pass also accepts sound-alikes ("hey make", "a meg", "hi mac", one word between allowed) over 3 s of audio, and a second "Hey Meg" 0.8–4 s after the first wakes her even when the free-form pass mishears it. Measured: said twice, 11 of 12 caught; 6 of 282 ordinary sentences now wake her (each closes silently, as the reply gate only answers commands). **Since 23 Dec 2026** the phrase said twice no longer wakes her unchecked: when the free-form pass does not write it out, the phrase must win against about 300 common words (`WakeContest`). On made voices one "Hey Meg" went from 17 to 29 of 30 in quiet and from 4 to 21 of 30 at 10 dB, and false wakes in 3 hours of talk and music from 54 to 7 (docs/SPEECH.md). Settings → Meg → "Hey Meg" shows the listener's state, mic level, the words it last heard and, with several phrases on, which one woke her. **Wake phrases** (`WakePhrase.ALL`, Settings → Meg → Wake phrases, stored as `wake=hey_meg,...`): one table row per phrase (id, label, grammar spellings, sound-alikes the confirming pass forgives, on by default, measured note); the grammar and both matchers are generated from it, and the listener re-arms with the new grammar as soon as the setting changes. Every word was checked against the model's vocabulary (it lacks "meggie", "meggy", "gurl", "hai"; "ai", "a i", "aye" and "girl" are in). A lone name counts only as the first thing heard (not "[unk] meg") and only when nothing or a command word follows ("Meg, play music" yes; "Meg is coming tomorrow", "girl, you won't believe it" no), and only "Hey Meg" wakes on a repeat. False wakes at text level, through the confirming matcher, on 140 sentences (81 hard car-talk lines in test resource `meg/wake_nonwake.txt`, full of "girl", "mag/make/mega/egg/megha" and "AI", plus the 59 requests in `meg/bench.tsv`; `WakeFalseWakeTest` pins them): "Hey Meg" 5 (its sound-alikes: "hey make sure", "a mag light", "okay mega sale", "hey man make", "kya haal hai meg"), "Meg" 0, "Hey girl" 1, "Girl" 1, "Hey AI" 1 (each of the last three is the phrase really said to someone else: "hey girl long time no see", "girl take your bag", "hey ai is everywhere"). Budget for a phrase on by default: at most 1 % at text level, which is only the floor (real audio adds mishearings). Only "Hey Meg" is on by default: it is the measured baseline, and the others stay opt-in although within the text budget, because none was measured on recorded speech, and a lone name in the grammar changes how "Hey Meg" itself decodes (the grammar can turn "hey meg" into "[unk] meg"). A synthetic check (espeak-ng voices through the real model, 420 renderings) found 0 false wakes for the new phrases and 2 for "Hey Meg", but the model caught synthetic "Hey Meg" only 1 time in 9, so it says little; "Hey AI" is the weakest: the free-form pass writes it as "hell i" or "and i", so she may often miss it. The 282 recorded clips are not in the repository; re-measure the new phrases on them before turning any on by default. **Reply gate** (`ReplyGate`): after a wake by voice, Meg answers only a command she understood, of at most 16 words; silence or talk she cannot act on closes the layer without a word. A tap on the mic button, the steering key, and answers to her own questions keep the full replies ("didn't catch that", "quick commands only"). The model (37 MB) downloads on first run. **V2:** an openWakeWord model trained for "Hey Meg" (ONNX Runtime, about 1–2 % of a core). Settings can turn it off; then the steering key is the only way in. |
| Steering wheel (backup) | The unit has no dedicated voice key in the Raise Ford key map. Use **hold PICKUP (0x52, state 2) when no call is active**. This depends on the Canbox→Android link, which is still unverified on this car. |
| No on-screen button | Deliberate. A small mic glyph in the status bar only shows that "Hey Meg" is armed (dim) or listening (cyan); it does nothing when tapped. |

### 3.3 Audio

- `AudioRecord` at 16 kHz mono from Android's voice-recognition source. No echo canceller or noise suppressor of our own yet: neither was ever tried on a unit.
- Audio focus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` while listening and speaking, held once from her question through the answer: the music ducks and is never paused.
  (With the phone's own recogniser, that one decides.) A turn prompt that is not urgent waits until she has stopped listening.
- Silero VAD (ONNX) ends the utterance after 600 ms of silence, with a 8 s cap.

### 3.4 Understanding

1. **Local grammar (fast path).** The phrase grammar is generated from the action registry: each action lists its phrases and slots
   ("volume {0..30}", "{next|skip} {song|track}", "open {screen}"), in English and Hindi/Hinglish ("gaana badlo", "awaaz badhao",
   "trips kholo"). On a match above the confidence threshold the action runs at once.
   This path needs no network and no key.
2. **Router.** On no match it decides between tiers with plain rules: any turn tagged `hi` or `hi-en` picks Sonnet; in English,
   words such as *why, explain, what does, normal, should I, fault, code, trip summary* pick Sonnet and everything else picks Haiku. The rules are a pure function with tests. If the cloud cannot be
   reached (no network, or a vendor error), Meg says "I can only do quick commands offline" and lists three examples.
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
changed ("Volume 12"); Meg shows it as a caption toast too. With music on, next, previous, pause, play, a seek and the volume are
only shown: the driver hears it happen, and her voice would lie over the song. What failed is always spoken.

`Risk.Confirm` actions (delete a trip, change the data source, reset the trip, turn off demo data while the link is down) ask
"Delete Tuesday's trip to the airport?" and wait for yes/no in `FollowUp`. "Undo" restores the last settings snapshot.

### 3.6 Answering

- At most two sentences, and no lists of more than three items while moving. "You have 3 fault codes, the first is P0299, turbo
  under-boost. Want the others?"
- Numbers in the driver's units (`Units`, `Fmt`) and spoken forms ("one point two bar").
- Demo data is always said: "That's demo data, the adapter isn't connected." This matches ADR-0012's labelling rule.

### 3.6a Speaking: how TTS is handled

- **One `Tts` interface, two engines.** `ElevenTts` (Eleven v4 Turbo over a WebSocket straight from the unit) and `AndroidTts`
  (offline fallback, the unit's default engine). The cloud voice is used whenever the network is up. If it has not produced audio
  within 3 s, the Android voice says that sentence; if the stream breaks, it takes over from the next one, so Meg is never silent.
- **When the online voice will not speak** (built, `MegVoiceChoice`, `CloudCredit`). OpenRouter answers 401 for a bad key and 402 for
  used-up credit. Either way the phone's voice takes over, she says why once, Settings > Meg > Voice says it too, and
  her own voice is tried again every 10 minutes, or at once when a voice is tapped. Her online hearing uses the same credits: it
  rests half an hour, or until her voice has spoken again. Tests cannot reach the internet, so they spend nothing.
- **Emotion.** Claude picks a mood for each reply from a fixed set and may add a few audio tags inline. The set: `warm` (default),
  `cheerful`, `calm`, `concerned`, `apologetic`, `playful`. The prompt gives one rule per mood: warnings (overheating, low voltage,
  a new fault code) are always `calm` or `concerned`, never playful; above 80 km/h replies stay `calm`; a joke is fine when parked.
  The app keeps only whitelisted tags ([laughs softly], [sighs], [warmly], [whispers], [excited], [serious]) and strips every other
  bracket, so captions never show tags and a transcript or song title can never inject one. `ElevenTts` sends the tags as text;
  `AndroidTts` drops them and maps the mood to pitch and rate (for example `cheerful` = pitch 1.05, rate 1.05; `calm` = 0.97, 0.95).
- **One Meg.** One voice for all three languages, chosen in the listening test. The Android fallback uses the closest
  female en-IN and hi-IN voices.
- **Language.** The turn's `lang` sets the language hint for the cloud voice, and picks the fallback voice: `en` → en-IN,
  `hi` and `hi-en` → hi-IN. If the fallback's Hindi voice is missing on the unit, Meg answers in English and the captions say why.
- **Text the voice can read.** Claude writes Hindi in Devanagari. Hinglish replies come back in Latin
  script for the captions, and a Devanagari copy (`speak` field) is what the voices read (Android's hi-IN voice reads Latin-script
  Hindi badly; the listening test checks whether Eleven needs the copy too). A
  pure `SpokenText` formatter turns units and codes into words before TTS: "1.2 bar" → "one point two bar" / "ek dashamlav do bar",
  "P0299" → "P zero two nine nine", "6200 rpm" → "six thousand two hundred r p m". It has JVM tests in all three languages.
- **Streaming.** The reply is spoken sentence by sentence as Claude streams it, so the first sentence starts before the last one is
  written. The cloud voice streams audio chunks the same way.
- **Common phrases cached.** "Okay", "Done", the numbers for volume and the confirmation prompts are rendered once in Meg's
  cloud voice and kept on disk, so the offline fast path still sounds like Meg, not like the fallback.
- **Audio.** Plays on `USAGE_ASSISTANT` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`: the music ducks under Meg and comes back after.
  Barge-in (the trigger, or the driver speaking) stops playback at once; echo cancellation keeps Meg from hearing herself.
- **Captions always.** Every spoken reply is also shown, so a missed word can be read when parked.

### 3.6b Sure, a guess, or not for her (built)

A whole plain command is SURE and acts. One caught by a word or two is a guess (`MegCommand.Loose`): with the network the chat reads the
whole sentence; without it she asks one short question and acts only on a yes. Talk about someone ("he said ...", "usko ...") is never a
guess, and when the chat still asks for a change of the route after such talk, she asks first (`Reported.careful`).

Measured on 23 December 2026, on qa-voice's fifth set (50 commands, 50 lines of talk, written unseen):

| | Before the fixes it led to |
|---|---|
| Grammar alone, commands | 16 at once, 27 to the chat, 7 wrong |
| Grammar alone, talk | 1 of 50 acts; no call, message or deletion |

The set has been read since, so a later score on it says little. The chat, three runs on 67 lines of talk: 63 acts of 201 before the prompt
told her that passengers and the radio are heard, 52 after; it still takes "mujhe office jaana hai abhi, baad mein baat karte hain" for a
request. The 59 benchmark commands: 57 right in each of the last five runs.

### 3.7 Where the code lives

Following ADR-0010 (no new Gradle modules, layering by package rules):

| Package | Contents | Rules |
| --- | --- | --- |
| `voice/core` | `VoiceAction` registry, grammar generator, router, state machine, reply formatting, tool-schema export | Pure Kotlin, no Android, no `Dispatchers` (added to ArchitectureRulesTest) |
| `voice/brain` | Claude client (Anthropic Java SDK, default base URL, key from `KeyStoreVault`), the tool loop, history trimming | No Android UI imports |
| `voice/android` | `AudioRecord`, VAD, wake word, Vosk, ElevenLabs STT and TTS sockets, `TextToSpeech`, audio focus, Keystore token | Adapters only |
| `ui/voice` | Meg layer (bottom glow line, captions, orb), choice cards, settings page; drawn as an overlay above other apps too | Must not import `voice/android` (same rule as `source/`) |

### 3.7a What the driver sees

The screens are drawn in the design canvas "Meg voice UX" (claude.ai artifact, private to the owner). The rules:

- **No box.** Meg is a 4 px glow line along the bottom of the main area (her mark's twin, 3.7b) with captions above it on a dark
  fade. The status bar and dock never change, and on Drive nothing dims, so the speed stays readable.
- **Two lines at most:** what you said (small, dim) and what she says or did (large). Hinglish captions are in Latin script.
- **A choice is shown and spoken.** When two places or two numbers match, numbered cards appear above the captions ("1 Phoenix
  Marketcity, Whitefield, 9 km") and the driver answers "pehla", "Whitefield" or "doosra". The cards are display, not buttons.
- **Yes/no is spoken.** A risky action shows what it will touch (the trip card) and waits 5 s for "haan" or "nahi".
- **She hands over to the app.** Once Maps, the call or the song is running, the captions fade after the reply and the app owns the
  screen. Meg's layer is a `TYPE_APPLICATION_OVERLAY` window, so it also shows over Google Maps or YouTube Music.
- **Amber only for warnings:** an amber glow and an amber label ("Low battery · 11.6 V") when she speaks up about the car.

### 3.7b Her mark

One mark wherever Meg appears (ui/voice/MegMark.kt): a core inside a ring of short segments, the app's segmented-gauge language,
and its twin, the light line along the bottom of her layer. The orb in her layer, the status bar button and the "Hey Meg" row in
Settings are the same mark; in the layer the mark and the line share one clock and one level, so they move as one.

The driver reads it out of the corner of an eye, in well under 0.3 s. Peripheral vision sees brightness, size and the direction
something moves, not colour or detail, so the looks differ in those first, and one rule covers them all: light drawn **in** towards
her means she is taking your words, light pushed **out** means she is talking, light **turning** means she is working.

| Look | When (MegUi) | The mark | The line |
| --- | --- | --- | --- |
| Idle | not in a turn | still: dim blue ring, small cyan core. Costs no frames | not shown |
| Listening | Listening | ring lit, small core; ring, core and glow swell with the driver's voice; a slow breath when silent | a lit stretch from the middle that widens with the voice |
| Your turn | Listening, answering | as Listening, plus a thin ring closing in from outside, every 1.8 s | as Listening, plus two sparks running in from the ends to the middle |
| Thinking | Working | dim ring with one bright segment turning (a turn in 1.2 s) | one spark crossing from left to right |
| Speaking | Speaking, Asking | large bright core, ring and glow moving with her voice, a thin ring leaving outward every 1.4 s | most of the line lit, sparks running out from the middle |
| Alert | Speaking with an alert | Speaking in amber, slower (2.4 s) and calmer | the same in amber |

- Asking is Speaking, not "your turn": while she reads the question out the mic is still shut, and "your turn" then would invite an
  answer nobody hears. The mark changes to "your turn" the moment the mic opens.
- Nothing flashes: brightness moves slowly (rings over 1.4 to 2.4 s) or a little (her voice moves size more than brightness). Amber
  appears only for a car alert. One hue at a time: the line fades cyan to nothing rather than blending into blue, because Midnight's
  lime would pass through green (DESIGN.md, rule 2).
- Mic level: the recogniser's input level (SpeechInput, onRmsChanged) goes into `MegLevel` (0..1, rises at once, falls over a few
  reports); her own voice is approximated (syllables, words and phrases as slow sines), since the voice players do not expose a level.
- Cost: one frame loop per mark while it moves, writing two floats that only the draw code reads, so a frame redraws the mark's own
  layer and recomposes nothing. Brushes and strokes are made once per size. A frame draws at most 12 arcs and a few circles and
  rectangles with those gradients: no paths, no blur, no allocation. A still mark draws once.

### 3.8 Cloud keys on the unit

There is no gateway. Meg runs in one car, owned by the person who builds it, so a hosted proxy would add a service to run, a
round trip and a bill without protecting anyone else. The unit calls each vendor directly over HTTPS.

- **Where the keys live:** one place. The one key (OpenRouter) is a line in the git-ignored `.env` at the
  repository root (template: `.env.example`). The build compiles them in as BuildConfig fields (app/build.gradle.kts), and the app
  reads them only through `config/ApiKeys.kt`. Nothing is typed, pasted or copied on the unit; a feature whose key the build did
  not have says so (Settings › Meg shows it under Voice). The keys are never in the repository or a log; they are in the APK.
- **How they are used:** the Anthropic Java SDK with its default base URL; ElevenLabs Scribe and TTS WebSockets with the key in
  the `xi-api-key` header (single-use tokens where ElevenLabs offers them); Places Text Search and Routes with a Google key
  restricted to the app's package name and signing certificate and to those two APIs.
- **Limits:** a spend cap or usage limit set in each vendor's console, and a daily request budget counted on the unit. Meg keeps no
  audio and no transcripts.
- **Accepted risk:** anyone with the APK or root on the unit could read the keys. For one personal car that is acceptable; rotate the keys
  if the unit is sold or sent for service. Revisit a small proxy only if Meg ever ships to a second car.

## 4. Every control, as a voice action

Inventory of the controls in the app today, from `Dest`, `Settings`, `AudioSettings`, `MediaSource`, `QuickPanel`, the screens'
buttons and `AppLauncher`. Actions take enum parameters instead of being one tool per button: about 40 tools cover every control, which
keeps Claude's tool choice accurate and the cached prefix small.

### 4.1 Navigation and system

| Action | Parameters | Example phrases | Covers |
| --- | --- | --- | --- |
| `open_screen` | `screen`: home, drive, car, media, phone, maps, apps, settings, trips, parking, diagnostics, sound, radio, projection | "open trips", "show the car", "go home", "kholo settings" (but "take me home" is `navigate_to` the place Maps saved as Home) | every `Dest` except Boot |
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
| `volume` | `level` 0–max, `step` ±n, `mute` on/off/toggle | "volume 12", "volume 50" (above the unit's scale: percent), "volume max", "louder", "mute", "unmute" (back to the level before the mute) | `SystemVolume` |
| `equaliser` | `preset`: flat, bass, punch, vocal; or `band` (60 Hz..8 kHz) + `db` −12..12 | "bass preset", "more treble" | `applyPreset`, `setBand` |
| `sound_balance` | `balance` −10..10, `fader` −10..10, `subwoofer_db` −10..10 | "fade to the front", "more sub" | balance, fader, subwoofer |
| `sound_switch` | `loudness`, `speed_volume`: on/off | "loudness on" | loudness, speed volume |
| `open_player` | `app` optional | "open YouTube Music" | Media "open player" |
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

**Built (offline grammar, `voice/core/CarTalk.kt`):**

| Command | Example phrases | What she does |
| --- | --- | --- |
| `CarHealth` | "how's the car?", "check the car", "gaadi kaisi hai" | One sentence from the live readings: problems first ("Heads up: the battery isn't charging, 12.1 volts, …"), else "All good. Engine 90 degrees, battery charging at 14.2 volts, fuel 62 percent, about 410 km left, and no fault codes." Without adapter data she says so. |
| `LogFuel` | "filled 30 litres for 3,200", "30 litre petrol dalwaya 3200 ka", "filled 25 litres for 2,650 at 45,210 km" | Saves a fill-up to the fuel log (litres required; price and odometer optional) and says the price per litre. |
| `FuelReport` | "what's my mileage?", "mileage kitna hai", "fuel stats" | Mileage (km/L), cost per km and this month's spend from the fuel log. |

#### 4.3a Proactive alerts (built)

Meg speaks first when the car needs the driver (`data/CarAlerts.kt`, wired in `MegCar.kt`). Each condition is an episode: said once
when it starts, then not again until it has cleared (hysteresis) and 15 minutes have passed. The amber line on her layer names it.

| Alert | Fires | Clears | She says (example) |
| --- | --- | --- | --- |
| Engine overheating | engine running and coolant ≥ 115 °C (`OverlayRules.COOLANT_STOP_C`); no cooldown, not held for a turn | < 108 °C | "The engine is at 116 degrees. Stop now and switch the engine off. Don't open the coolant cap until it's cold." |
| Engine hot | engine running and coolant ≥ 105 °C | < 100 °C | "The engine is running hot, 108 degrees. Turn the AC off, ease off, and stop when it's safe." |
| Stop the engine | a real fault code that means stop (P0217, P1285, P1299, P0524); never demo codes | the code goes away | "Stop when it's safe and switch the engine off. Fault code P1299: cylinder head overheat protection on." |
| Battery not charging | engine running and < 12.6 V for 30 s | ≥ 13.2 V | "The battery isn't charging: 12.1 volts with the engine running. Get the alternator checked soon." |
| Fuel low | fuel < 12 % | ≥ 15 % | "Fuel is low, 10 percent. About 70 km left. Say "find a petrol pump" when you're ready." (range from the fuel log's mileage) |
| Battery low | engine off and < 11.8 V for 30 s | ≥ 12.2 V | "The battery is low, 11.5 volts. Start the engine soon, or it may not crank next time." |
| New fault code | a code not announced before | the code goes away | "The engine computer has a new fault code, P0420: catalyst efficiency below threshold, bank 1. Details are on the Diagnostics screen." |

- The card and the banner say what she says: ease off at 105 °C, "Stop now. Switch the engine off." (pulsing) at 115 °C. A line that
  waited (a call) is said with the reading of the moment, and dropped once it no longer holds: an engine that has cooled, a refill.
- Several new codes: the most urgent is named (stop now, then soon, then pending and evaporative leaks).
- Announced codes are remembered across restarts (preferences `meg_alerts`), so a stored code is not repeated every morning; demo codes
  are kept apart from the car's own. Captions show "P0420"; the voice reads it letter by letter (`SpokenForm`).
- She waits until she is free: never during a turn or a phone call. Several waiting alerts are said most urgent first, and one that
  waited more than 10 minutes is dropped (it may no longer be true). The first alert comes 8 s after start, after her wake word.
- To a driver who last spoke Hinglish or Hindi, these, the speed and break lines and the service reminder are said in Hinglish, what to do
  before why ("Dheere chalaiye aur AC band kijiye, engine garam hai: 106 degree."). With no online voice and no Indian English voice on the
  phone they stay in English. The banners do not change.
- Settings → Meg → "Car alerts" turns them off; the screen overlays (Overlays.kt) stay either way.
- What she says unasked and needs nothing done (chat switched on, a voice picked, a place not on the map, a song that never started, why
  her voice changed) is one small line in the status bar, spoken as usual. Car alerts, reminders and answers keep the caption band.
- "2000 ka petrol", "tank full karwaya, 1800 lage": logged with the litres worked out from the last price paid, and read back; with no
  price known she asks for the litres. "Nahi, galat" or "undo that" within 30 seconds takes the fill out again.
- Fuel log: Trips → Trip B card → "Fuel log". Mileage uses the full-tank method (the litres of a fill are what was burned since the
  one before, so the first fill's litres do not count); the distance is the odometer when both fills have it, else the recorded trips.
  It is honest only when each fill tops the tank up. Stored in `fuel.tsv`; Demo data adds two invented fills (14.2 km/l).

#### 4.3b Service reminders (built)

Meg keeps track of eight service items (`data/Service.kt`, phrases and replies in `voice/core/ServiceTalk.kt`). Each item is due at
whichever limit it reaches first: a distance or a time since it was last done.

| Item | Every | Say when done |
| --- | --- | --- |
| Oil change | 10,000 km or 1 year | "oil change done", "changed the oil", "oil change ho gaya" |
| Tyre rotation | 10,000 km | "tyres rotated" |
| Air filter | 20,000 km or 2 years | "air filter replaced" |
| Brakes | 20,000 km or 1 year | "brakes checked" |
| Insurance | 1 year | "insurance renewed", "paid the insurance" |
| PUC certificate | 6 months | "got the PUC" |
| Coolant | 10 years | "coolant changed", "coolant flushed" (a top-up is not a change) |
| Timing belt | 240,000 km or 10 years | "timing belt changed", "cam belt replaced" |

- "What's due?" / "when is my next service?" / "service kab hai" lists what is due or close (within 500 km or 14 days), most urgent
  first, or "Nothing is due" with the next item. A question ("when is the oil change due?") is never recorded as done.
- Distance comes from the odometer when the car reports one (Canbox): the odometer at the record is kept. Otherwise the recorded
  trips since the record are added up. Time limits use calendar months.
- After Meg's start-up (and any fault-code announcement) she names the items that entered a new stage since she last said one: 14, 7,
  3 and 1 days before, on the day, then weekly; 500 and 100 km before, when due, then every 500 km. At most two, then "and 2 more on
  the Service page". With one item she says how to record that one. It follows Settings → Meg → "Car alerts".
- The belt and coolant intervals are the usual ones for this engine, not read from the manual. Never recorded on a car ten years past
  its model year (2015), they read "Due by age if never changed. Check the manual."; she says that once. They can be dated 12 years back.
- Diagnostics → the Service tile (in place of Engine load) opens the list: what each needs next, when it was last done, and a Done
  button (tap twice) that records it as done today at the current odometer. Stored in `service.tsv`; a real record replaces the
  demo one for that item.

#### 4.3c Two apps side by side (built)

| Say | Does |
| --- | --- |
| "split screen", "split view", "side by side", "split screen karo" | opens the last pair again (Maps + YouTube Music at first) |
| "open Maps and Spotify side by side", "split YouTube Music and Waze", "maps aur youtube music saath mein kholo" | finds both apps by their labels (exact name, then starts with, then contains) and opens them, the first on the left |

She answers from what happened: "Maps on the left, Spotify on the right.", "I couldn't find an app called Netflix.", or that the
system would not open windows. A pair that opened is remembered (Settings fields `splitLeft` / `splitRight`). Parser:
`SplitPhrases` (voice/core/SplitTalk.kt); launching: `SplitLauncher` (voice/android). Details and device notes: docs/INSTALL.md,
"Two apps side by side".

#### 4.3d Memory, usual trips, messages and several commands at once (built)

| Say | Does |
| --- | --- |
| "remember I parked on level 3 pillar B12", "remember the locker code is 4417", "locker code 4417 yaad rakhna" | keeps the note on the unit; a new parking note replaces the old one, and a note about the same thing replaces the earlier one |
| "where did I park?", "what did I tell you about the locker?", "what's the locker code?", "what do you remember?" | says the best match back in the second person ("You told me 2 hours ago: you parked on level 3 ...") |
| "forget that", "forget the locker code", "forget everything" | deletes the newest note, the best match, or all of them |
| "tell Mom we'll be late", "message Rahul that I'm outside", "Mom ko bolo ki main aa raha hoon" | opens the text message to the contact's mobile number, ready to send: one tap (sending on its own would need SEND_SMS) |
| "WhatsApp Rahul I'm late", "Rahul ko WhatsApp karo ki main late hoon", "text Mom on WhatsApp saying ..." | opens the chat in WhatsApp (WhatsApp Business when it is the only one) with the words typed: one tap on Send. A number without a country code gets the SIM's country, or +91. No WhatsApp: she offers a text message |
| a pause to think in the middle of a sentence: "set the destination to … Indiranagar", "call … Rahul", "play some … Arijit" | one sentence. The recogniser waits 1.5 s of silence for the end, and when what it heard is unfinished (it ends on "to", "and", "the", "ko", "aur", or is a command still missing its place, person or song) the microphone stays open up to 3 s for the rest, twice at most. A complete command ("volume up", "play", "navigate to Indiranagar") never waits |
| "set destination Indiranagar", "change destination to Koramangala", "set the location to MG Road"; "set the destination", "start navigation", "destination set karo" | navigates there (the "to" is optional: speech recognition often drops it). With no place said she asks "Where to?" and takes the answer as the place. On the cockpit's own map the place is looked up around the car (its last known position when the map is not on screen) and the best match is driven to without a tap; a place the map cannot find, or cannot look up offline, goes to Google Maps and she says so |
| "navigate to the office and call Rahul", "call Mom and then tell her I'm on the way", "next song then volume up" | up to three commands joined by "and", "then", "aur phir"... each part a command of its own; "her", "him", "them", "unhe" mean the person named before. A question on the way ("which Rahul?") is asked, and the rest is done after the answer |

**Usual trips.** Every navigation Meg starts is logged (place, time). In the first five minutes of a drive she looks for a place
driven to on at least 3 days of the same kind (working days or weekends) in the last 6 weeks, at a usual time (the median) within
30 minutes of now, and not driven to yet today. She asks "Heading to Office? You usually leave around 9:10. Shall I start
navigation?"; "yes" starts it, "no" leaves it. Each place is offered at most once a day. Settings → Meg → "Usual trips" turns it
off; Settings → Meg lists the notes, with a delete button each.

Everything is understood on the unit: there is no traffic data ("leave now to beat traffic" needs an online traffic service and a
key) and no open-ended planning by an online model. Code: `MemoryPhrases`, `MessagePhrases`, `RoutineReplies` (voice/core),
`Compound` (notes, messages, several commands), `FileMemoStore`, `FileNavLog`, `RoutineFinder` (data), `RoutinesEffect`.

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
| `phone` | `action`: open dialer, answer, hang up | Phone tile (dialing a contact is `call_contact`, section 4.7) |
| `projection` | | Projection screen |

#### 4.5a Closing things, and the cockpit's own controls (built)

"Close YouTube", "YouTube band karo", "close this app", "close everything", "go back". Android lets no app end another one, so closing
is what a driver means by it (`AppCloser`): the app's sound stops, Cockpit comes over it (a pop-up window included), and up to Android
13 what is left of it behind Cockpit is ended too (`KILL_BACKGROUND_PROCESSES`; from 14 it stays in the background). She says what
happened. When Android keeps Cockpit behind the app (Cockpit is neither the home app nor allowed over other apps) she says that instead.
Google Maps' route ends through its notification's own Exit button; without notification access she says to end it in Maps. "Close" said
of a car window, a door or the AC is not hers and goes to the chat. "Turn off X" closes an app only when X is an installed app's name.

The controls (`CockpitAct`, carried out by `CockpitActs` with the same state the finger changes): brightness (a figure, up, down, full,
Android's own), night or day colours, the standby clock, the quick panel, Drive's faces, zoom, recentre and spoken turns of the
cockpit's map, export of trips, deleting the last trip or fill-up (she asks first), the dash cam and camera apps, Wi-Fi, Bluetooth and
hotspot, Android's settings, and the card on screen. Wi-Fi and the hotspot only open Android's page, because an app may not switch them;
she says so. Each act reports what came of it (`CockpitDid`), and `CockpitReplies` speaks only from that.

These phrases are not a list of sentences. A `WordRule` names the groups of words a control needs one of each from ("screen" and "off")
and what may stand beside them, and every word must be accounted for, so new word orders are understood and "play dark mode playlist" is
not. The first version was a list of patterns: it knew 318 of the 331 controls it was written against and 30 of 106 it had never seen.
The rules are tested against both sets (`app/src/test/resources/voice/control-phrases*.tsv`, with 160 traps: songs, places, contacts and
questions that only look like a control). They were written by the voice tester, not recorded.

### 4.7 Tasks in other apps, done end to end

Each of these is one tool that finishes the job, so "set destination to Phoenix" is a single turn and no screen needs a tap.

| Action | Parameters | What happens on the unit |
| --- | --- | --- |
| `find_places` | `query`, `near` (current location by default, or "on route") | The unit calls Places Text Search with the unit's GPS fix (`LocationManager`) as the bias; returns up to 3 matches with distance and drive time. Meg asks only if more than one is plausible. |
| `navigate_to` | `place_id` or `lat,lng`, `label`, `stops` | Fires a Maps directions intent (`https://www.google.com/maps/dir/?api=1&destination=…&waypoints=…&travelmode=driving&dir_action=navigate`), so Google Maps opens already navigating from the current location. With no network, it falls back to `google.navigation:q=<spoken text>` and Maps resolves the name itself. |
| `add_stop` | `query` (e.g. petrol pump, ATM, a named place) | `find_places` along the active route (Routes API corridor), then re-fires `navigate_to` with the stop as a waypoint and says the extra minutes. |
| `find_nearby` (V0, offline) | `query` | "find a petrol pump", "nearest ATM", "paas mein ATM dhundo". On a trip Meg started it is `add_stop`; otherwise the unit opens a Maps search around the car (`https://www.google.com/maps/search/?api=1&query=…`, falling back to `geo:0,0?q=…`) and the driver picks one: V0 has no Places API to choose for them. |
| `trip_eta` / `stop_navigation` | | ETA from Routes API with traffic for the destination Meg set; stop clears it and returns to Home. Meg cannot read Google Maps' own screen, so she only knows routes she started. |
| `call_contact` | `name`, `number_type` (mobile, work, home) | Matches against contacts synced from the paired phone (Bluetooth PBAP in `ContactsContract`); asks "mobile ya office?" only when there are several; `ACTION_CALL` places the call through the phone (needs `CALL_PHONE`). |
| `play_music` | `query` (song, artist, album, mood), `app` (default **YouTube Music**, `com.google.android.apps.youtube.music`) | `MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH` with `SearchManager.QUERY` and the "anything" focus (the word album or playlist stays in the query), sent to YouTube Music, which starts playing the best match (the path Google Assistant uses). When YouTube Music already has a media session, `TransportControls.playFromSearch` does the same without bringing the app forward. Meg reads the new track from the session and says it. YouTube Music needs a signed-in account on the unit (Premium for background play with the screen on another app). |

A song (`play_music`) ends on Cockpit's own Media screen, or stays on Maps and music, and plays behind it. When YouTube Music
has to open for it, it opens full screen, never in a window (which hid Cockpit and Meg), and `SongStart` brings Cockpit back
once the song is heard playing (`SongWatch`); Android allows that to the home app, or with "Display over other apps". What the
driver asked to look at ("show YouTube Music", YouTube searches) opens full screen, or in a window over Cockpit's content area
when Settings -> Display -> "Open videos in a window" is on and the unit has freeform windows (docs/INSTALL.md, "Songs and
videos"). Maps and calls always open full screen. No speed lock: video while moving is the owner's choice.

The app used for each kind (Maps, music, calls) is a setting ("Apps she uses"). Every one of these is `drivingOk = true`: none
needs the driver to read or type.

### 4.8 Screen control: other apps by voice (ADR-0016)

Meg can read the app in front and operate it: tap, type, scroll, Back, Home, open apps. She does this through Cockpit's
accessibility service, `ScreenHands` in voice/core/ScreenContract.kt, which team core is building. Her side is pure Kotlin in
voice/core and is tested on the JVM with recorded screens.

- **Entry.** The chat model has two forms (ActForms):
  - `read the screen`: one look, answered by her chat in a second round.
  - `on screen: <task>` or `in <app>: <task>`: a run.

  The colon in these forms only ever comes from the model, never from speech. The driver can also say "read the screen",
  "what's on the screen" or "screen pe kya hai" directly. With Cockpit itself in front, she answers from Cockpit's own screen and
  settings (`MegHost.cockpitScreen` and `cockpitSettings` in BrainFacts), and needs no service for that.
- **A run (`ScreenLoop`).** Each step:
  1. Look.
  2. The screen goes to the step model as compact text (`ScreenText`): one line per item, `[id] kind "label" = value (tap, type,
     scroll)`, about 6k characters at most, with what is on screen and actionable first.
  3. A JPEG goes with it when the tree says too little: fewer than 5 labelled items, a map or video, or the model asks for one.
     It is never sent for a secure app. It goes as an OpenRouter `image_url` part to the same model, tencent/hy4-flash.
  4. The model calls exactly one tool: tap, tap_at, type, scroll, back, home, launch, picture, done, ask or give_up (ScreenWire).
  5. The confirmation gate (`FinalActs`).
  6. Act, then settle.
- **When a run stops.** It stops at once on any of these:
  - "Meg, stop", "stop", "ruko", "bas" or the overlay's button. This is also checked after the model's answer, so the act it chose
    is dropped.
  - The driver touching the screen.
  - Screen control switched off, a blocked app, or a password field.
  - 25 steps, 3 minutes, or the same screen three times after acting.
- **Her questions.**
  - Before anything final she asks in a few words naming it: "Send 'running late' to Rahul?" or "Rahul ko 'running late' bhej
    doon?". "Final" means send, delete, remove, pay, buy, order, call, post, submit, uninstall, sign out, log out, transfer, book,
    confirm, and the Hindi/Hinglish words, on the target's label; or a submitted Type in a message field.
  - That question, and any question from the model ("which Rahul?"), is a turn of its own with Yes/No cards (`Question.ScreenAsk`).
    Only a yes goes ahead. A no, silence or a stop ends the run with nothing done.
- **The run outlives its turn.** She says "On it" and the turn ends, so the wake word works during the run. The overlay follows
  `ScreenRuns.run`.
- **What she says.**
  - Her last words come only from the `ScreenEnd` the loop reported (`ScreenTalk.happened`). The chat words it in a second round;
    when it cannot be reached she says her own line (`ScreenTalk.says`).
  - A "done" from the model is checked against the screen (`ScreenCheck`): an action with nothing carried out, a named switch still
    in the other state, or a typed message still in its box. Once doubted, a second "done" ends as NOT_DONE, and she says it is not
    done.
- **Parked only.** When the driver has set this, she refuses above 5 km/h. The speed comes from the OBD sample
  (`MegHost.speedKmh`). With no adapter connected there is no speed, so the setting cannot hold her back.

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
- **Privacy:** wake word on the device. With Settings > Meg > Hearing on "Best" (the default since 23 December 2026) what the microphone hears
  while she listens goes through OpenRouter to Microsoft, passengers and radio included (docs/SPEECH.md has exactly what); on "Phone", to whatever Android's
  recogniser uses.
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
and TTS cost depend on the ElevenLabs plan; there is no server to pay for. With grammar hits taking most turns, the cloud sees a minority of utterances.
Measure with the on-unit request counter (section 3.8) before trusting this estimate.

## 8. Phases

| Phase | Scope | Needs |
| --- | --- | --- |
| **V0** | **Built:** `voice/core` (local grammar in English, Hindi and Hinglish; planner; task specs; contact matching), "Hey Meg" via Vosk, PICKUP hold on the steering wheel, Android speech recogniser for commands, Android TTS, Meg layer and captions, hand-offs to Google Maps, the dialler and YouTube Music, `MegService` (microphone foreground service). Debug: `adb shell am broadcast -a dev.kuntal.cockpit.MEG_SAY --es text "..."`. Not yet: the action registry refactor and coverage test. | Vosk model downloaded at first run (37 MB); openWakeWord model trained for "Hey Meg" (V2) |
| **V1** | Bake-off (section 2.4), keys on the unit (section 3.8), ElevenLabs Scribe streaming, Claude tool loop (Sonnet/Haiku), router, spoken confirmations and choices, undo, end-to-end tasks (navigation, calls, music; section 4.7), English, Hindi and Hinglish | Anthropic, ElevenLabs and Google Maps Platform keys (with spend caps) entered on the unit; overlay and `CALL_PHONE` permissions on the unit |
| **V2** | Steering-key hold, barge-in | Canbox link verified |
| **V3** | Proactive Meg: speaks a new fault code once, warns on overheating or low voltage, and gives a trip summary at engine off | V1 |

## 9. Open questions

- Google Maps Platform key: Places Text Search and Routes are billed per call (a free monthly credit covers a car's use); confirm
  the account. Without it, navigation still works by handing the spoken name to Maps.
- Does the Palm Bay unit sync phone contacts over PBAP into `ContactsContract`, and does `ACTION_CALL` route through the phone?
  Check on the car before V1.
- Is YouTube Music installed and signed in on the unit, and does its play-from-search start playback without a tap there?
- Can the launcher hold `SYSTEM_ALERT_WINDOW` on this ROM so Meg's layer shows over Google Maps?

- Decided: English, Hindi and Hinglish (Bengali out of scope); no gateway, keys kept on the unit (section 3.8).
- Does the Palm Bay have an offline Hindi recogniser and hi-IN TTS voice data installed? Check on the unit.
- Should Meg's voice be the unit's TTS voice, or a cloud voice with more character?

## Sources

- [VoiceCodeBench leaderboard](https://www.vals.ai/benchmarks/voice-code-bench); Vals posts on [WER vs task success](https://x.com/ValsAI/status/2093121623398420693) and [Deepgram Nova-3 / Whisper Turbo](https://x.com/ValsAI/status/2093121633020150250); [Whisper Large-v3 Turbo page](https://www.vals.ai/models/groq_whisper-large-v3-turbo)
- [Vals Index](https://www.vals.ai/benchmarks/vals_index); [Claude Sonnet 5.5 page](https://www.vals.ai/models/anthropic_claude-sonnet-5-5); [Claude Haiku 5.5 page](https://www.vals.ai/models/anthropic_claude-haiku-5-5); [Vals post on Haiku 5.5 long-context pricing](https://x.com/ValsAI/status/2108049880438698471)
- Language support: [Deepgram Nova-3 launch post](https://deepgram.com/blog/introducing-nova-3-speech-to-text-api), [Deepgram models and languages](https://developers.deepgram.com/docs/models-languages-overview), [Sarvam Saaras v3](https://www.sarvam.ai/blogs/asr), [developer measurement of Sarvam streaming](https://github.com/Cyril-36/callkavach/pull/7), [Sarvam Bulbul v3](https://sarvam.ai/blogs/bulbul-v3), [Indic TTS comparison, July 2026](https://caller.digital/blog/indic-tts-benchmark-bulbul-elevenlabs-sarvam-google-ai4bharat-2026), [vals.ai MGSM (archived)](https://vals.ai/benchmarks/mgsm)
- Text to speech: [Artificial Analysis TTS arena](https://artificialanalysis.ai/text-to-speech/leaderboard), [Eleven v4 and v4 Turbo](https://elevenlabs.io/v4), [ElevenLabs models](https://elevenlabs.io/docs/overview/models), [Eleven v4 audio tags guide](https://dev.to/neeraj_sharma_757fbb49aa7/make-your-voice-agent-laugh-sigh-and-whisper-a-practical-guide-to-elevenlabs-v4-audio-tags-fkn), [Cartesia Sonic 3.6](https://docs.cartesia.ai/build-with-cartesia/tts-models/latest), [Sonic 3.6 latency (Vapi)](https://humannessindex.vapi.ai/models/cartesia-sonic-3-6), [Gemini TTS](https://ai.google.dev/gemini-api/docs/speech-generation), [Gemini 3.1 Flash TTS in Hindi](https://nipunbatra.github.io/blog/posts/2026-04-16-gemini-3.1-flash-tts.html), [Qwen-Audio-3.1-TTS Plus](https://openrouter.ai/qwen/qwen-audio-3.1-tts-plus), [Bulbul v3](https://www.sarvam.ai/blogs/bulbul-v3)
- Keys: [Android Keystore system](https://developer.android.com/privacy-and-security/keystore)
- Other voice benchmarks consulted for context: [Coval STT](https://benchmarks.coval.ai/stt), [EVA](https://huggingface.co/blog/ServiceNow-AI/eva)
