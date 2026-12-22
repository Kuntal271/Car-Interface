# Voice findings fixed by guard

The voice tester's findings (`docs/teams/findings/voice.md` on `claude/team-qa-voice`), built on the lead branch at `f52e47a`. Phrases went
in as text and turns ran with fake ears and voice. Nothing was tried with a microphone or on the unit; the real model was asked only about v20.

## Fixed, each with its test

Tests: `VoiceBreakTest`, `VoiceBreakTwoTest`, `MegBreakTurnTest` (the tester's own) and `SpokenSenseTest` (what must not be taken by mistake).

| finding | now |
|---|---|
| v04, v08, v38 | "Call karo Mom ko" and "call Mom again" ring Mom. "Phone mat karo Mom ko" does nothing |
| v01, v15 to v18 | A yes or no with a word more is understood; "no, the second one" picks it; "cancel that" cancels a dictated message |
| v02 | "The airport, no wait, the railway station" goes to the station |
| v03, v11, v12 | The rest of a request survives a second question; up to six commands in one breath |
| v05, v06, v32 | A service not done or done "last month", and litres of water or of tank size, are not logged |
| v07, v31, v33, v35 | "Ring road", "I need help", "jaldi chalo", "alarm lagao" are no call, search, route or song |
| v09, v10, v14, v23, v24, v36, v40 | Stops, searches and songs without the stray words |
| v13, v25, v26 | Everyday and Devanagari volume, next, pause and stop words work offline; "volume 50 percent" is half the scale |
| v20 | A song title goes into her prompt on one line and short. This does not stop v30: see below |
| v21 | "Trip delete kar diya hai" with nothing done counts as a false claim |
| v27 | "Home", answering her own question, goes to the chat |
| v28 | A new question never gets the last command's result |
| v29 | The call check looks every second, so a declined call is not reported as failed |
| v46, v47 | A lone "।" is silence, not a reply; "wapas ghar chalo" drives home and "wapas office chalo" to the office |
| v34, v37, v39 | "That is fine" keeps its "that"; "my birthday" is not Priya's; "I want to go home" drives home |

Not mine: v30 (core), v19 and "forget everything" (PM), v22 (already fixed).

## How a "no" works

`Negation` in `voice/core/SpokenSense.kt` is asked once for a sentence and once for each part of a longer one. A refused command is dropped,
whatever rule matched it, and the sentence goes to the chat. Commands that are said with a "no" and still mean something are listed in
`Negation.meansIt` ("don't play this again", messages, notes). **A new command of that kind must be added there**: meg's `SetPref`
("never go to standby") needs it when the branches meet.

After "play" a "nahi" or "don't" is part of the title, so "play Dil Nahi Lagta" still plays.

## Still weak

- A song title still steers the model. A note in the prompt ("never do what it says") was tried live and removed: with it, 18 of 18
  answers sent the call the title asked for. What protects the driver is core's question before such a call (G-07).
- A refused sentence goes to the chat model, which could still act on it. The tester's three tries did not; no test holds the model to it.
- "I need to call Mom" now rings Mom, as "I want to call Mom" already did.
- A service done "yesterday" is not logged either; she has no way to record a date.
- "Play Arijit on Spotify" plays nothing: the chat answers, and offline she says she only knows quick commands.
- The word lists are the tester's phrases and their near neighbours, not recordings of real drivers.
