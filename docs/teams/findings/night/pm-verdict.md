# The night version, judged as a driver

Product manager, 25 December 2026, on `df9acac8`. The question: how does Cockpit compare with CarPlay, Android Auto and Tesla's own
screen for the ten things done most often?

**In one line:** by voice, in Hinglish, and in looks Cockpit is ahead. It is behind on messages, live traffic and the first five minutes
after installing, and tonight's work made those first five minutes worse.

## How this was checked

- Read: the screens, Meg's grammar, the timers and the tests. Taps are counted from the code.
- Run here: `film/PhoneShot` (eight screens at the S24's size, two at the head unit's) and a throwaway test that gave 22 sentences to
  `LocalGrammar` and called `askMicOnScreen` on a new install. The full test suite was not run.
- Seconds are fixed waits in the code, or figures from `docs/SPEECH.md` and `docs/VOICE.md` (recorded clips, not a phone in a car). The time to
  hear "Hey Meg", find a place and open another app is not known, so it is left out.
- Nothing ran on a phone, the head unit or in a car. **CarPlay, Android Auto and Tesla are from general knowledge**, not tried side by side.

After the last word, Meg has the final text in about 0.8 s for a sure command and 1.4 to 1.7 s for a sentence with a name. Her online voice
starts 0.4 to 0.65 s after that.

## The ten

| # | Job | Touch | Voice (after "Hey Meg") | Verdict |
| --- | --- | --- | --- | --- |
| 1 | Start | 0 taps. Splash 3.9 s on a cold start, a touch skips it. Meg starts 5 s in | none | **Behind** on a new install, level after that |
| 2 | Where to | Home or Work: 2 taps (Maps, the place), 1 with "Go home" on Home. New place: 4 taps and typing | "ghar chalo", 2 words | **Ahead** by voice, **behind** by typing |
| 3 | Next song | 1 tap on Home, Maps and Media, 2 elsewhere | "next song", 2 words | **Level**; behind on the plain S24 demo |
| 4 | Louder | the phone's keys, or 2 (status bar, slider) | "louder", 1 word, two steps of 15 | **Level** |
| 5 | Call home | 1 tap if a "Call" shortcut was set, else the phone's own app | "call mom", 2 words, no question for a sure match | **Level** outgoing, **behind** incoming |
| 6 | Fuel | level: 0 taps with an adapter. Log a fill: 4 taps or more | "pandrah litre petrol dalwaya pandrah sau ka" | **Ahead** |
| 7 | Turn coming | 0 taps, on every screen | "agla turn kab hai" | **Level** on the turn, **behind** on traffic and language |
| 8 | Message | no way by touch in Cockpit | "message Rahul saying ...", then 1 tap to send | **Behind**, clearly |
| 9 | Theme | 4 taps (Settings, Display, All themes, the look) | "monsoon theme", 2 words | **Far ahead** |
| 10 | Park | 0 taps: the spot is noted when a trip ends | "gaadi kahan park ki" | **Level** on finding it, **behind** on the picture of it |

What shows it:

1. **Start.** `Standby.kt` (`BootAnim`), `MainActivity.MEG_START_DELAY_MS`. The others are ready once the phone is paired. On a new install Cockpit
   shows "No GPS", a red mark and "7 things to set up", and the first touch on Meg fails (see "Worse").
2. **Where to.** `SplitScreen.kt`, `SplitMapParts.kt`. Search works only after "Search" is pressed; the others suggest while you type. Lite's
   default Home gives its five shortcuts to Service and four apps, and "Go home" appears only if one of them is missing (`HomeLayout.shownLinks`).
3. **Next song.** `HomeScreen.kt`, `SplitMusic.kt`. Since tonight Meg shows a skip and no longer talks over the song. The plain demo declares no
   notification listener (`docs/INSTALL.md`), so it cannot name the song.
4. **Louder.** `QuickPanel.kt`; "awaaz badhao" works too.
5. **Call.** `Planner.call` asks only on a near miss. Nothing in Cockpit says who is calling; that waits for the owner.
6. **Fuel.** `HindiFigures.kt`, `FuelPanel.kt`. None of the three keeps a spoken fuel log in rupees. In Lite there is no fuel level.
7. **Turn.** `Shell.kt` (`TurnChip`), `NavPrompts.kt`: spoken at 500 m (1 km when fast), about 11 s and about 4 s before the turn, with lanes on
   the map. No live traffic on our own map. **Every direction is in English** (`Route.kt`, `NavPrompts.kt`), whatever language the driver speaks.
8. **Message.** `MessageTalk.kt`, `TaskLauncher.message`. "WhatsApp Rahul saying I am late" is understood, then **opens the SMS app**. "Rahul
   ko WhatsApp karo ki main late hoon" is no command at all and goes to the chat. CarPlay and Android Auto send without a tap and read answers aloud.
9. **Theme.** `ThemeWords.kt`: a line for each look in English and Hinglish. The others offer light, dark and wallpapers.
10. **Park.** `ParkingTalk.kt`. The spot is on no map and in no list. The rear view needs the Canbox. Tesla shows the car on its phone app's map.

## Five changes that would move it most

1. **The first touch on Meg asks for the microphone.** Size S, team meg.
   The driver sees Android's own "Allow" over Cockpit, then Meg listens. Today it opens a page of system settings.
   *Accept:* on a new install the first touch shows Android's question; after two refusals it opens the settings page; Home's line counts only
   the microphone and location ("2 things to set up").
2. **Directions in the driver's language.** Size M, team maps.
   The driver hears "300 metre mein MG Road par left lijiye". It is the voice heard most on any drive, and the only one that never speaks Hinglish.
   *Accept:* with Hinglish as the last language spoken to Meg, or chosen in Settings > Maps, every kind of turn, the start, a new route and the
   arrival are said in Hinglish; English is unchanged; a phone with no Hindi voice stays in English.
3. **"WhatsApp Rahul" opens WhatsApp.** Size M, teams phrases and meg.
   The driver sees Rahul's chat with the words already typed, and taps send.
   *Accept:* "WhatsApp Rahul saying I am late" and "Rahul ko WhatsApp karo ki main late hoon" open that chat with the text; without WhatsApp she says
   so and offers an SMS; nothing is sent without the tap. No message is read. The name and number go to the WhatsApp app on the same phone, only
   when asked. If the lead counts that as new data leaving, it belongs in the owner's list. First check on the S24 that the link opens a chat.
4. **One tap from Home to where you usually go.** Size S to M, team home.
   Home's Maps tile says "Home" in the evening and "Work" in the morning instead of "Where to?", and a tap starts the route.
   *Accept:* with a saved place and a learned trip about now, one tap on the tile starts guidance; with neither, the tile is as today; the
   driver's own tiles are not moved.
5. **One voice at the start.** Size S, team core.
   The driver hears one sentence, at most one question, and then quiet.
   *Accept:* on a morning with a usual trip due, the hello does not mention the trip when the offer is on; both are in the same language; nothing
   says "back" before there is a first trip. A test runs `GoodStartWatch` and `CarWatch` together.

Just missed: suggestions from recent places while typing (offline, S, maps); the parked spot as a "P" on the map (M45, second half, maps).

## For the owner, kept apart

These would close the biggest gaps, but need a yes, an account or money. The first three are already in BACKLOG.

- Messages read aloud, and answered by voice (question 5).
- Who is calling, and "pick up" by voice (question 2).
- Live traffic on our own map (question 7). Until then the Traffic button opens Google Maps.
- The song's name on the S24: the demo build with the listener exists, but installing it means pausing Play Protect.

## What tonight's work made worse

- **The microphone.** S25 rightly took the three questions away at the start, but `MicAsk.kt` still relied on them. It shows Android's question only if it
  was refused once before, so on a new install the first touch on Meg opens system settings. Run here: never asked, dialog shown = false.
- **"7 things to set up".** The line comes up when the microphone or location is missing, but counts everything (`ReadyRows.homeLine`). With no questions at the
  start, every new owner now sees seven and a warning mark.
- **The start talks twice.** The hello comes after about 10 s and may say "You usually leave for work around 9:05". The usual-trip offer comes from
  about 17 s and says "Heading to Office? You usually leave around 9:05. Shall I start navigation?" Nothing links the two (`GoodStartWatch.kt`,
  `CarWatch.routines`). The hello may be Hinglish; the offer is always English. Read in the code, not heard.
- **Hello to a stranger.** A new install with no trip can be greeted "Nice to have you back." (seen in the pictures).
- **Settings > Meg is full.** With "Good start" it has seven rows, and its two buttons touch the bottom of the card on the S24.
- **My taste, not a fault:** on looks that fill Home, such as Monsoon, the figure takes the middle and "Nothing playing" is larger than the trip's figures.
  Lovely when parked. Watch in the car whether the speed is still the first thing seen.
