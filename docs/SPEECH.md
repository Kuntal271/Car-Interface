# Meg's ears: what was measured, and what was built

December 2026. The owner found the speech recognition poor and asked whether it was the state of the art. It was not: she heard commands
through Android's own recogniser only. This page has the measurement behind the change, what now runs, and what nobody has tested yet.

## What was not measured

Read this first; the numbers below do not cover it.

- **No live model.** The container this was done in cannot open WebSockets, so ElevenLabs Scribe v3 Live and Deepgram Flux
  Multilingual 1.5, the newest live models of the two vendors, were not run. Everything below is a one-shot model: audio in, text out.
- **Nothing from Deepgram.** The key in the build is refused (401, "Invalid credentials").
- **No number for Android's recogniser**, which only runs on a phone. So nothing here says by how much the new ears are better.
- **Synthetic speech and noise.** ElevenLabs voices, a made-up road and made-up music without singing. A real voice in a real car is
  harder. No real microphone has been used, and nothing has run on the head unit or the phone.

## The measurement

98 short commands (34 English, 30 Hindi, 34 Hinglish; `tools/speech-bench/set.tsv`, `set-new.tsv`), two of six voices each (four women, two
men, all Indian accents), 196 clips. Each clip quiet, and under road noise plus music: the voice 10 dB louder, 3 dB louder, and 3 dB
quieter than the noise. Scored by `SpeechScoreTest` with the real `LocalGrammar`: the share of clips that became the right command. A
name may be spelled a little differently, as search and the phone book forgive that.

The 68 commands of the first set:

| Recogniser | quiet | +10 dB | +3 dB | -3 dB | word errors | answer (median) | price per hour of audio |
|---|---|---|---|---|---|---|---|
| **ElevenLabs Scribe v3, with place and artist hints** | 100 | 100 | 96 | 74 | 5.5 % | 0.23 s | $0.22 + $0.05 |
| ElevenLabs Scribe v3 | 100 | 99 | 97 | 69 | 9.1 % | 0.22 s | $0.22 |
| ElevenLabs Scribe v2 | 98 | 98 | 95 | 71 | 9.8 % | 0.21 s | $0.22 |
| Microsoft MAI-Transcribe 2.5 (OpenRouter) | 99 | 98 | 96 | 87 | 7.4 % | 0.40 s | $0.10 |
| Google Chirp 3 (OpenRouter) | 100 | 99 | 96 | - | 3.9 % (1) | 0.95 s | $0.96 |
| Whisper large v3 (OpenRouter) | 79 | 86 | 70 | - | 18.7 % (1) | 0.43 s | $0.11 |

(1) Without the -3 dB level, so not comparable with the others. Chirp also lost 20 of 408 clips to rate limits; they are left out.
The prices of the ElevenLabs rows are its published live prices, used as an estimate; the others are what OpenRouter charged.

The Hindi spelling table below was written with that set in view, which flatters it. So 30 more commands were written after it was
frozen: Scribe v3 with hints got 98 / 100 / 93 / 78, MAI with the same hints 90 / 90 / 88 / 78. MAI without hints was not run on them.
The table then grew by the English words people say in Hindi, which helps MAI most, as it writes them in Hindi letters; the scores of
the first set are with the larger table (MAI had 95 / 96 / 96 / 85 before), those of the new set are not.

- **Scribe v3 with hints was chosen, and it is close.** In a quiet or normally noisy car it is level or a little ahead, it answers sooner,
  and it writes English words in Latin letters, so it leans less on our table. **MAI is clearly better in the loudest noise** (87 against
  74) at less than half the price. Chirp 3 is as good as
  both but four times slower to answer, the dearest, and it refused requests. If "Best" disappoints in the real car, MAI is the next thing to try: one new class behind `Scribe`.
- **Contact names as hints added nothing** (93.6 against 93.2 over all levels), so they are not sent and there is no setting for it.
- **Half of the gain is ours.** Cloud recognisers write each language in its own script, inside one sentence: "Volume थोड़ा कम करो". The
  grammar understands 45 to 68 % of Scribe's text as it comes (all levels together), and 89 to 93 % once `HinglishScript` has written it as "Volume thoda kam karo".

Others, from their documentation only: Sarvam Saaras v4 (live, writes Hinglish mixed or in Latin letters, 50 hints) and OpenAI GPT Live
Transcribe (live, several languages at once) both look worth a test, and both need a new account, which is the owner's decision.

## What was built

`voice/core/speech` (pure) and `voice/android/speech`, behind the same `Ears` interface as before.

- **`CloudEars`** hears one sentence. While the driver talks, everything said so far is sent again about every 0.6 s. Each answer is the
  live text on screen, and the one that finds them quiet for long enough is the sentence. This is the measured model, not an untested
  live one, and a lost answer costs nothing, as the next holds all of it. The price is that about 2.5 times the audio is paid for: around
  10 s for a command, about $0.001.
- **`SentenceEnd`** decides when the sentence is over, by the silence since the last word (the loudness never drops over music): 0.5 s after
  a sure command, one the grammar has all of and that holds no name or free words ("next song", "go back", "navigate home"), never after a
  single word; 1.4 s after one that may go on, 2.2 s after a word or two that mean nothing yet,
  3 s when it clearly stops half-way ("set the destination to"). No word at all for 6 s: nobody is talking to her.
- **The first word is kept.** On a wake the microphone is not closed and opened again: the wake word hands it over still recording
  (`MicBaton`), with what it holds in memory from the start of "Hey Meg" on (`WakeSpan`). `WakeTrim` takes the phrase off the text again.
- **`BestEars`** picks: the cloud when the driver chose it, the build has the key, there is internet and today's hour of audio is not
  used up (`SpeechBudget`, about $0.27 a day at most); else the phone's own. Whether the service can be reached at all is known within
  0.3 s, while the microphone already records; if not, the phone listens. No first answer (at most about 4 s), two lost answers in a row, a refused key or no microphone: the phone's recogniser takes over the same
  listen, and the next ones for a minute (ten minutes for a refused key).
- **Settings > Wake phrases > Hearing**: Phone or Best (online). **Phone is the default**, because Best sends the driver's voice to a
  company that did not get it before, and that is the owner's decision (docs/teams/COMPANY.md). To change it: `Settings.hearing`.

### What leaves the unit

With "Best": the sound from the wake phrase to the end of the sentence, to ElevenLabs. Nothing is sent
before the wake is confirmed. The sound then sent starts where the wake phrase starts, by the timed words of the recogniser on the unit
(at most 0.1 s earlier). It starts at the phrase and not after it because the end is found up to 0.14 s late, which would clip "volume" in
"Hey Meg volume up". A wake that recogniser did not write out itself (the phrase said twice) sends the last 1.6 s, which can hold up to about
half a second of talk from before. After a key, a tap or her own question it starts when she
listens. A wake by mistake sends up to 6 s of the cabin. The fixed hint list (`SpeechHints`) goes along; no contacts, apps or places
visited. Nothing is written to a file on the unit. ElevenLabs may keep the audio under the account's terms; not keeping it is an
enterprise option there.

## The ears against the real service

`SpeechLiveTest` ran the real `CloudEars` against ElevenLabs at speaking pace, recordings in place of a microphone, on 79 clips:

- 32 of 32 sentences with a pause of 1 to 2.5 s in the middle came out whole ("Set the destination to ... Indiranagar"). The waiting rules
  were adjusted on these very sentences: a first version got 22 of 32.
- 45 ordinary sentences, quiet and noisy: none was cut short. One came out wrong ("banne ra khatta rodle chalau" for Bannerghatta Road
  le chalo) and one lost its verb.
- From the end of the last word to the final text: median 1.7 s, 90 % within 1.9 s, most of it the deliberate wait. From this container,
  not from a phone on a mobile network in India.
- Noise alone: no words made up, in 12 clips.

Those runs were before sure commands ended sooner. That change was checked without new paid calls: `SentenceEndReplayTest` replays the
answers and times recorded from the real service for 302 ordinary clips and 32 with a pause. Final text after the last word: sure commands
(89 clips) 0.83 s in the middle, 1.39 s for 95 %; sentences with a name or free words (205) 1.77 s and 2.52 s. None was cut short. A first
version was, by "Navigation", which is how the first second of "Navigate to Marathahalli" was heard: hence never after a single word.

Where the wake phrase begins was checked on the unit's own recogniser (Vosk, run here) with 30 made voices saying "Hey Meg, ...". In quiet it
wrote the phrase out for 17: its start within 0.04 s, its end 0.05 to 0.14 s late. **Under road noise and music at 10 dB it wrote it out
for only 2 of 30, and at 3 dB for none.** That is one pass of the wake word on made voices, not a measurement of the whole, but it
suggests that "Hey Meg" itself is what fails first in a loud car, before any of the above matters.

## Against the product manager's bar (BACKLOG item 0)

| Asked | Now |
|---|---|
| 120 commands, at 10 and 5 dB, road and music apart | **Not met:** 98, at 10, 3 and -3 dB, road and music together |
| Both vendors' streaming models | **Not met:** see the top of this page |
| Right: 95 % clean, 90 % at 10 dB, 80 % at 5 dB | Met on both sets (98 to 100, 100, and 95 to 96 at 3 dB), made voices only |
| No language more than 5 points under the average | Met but for new Hinglish commands at 3 dB (80 against 95; 20 clips) and at -3 dB |
| 1.0 s from the end of speech to the final text, 1.8 s for 95 % | **Not met:** 1.7 s, and 1.9 s for 90 %. 1.4 s of it is the wait for a driver who pauses, which the owner asked for. **Sure commands since then: 0.83 s, and 1.4 s for 95 %**, worked out from recorded answers, see below |
| First live words within 1.0 s of the first word | Not measured on its own; the first request goes out after 0.8 s and is answered in about 0.3 s |
| First word kept, no request on "Phone", no contacts, daily cap, one more try with the kept audio | Built and tested with fakes |

**"Better than today" is unproven** until the owner reads the same lines to both on the phone. Twenty for that, half of them with music on:
Navigate to Indiranagar. Koramangala chalo. Call Ananya. Rahul ko call karo. Play Kesariya. Arijit ke gaane bajao. Volume twelve. Volume
thoda kam karo. Next song. Gaana badlo. Ghar le chalo. Find a petrol pump near me. Raste mein ek ATM dhundo. HSR Layout jaana hai. Tell
Mom I'm running ten minutes late. YouTube pe cricket highlights lagao. Tyre pressure kitna hai? Navigation band karo. Set the destination
to (a pause) Whitefield. Airport chalo aur Arijit ke gaane bajao.

## Known limits

- A sentence spoken while the connection dies is lost: the phone's recogniser starts listening then, and the driver has to say it again.
- Singing in the music will be written down as words, as with any recogniser. The music is turned down while she listens.
- The hand-over of the microphone needs the wake word's native library, so only its parts are tested, not the whole.

## Run it again

```
cd <a work directory with set.tsv>; python3 tools/speech-bench/tts.py priya dev shivani dishant sakshi roopa; python3 noise.py
python3 batch.py sv3-en+hi-places 'quiet/*.pcm,road10/*.pcm,road3/*.pcm,road-3/*.pcm' 4; python3 hyp.py
./gradlew :app:testDebugUnitTest --tests '*SpeechScoreTest*' -PmegBench=<the directory> --rerun
```

At most five requests at a time on this plan. The clips cost about $0.25 to speak and each recogniser $0.05 to $0.35 to run; ElevenLabs
counts it against the same monthly credits as Meg's voice.
