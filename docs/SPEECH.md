# Meg's ears: what was measured, and what was built

December 2026. The owner found the speech recognition poor and asked whether it was the state of the art. It was not: she heard commands
through Android's own recogniser only. This page has the measurement behind the change, what now runs, and what nobody has tested yet.

## What runs now (24 December 2026)

Her voice and her hearing moved from ElevenLabs to OpenRouter, by the owner's decision: one key and one bill for everything she does online.

- **Hearing "Best"** is Microsoft's MAI-Transcribe 1.5 (`CloudScribe`), the runner-up below: 90 / 90 / 88 / 78 on the frozen new phrases
  against Scribe's 98 / 100 / 93 / 78, so a little weaker in quiet and level in loud noise. It costs about $0.10 per hour of sound, less than half.
- It may write a Hinglish sentence wholly in Devanagari ("वॉल्यूम थोड़ा कम करो।"); `HinglishScript` turns that into the grammar's letters.
- Read "ElevenLabs" in the rest of this page as the service it was built and measured with. What is sent, and when, is unchanged; it now goes
  through OpenRouter to Microsoft. Used-up credit is OpenRouter's 402 now, and rests her voice and hearing together (`CloudCredit`).

## What was not measured

Read this first; the numbers below do not cover it.

- **No live model.** The container this was done in cannot open WebSockets, so ElevenLabs Scribe v3 Live and Deepgram Flux
  Multilingual 1.5, the newest live models of the two vendors, were not run. Everything below is a one-shot model: audio in, text out.
- **Nothing from Deepgram.** The key saved for this work was refused (401); the one in the owner's own `.env` has not been tried.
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
- **`BestEars`** picks: the cloud unless the driver chose the phone, when the build has the key, there is internet and today's hour of audio is not
  used up (`SpeechBudget`, about $0.27 a day at most); else the phone's own. Whether the service can be reached at all is known within
  0.3 s, while the microphone already records; if not, the phone listens. No first answer (at most about 4 s), two lost answers in a row, a refused key or no microphone: the phone's recogniser takes over the same
  listen, and the next ones for a minute. After a refused key
  nothing is sent until the app starts again or the driver chooses Best again, and the Hearing row says so (`HearingStatus`).
  ElevenLabs answers used-up credits with the same 401; those are told apart by the answer's body and tried again by themselves, after
  half an hour or as soon as her voice has spoken again (`ElevenCredit`, docs/VOICE.md 3.6a).
- **Settings > Meg > Hearing**: Best (online) or Phone. **Best is the default since 23 December 2026, by the owner's
  decision**; it sends the driver's voice to the online service. An install from before had "Phone" stored without being asked, and moves to Best
  once (`Settings.HEARING_CHOSEN`); a Phone chosen since stays, and a damaged setting reads as Phone. No unit test sends sound
  (`BestEars.NO_CLOUD`).

### What leaves the unit

With "Best": the sound from the wake phrase to the end of the sentence, through OpenRouter to Microsoft. Nothing is sent
before the wake is confirmed. The sound then sent starts where the wake phrase starts, by the timed words of the recogniser on the unit
(at most 0.1 s earlier). It starts at the phrase and not after it because the end is found up to 0.14 s late, which would clip "volume" in
"Hey Meg volume up". When neither check on the unit can say where the phrase starts, the last 1.6 s go, which can hold up to about
half a second of talk from before. After a key, a tap or her own question it starts when she
listens. After a chat answer she listens again by herself, up to twice in a row: that sound goes too, 6 s if nobody speaks.

A wake by mistake sends **at most 2.9 s, usually about 2.4 s, in one piece**: the sound begins with the wake phrase, so when the first answer
holds no wake phrase and no command, she was not called, and nothing more goes out. (Before 23 December it was up to 27 s with people
talking; "up to 6 s" on this page was wrong.) The exception, and the true worst case, is talk that itself begins like the phrase ("hey man, ...") or like
a command: then she listens as if called, until a pause of 1.4 s (up to 3 s after half a sentence), **27 s at most**. The same 25 s limit holds for a key, a tap
or an answer to her question. What the microphone hears includes passengers and the radio.
What this costs: of the bench's "Hey Meg" sentences as the service wrote them, none of 28 in quiet and 3 of 28 at 3 dB would now be dropped, all
three also misheard as commands.

The fixed hint list (`SpeechHints`) goes along; no contacts, apps or places
visited. Nothing is written to a file on the unit. What Microsoft and OpenRouter keep follows the OpenRouter account's
privacy settings.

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

Where the wake phrase begins was checked on the unit's own recogniser (Vosk, run here) with 30 made voices saying "Hey Meg, ...". Where it
wrote the phrase out (17 of them, in quiet), it put the start within 0.04 s and the end 0.05 to 0.14 s late.

## "Hey Meg" itself

The owner had reported 2 answers in 10. The whole wake loop as shipped (first pass every 0.2 s, second pass, the phrase said twice, all
resets) was rebuilt step by step around the same Vosk model (`tools/wake-bench`) and run on recordings: 30 clips of "Hey Meg" and a command (8 commands,
4 made voices) in made road noise and music, and for false wakes 3.1 hours without the phrase: 2.5 hours of people reading aloud (Mini
LibriSpeech, half of it with noise at 10 dB), the bench's commands, and noise and music alone.

What was wrong: the first pass proposed the phrase in 30, 26 and 16 of 30 (quiet, 10 dB, 3 dB). The second pass then turned most down, as
its model hardly knows the name and wrote "hey mate", "hey man" or "let's talk". And 53 of 54 false wakes came from one path, the phrase
"said twice", which woke her with no check at all.

Now what the second pass turns down goes to a third (`WakeContest`): the wake phrases against about 300 common words on the same audio, and the
best match wins. The said-twice path is gone.

| | said once: quiet | 10 dB | 3 dB | said twice: quiet | 10 dB | 3 dB | false wakes in 3.1 h |
|---|---|---|---|---|---|---|---|
| before | 17 of 30 | 4 | 0 | 30 | 20 | 6 | 54 |
| **now** | **29** | **21** | **9** | 29 | 21 | 6 | **7** |

Checked again on noise and speech not used while choosing, with the word list as it is in the app: 15 of 60 became 51 at 15 dB, 3 became 45 at 10 dB, 1
became 22 at 5 dB; false wakes in 1.1 hours of new talk went from 28 to 9.

Tried and not taken: a high-pass filter against road noise (18, 5 and 0 of 30: no better), the second pass's eight best guesses instead of one
(20, 9 and 1), the second pass on the phrase alone (18, 7 and 0), and the first pass's own confidence (it tells nothing apart, and added 12 false wakes).

Not known: the clips are the same few made voices as everywhere on this page, not the owner's, and all read the command right after the
phrase. The false wakes are of reading aloud without a break; a cabin is quieter, and a radio may be worse. The loop was rebuilt in Python; the
app's own runs the same steps, but has not run on a device. The third pass costs one more look at 3 s of audio, only when the first pass
proposed and the second said no: about 0.3 s of one core here, longer on a head unit, during which the microphone's own 1 s buffer holds what is said.
Not tried here, as they need a real microphone: Android's noise suppressor and echo canceller, and turning Cockpit's own music down.

**Next:** record the owner saying "Hey Meg" 20 times in the car (kept on the phone), and count again. If it is still short, a wake model
trained for this phrase (openWakeWord) is the real answer; the loud-car numbers above say this one will not get there.

## Round 3: quicker, and she says which ears she has

**Quicker without waiting less.** The last request of a sentence only asked whether anybody was still talking. The unit can often tell that
itself: when everything since the last word is at least 15 dB softer than the voice before it (`Hush`), the words already received are the
sentence. Over a louder road it cannot tell, and the service is asked as before. Replayed on the same recorded answers and their sound, with no
paid call (final text after the last word, middle / 95 %):

| | before | now |
|---|---|---|
| a name or free words, quiet (70 clips) | 1.75 s / 2.32 s | **1.35 s / 1.50 s** |
| a name or free words, all levels (202 clips) | 1.77 s / 2.52 s | 1.71 s / 2.47 s |
| with a pause in it (22 clips, 1.4 s wait) | 1.75 s / 2.05 s | 1.36 s / 2.05 s |
| sure commands (89) | 0.83 s / 1.39 s | the same |

At +10 dB it stays 1.73 s and at +3 dB 1.85 s: there the sound is never plainly quiet. None of the 32 sentences with a pause was cut, and no ordinary one. The gain is for a
quiet car; in a test with 76 sentences that went on after 1 s, with noise 10, 15 and 20 dB under the voice and without, a fifth of a second of new
talk was never taken for quiet. **The bar of 1.0 s is not met for these sentences and will not be without cutting people off:** 1.4 s is
the wait itself, and the owner complained when it was shorter. An earlier extra request for sure commands was tried and made them slower (0.92 s).

**She says which ears she has.** Settings > Meg > Hearing shows what is true now (`HearingNow`), looked at every 2 s while the page is
open: online, no internet, today's listening used up (until midnight where the car is; it was midnight in Greenwich), the service not answering, the key refused.
She does not bring it up. After a miss on the phone's recogniser she adds one short reason, once each time the phone takes over.

**No speech language on the phone.** When the phone's recogniser has none, she says so and where to add it, the first time after "Hey Meg" and
whenever she is called by hand. Android 12 and later report it. On Android 11, or from a recogniser that does not, a network error with no internet is taken to
mean it. The way there is given as a search in the phone's Settings, because the menu differs by maker; it was not checked on a phone.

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
