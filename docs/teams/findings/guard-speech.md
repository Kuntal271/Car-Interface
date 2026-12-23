# Meg's cloud ears: guard's review

Read at `4549f57` on `claude/team-speech` (`voice/android/speech/`, `voice/core/speech/`), 22 December 2026. The same code is in the lead branch at `11cbb6b`. Nothing was changed. No sound was
sent for this review: the numbers come from running `SentenceEnd` and `SpeechBudget` as they are, on made-up answers.

**Since 23 December 2026 the owner has made "Best" the default.** S-1 to S-3 were fixed before that (docs/SPEECH.md).

**How the change was made, checked on `3ce4d460`** (`GuardHearingTest`; the choice itself is the owner's and not reopened):
- MEDIUM, fixed: a copy brought in put a driver who had chosen Phone back online. Every install now starts on "Best", so nearly every copy
  says "Best". Phone chosen here now stays, whatever the copy says.
- LOW, fixed: `VOICE.md` and `INSTALL.md` still said the phone's recogniser is the default, and `README.md` and `SPEECH.md` left out passengers,
  taps or the second listen after a chat answer.
- LOW, open: if the whole settings file is lost, or only its version number is, a chosen Phone reads as Best. The file then looks like a new
  or an old install, and nothing in it tells them apart.
- LOW, open: the line in Settings, "Best sends what the mic hears after Hey Meg to ElevenLabs", leaves out a tap, the key and her own questions.
- Right: the move happens once, on the real settings file, and Phone chosen after it stays, although the file already said "Phone". A damaged
  choice, or a version number that is no number, reads as Phone. The switch that keeps tests silent is a Java property only the build sets;
  nothing in the app sets one, so no intent or setting can. The one test that does send sound (`SpeechLiveTest`) runs only when asked for with
  recordings.

**My answer: ship it as an option that is off, as it is now, once S-1 to S-3 are fixed.** I would refuse making "Best" the default, and
any way to switch it on by voice or by the chat model.

Since then (`bc9561a` on `claude/team-speech`, not merged; I read the diff, I did not run it): false wakes should be rarer, and what was
said before the wake phrase is cut off when its start is known (else 1.6 s goes along, as in the table). S-1 to S-3 are as they were.

## What leaves the unit, and when

Only with Hearing on "Best (online)", and only to ElevenLabs over HTTPS:

| when | sound sent |
|---|---|
| Real "Hey Meg" | from 1.6 s before she was called to the end of the sentence |
| Key, tap, or an answer to her question | from when she listens to the end of the sentence |
| After each of her chat answers, up to twice in a row | she listens again by herself: 6 s if nobody speaks, more if anyone does |
| False wake, nobody speaking | 6 s after the wake, 7.8 s in all |
| **False wake, people talking or a radio on** | **up to 27 s** |

A fixed list of places and singers goes along. No contacts, apps or places visited.

## Fix before it can be switched on

### S-1 HIGH: a false wake during talk sends up to 27 s of it, not 6 s
`SentenceEnd.NOTHING_MS` (6 s) counts only while no word is heard. With people talking and no pause over a second, the listen runs to
`LONGEST_MS`: 27 s of the cabin in 42 requests. That is when a false wake is likeliest, as it is speech that sets it off. If her chat then
answers, she listens again, up to twice, with the same limits. `docs/SPEECH.md` says "up to 6 s".

Direction: the first answer already contains the wake phrase, and `WakeTrim` knows whether it is there. When a voice wake's first answers
have no wake phrase in them, stop and send nothing more: about 2.4 s instead of 27. How often a real "Hey Meg" is written so badly that
this would drop it can be measured on the bench clips. Correct the page either way.

### S-2 MEDIUM: a clock that is not set lifts the daily cap
`SpeechBudget` starts afresh whenever the day differs from the stored one, also when it goes backwards. The unit reads 1970 after a cold
start until it has the time. Six starts in one day allowed **720 minutes** against the cap of 60. Direction: only a later day starts afresh.

### S-3 MEDIUM: a refused key is sent the cabin again every ten minutes
After a 401, 402 or 403 the phone's recogniser takes over for ten minutes (`REST_REFUSED_MS`), then the next listen uploads sound to the
service that refused it. Nothing tells the driver, and Settings still says "Best". Direction: no more sound until the app restarts or the
choice is made again, and say so in Settings.

## Worth knowing

- **The cap counts sound sent, not time.** Everything said so far is sent again every 0.6 s, so one 27 s listen uses 10 of the 60 minutes.
  Five false wakes in talk use up the day, and she falls back to the phone's recogniser without a word. As a limit on cost it works
  (about $0.27 a day), apart from S-2.
- **The cap is read before a listen, not during it**, so a day can end one listen over. That is about 10 minutes, or $0.05.
- **The line in Settings is too small a promise.** "Best sends the sound of what you say to her" leaves out passengers, the radio and
  false wakes. Suggested: "Best sends what the microphone hears after Hey Meg, passengers too, to ElevenLabs".
- **ElevenLabs may keep the audio** under the account's terms, as the team's page says. That is for the owner to accept.
- **When the cloud fails mid-sentence** the phone's recogniser listens too, so one sentence can reach two companies.

## What is right

- Off by default, and no phrase or `act` command turns it on. The four wordings I tried were not understood. Keep it off the voice settings table.
- The sound is only in memory. No words or sound go to a file, a log or a crash record; only a day and a number are stored.
- The key goes only in the request header. A redirect cannot carry the request elsewhere.
- A call ends the listen, and "Hey Meg" during a call is ignored.
- A microphone nobody takes after a wake is closed. Every request is counted before it is sent, failed ones too.

## Not checked

Real sound, a real microphone, the unit, ElevenLabs' retention settings on this account, and how often false wakes happen in a car.
