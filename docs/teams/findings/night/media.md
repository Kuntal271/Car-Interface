# Night review, 24 December 2026: media

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## M1. Media with nothing playing buries the best drawing under the words, and the picture stops short of the card

Value 5, size M, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds

**Seen:** MediaScreen.kt 149-157 draws the wide picture at x 30, 588 wide inside a 650 card (or 1120 wide without the search card), at WIDE_ALPHA .3, with icon, title and body on top of it. Seen in the Night Post and Highway Media pictures: the figure is a pale ghost behind the text and ends about 56 px before the card edge.

**Do:** Looks with art get a split card: the top 320-330 px shows the wide drawing at full strength, width taken from w, fill-and-crop clipped to the skin's page shape, with a new per-look focusY so faces are not cut (at w 1120 use focusY or right-align, not a centre crop). Drop the note icon there. Title from y about 416-424 and body on the plain card, clear of the button at 636. Looks without art stay as they are. Test: text bounds and picture bounds do not meet.

## M2. Start music in a second app and Cockpit stays on the old paused one; its buttons and Meg control the wrong player

Value 5, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt, app/src/test/java/dev/kuntal/cockpit/source/SessionMediaSourceControlTest.kt

**Seen:** Confirmed in source/SessionMediaSource.kt. pick() runs only from register(), the session-list listener and onSessionDestroyed; the single playback callback sits on the chosen controller. A listed player that goes from paused to playing is never heard. onForeground does not correct it: stillAllowed calls getActiveSessions and throws the list away. docs/teams/media.md:306 lists it as a known limit, but BACKLOG.md does not have it. The test 'a new silent session does not replace the paused song' stops before the second session plays.

**Do:** In SessionWatcher put a small callback (onPlaybackStateChanged only) on every listed controller except the chosen one, matched by sessionToken, added and removed in pick() and release(). When one reports PLAYING and the chosen one is neither PLAYING nor in GOING, call pick() with the kept list. When the chosen one itself stops playing, look at the others once too: the new app often starts a moment before the old one pauses. While the chosen player really plays, keep it, so a voice note does not take over. Let stillAllowed hand its list to pick(), so a return to Cockpit corrects itself. Read no metadata from the others. Tests: A paused, B paused then PLAYING shows B and pause() reaches B; a silent second session changes nothing; B starts before A pauses.

## M3. Song titles on Media are always 64 sp: long words break in the middle and long titles are cut

Value 5, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaParts.kt, app/src/test/java/dev/kuntal/cockpit/film/MediaShots.kt

**Seen:** MediaScreen.kt NowPlaying sets 64 sp in displayFont(), 292 px wide, two lines. I measured the bundled fonts at 64: Brahmastra is 369 px in Yatra, 357 in Righteous, 330 in Philosopher, 400 in Paytone and 281 in the default face. "Ae Dil Hai Mushkil" needs three lines in Yatra, Carter, Kaisei, M PLUS Rounded, Paytone and Young Serif. A word wider than the line is split between letters. Home already steps down 56, 46, 40 (HomeScreen.kt); Media does not. MediaShots renders FordPalette only, so no picture shows this.

**Do:** Add one helper in MediaParts.kt using rememberTextMeasurer, remembered on title and displayFont(). Take the first step where every single word is at most 292 px wide and nothing overflows: 64/61 with 2 lines, 54/52 with 2, 46/46 with 2, 38/40 with 3 lines (120 px, inside the 122 px slot). At the last step keep the ellipsis. Keep the slot bottom-aligned so the artist line does not move. Test Brahmastra, Raataan Lambiyan, Ae Dil Hai Mushkil and a long episode title over every ThemeChoices palette, and let MediaShots loop over the worlds.

## M4. Cockpit keeps showing the paused app after another app starts playing, even after coming back

Value 4, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt, app/src/test/java/dev/kuntal/cockpit/source/SessionMediaSourceControlTest.kt, docs/teams/media.md

**Seen:** Confirmed in code. In SessionMediaSource.kt pick() runs only on register, when the shown session is destroyed and when the session list changes. The callback sits on the chosen player alone, and stillAllowed fetches the list on return to the app and throws it away. docs/teams/media.md lists the first half as a known limit. How often a real device sends list changes is not verified.

**Do:** (1) In stillAllowed, pass the list it already fetched to pick(). (2) Register an AudioManager playback callback on the main handler while the source is registered and unregister it in release(). When the playback set changes and the shown player is not playing, call pick() once after about 300 ms; no polling. Tests: A and B both listed and paused, B starts with no list change, once through the audio callback and once through onForeground; both show B, and pause reaches B. Remove the known limit from media.md. Check it on the S24.

## M5. The EQ button in Lite and on the real Sound page can never open anything

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/AppLauncher.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SoundScreen.kt, app/src/test/java/dev/kuntal/cockpit/ui/shell/AppLaunchTest.kt

**Seen:** CockpitApp.kt:572 and :598 call launch("eq", ...). AppLauncher.launch knows only maps, music/media, phone and dashcam/camera; "eq" falls into else -> return false, so no intent is tried and the driver always reads "No equalizer app found on this unit". In Lite this is the "EQ · Unit" chip under every playing song. With Demo data off it is the one primary button on Sound.

**Do:** Add an "eq" case with AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL (EXTRA_CONTENT_TYPE music, EXTRA_PACKAGE_NAME). AppStarts.start always adds FLAG_ACTIVITY_NEW_TASK, so the panel gets no calling package. From what I know of Android's stock panel, it then closes at once (not run here). So start this one intent with startActivityForResult from the activity. If it is refused, or comes back cancelled within about half a second, open Settings.ACTION_SOUND_SETTINGS. Show the notice only when both fail, reworded to "This unit has no sound settings to open". Label the button "Open sound settings", which is true either way. Test the outcomes in AppLaunchTest, and try it once on the S24.

## M6. Media with nothing playing, and Sound outside the demo, have no volume, and the volume card is switched off there too

Value 4, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SoundScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/SystemVolume.kt

**Seen:** MediaRoute hands volume only to MediaScreen; no Waiting branch gets it. SoundScreen returns early when audio is null without using volume. OverlayHost.kt hides the volume card on Dest.Media and Dest.Sound. Media@Dial+lite.png shows the Controls card more than half empty while the bar reads muted, 0.

**Do:** Add one shared VolumeRow (label, level / max, SegSlider). In KeyControls put it right under a shortened note: label about y 340, slider about y 384, so the "Play again" list below also fits. In SoundScreen's audio == null branch add the row and move the EQ button and Louder row to make room. Add a sliderShown flag to SystemVolume, set by a DisposableEffect in the row and in the Media and Sound sliders. OverlayHost shows the card whenever the flag is false, which also covers the Search and Library tabs. Tests: a null media state has a working slider; on the Search tab a level change queues Overlay.Volume.

## M7. With nothing playing, Media offers no songs, and songs asked of Meg never reach Recent

Value 4, size M, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt

**Seen:** history.add is called only in SearchPane.go (MediaScreen.kt:400), and the only store is created inside the Media screen (CockpitApp.kt:585), so nothing on Meg's path writes to it. Controls is the first tab whenever there is no session, and Recent sits inside the Search tab. The note "Cockpit cannot see what it plays" also shows when access is granted, where it is wrong.

**Do:** Keep one RecentSearches in the ViewModel, used by MusicApp.recent and by Meg. Add the query when she hands a song over; it stays in the same private preferences. Do not add the demo's songs. Move the Recent rows into a shared composable and draw at most four of them in KeyControls under "Play again", from about y 484 (4 x 64 ends at 740), below the volume row of the item above. A tap calls searchYtm. Keep the "cannot see" sentence only for sessionsUnavailable or needsAccess; otherwise say "Play resumes the app that played last." Build it together with the volume row, since both use the same empty space. Add a snapshot with recents.

## M8. After a mute, "louder" brings the music back at 2 instead of near the level you had

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/SystemVolume.kt, app/src/main/java/dev/kuntal/cockpit/CockpitHost.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/VolumePlan.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt

**Seen:** CockpitHost passes volume.level straight to Meg and to stepVolume. docs/teams/findings/monkey.md:171 records that Android 11 reports a muted stream as level 0, and the fallback mute sets 0. VolumePlan then steps from 0 to 2 of 30, and set(2) overwrites lastAudible, so the old level is lost. set() also calls sync() with the old streamMute, so the volume card can show a crossed-out speaker beside a real level. Read in code; Robolectric keeps the level while muted, so tests stay green.

**Do:** In SystemVolume add stepFrom = if (muted) lastAudible ?: 0 else level, and return it from CockpitHost.volumeLevel. In stepVolume, when muted and step > 0, set stepped(stepFrom, step, max), which also unmutes. When muted and step < 0 leave it muted, and have VolumePlan say it is muted (a muted flag in PlanContext). In set(), re-read streamMute after setStreamVolume. Test with a fake AudioManager that returns 0 while muted: at 14, mute, louder gives 16 and "Volume 16."

## M9. Slide or turn the volume to zero, then unmute: it comes back at 1

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/SystemVolume.kt

**Seen:** SegSlider calls onFrac for every move, each step goes to volume.set, and set() stores every level above 0 in lastAudible. A drag from 14 to 0 leaves the last step passed. Level 0 counts as muted, so the Mute tile then runs set(back) with that tiny number. The hardware knob has the same fault, because refresh() calls remember() too.

**Do:** Fix it once in SystemVolume with a clock, not in each slider, so the knob and the keys are covered. Changes less than 3 s apart are one run, and the level a run began from is kept. If a run ends at 0, unmute brings back where it began. A level that stood for 3 s, or that was there when setMuted(true) was called, becomes the new one to bring back. Put the rule in a small pure class with the time given in. Tests: 14, 10, 5, 1, 0 quickly, then unmute gives 14; a run that ends at 5, then mute and unmute, gives 5.

## M10. "Previous song" by voice restarts the same song while Meg says "Previous song."

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/data/MegMedia.kt, app/src/test/java/dev/kuntal/cockpit/source/MediaDailyTest.kt

**Seen:** MegMedia.media maps Prev to one m.prev(), a single skipToPrevious. The app's own model states the rule that past 3 s into a track, previous restarts it (MediaReducer.prev). By the time the sentence is spoken the song is nearly always past 3 s. Starting over is a separate command (Restart). Not tried on a real YouTube Music.

**Do:** In MegMedia.media, for Prev only: when current() can seek and positionSec > 3, call seekTo(0) and then prev(). Do not send prev twice, because a player without the rule would go back two songs. Leave the on-screen key as it is. Tests: at 60 s the player gets seekTo 0 then previous; at 1 s, or on a live stream, previous only. Check once on the S24.

## M11. The world's Media picture stops 56 px short of the card's right edge

Value 4, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt

**Seen:** MediaScreen.kt Waiting draws figures.wide at x 30, 588 wide, in a card that runs from 24 to 674. In Media@Highway+day.png the feathers end in a hard vertical line with a bare strip beside it, and Media@Konkan+day.png shows the strip too. In Jantar the drawing fades out, so it does not show there: it is not every world. The 1120 px card has the same left offset.

**Do:** One rule does not fit all the art. Pictures that run to their edge (Highway) should fill: rememberDrawing plus filling(img, WIDE_ALPHA) at (30,86), size (w-12) x 684, clipped to page(), which loses about 8 % of the height. Konkan's picture has its own torn paper border, which filling would cut at top and bottom: centre it at 588x684, x = 24 + (w-588)/2. Mark the difference with a flag in SkinArt.Figures. In the 1120 card always centre. Look at every world's Media picture afterwards.

## M12. Music search and app search let you type at any speed; only the map search locks

Value 4, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/AppsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitSpeed.kt

**Seen:** SplitMapParts.kt SearchField goes read-only above 2.8 m/s with "Pull over to type". The field in MediaScreen.kt SearchPane has no readOnly and only prints a hint to use Meg. The field in AppsScreen.kt has no check at all.

**Do:** Add one shared rememberTypingLocked(), true when SpeedPick.onMap(SpeedNow.read()) is over 10 km/h, ticked by rememberElapsed(). onMap leaves out the simulator, and an unknown speed does not lock. The proposed fix would rarely work as written: the GPS runs only when something holds it, so on the S24 with no adapter Media would never know the speed. Hold LocationFeed under its own holder name while either search field is on screen, and release it on leaving. When locked: readOnly, keyboard hidden, focus cleared, placeholder "Pull over to type", and the "Play in YouTube Music" button off. Recent searches and app tiles stay tappable. The map search can use the same function. Tests: 60 km/h locks; 0, unknown and simulator do not; a recent search still plays while locked.

## M13. Lite shows EQ and Radio buttons that can never open anything

Value 4, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/AppLauncher.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeContent.kt, app/src/main/AndroidManifest.xml

**Seen:** AppLauncher.kt has no case for eq or radio and returns false. Both chips are drawn on Media whenever a real player is active, and Lite's Home offers a Radio tile. The Lite Home picture reads "No radio app".

**Do:** Draw the chips and offer the Radio tile only when something can open them. In Lite leave Radio out, and open the phone's own equaliser panel for EQ if one answers, else no chip. That panel needs its action listed under queries in the manifest, or Android 11 hides it. A saved Home layout that holds the Radio tile falls back to the default tile. In the head-unit build keep both, since the unit may have its own radio.

## M14. 'Up next' lists the song that is playing now when the app shares no queue

Value 3, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt

**Seen:** Confirmed. SessionMapping.toState falls back to a queue holding only the current song, and the right panel starts on the queue tab and returns to it after a search. With Spotify's captured state the panel shows one row, the song already playing.

**Do:** Treat the queue as real only when it has more than one row. Otherwise leave its tab out and start on Library if ready, else Search if YouTube Music is installed; if neither, keep the card with one dim line, '<app> doesn't share what's next', as Meg already says. After a search or a library tap go to the queue only when there is one, and move there when one arrives and the driver has not chosen a tab. Test with the Spotify fixture: no '01' row, and Search shown when YouTube Music is installed.

## M15. With Demo data on, Media says "EQ · Punch" under the owner's real song, unmarked

Value 3, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt

**Seen:** CockpitData makes media real whenever a session source exists, but audio is MockAudioSettings("Punch") with demo on. CockpitApp passes that preset to MediaRoute, and the chip prints "EQ · Punch". The DemoMark appears only for the demo player, so nothing marks it. The mock changes no sound.

**Do:** In VolumeAndOptions show the preset only while st.value.demo is true; the state is already there, so CockpitApp needs no change. Otherwise label the chip plainly "Sound". Test: a real player with Demo data on shows neither "Punch" nor "EQ ·".

## M16. The Radio button can never open a real radio app, and Media shows it beside every real song

Value 3, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/AppLauncher.kt, app/src/main/java/dev/kuntal/cockpit/data/AppIndex.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeParts.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** AppLauncher returns false for "radio" on every device. SourceRow draws a Radio chip for every real player. In Lite and with Demo data off, a tap can only give "No radio app found on this unit"; with Demo data on it opens invented stations while the real song plays. Home's tile knows this and opens Settings instead (HomeParts.kt:34).

**Do:** First the small part: hide the Media chip when there is no radio app and Demo data is off. Then add a pure AppIndex.radio(apps): a label that is exactly Radio, FM Radio, FM or Radio FM, else a package segment equal to radio, fmradio or fm; never "contains". AppLauncher's "radio" starts it through InstalledApps, and Home's tile uses the same answer. The list must be read off the main thread. Tests: vendor app found, none found, "Radio Garden" not taken. It mostly pays off on the head unit; on the S24 the gain is a refusal that goes away.

## M17. The explanation under "Louder with speed" is cut off

Value 3, size S, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SoundScreen.kt

**Seen:** Sound@Dial+day.png reads "Off: the music stays where you se...". LouderRow draws a one-line Txt 260 wide, and both On notes are longer. The wide card on the real Sound page uses the same 260 although its switch is at x 1032.

**Do:** Give LouderRow width and maxLines: 254 and 2 lines in the demo card (from y 703, card ends at 776), 900 and 1 line in the wide card, where a second line would run into the engine card. Shorten to "Off: volume stays as you set it", "On: a little louder from 50 km/h" and "High: up to 4 steps louder from 50 km/h". Test that none overflows in either place.

## M18. Over an hour, Media reads "92:05" where Home reads "1:32:05", and the time does not follow the finger on the bar

Value 3, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMusic.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MediaTalk.kt

**Seen:** HomeScreen has its own clock() with hours. MediaFmt.clock and PlayingFacts.clock print minutes only, and Media and the split use MediaFmt. SeekBar.frac shows the dragged place, but the elapsed text reads positionSec, so it stays at the old time until the seek has gone out.

**Do:** Move Home's hour-aware clock into MediaFmt.clock and use it on Home, Media and the split; give PlayingFacts.clock the same rule. MediaReplies.span says "1 hour 31 minutes" from an hour up, without seconds. Add a sec lambda to SeekBar (the dragged place, else the position) and have both elapsed texts read it. Tests: 3599, 3600 and 11105, and the time during a drag.

## M19. Up next in a long queue: the current song is always number 04, and the list stops following it

Value 3, size S, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt, app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt

**Seen:** windowStart keeps 3 rows above the current song in a 50-row window, so away from the ends the index is always 3. Queue() prints i + 1. LaunchedEffect(current, n) sees 3 and 50 at every change and never runs again, so after a scroll the list does not come back. Row keys start with the index, so all of them change when the window slides. The numbering is a listed limit (docs/teams/media.md:313); the lost follow is not.

**Do:** Carry queueStart and the kept queue's size into MediaState. In Queue() use queueStart + i as the absolute row: number it plus one, key it by absolute row and title, and use LaunchedEffect(queueStart + current, n) with the isScrollInProgress guard. Only 500 rows are kept (MAX_KEPT), so show "of 500+" when the player sent more. Keep media.select(i) relative to the window. Test 300 songs going from 120 to 121.

## M20. No back 15 / forward 30 keys on long tracks

Value 3, size M, idea (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMusic.kt

**Seen:** Media's transport is previous, play and next, and the seek bar is 292 px wide, so on a 90-minute episode one px is about 18 s and 30 seconds cannot be hit. MediaSource.seekBy exists and only Meg's path uses it.

**Do:** Add long = canSeek and durationSec >= 20 * 60 to MediaState. While true, on Media show "Back 15" and "Forward 30" in place of Shuffle and Repeat (y 712), calling seekBy. On the split, put the same two as keys at about y 500 in place of the Up next block. Shorter songs keep today's layout. Test: a 90-minute player shows both and one tap sends one seek; a 4-minute song shows Shuffle.

## M21. When a player shares no queue, half of Media is an empty box, while the world's picture is gone

Value 3, size S, idea (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/test/java/dev/kuntal/cockpit/film/MediaShots.kt

**Seen:** figures.wide is drawn only in the Waiting card. SessionMapping.toState falls back to listOf(cur) without a usable queue, so Queue() shows one 76 px row repeating the song already on the left in a 696 px card. Live radio is the same case.

**Do:** In Queue, when n <= 1 and the skin has art, leave out the lone row and draw figures.wide with Drawing at (718,140), 406x472, at full strength since no words lie on it. Under it put one dim line: "This player does not share what comes next", or "Live" for a stream. Looks without art keep the row and get the line. Head the panel "Now playing" while n <= 1, tab included. Nothing animates. Add the one-song state in two worlds to MediaShots.

## M22. Recently used apps are marked with a tiny diamond but stay buried in the alphabet

Value 3, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/AppsScreen.kt

**Seen:** AppsScreen.kt shows one alphabetical grid of six columns. The up to six recent apps get only a 10 dp diamond on their tile, wherever that tile happens to be.

**Do:** Put the recent apps in one row above the grid, headed "Recent", then "All apps". The row is exactly six wide, the most that are kept. Drop the diamond. Leave the row out while there are none, and freeze its order while the screen is open, so tiles do not move under a finger.
