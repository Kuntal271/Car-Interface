# Night review, 24 December 2026: meg-core

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## M1. Reminders are set for the wrong day: "kal shaam ko 5 baje", "tomorrow to call Rahul at 6 pm", "on Friday at 5"

Value 5, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ReminderTalkTest.kt

**Seen:** Every sentence was run on the compiled grammar and ReminderPlan (clock Tue 22 Dec, 14:00 to 14:10). These are set for TODAY: "kal shaam ko 5 baje", "kal subah ko 8 baje" (today 8 pm), "remind me tomorrow to call Rahul at 6 pm", "pay the bill on Friday at 5 pm" and "kal rahul ko call karna 6 baje". "day after tomorrow at 9" and "parso subah 8 baje" give tomorrow. "kal 5 baje shaam ko" gives 5:00 am, "8 tomorrow night" gives 8:00 am, and at 8:30 "raat ko 9 baje" gives 9 am. "Tomorrow to call Rahul", "When?", "6 pm" is set for today. Cause: AT_EN and AT_HI in voice/core/ReminderTalk.kt read a day only when it touches the clock time, and any other day word falls into the reminder's text. She does repeat the time, but as "5:00 pm: kal shaam ko...", which is easy to miss.

**Do:** One change in ReminderWords. (1) Before the clock time, take out the day: tomorrow, kal, day after tomorrow, parso/parson, (on|next) weekday, in N days / N din baad. Each may have a part of the day, and ko, mein or me after it. Take it only at the start, beside the time or at the very end, and never after "for". (2) Read the part of the day after "baje" too. (3) Replace At.tomorrow with a day offset or weekday that due() resolves in the driver's zone. (4) A day with no time goes into Question.ReminderWhen, and answer() applies it. (5) If a day word is still left over beside a time, ask "When?" and never guess. (6) Tomorrow with no part of the day and an hour of 1 to 5 means pm; decide this in the parser, because ReminderTalkTest line 89 fixes At(6, tomorrow) as 6 am. Keep "raat ka khana" and "buy tickets for tomorrow" as text. Add all these sentences as tests. Build it together with the '12 tonight' item, which is in the same functions.

## M2. "Dusra gaana lagao" and "ek aur sunao" search for songs called "dusra" and "ek aur"

Value 5, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SayAgainPhrases.kt, app/src/test/java/dev/kuntal/cockpit/voice/LocalGrammarTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/GrammarHijackTest.kt

**Seen:** Run on the compiled grammar. "dusra gaana lagao" is PlayMusic(dusra), "koi aur gaana lagao" and "kuch aur lagao" are PlayMusic(aur), "agla gaana chala do" is PlayMusic(agla), "next gaana lagao" is PlayMusic(next) and "ye gaana hatao dusra lagao" is PlayMusic(ye gaana hatao dusra). After a joke, "ek aur sunao" is PlayMusic(ek aur), "aur sunao" and "aur kuch sunao" are PlayMusic(aur), and "phir se sunao" is PlayMusic(phir). "gaana change karo" and "ye gaana skip karo" are not understood. All of these count as sure commands, so the chat never gets them. Cause: NEXT is a short fixed set, and hindiSong refuses only "ek" (voice/core/LocalGrammar.kt).

**Do:** One rule in LocalGrammar.media(), before NEXT and PLAY, that matches the whole sentence. When every word is a "more" word (ek, aur, kuch, koi, agla, agli, next, dusra, doosra, dusri, wala, wali), optionally after "ye gaana hatao/nahi": with gaana, gana or song in it, or with lagao, bajao or chalao (and laga do, baja do, chala do), return Media(Next). With only sunao or suna do and no word for a song, return null so her chat answers with the joke still in its history. "phir se sunao" is SayAgain. Also match "(ye )?(gaana|gana|song) (change|skip|next) (karo|kar do)". Tests: every phrase above; "dusra aadmi ke gaane lagao" and "aur is pyaar bajao" still play; "phir se chalao" stays Restart (MusicControlTest line 38).

## M3. "MG Road, sorry, Brigade Road" navigates to both names glued together

Value 5, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SpokenSense.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/SpokenSenseTest.kt

**Seen:** Run. "navigate to mg road sorry brigade road" is Navigate(mg road sorry brigade road), and "outer ring road no hosur road" is glued the same way. "koramangala sorry indiranagar" is right. SpokenSense.kt refuses any weak correction after a word in NUMBERED (road, street, block, phase...), a rule meant for "house no 5". The answer to "Where to?" never reaches Correction: "airport no the railway station" gives "Starting navigation to Airport No The Railway Station." and "wait let me think" gives "Starting navigation to Wait Let Me Think."

**Do:** (1) In Correction.middle, apply the NUMBERED refusal only when the matched word is "no" and what follows starts with a digit or a number word. "Sorry", "actually" and "nahi" after a road name are corrections. (2) In Compound.destination, when the grammar does not know the text, parse "navigate to $place" and plan that Navigate, so Correction runs; ask again if it gives null. (3) Ask again when the text starts with wait, ek minute, let me think or sochne do, not only on an exact match with NOT_PLACES. Keep the "house no 5 mg road" test and add the lines above.

## M4. A contact saved as just "Bhai", "Uncle", "Aunty", "Sir" or "Madam" can never be called

Value 5, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ContactMatch.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/speech/HindiContactTest.kt

**Seen:** I ran the compiled classes. "bhai ko call karo" parses to Call(bhai), but match("bhai") over Bhai, Bhai Jio and भाई returns nothing, and so does "uncle" over Uncle. The cause is ContactMatch.tokens (line 57), which drops FILLER words on both sides; an empty query then matches nobody. No test covers it.

**Do:** In tokens(), drop FILLER words only when another word is left. When the spoken words are all filler, score them against the name's unfiltered tokens, so "bhai" finds Bhai (100) and Bhai Jio (80), and several hits lead to the usual question. sure() must use the same rule, or she asks for confirmation every time. Tests: bhai/Bhai, भाई/Bhai, uncle/Uncle, "ravi bhai" still finds Ravi, "Sharma ji" still works, and the answer "Shah wala" still picks Shah.

## M5. A heart in a contact's name makes Meg ring the wrong person

Value 5, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ContactMatch.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt

**Seen:** I ran the compiled class. "mummy" with "❤️ Mummy" and "Mummy Office" returns only Mummy Office, which scores 80 against 70, so she dials without asking. With "Mummy ❤️" or "Papa ❤️" it becomes a tie and she asks. An emoji without the variation selector ("Mummy 😘") works. NOT_WORD keeps \p{M}, and U+FE0F is category Mn, so a ghost word stays in the name.

**Do:** In ContactMatch.tokens remove U+FE0E, U+FE0F, U+200D and U+20E3 before NOT_WORD runs. In SpokenForm.of strip emoji with the same class as MegBrain.EMOJI and collapse the spaces, so the caption keeps the heart and the voice does not read it. Tests: "❤️ Mummy" beats "Mummy Office", "Papa ❤️" scores 100, and the spoken form has no emoji.

## M6. The Service list leaves out the timing belt and coolant, on a 2015 car past ten years old

Value 5, size M, risk (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceDateTalk.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/test/java/dev/kuntal/cockpit/data/ServiceTest.kt, app/src/test/java/dev/kuntal/cockpit/monkey/ServiceDatePickerTest.kt

**Seen:** Checked. ServiceItems.ALL is oil, tyres, air filter, brakes, insurance and PUC. No timing belt anywhere in app or docs. ServiceDates.EARLIEST_YEARS = 5 stops an older job from being dated, and spoken dates have the same 5-year limit (ServiceDateTalk). The 1.0 EcoBoost of that year has its belt running in the engine oil, and the usual Ford interval is 10 years or 240,000 km. Both facts are from general knowledge, so the row must say 'check the manual'.

**Do:** Add TIMING_BELT (240,000 km / 120 months) and COOLANT (120 months) to ServiceItems: ALL, name, done, everyKm, everyMonths and ITEM_WORDS ('timing belt', 'cam belt'; coolant only with changed, replaced or flushed), tried before 'oil'. Correction: do not invent a build date or a day count. While the belt is unrecorded, show in words 'Due by age if never changed. Check the manual.' in amber, using only the model year 2015, and say it aloud once, not every morning. Make EARLIEST_YEARS per item (12 for these two) in the picker and in speech. Eight rows do not fit at ROW_H 72, so split the panel into two four-row tabs, 'Engine' and 'Papers and wheels', and fix the divider maths. Update ServiceTest, ServiceDatePickerTest, MockServiceLog and the VOICE.md table. Works in Lite too.

## M7. Meg deletes Hindi-script words from her answers; a dropped nahi or mat reverses the meaning

Value 5, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MegBrain.kt, app/src/test/java/dev/kuntal/cockpit/voice/MegBrainTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/VoiceBreakThreeTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/SpokenSenseTest.kt

**Seen:** MegBrain.clean() removes every non-Latin letter. Run on the compiled classes: an answer with नहीं in it came out as "Aaj baarish hogi, chinta mat karo." and one with मत as "Haan, tum left se karo." A reply wholly in Hindi letters becomes null. HinglishScript.toLatin already writes the same words correctly in Latin letters.

**Do:** In clean(), call HinglishScript.toLatin(s) before the NON_LATIN step, which stays for other scripts. Collapse a word repeated right beside itself so MegBrainTest's "Haan bilkul." still holds. Update v46 in VoiceBreakThreeTest and the case in SpokenSenseTest (the sentence now comes out in Latin letters; a lone danda stays null). Add tests with नहीं and मत.

## M8. A question or a correction counts as yes, so she sends or orders

Value 5, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenStepper.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenYes.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/GuardScreenTest.kt

**Seen:** Confirmed by running the compiled ScreenAnswers.yes: "ok how much is it", "haan kitna hai", "do I pay by card", "send what" and "send it to Priya" all return true. Cause: voice/core/ScreenStepper.kt takes words.first() in YES_WORDS (which includes ok, haan, right, send, go, do) whatever follows. ScreenYes.kt only lists no words and put-off words. confirm() then acts at once. GuardScreenTest G-04 covers only answers that put it off.

**Do:** Make the yes strict: ScreenAnswers.yes(said, question). It must start with a yes word (or parse as MegCommand.Yes). Every other word must be a yes word, a small filler (it, that, this, de, do, meg, now, please, bhej, karo) or a word already in her own question. Any question word (what, how, which, who, when, why, kya, kitna, kitne, kaun, kab, kahan) is never a yes, even if it is in the question. For an answer that is neither yes, no nor stop: note 'You asked X; they said Y' for the step brain, as ask() does, and let the run go on so she can answer or correct the name; the gate asks again before the act. Allow this once per act and end DECLINED the second time, so passengers talking cannot keep a run alive. Add the five phrases to GuardScreenTest and keep the accepted list in ScreenPhrasesTest.kt:56 passing.

## M9. "Brake fail ho gaya" is recorded as brakes serviced today, and "insurance khatam ho gaya" as renewed

Value 5, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/test/java/dev/kuntal/cockpit/voice/FindingsGrammarTest.kt

**Seen:** Confirmed by running the compiled LocalGrammar.parse: "brake fail ho gaya", "tyre phat gaya", "tyre burst ho gaya", "oil leak ho gaya", "engine oil khatam ho gaya", "insurance expire ho gaya", "insurance khatam ho gaya" and "puc expire ho gaya" all give MarkServiced. ServiceTalk.kt DONE_WORDS counts "ho" and "gaya" alone, and NOT_DONE knows only puncture and flat as trouble. The record replaces the real last-service date and she answers "Noted: ... done today".

**Do:** In ServicePhrases.parse, return no MarkServiced (dated ones too) when the sentence has a trouble word: fail, failed, kharab, phat, phata, burst, leak, leaking, khatam, expire, expired, jam, toot, tuta, broken, worn, ghis, smoke, noise. Keep "oil change ho gaya" and "insurance renew ho gaya" working. Then answer offline with one safe line and write nothing. Brakes: "Slow down with the gears and the handbrake, gently, and pull over." Burst tyre: "Hold the wheel straight, don't brake hard, pull over." Expired paper: "Tell me when it is renewed." English and Hinglish. Add all these phrases as negative cases and the existing done phrases as positives. The word guard alone is worth shipping first; the spoken advice can share HelpTalk (see the accident finding).

## M10. She answers in English to one in six Hinglish requests

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/test/java/dev/kuntal/cockpit/voice/LocalGrammarTest.kt

**Seen:** Re-run on the test files: 75 of 442 rows labelled hinglish come out as English, and 63 of those are commands she understands ("brightness badhao", "wapas jao", "night mode laga do", "paune nau baje dawai yaad dila dena"). "20 minute baad yaad dilana" gets an English reply, while "20 minute mein yaad dilana doodh lena hai" gets a Hinglish one. HINGLISH_MARKERS in LocalGrammar.kt has about 40 words. The language also sets her voice's speed.

**Do:** Add the proposed words to HINGLISH_MARKERS (badhao, hatao, laga, chala, baja, suna, jao, wapas, peeche, aage, yaad, dilana, baje, baad, ghante, subah, shaam, raat, aaj, awaz, gaane, bolo, batao, agla, dusra...), plus mat, kam, maine, rakho, rakhna and aankhein. Leave out do, to, me, par, main and are. I tested the proposed list: it cuts the misses from 75 to 17 (96 of 100 right) and adds no new mistake on the 627 English rows; 5 of those are already wrong because of "band" and "wala". So the test should require at least 95 of 100 hinglish rows right and no more than today's 5 English mistakes. The 97 asked for in the finding was not reached by that list.

## M11. "YouTube chalao", "Spotify lagao" and "Netflix chala do" play a song by that name and do not open the app

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/test/java/dev/kuntal/cockpit/voice/LocalGrammarTest.kt

**Seen:** Run: youtube chalao, youtube music chalao, spotify lagao, netflix chala do, whatsapp chalao and camera chalao are each PlayMusic(<app name>). "youtube open karo" and "spotify open karo" are not understood. RX_SHOW_YTM_HI, RX_SHOW_YT_HI and RX_OPEN_APP_HI take only kholo, khol do and similar. The comment in SettingsTalk.kt leaves out "chalao" because of song phrases, but no known app name is checked first.

**Do:** (1) Let the two YouTube rules also take chalao, chala do, lagao, laga do, chalu karo and (open|on|start) (karo|kar do). (2) Let RX_OPEN_APP_HI take "open karo", "open kar do" and "start karo". (3) In showApp(), before playMusic, turn a short fixed list of app names (spotify, netflix, hotstar, jiohotstar, prime video, jio saavn, gaana app, whatsapp, camera, chrome, google maps) followed by chalao, lagao, chala do or laga do into OpenApp. Everything else stays a song. Test that "arijit ke gaane chalao", "gaana chalao", "youtube pe arijit lagao" and "play arijit on spotify" are unchanged.

## M12. "No, Rohit" and "the other one" only get "Yes or no?" or "Which one?" again

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SpokenSense.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/StopPick.kt, app/src/test/java/dev/kuntal/cockpit/voice/VoiceBreakTest.kt

**Seen:** Run through Planner.answer. After "Ankit?": "no rohit", "no i meant rohit", "rohit", "not him", "wrong", "correct", "that's right" and "yes please call him" all get "Yes or no?". After "Mobile or office?": "no the other one" gets the question again. With two Rahuls: "not sharma", "the last one", "the other one" and "actually call mom" get "Which one?". After MAX_REASKS (2) the request is dropped. Answers.corrected is used only by pickContact, and the yes and no word lists are short.

**Do:** (a) For Confirm(Call), strip the lead with insteadOf(); when the rest matches a contact, plan Call(rest), and it still goes through the normal "which one" and mobile/office questions. For Confirm(Navigate), "no, Y" plans navigate to Y. (b) Make corrected() work on a list of option names and use it for PickNumber and PickStop too. "Not <name>" with two options takes the other one, and "last one" or "aakhri" the last. (c) "The other one" with exactly two options is the second. (d) Add correct, right, exactly, that's right and wahi as yes, and wrong, galat, not him and not her as no. Allow please, call, him and her after a yes. (e) In newCommand, try again without a leading actually, neither or no. Extend VoiceBreakTest.

## M13. She asks a question, then closes the mic, so the answer goes nowhere

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt

**Seen:** Run: "text rahul" with two Rahuls gives Say("What should the message say?"), which ends the turn. "cancel the reminder" with two set gives Say("Which one? 2:30 pm or pick up the cake..."). After "When?", the answers "in the evening", "shaam ko", "tomorrow", "at 6 no 7" and "no make it 7" all give "I didn't catch a time, so nothing is set.", and the reminder is lost. Read in code: when her chat asked something and the driver says "say that again", sayAgain() sees question == null, repeats the line through finishWith and closes. chatAsks() also never sets questionLang.

**Do:** (1) In Compound.message, several contacts with an empty body ask PickContact with message = ""; a blank message then leads to WriteMessage for the chosen contact. (2) Add Question.PickReminder with up to three cards, answered by position, time or words. (3) In ReminderPlan.answer, ask ReminderWhen again on an unreadable time with a hint ("What time in the evening?"); MAX_REASKS ends it. Read "6 no 7" and "make it 7" as 7. (4) In sayAgain, when the chat is waiting for an answer, say the question again, keep chatAsked = true and call begin(answering = true). (5) chatAsks() sets questionLang from the question's words. Update the two tests that expect a Say.

## M14. The themes can hardly be used by voice, and a miss reads out all 16 names

Value 4, size M, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt, app/src/test/java/dev/kuntal/cockpit/settings/SettingsDailyTest.kt

**Seen:** Run: "next theme", "agla theme", "random theme" and "what's the theme" become SetTheme(next / agla / random / what s the). MegEffects.theme then finds no match, and noTheme joins every name with " and "; Themes.all now has 16. "switch to neon rain", "switch to night post" and "open neon rain" are OpenApp, so offline she says "There's no app called Neon Rain on this unit". "night post lagao" is a song search. "change the look to starlite", "what themes do you have" and "dark theme" are not understood. The chat's theme form names only Midnight, and SettingsDailyTest fixes the long list for a miss.

**Do:** (1) Next, agla, another, doosra, previous, pichla, random and surprise me with theme or look give a StepTheme; the host picks the neighbour in ThemeChoices.all, wrapping round. (2) Pass the theme names into PlanContext. In the OpenApp plan, when no app matches and the name equals a theme name, apply that theme. Accept "X lagao" and "X look" only for an exact theme name. (3) In MegEffects.theme, after the whole name and its start, match one word of a name (rain) and a few nicknames (truck and lorry for Highway, stars for Jantar, beach for Konkan) only when exactly one theme fits. (4) A miss names three: "No Purple theme yet. Try Highway, Monsoon or Night Post, or say next theme." (5) "What themes do you have" opens the Themes page. (6) Put the names in the ActForms note, taken from Themes.all so that new worlds appear by themselves. Update SettingsDailyTest.

## M15. "Open Google Maps" is not understood, and "go to Google Maps" starts a route to a place of that name

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/test/java/dev/kuntal/cockpit/voice/LocalGrammarTest.kt

**Seen:** Run: "open google maps", "google maps kholo" and "switch to google maps" are null, and "go to google maps" is Navigate(google maps). AppPhrases.app() strips "google " and refuses the rest because "maps" is one of the cockpit's own screen words. Its own comment in find() promises the opposite. The chat's commands go through the same grammar, so it cannot open Google Maps either.

**Do:** Add a rule in LocalGrammar.showApp, before places: (open|launch|show|start|go to|switch to|use) (the) google map(s) (app), and google maps kholo, khol do, chalao or dikhao, giving ShowApp(TaskSpecs.GOOGLE_MAPS). Two more places need a branch, or she will say "YouTube Music": Replies.showApp() and the failure name in MegEffects.media(). Mention Google Maps in ActForms. Plain "open maps" stays the cockpit's own map; test both.

## M16. "Search for Kesariya" looks for a place on the map, though Media has a Search for songs

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegKnows.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt

**Seen:** Run: "search for kesariya", "search for arijit singh", "find coldplay", "search for old hindi songs", "search for coldplay songs" and "kesariya dhundo" are all FindNearby, and she says "Looking for old hindi songs near you in Maps." SpokenNames.nearby refuses only the bare words song, songs, music and gaana. It is a sure local match, so the chat never corrects it.

**Do:** Step 1 (small, most of the gain): in findNearby, a query that holds a music word (song, songs, gaana, gaane, album, playlist, singer) and no nearness word becomes PlayMusic with the query cleaned as playMusic does. Step 2: pass the screen in front in PlanContext. On Media only, a FindNearby with no nearness word and no kind of place (PlaceQuery.kind false) is planned as PlayMusic. Everywhere else, the split screen included, it stays a place search. Tests for the phrases above and one per screen; "find Phoenix Mall" is unchanged on Home.

## M17. "12 tonight" and "raat 12 baje" are set for noon the next day

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ReminderTalkTest.kt

**Seen:** Run at 14:10: "remind me at 12 tonight", "remind me tonight at 12" and "raat 12 baje yaad dilana" give 12:00 pm tomorrow. "raat 1 baje" and "at 1 at night" give 1:00 pm tomorrow. "at midnight" and "at noon" find no time and ask "When?". half() turns the night words into plain pm, and due() leaves hour 12 with pm at noon.

**Do:** Read the night words (night, raat, tonight, at night) by hour: 12 and 1 to 4 are am, 5 to 11 are pm; afternoon and a spoken "12 pm" stay as they are. For "tomorrow night at 12" or "kal raat 1 baje" add one day, since that night ends on the day after. In SpokenClock.words turn midnight and aadhi raat into "12 at night" and noon into "12 pm". Tests also from 23:50 and 00:20. Same builder as the day-word item.

## M18. "Play more like this" and "isi singer ke gaane bajao" search for those literal words

Value 4, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MediaTalk.kt, app/src/main/java/dev/kuntal/cockpit/data/MediaFacts.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt

**Seen:** I ran the compiled LocalGrammar: "play more like this" gives PlayMusic("more like this"), "isi singer ke gaane bajao" gives PlayMusic("isi singer"), "play this album" gives PlayMusic("this album"), "play this song on repeat" gives PlayMusic("this song on repeat"), and "start radio from this song" gives null. The grammar answers first, so the chat model never corrects it.

**Do:** Add MegCommand.PlayLike(Similar, Artist, Album, RepeatThis), matched on whole phrases before playMusic in a new voice/core/MoreLikeThis.kt (English, Hinglish, Devanagari). The Planner builds the query from ctx.playing(), and only when its status is Known, not Demo: "<title> <artist> radio", the artist, or "<album> album" (add album to PlayingFacts). RepeatThis becomes Control(Repeat(One)). With no track, say the existing "nothing is playing" line and send nothing. Leave the bare "play like this" and "play This Is America" as searches. Add an ActForms line. How well YouTube Music answers "... radio" needs a listen on the S24.

## M19. With four or more Rahuls, Meg says there are 3 and cannot take the fourth by name

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SpokenSense.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** Planner.call and Compound.message cut the matches to MAX_CHOICES = 3 and say severalContacts(3). pickContact matches the answer only against those three. I ran it: "rahul" finds four, and "rahul verma" against Rahul A, B and C finds none, so she asks "Which one?" again.

**Do:** Pass the whole found list to Question.PickContact in both places; its options already show only the first 3. Accept Pick indexes only for the three shown, and let "not the first one" settle on a contact only when exactly two were found. Above 3, say the true count and ask for a name: "I found 5 people called Rahul. Say the full name." / "5 Rahul hain. Poora naam boliye." Test the fourth contact by full name for a call and for a message.

## M20. "Go to the petrol pump first" drops the trip, and "before Nandini" becomes part of the place name

Value 4, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LooseRoute.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt

**Seen:** Confirmed by reading: RX_ADD_A in LocalGrammar takes everything after 'add a', so 'add a petrol pump before nandini' is one name, and LooseRoute.ADD_BEFORE drops the X anyway. OpenNav.go() calls stops.clear(). The finder ran the parser on the other lines; nothing in the grammar handles a trailing 'first' or a leading 'pehle' on a navigate line. Driver: says it in the most natural words and loses the route.

**Do:** In LooseRoute, before addStop and navigate, take off a trailing 'first' or 'pehle', a leading 'pehle', and 'before / se pehle <X>'. Return AddStop(query, first = true) or AddStop(query, before = X). With no trip running, first is a plain Navigate(query). Carry the position to StopBook.add(query, at): 0, or the index of X; X being the destination means order along the road. Split '<kind> and <kind>' only when both are known kinds. Build it after stops are inserted by position. Tests for each line in English and Hinglish, and 'add sugar before the milk' stays nothing.

## M21. The service reminder reads the whole list every day and always tells you to say 'oil change done'

Value 4, size M, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/test/java/dev/kuntal/cockpit/voice/ServiceTalkTest.kt

**Seen:** Checked. CarWatch.alerts speaks ServiceReplies.reminder on the first start of each day. reminder() joins every Due and Soon item and always ends 'Say "oil change done" when you've had it done', whichever items are listed. With only the PUC due, following that hint records an oil change. Soon starts 14 days ahead and Due never ends, so the line repeats daily without limit. daysLeft 0 gives 'due in 0 days'. ReminderDay marks the day before anything is spoken, so a line lost behind a call is gone for that day. Backlog 34 joins the start-up lines but does not cover this.

**Do:** 1) Add ServiceItems.sayDone(item) from the phrases in VOICE.md 4.3b; use it when exactly one item is said, else leave the hint out. 2) Keep the last stage told per item in the meg_alerts preferences. By date: 14, 7, 3, 1 days, due today, then weekly. By distance: 500 km, 100 km, due, then every 500 km over. Say only items that entered a new stage, at most two, then 'and 2 more on the Service page'. A new record clears the stage. 3) Store the stage when the line leaves AlertTicker.tick. 4) daysLeft 0 says 'due today'. Test a PUC-only list and count the lines over 30 simulated days. Build it so that backlog 34 can take its line from the same function.

## M22. 'Topped up 1 litre of coolant' is saved as a petrol fill-up, and nothing records coolant loss

Value 4, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt

**Seen:** Checked in the code. CarPhrases.fill accepts any litres with 'topped', 'put' or 'dala', and NOT_FUEL has water and milk but not coolant or oil. 'coolant topped up' matches ENGINE ('coolant') in query(), so she answers with the temperature. CarPhrases runs before ServicePhrases (LocalGrammar.kt:120). No PID the app reads gives the coolant level. A wrong fill also spoils the mileage and the range.

**Do:** 1) In CarPhrases.fill return null for coolant, antifreeze, oil, washer, brake or adblue, but keep 'Indian Oil' fills working. This part alone is small and fixes the bad data. 2) Add MegCommand.TopUp(kind, litres?) with TopUpPhrases tried before CarPhrases; 'coolant kitna hai' stays a question. 3) Store date, kind, litres and odometer in a small local file like FileServiceLog. 4) Reply 'Noted: coolant topped up today.' On a second one within 180 days: 'That's the second in 40 days. The system is sealed, so have it checked for a leak before a long drive.' 5) Show it on the Service panel, amber on a repeat. Tests: the six sentences, plus 'filled 30 litres of petrol' still logging fuel. Add an ActForms line.

## M23. Asked about fault codes, Meg gives a count or a bare number, never the meaning

Value 4, size S, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/test/java/dev/kuntal/cockpit/voice/CarTalkTest.kt

**Seen:** Checked. MegCar.car maps faults to it.code only. CarTalk.faults says 'there's a fault code, P0299', or for two or more just 'there are 2 fault codes'. The title already exists in Dtc.title. MegHarness.car and MegCockpit.car also send bare codes to the chat model. Pending codes are not told apart from confirmed ones.

**Do:** Add data class FaultSaid(code, title, pending) and make CarFacts.faults a list of it. For one: 'there's a fault code, P0299, turbocharger underboost'; two or three: name each title; more: the count and the first two. Add 'not confirmed yet' for pending. Keep the demo wording; Hindi replies keep the technical titles in English. In the health summary use one title plus 'and N more'. Give the model 'P0299 (Turbocharger underboost, stored)' in both places: a label on codes it already receives, so no new kind of data leaves. If the advice table lands, add its first sentence when there is one code.

## M24. Picking a theme by voice fails on ordinary names, reads out every theme on a miss, and does not know "next theme"

Value 4, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemeChoices.kt, app/src/test/java/dev/kuntal/cockpit/settings/SettingsDailyTest.kt

**Seen:** MegEffects.theme() matches only equals or startsWith on the display name, so "starlight", "nightpost", "neonrain", "ukiyo e" and "jantar mantar" miss. SettingsReplies.noTheme joins all of ThemeChoices.all with " and ". The grammar's `(.+?) theme` makes "next theme" and "random theme" names of themes, and "dark" is barred as a name, so "switch to dark theme" falls through to OpenApp.

**Do:** 1) A `said` alias list per theme, as data beside its name. 2) A pure ThemeMatch.find in voice/core: reduce to letters and digits, then equal, alias, prefix. 3) "next", "another", "agla", "random", "surprise me" pick relative to the present look, and she says its name; "dark" and "light" open Settings > Themes. 4) A miss says "I don't have a Purple theme. Here are all of them." and opens the gallery; count from the list, never a fixed number. Add LocalGrammar tests in English and Hinglish and a line in ActForms (backlog rule). Test that every name and alias resolves to its own theme and that no alias is shared.

## M25. Meg's chat brain is given the 8 oldest notes, never the newest

Value 4, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/test/java/dev/kuntal/cockpit/voice/MegBrainTest.kt

**Seen:** MegHarness.facts sends f.memos.takeLast(8). The list comes from memos.all() (MegKnows.kt:71), which FileMemoStore keeps newest first (sortedByDescending id). So from the ninth note on, the newest is left out.

**Do:** Use f.memos.sortedByDescending { it.id }.take(MAX_NOTES). Add a MegBrainTest with 10 notes from a FileMemoStore: the two oldest are absent and the newest comes first.

## M26. Theme names by voice: a near miss is refused and Meg reads out every theme

Value 4, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/speech/HinglishWords.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemeChoices.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt, app/src/test/java/dev/kuntal/cockpit/settings/SettingsDailyTest.kt

**Seen:** MegEffects.theme matches exact names or prefixes only, and a miss joins all names, now 20. Run on the compiled grammar: "starlight", "four color", "rain", "next theme" and "agli theme" all reach SetTheme with words that match nothing. The Themes page also remembers its starting scroll once, so a theme picked by voice can be off screen.

**Do:** A pure themeMatch in voice/core: letters only, colour = color; exact, then alias, prefix, unique whole word, then unique within two letters for names of five or more. Aliases such as starlight, ukiyo e, jantar mantar, black. A miss names at most three and says where the rest are. Next, previous and agli step through ThemeChoices.all. Add the names in Hindi letters to HinglishWords. Scroll the picked card into view. Update the "purple theme" test; keep dark and night theme as they are.

## M27. "शेप ऑफ यू चलाओ" is taken as closing an app

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/speech/HinglishScript.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ClosePhrases.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/speech/HinglishScriptTest.kt

**Seen:** Run on the compiled classes: it gives Close(App "shep yu chalao"). The Life of Pi and Voice of Arijit sentences also give Close. With बजाओ it does play, but looks for "shep off yu". The same sentence in Latin letters plays correctly, and "ब्लूटूथ ऑफ करो" is right.

**Do:** Write ऑफ as "off" only at the end of a sentence or before a doing word (करो, कर, करना, कीजिए, करदो, हो, है, रखो), otherwise "of". In ClosePhrases, when the only closing word is "off", a sentence ending in chalao, chala do, bajao, lagao or sunao is not an app to close. Tests for both.

## M28. Places with initials, written in Hindi letters, become nonsense

Value 4, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/speech/HinglishScript.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/speech/HinglishWords.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/speech/HinglishScriptTest.kt

**Seen:** Run on the compiled classes: एमजी रोड navigates to "emji road", एचएसआर लेआउट to "echaesaaar layout", बीटीएम gives "bitiem", एचडीएफसी "echadiefasi", प्रज्ञा "prajna". How often the recogniser really writes them this way was not measured.

**Do:** When an unknown word splits completely into two or more English letter names (longest first), write the initials. Join separately written letter names only before a place word. Keep a stop list, and check that आरती stays aarti. Write ज्ञ as gy. Tests for each.

## M29. The notes page says "Kept on this unit only", but her last 8 notes go to the chat company with every chat

Value 4, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MemoryTalk.kt, docs/SECURITY.md, app/src/test/java/dev/kuntal/cockpit/voice/MegBrainTest.kt

**Seen:** MegSettings.kt (NoteList) shows "Kept on this unit only" (Settings-Notes@Dial+day.png). MegKnows.facts() passes memos.all(), and MegHarness.facts writes the last 8 into the system prompt, which goes to OpenRouter for every chat, a joke included. The MemoryTalk.kt header says "nothing is sent anywhere", and docs/SECURITY.md "What leaves the unit" does not list notes. Also missed by all three: with the online voice, a note she reads back is sent as speech text, and with Hearing on Best the sentence that made the note is heard online. So the word "only" is wrong even once chat is fixed.

**Do:** In MegHarness.messages(f, history, said), build the system prompt with f.copy(memos = Memory.find(f.memos, LocalGrammar.normalize(said)).take(2)). The normalising is needed because Memory.keywords splits on spaces only, so "code?" would not match. Never send a note with code, pin, password, passcode or otp in it: "what's the locker code" is already answered on the unit. Change the page line to "Kept on this unit. Online, she uses a note only when you ask about it". With chat off and the phone's own voice and hearing, "Kept on this unit only" may stay. Correct the MemoryTalk header and SECURITY.md. MegBrainTest: a joke request has no note text, a question sharing a word with a harmless note carries it, and a locker-code note is never in the prompt. Update the existing test that expects a note in every prompt.

## M30. Tapping the text inside a Pay or Order button skips the question

Value 4, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenGate.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/FinalActs.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ScreenGateTest.kt

**Seen:** ScreenGate.target returns only the chosen item for a tap by id, and FinalActs.isFinal reads that item's own label. ScreenActs.tap (ScreenReader.kt) then climbs to the nearest clickable parent and clicks it. ScreenItems.collect lists the parent and every labelled child as separate items, and a parent with no words of its own takes its children's. So a tap on the child "₹486" inside a clickable "₹486 · Place order" is not final, asks nothing and presses Place order. No nested case in ScreenGateTest or GuardScreenTest.

**Do:** In ScreenGate, for Tap and LongPress on an item that is not clickable, also find the smallest clickable item whose box contains it, and judge that too. Its label is often a chat row's joined words, so judging the whole label would ask about "Rahul · call me later". Split the parent's label at " · " and call it final only when it is a BUTTON with a final word, or one part is just a final phrase, optionally followed by now, all or an amount. Name that part in the question: "Tap Place order in Swiggy?". Tests: "₹486" inside "₹486 · Place order" asks; "Rahul" inside "Rahul · call me later" and a song title inside its row do not.

## M31. Stop can wait up to 20 s while she is asking, and a touch during her question is ignored

Value 4, size M, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenContract.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenStepper.kt, app/src/main/java/dev/kuntal/cockpit/source/ScreenService.kt

**Seen:** The overlay's Stop only sets a flag (ScreenRunWindow.kt calls ScreenRuns.stop()). The run is blocked in f.get(ANSWER_MS), 20 s, in MegScreen.Driver.ask, or in the model request (READ_MS 12 s, 2 tries). Only the spoken stop cancels the request. ScreenStepper.confirm checks takeStop() after the answer but never hands.touchedByDriver(). ScreenReader.act then sets touched = false and works from the look taken before the question. A TapAt has no still-there check. ADR-0016 promises she stops at once on both.

**Do:** 1. Give ScreenRuns an onStop callback, set in MegScreen.start and cleared in finished: it cancels ScreenBrainClient, completes waiting with null and closes an open ScreenAsk turn on the main thread. The spoken stop uses the same path. 2. In confirm and ask, end TOUCHED when touchedByDriver() is true after the answer. First make ScreenService.onAccessibilityEvent ignore clicks and scrolls from Cockpit's own package, or a tap on her own Yes would stop the run. 3. After a yes, look once more. Act only if the app, FinalActs.recipient and the target's label and place are the same, then act on that new look; otherwise note "the screen changed" and do nothing. Tests: Stop during a question ends at once; a touch during onAsk ends TOUCHED; a changed recipient does not send.

## M32. After an accident or breakdown Meg has no answer of her own, and she cannot say where the car is

Value 4, size M, idea (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/HelpTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt

**Seen:** Confirmed by running the compiled LocalGrammar: "i had an accident", "accident ho gaya", "emergency", "help", "sos", "ambulance bulao", "where am i", "main kahan hoon", "my car broke down" and "gaadi kharab ho gayi" give null. "i need an ambulance" becomes a map search, and "where are we" a search of her notes. OfflineAnswers knows only fuel and car words, so with no signal she just says she cannot reach her chat. The exact position is on the unit already (LocationFeed.fresh).

**Do:** Add a pure voice/core/HelpTalk.kt, matched on whole phrases before Recall and FindNearby, so "help me find a cafe" is not taken. WhereAmI: the area if known, the road from the running route if any, and the coordinates with the fix's age, kept on her card until tapped; with no fix, say so. Accident or ambulance words: "Hazard lights on. Shall I open the dialer with 112?" as Question.Confirm. Breakdown words: "Hazard lights on, stand away from the traffic. Shall I find a mechanic?". English and Hinglish, offline, with grammar tests and ActForms lines. Build after the 112 dialer fix, because this leads into it. Nothing new leaves the unit.

## M33. "Next theme" does nothing and a wrong name gets twenty names read out

Value 4, size M, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** NOT_A_THEME in SettingsTalk.kt lists the, a, new, different, another and so on, but not next, previous or random, so "next theme" is looked up as a name. MegEffects.kt matches by equals or startsWith only, and the miss reply joins every theme name with " and " (20 in the working tree).

**Do:** Add next, previous and surprise-me commands in English and Hinglish ("next theme", "agla theme", "pichla theme", "koi bhi theme"), handled offline, walking ThemeChoices.all in order. On a miss, name at most three close matches, or say "I don't have that one. Say next theme, or pick one in Settings, Themes." Add LocalGrammar tests and an ActForms line.

## M34. Offline, Meg has no answer to "what can you do?"

Value 4, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MemoryTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ReplyGate.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt

**Seen:** No phrase in the local grammar covers it; only the online chat is told how to answer. Without a connection, a "Hey Meg" turn she cannot parse just closes in silence (ReplyGate.kt), and "what are the commands" is taken as a question about saved notes.

**Do:** Add an offline help command: "what can you do", "help", "what can I say", "kya kya kar sakti ho", "madad". She names three things that fit the moment and this build, never one it lacks, and the panel shows them as examples to touch. Check it before the notes pattern so "what are the commands" reaches it. "Help" alone must not swallow an emergency phrase such as "help, call an ambulance". Grammar tests in both languages, and an ActForms line.

## M35. Ask Meg what a word means and she reads out a number instead

Value 3, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt

**Seen:** Confirmed in code: CarTalk.query() accepts a short sentence containing 'coolant', 'engine light' or 'fault code' and has no check for mean, meaning or matlab, so 'coolant ka matlab kya hai' becomes a reading. I did not rerun the grammar myself.

**Do:** Step 1, small: make CarTalk.query() return null for mean, meaning, matlab, 'kya hota hai' and explain, so the chat can answer when online. Step 2: a pure WordMeanings.kt with about 15 fixed one-sentence meanings in English and Hinglish (coolant, boost, intake air, throttle, engine load, rpm, redline, 12 V battery, Trip A and B, recirculate, fault code, engine light, PUC, OBD adapter), tried before CarPhrases in LocalGrammar.talk(), with the current reading added only when there is one. A bare 'what is X' counts only for words that have no live reading. Add the ActForms line. Tests: those phrases, plus 'is the engine hot', 'coolant' and 'any fault codes' still giving the reading.

## M36. Every world gets the same flat sentence from Meg, and her chat knows only its name

Value 3, size M, idea (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ThemeWords.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegKnows.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt

**Seen:** SettingsReplies.themeSet says "Switched to the X theme." for every theme. CockpitHost.kt:85 gives the chat only the theme's name, not its description. The joke topics in MegHarness are one fixed list of 34 whichever world is on.

**Do:** Add a pure ThemeWords table in voice/core, keyed by theme name, with two or three original lines each in English and Hinglish and three joke topics. Examples: "Marigolds up, horn polished. Highway it is."; "Monsoon's on. I packed the umbrella, you bring the pakoras."; "Night Post it is. Lamp lit, letters loaded." A theme with no entry, and the plain looks, keep today's sentence, so a new world never breaks and SettingsDailyTest's Midnight line holds. Every line names the theme and is said only after setTheme returned true. Pass "name: description" to the chat's settings line, and let spark() take one of that world's topics about one time in three, in the same "about <topic>" form that MegClaims reads. Build it after the themes-by-voice item, and include all 16.

## M37. Without signal, a joke, a thank-you and a good morning all get the same apology

Value 3, size M, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/OfflineTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegChat.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ReplyGate.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegBrain.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegDailyTest.kt, docs/teams/meg.md

**Seen:** Run: "tell me a joke", "thanks", "shukriya" and "good morning" are not commands. When the chat is out of reach MegChat tries only the car's readings and then says the one fixed offline line. With chat off she always says the quick-commands line. With no key, NEEDS_KEY is spoken in English only.

**Do:** Add a pure OfflineTalk in voice/core with say(text, lang, seed, hour), matching whole phrases only: joke and chutkula, thanks, hello, good morning, good night, how are you, bored, praise. About 30 original clean jokes in each language, under 35 words, dealt so that none repeats until all are told, and 4 to 6 lines for each other kind. Use it only where the chat cannot answer: Unreachable, chat off, no key, key refused or no credit, always after carQuestion. docs/teams/meg.md:62 says "no canned jokes anywhere"; change that line to say online jokes stay the model's. Give NEEDS_KEY a Hinglish line. ReplyGate answers a voice wake when OfflineTalk knows the whole phrase. Update MegDailyTest, MegTurnTest and row F3 of meg-daily.md.

## M38. Three Settings pages and the Fuel log, Service, Library and Week/Month views cannot be opened by voice

Value 3, size M, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/CockpitShell.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt

**Seen:** Run: "open driving settings", "open ready to drive" and "show trips this month" are null. "open the driving page", "open your pictures", "open fuel log", "open service reminders" and "open library" are OpenApp, and offline she says "There's no app called Fuel Log on this unit". SettingsPhrases.PAGES has no entry for driving, ready or pictures, though SettingsPage.byKey would accept them. The views are private state inside the screens (TripsScreen.kt:179 and :183).

**Do:** Step 1 (quick, do it first): add driving, ready and pictures to PAGES, with their names in pageName() and in the ActForms settings_page form. In Lite, or where Driving is not listed, say it is not there. Step 2: allow OpenScreen keys with a view (trips/fuel, trips/week, trips/month, diagnostics/service, media/library, media/queue). ShellState holds one ask value and a counter, as askPage does, and each screen reads it once. Put the phrases before AppPhrases, with one test per view.

## M39. A reminder cannot be cancelled by its time, though Meg offers the time as its name

Value 3, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ReminderTalkTest.kt

**Seen:** Run with a 2:30 pm reminder without words beside the cake one. "cancel the reminder" gives "Which one? 2:30 pm or pick up the cake", and then "cancel the 2:30 pm one" gives "There's no reminder about 2 30 pm". "cancel the 6 pm reminder" fails the same way. ReminderPlan.cancel compares only words longer than two letters with the reminder's text.

**Do:** In ReminderPlan.cancel, before the word match, read `which` with ReminderWords.time(). For a clock time, take the open reminders whose hour and minute match in ctx.zone, in either half of the day when am or pm was not said; if none match, go on to the words. Accept first, next and last in due order. When nothing matches and exactly one is open, name it and ask. Test the pair above and "dhai baje wala reminder cancel karo". Pairs well with the PickReminder question.

## M40. Robotic times and dates: "around 18:43", "due in 0 days", "aaj mein due"

Value 3, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/RoutineTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/test/java/dev/kuntal/cockpit/voice/OfflineAnswersTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/ServiceTalkTest.kt

**Seen:** RoutineReplies.clock formats "%d:%02d" on 24 hours from the exact usual minute, while reminders and the clock speak 12-hour time. ServiceReplies.span(0) gives "0 days" / "aaj", and byDays wraps it as "due in 0 days" / "aaj mein due". Service.line makes daysLeft 0 a real Due state.

**Do:** In RoutineReplies.clock round to the nearest 5 minutes (carrying the hour and midnight) and speak "6:45 PM"; in Hinglish "shaam 6:45" with subah, dopahar, shaam or raat, as the sentence already adds "baje". In byDays handle 0 ("due today" / "aaj due hai") and 1 ("due tomorrow" / "kal due hai") first. Update OfflineAnswersTest and add ServiceTalkTest cases in both languages.

## M41. In Hinglish she switches between "aap" and "tum"

Value 3, size S, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MegBrain.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegScreen.kt

**Seen:** Most stock lines use aap (boliye, kijiye, aapne). These use tum: MegBrain.didNotDo ("Quick command ki tarah bolo"), MegScreen.kt:141 ("Pehle stop bolo."), and ScreenTalk.kt:91, 103 and 106 ("on karo", "badal sakte ho", "allow karo"). The chat prompt never says which form to use.

**Do:** Change those lines to boliye, kar dijiye and badal sakte hain. In didNotDo keep the honest "maine woh kiya nahi" and change only the end: "Seedha command boliye, jaise navigate to the airport." Add to PERSONA's Hinglish rule and to IN_HINGLISH: "Call the driver aap (boliye, chaliye), warm not formal, never tum or tu; speak of yourself as a woman (kar rahi hoon)." A test that no Hinglish stock line in ScreenTalk or MegBrain has bolo, karo, sakte ho or tum.

## M42. "Play the album Rockstar" drops the word album, and "shuffle my liked songs" is unknown offline

Value 3, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/TaskLauncher.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegSongs.kt, app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt

**Seen:** I ran the grammar: "play the album rockstar" gives PlayMusic("rockstar"), "shuffle my liked songs" gives null, and "play my liked songs on shuffle" searches for all those words. TaskLauncher.playFromSearch always sends the "anything" focus and playSearch sends an empty Bundle, while docs/VOICE.md:689 says artist, album and title extras are sent.

**Do:** Give PlayMusic and Effect.PlayFromSearch a kind (Any, Artist, Album, Playlist) and shuffle/repeat flags, with defaults so existing tests hold. Set the kind from "the album X", "songs by X", "X playlist" and "X ke gaane". Take a leading "shuffle" and a trailing "on shuffle" or "on repeat" off the query. Keep the word album or playlist in the query text: that helps even if YouTube Music ignores the extras. Map the kind to EXTRA_MEDIA_FOCUS and its extras in one pure function, for the intent and the session Bundle. Send shuffle or repeat only once the new track has arrived. Correct VOICE.md. Whether YouTube Music honours the focus must be tried on the S24.

## M43. Meg does not know the words podcast and episode

Value 3, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MediaTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/test/java/dev/kuntal/cockpit/voice/MusicControlTest.kt

**Seen:** I ran the grammar: "play my podcast" gives PlayMusic("my podcast"), "play the next episode" gives PlayMusic("the next episode"), and "stop the podcast" and "podcast band karo" give Close(App("podcast")). "pause the podcast", "resume my podcast", "next episode" and "skip 30" give null. Without signal none of them does what was asked; with signal the chat may still help for the null ones, but not for the searches.

**Do:** Before ClosePhrases and playMusic, retry the media sets and MediaPhrases with podcast, episode and audiobook swapped for "song" as whole words (with my, the, this, mera). Leave out "show": it is also a verb. Add the bare words to GENERIC_MUSIC so they never become a search. "Play the X podcast" with a real name stays a search. Let "skip 30", "forward 30" and "back 15" take a bare number of 5 to 300 as seconds. Tests in English and Hinglish, and the ActForms line.

## M44. Any note with the word "park" counts as the parked car: other notes get deleted, and Meg's own Hindi example fails offline

Value 3, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MemoryTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ParkingTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/test/java/dev/kuntal/cockpit/voice/MegMemoryTest.kt

**Seen:** Confirmed. Memory.replaced matches whenever both notes hold the stem 'park', FileMemoStore.add deletes the match, and ParkingTalk.forget deletes all of them, so a 'parking pass number' or 'Cubbon Park' note is lost. MemoryReplies teaches 'yaad rakhna gaadi level 3 pe hai', but RX_REMEMBER_HI wants 'yaad rakhna' at the end. Online the chat can still save it, so that half is an offline fault; the saved text then has no 'park' in it to find.

**Do:** One test Memory.carSpot(text): 'parked', 'park ki/kiya/kari', or gaadi/gadi/car with a place word (level, floor, basement, pillar, gate, slot, B1 to B4) and 'hai' or 'is'. Use it in replaced, in ParkingTalk.recall and forget, and in Compound.recall for the PARK query. Accept a leading 'yaad rakhna / rakho (ki)' only when carSpot is true, so GrammarHijackTest's service line still goes to the chat. Change the locker hint to 'locker code 42 hai, yaad rakhna'. Tests: the pass and Cubbon Park notes survive a new parked note and a 'forget where I parked'; the taught sentence is saved and found.

## M45. The parked spot is never shown: no pin on the map, no Forget row, and "forget everything" leaves it

Value 3, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ParkingTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SketchMap.kt, docs/SECURITY.md

**Seen:** Confirmed. Nothing in ui/ uses ParkedStore and MapScene has no parked point. ParkingTalk.forget returns null for cmd.all and Compound.forget deletes only notes, while she says she has forgotten all. SECURITY.md lists 'replaced at the next stop' as the only way to erase it. Driver: must know the sentence to ask, and cannot see or delete a stored position by hand.

**Do:** Do the erase first, it is the honest part: for cmd.all add ForgetParked when ctx.parked() is not null, and a third ForgetRow 'Where you parked' in LearnedRows (AREAS_Y to 3 rows, MAX_ROWS to 3). Then the pin: parked in MapScene only with no route and more than 30 m from the fix, drawn on the ground as a round 'P' in the theme's ink on both maps. Correct SECURITY.md.

## M46. 'PUC renewed till March' is stored as done last March, and Meg cannot take a paper's expiry date

Value 3, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceDateTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/test/java/dev/kuntal/cockpit/voice/ServiceDateTalkTest.kt

**Seen:** Checked and corrected. ServiceDateTalk has no word for till, until, tak or valid, and latest() picks the newest such day not after today. So 'PUC renewed till March' on 24 Dec 2026 becomes done 1 March 2026 and due 1 September 2026: overdue at once. For insurance the same mistake gives the right due date by luck (done 5 March 2026 plus 12 months), but she says back a renewal date that is wrong. With the year said ('till March 2027') she refuses and asks when it was renewed. 'My insurance expires on 5 March' has no done-word and is not understood. The Service screen can already store an expiry date.

**Do:** For insurance and PUC only: till, until, upto, valid, expires, runs out, 'tak' or 'khatam' plus a readable date becomes PaperUntil(item, SaidDate). It resolves to the next such day (a month alone means its last day; a said year is kept), held to ServiceDates.range, and is stored through markServicedOn(expiry = true). Reply: 'Noted: insurance runs out on 5 March 2027.' If the date cannot be read, ask and store nothing. 'When does my insurance expire' stays a question. Add an ActForms line and LocalGrammar tests in English and Hinglish.

## M47. Ready to drive, Driving and Your pictures cannot be opened by voice

Value 3, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/test/java/dev/kuntal/cockpit/settings/SettingsDailyTest.kt

**Seen:** SettingsPhrases.PAGES has no ready, driving or pictures row, though SettingsPage.byKey accepts them and the enum's comment says Pictures opens by voice. The model's example (ActForms) lists only display, wake phrases, meg, connections and units. pageName says "Units and gauges" in Lite, where the page is called "Units".

**Do:** One table in voice/core, PageWords(key, label, liteLabel, words), from which PAGES, pageName and the ActForms text are derived. Add rows for ready ("ready to drive", "permissions", "what is missing"), driving and pictures, with Hinglish through the existing RX_PAGE_HI. A page this build does not list (Connections in Lite, Driving when empty) must be answered in words, not opened. Test: every SettingsPage has a row, and each row's first phrase parses to its key.

## M48. A song title can still make her ring a contact or start a screen task: only calls to numbers are asked about

Value 3, size M, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ChatAsks.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ChatAsksTest.kt

**Seen:** ChatAsks.mark marks a chat-made Call only when SpokenDigits.of(name) finds a number, and ScreenTask is never marked. Planner.call then dials a single sure contact at once, and MegScreen.takes starts a run at once. ChatAsksTest pins the contact case, but with no heard sentence. Titles steering the model were measured live with numbers (17 to 18 of 18, docs/teams). The name and screen-task versions were not run live.

**Do:** In ChatAsks.mark, mark a Call by name when the driver's words have neither a word of that name (compared through HinglishScript.toLatin) nor a calling word: call, phone, ring, dial, talk to, speak to, baat, lagao, milao and the Devanagari forms. Ask "Call Mom? You didn't ask for that.". So "mummy se baat karni hai" stays instant. Give ScreenTask the same flag when heard shares no word of 3 or more letters with the task or the app. screen.takes runs before the planner in MegController's chatTurn.plan, so call ChatAsks.ask there first, and send the unmarked command back through screen.takes after the yes, because Planner cannot run a ScreenTask. Give ChatAsksTest line 54 a real heard sentence. The call part alone is small and can ship first.

## M49. A song title can write a note into Meg's memory, replace a real one, and stay in later chats

Value 3, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ChatAsks.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegCommand.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ChatAsksTest.kt

**Seen:** ChatAsks.mark has no case for MegCommand.Remember, so a model-sent note is kept at once. FileMemoStore.add drops the older notes that Memory.replaced matches, so a planted locker code replaces the real one. MegHarness.telling lets the model's own words stand when it sent one command, so the note may never be mentioned. MegHarness.facts then puts notes into later prompts. Read in code; not run live.

**Do:** Add fromChat to MegCommand.Remember. In ChatAsks.mark, set it when heard has no remembering word (remember, note, keep in mind, don't forget, yaad, bhoolna and the Devanagari forms). Ask "Keep a note: <text>? You didn't ask for that."; a yes plans the unmarked copy. Leave MegHarness.telling as it is: moving the Remember branch up would add a second model round, and a wait, to every normal note, and the question already says what is kept. Tests: heard "what song is this" asks, and the old note survives a no; heard "locker code 4417 yaad rakhna" is done at once. Give the existing remember line in ChatAsksTest a real heard sentence. Build together with the call finding (same file).

## M50. During a screen task, a message on screen can send her into a second app and type into its address bar with no yes

Value 3, size M, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenStepper.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenLoop.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/FinalActs.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/GuardScreenTest.kt

**Seen:** FinalActs.isFinal is false for ScreenAct.Launch. For Type with submit it is true only when the field's label is a message field or the screen has a send button, so a browser's address field is not final. stopper() refuses only blocked packages, and the default blocked list holds money apps only. Every step shows the model other people's messages as labels. Read in code; no live run.

**Do:** In ScreenStepper.act, before hands.act: when the run has already acted in an app (r.acted) and the model launches another app that is neither the run's first app nor named in r.goal, ask through the confirm path "Open Chrome too? You only asked for WhatsApp.". One yes covers that app for the run. Do not count merely looking at the app that happened to be in front, or "reply to Rahul" said over Spotify would ask before opening WhatsApp. Also make Type with submit final when the label matches address, url, web or website and the goal does not contain the typed text: "Go to <text>?". Tests in GuardScreenTest: a second app asks, an app named in the goal does not, an address-bar submit asks, a YouTube Music search does not.

## M51. She asks to pay or order without saying the amount

Value 3, size S, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/FinalActs.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenGate.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/ScreenGateTest.kt

**Seen:** FinalActs.question words every final act that is not a message as "Tap <label> in <app>?". The screen's items are at hand, and ScreenGate's STAKES pattern already looks for ₹ and "amount", but only to decide whether to ask. For messages she reads the exact words (guard G-05).

**Do:** Add ScreenGate.amount(look, target): a ₹ or Rs amount in the button's own label first, else the one in, or on the same line as, an item labelled total, to pay, grand total, amount or fare. For pay, buy, order, place order, checkout, purchase, book, recharge, donate, transfer, subscribe and request ride, ask "Tap Place order in Swiggy, 486 rupees?" or the Hinglish form. With several amounts and none marked as the total, add "I can't tell the total" and never guess. Her confirmed key is the question's text, so keep it stable between looks. Tests: one total, a total among item prices, no amount. Build with the nested-button finding.

## M52. Three settings pages cannot be opened by voice

Value 3, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt

**Seen:** The page names Meg knows (PAGES in SettingsTalk.kt) have no entry for Ready to drive, Driving or Your pictures, although opening them by key would work.

**Do:** Add the three with their everyday names in both languages ("what's left to set up", "driving settings", "my pictures", "meri photos"). Add a test that every settings page this build shows has at least one spoken name, so a new page cannot be forgotten.
