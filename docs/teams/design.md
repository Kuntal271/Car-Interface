# Team design: report

Area: the design system (`ui/theme/Theme.kt`, `ui/components/**`) and the app-wide design review (`docs/design/REVIEW.md`).
Branch `claude/team-design`. Team: two product designers (screens split in half, then a third pass over every theme), a PM /
architect auditing every component and its call sites, an architect reviewing each diff before commit, a QA breaker, and the
engineer (this session). Rounds: renders, review, fix, re-render, review again; three over the components, two over the themes.

## What broke (each with its test)

| Break | Test |
|---|---|
| Night look: Midnight's labels 3.5:1, its icons 2.1-2.5:1, Ford's labels 4.5:1 on a chip; unlit segments 1.1-1.4:1 in every look (invisible at night) | `PaletteContrastTest.textRolesMeetWcag`, `nightIconsKeepNonTextContrast`, `unlitSegmentsShowTheScaleAndNeverReadAsLit` |
| A dimmed selected pill lost its label (Graphite at night: dark label on teal 3.3:1) | `PaletteContrastTest.textRolesMeetWcag` (onAccent on accent, all 12 looks) |
| `PillBtn`, `TabPills`, `ToggleSwitch` had 56 px touch strips, `PillBtn(h = 48)` 48 px; an empty-label tab had a 52 px target | `ComponentBreakerTest.everyControlIsAClickableWithRoleAndA76pxTouchArea`, `overflowingHitAreaReallyTakesTouches` |
| No semantics anywhere: no Role, no selected / on-off state, icon-only buttons with no name | `ComponentBreakerTest.everyControlIsAClickableWithRoleAndA76pxTouchArea`, `chipsAndTabsWithZeroOneFortyMissingAndDuplicateOptions` |
| Slider knob hung half outside its card at 0 % and 100 % (Media, Sound volume); a slider narrower than its knob drew the knob outside its box | `segSliderKnobStaysInsideItsBoxAtBothEnds`, `segSliderNarrowerThanKnobKeepsKnobInsideBox` |
| A NaN reading or a broken tach scale (0, negative, NaN, red line over the top) reached the canvas as a NaN transform | `tachSurvivesNanInfinityNegativeAndBrokenScales`, `segBarAndSegSliderSurviveDegenerateCountsFracsAndWidths` |
| Disabled controls: only `PillBtn` had one, and it still showed a chip fill | `disabledPillBtnAndOptionChipNeverClickUnderTapStorm`, `stepperRapidTapsCountExactlyAndRespectLimits` |
| Press feedback read the pressed state in composition: every tap recomposed the whole screen that built the button, twice | reviewed by the architect (the press value is now read only in the layer's draw block) |
| The switch knob was the text colour on the accent track: 1.04:1 on Midnight, a navy hole on Daylight | `PaletteContrastTest.knobsAndTipsStandOutOnEveryLook`, `textRolesMeetWcag` |
| Daylight is light; dimming a white screen at night still glares | `PaletteContrastTest.aLightThemeIsDarkAtNight` |

Also hardened with tests that found nothing: absurd strings (5000 characters, Devanagari, emoji, RTL, newlines) in every text
component, 0 / 1 / 40 / duplicate / missing options, toggle flip storms in both motion modes, a seeded 2000-event tap and drag
storm over every component, drags far outside a slider, both night palettes and a night-of-night palette.

## What we fixed

- **Night contrast floors.** `Palette.night()` dims each role by its factor but never under a floor, measured against the lightest
  surface text sits on (a chip over a raised card): text 7:1, labels / links / warnings 4.5:1, icons and structure 3:1, a selected
  pill 3:1 against its card with its label at 4.5:1. Hairlines fade less at night.
- **New colour roles**, derived from each palette so no constructor changed: `p.unlit` (off segments, radar arcs, switch track;
  as faint as it can be at 1.45:1), `p.chip` (secondary pill fill), `p.knob` (slider knob and tach tip).
- **Touch.** Every shared control has a hit area of at least 76 x 76 (TabPills in height only, so a row of tabs does not shift).
  Sliders never take less than a 56 px strip, whatever a caller passes.
- **States.** One press look for all (squeeze 4 % and dim to 80 %, the whole pill; it used to be only `PillBtn`'s label), snapping
  under Reduced motion; disabled looks for `PillBtn`, `OptionChip`, `Stepper` ends, `ToggleSwitch`, `IconBtn`, `LinkBtn`. Semantics:
  buttons, tabs and radio buttons with selected state, switches with on/off, named icon buttons.
- **Components.** The Ford oval dims with the night look (brand colours kept). Slider segments run on the knob's track (the knob marks the end of the lit run); the switch knob slides and takes
  the accent's label colour; stacked steppers share a right edge; one icon line weight at every size; ISO fog lamp icon.
- **New pieces** (all additive): `StatusTag`, `LinkBtn`, `IconBtn`, `SettingToggle`, `SectionLabel`, `Stepper(..., canMinus,
  canPlus)`, `ToggleSwitch(x, y, on, label, enabled)`, `Icon(..., contentDescription)`, `SettingRow(..., helpWidth)`,
  `OptionChip(..., enabled)`, `Modifier.tap(enabled, role, label)`, `tapSelect`, `tapToggle`; icons `Backspace`, `Feet`, `Face`.
- **Tokens.** `Type` (a 10-step scale built from the sizes the screens use most, with `Txt(text, Type.X, color)`), `Space`,
  `Radius`, `IconSize`, `BarH`, `Touch`.
- **Themes (owner request).** Six complete looks in `Themes.all`: Ford, Midnight (both unchanged ids), Daylight, OLED black,
  Graphite, Aurora. Each passes every floor day and night (12 looks under test). See "Theme API" below.

All existing component calls compile unchanged (new overloads and defaulted parameters only; the architect checked every call
shape). No baseline or suppression was added.

## UI/UX changes, before and after

- Night: Midnight's dim labels and blue icons were near the edge of legible at night; they now hold 4.5:1 and 3:1. The bar scales,
  which disappeared at night, now show as a quiet track.
- Pressing a pill used to shrink only its label inside a fill that stayed put; now the whole control answers the finger.
- An "On" switch was a grey pill with a white knob on the left; now the knob slides and the track fills, with no animation under
  Reduced motion.
- A slider at 0 hung its knob over the card edge; now it sits inside, and the lit run ends under the knob.
- Daylight is a real light look (white cards, navy text, teal data, amber warnings), and at night it becomes the dark Ford look
  rather than a dimmed white screen.

## Theme API (for team settings and anyone drawing a theme picker)

```kotlin
Themes.all: List<CockpitTheme>          // picker order; the first is the default
Themes.byId(id: String?): CockpitTheme  // case-insensitive; unknown or null -> the default (a downgrade never loses colours)
class CockpitTheme(id, name, description, palette, light) {
    val swatches: List<Color>           // bg, card, accent, data, text: five dots for a picker card
    val nightPalette: Palette           // = palette.night()
}
```

Apply exactly as today: draw `theme.palette`, or `theme.palette.night()` when the night look is on (every theme's night works).
Team settings' `ThemeChoices.all` (on `claude/team-settings`) becomes
`Themes.all.map { ThemeChoice(ThemeId(it.id), it.name, it.palette) }`. Nothing else changes. The ids "Ford" and "Midnight" are what
earlier versions stored; never rename an id. Until that hookup merges, `paletteFor(ThemeId)` resolves through `Themes.byId`.

## Still weak

- No focus ring or D-pad / rotary handling in the shared components; no keyboard steps on `SegSlider`.
- Cards on Midnight, Aurora and OLED differ from the background by 1.05-1.07:1 and rely on their hairline.
- Light looks get no card shadow (the white sheen on cards does nothing on Daylight); Daylight cards are separated by colour and
  hairline only.
- The type and spacing tokens exist, but screens still use raw numbers; the near-duplicate sizes (19/20, 21/22) are for the screen
  teams to collapse.
- `ComponentBreakerTest` gives each case a fresh composition: in this Robolectric setup a later recomposition is unreliable from
  the second test of a class on (Compose keeps the first test's frame clock), and the build has no compose ui-test artifact.
- The full monkey suite failed once while two Gradle builds overlapped on this 4-core container ("dock no longer changes the
  screen"); each test passed alone and the full gate passed on every later run.

## Touched outside my area

Nothing that remains: the theme hookup in `ui/screens/ThemeChoices.kt`, the unknown-theme example in `SettingsModelTest`, the boot
"Welcome" colour and the quick panel's Night toggle were done by the lead on the integration branch (1113e4c), merged here.
New test files: `ui/theme/PaletteContrastTest.kt`, `ui/components/ComponentBreakerTest.kt`. Docs: `docs/design/REVIEW.md`, this report.

## Requests to other teams

The full list, per screen with P0/P1/P2, file, line and exact change, is `docs/design/REVIEW.md`. The ones that matter most:

1. **Settings**: the picker offers all six looks (hookup done by the lead). With six cards the theme row scrolls and the third card is cut at the card edge with no hint (render checked): give the row an end fade, or lay the six looks out as a 3 x 2 grid on their own row.
2. **Screens** `EngineSoundUi.kt` L42: drop `hit = 28` (the slider now enforces 56; there is room for 76 by moving the chips up 6).
   With style Off, pass `onFrac = null` and draw "Level" in `p.dim`.
3. **Screens** `RadioScreen.kt`: done in the company round (see below).
4. **Screens** `StandbyScreen.kt` L200: show the boot model name only when `p.fordMark` ("Welcome" colour: done by the lead).
5. **App** `CockpitApp.kt` (Night toggle scrim: done by the lead). L432 / L470: a direct start on Phone or Maps shows the developer fallback "Not built yet"; route through `go()`.
6. **Everyone**: status markers (Stereo, RDS, Connected, Peak, Gear, FLAC, Mode xx, the trip score) use the round outlined pill of
   a button: use `StatusTag`. On/off settings as "On | Off" chips (a selected "Off" reads as on): use `SettingToggle`.
7. **Screens / shell**: hand-built small targets: `Shell.kt` L157 Meg mic 58x38 (add `.minHit()`, `p.chip`), Home "Edit Home ›"
   120x32 (`LinkBtn`), Split zoom 56, Notes delete 64, Meg "Try again" h48, Apps split pill h44, Trips h40, ServicePanel h48
   (`PillBtn` / `IconBtn` / `LinkBtn` carry the 76 px hit area). Icon-only buttons need names: `IconBtn(..., label)` or
   `tap(true, label = "...")`.
8. **Screens**: `p.sky.copy(alpha = .12f)` copies (PhoneScreens 69/73/154, QuickPanel 88, RadioScreen 97/101/108, SettingsScreen
   181/191/222, Shell 157) -> `p.chip`; private unlit colours (SoundScreen 156, DriveVariantsScreen 165) -> `p.unlit`.
9. **Screens**: text under the 18 px floor: SplitScreen 123 (13), AppsScreen 148 (16), SettingsScreen 186 and MegSettings 151 (17).
10. **Trips** L117: Trip A "Reset" wipes on one tap; arm it like Delete. **Parking**: clip the camera guides to the card, 0.5 m bar in
    amber, hide the "R" circle unless reversing, draw guides in a fixed (Ford) colour set over video.
11. **Voice** `MegLayer.kt` L135/157/161: gate the infinite sweep / breathe / spin on Reduced motion. **Shell** `OverlayHost.kt` L287:
    hold the warning blink steady under Reduced motion.
12. **Build owner**: `testImplementation("androidx.compose.ui:ui-test-junit4")` would let semantics tests use the standard rule.

## Company round 1 (22 December): every screen, full app and Lite, head unit and S24

Renders: every screen and every Settings page of the full app and of Cockpit Lite (`carData` off), day and night, at 1280x800 and
at the Galaxy S24's landscape window: 176 renders (a temporary Robolectric test, not committed). Two designers reviewed them (full
app; Lite) against the code; every fix below was checked on a fresh render.

Before and after, as the driver sees it:

- **Radio at 100 MHz and up.** Before: "104.0" at 210 sp ran 85 px under the station name. After: five glyphs are drawn at 168 sp and
  end clear of the name; under 100 MHz nothing changes.
- **Statuses that looked like buttons.** Before: Stereo, RDS, Read-only, Simulated / Connected, Active and Missed were the same
  outlined round pill as the tabs and buttons beside them. After: `StatusTag`s (a dot, radius 8, no border) on Radio, Diagnostics,
  Projection and Phone.
- **Empty states.** Before: the body text of every empty card (Media, Trips, Apps, Car waiting) was left-aligned under a centred
  icon and title. After: centred (`Para(align = ...)`, used by `WaitingCard`). Trips with no trips showed two "nothing" cards, the
  right one 76 px short and saying "Nothing to show"; now it spans the column and says what will be there: "Your first drive".
- **Dashes as values.** Before: Drive with no reading showed a 236 sp white "–" (it read as a redaction), 0-100 best a cyan "– s",
  Home's Last trip "– km" in white, Lite's Drive score a lone dash. After: a small dim dash on Drive, no unit and no accent where there
  is no value, and "None yet" in Lite's small cards.
- **Phone dial pad.** Before: the backspace was an X (read as "clear all") on a 62x56 target. After: the backspace glyph, a 76 px hit
  area and a spoken name ("Delete digit").
- **Alignment.** Parking's guide lines no longer poke out of the camera card's rounded corners (clipped); Standby's "Demo data" moved
  out of the clock's gap to the top corner; Sound's preset row ends on the EQ card edge (it ran 8 px past); Split's map / music gutter
  is 24 px like every other screen (was 16); Settings > Home slot rows end on the 708 px content edge (they ended at 1095 / 1111 /
  863); Trips' Week pill and Reset sit on the card's inner edges; Projection's "AA" and "Cockpit" labels are centred in their boxes and
  "Demo data" no longer touches "Connected".
- **Lite copy.** Lite no longer mentions a radio (Home media card), steering-wheel keys (Meg > Wake), needles (Display > Motion) or
  "None: speed from the GPS" (About: "Not read. Speed comes from the GPS"). Media's empty text is plain words ("Start a song in your
  music app and it shows up here"), the Maps location card's title no longer repeats its button ("Show where you are").
- **Touch and night.** Trips' "Fuel log" link has a 76 px target (was 56); Sound's EQ off segments use `p.unlit` (they vanished at
  night); every copied chip fill is `p.chip`. The Meg wake status gets a second line instead of "…app setti…" when there is room.

### Still weak, ranked (what the owner would notice next)

1. **On/off settings are still "On | Off" chips** (Wake phrases, Meg chat and alerts, Display splash and video window, Screen
   control, About overlay): a selected "Off" is a solid blue pill, so a page of things that are off looks all on. `SettingToggle`
   is ready; moving nine rows is a settings-team change with their tests, so it is a request, not done here.
2. **S24 letterbox** (shell / DesignCanvas owner): the background glow stops in a hard vertical seam at the canvas edge against flat
   side bars; paint the bars with the canvas edge colours.
3. **Developer text on the car screen** (voice, for the lead): "ELEVENLABS_API_KEY in .env" in Meg's voice line, and "phone's app
   settings" in the wake check.
4. **Lite Home header** repeats "No GPS yet · Trip A 0.0 km", which the Speed and Trip A cards already show; a quiet greeting by time
   of day would be calmer and a small moment of delight.
5. **Phone and Maps started directly** (`--es screen phone|maps`) show "isn't part of this version" (`CockpitApp.kt`, the lead's file).
6. **Text on the S24**: 18 px design text is about 9 sp on the phone window and the map attribution about 6 sp; if the phone is a real
   target, a phone-only text scale for anything under 20 px.
7. **Lite default shortcuts** duplicate the dock (Trips, Media, Phone, Settings); only Service is new (`data/HomeLayout.kt`).
8. **Service in Lite** says "Service" twice and shows lone dashes; **Boost** on Drive is still a 120 sp white dash with no reading;
   Diagnostics' Mode lines are still outlined pills.

## Company round 2 (22 December)

- **Settings switches say their state.** Before: nine on / off settings (Display splash and video window, Meg chat, alerts, usual
  trips, every wake phrase, Screen control, About overlay) were "On | Off" chip pairs; a selected "Off" is a solid accent pill, so a
  page of settings that were off looked all on. After: `SettingToggle`, the state in a word ("On" in text colour, "Off" dim) beside a
  switch, one 76 px touch area for both, announced as a switch with its title. "Demo data | Off" and "Allowed | Parked only" stay
  chips: both of their options are real choices.
- **No developer words on the car screen.** Meg's voice line said "ELEVENLABS_API_KEY in .env", a refused key said "Put a new one in
  .env and rebuild", the microphone hint pointed to "the phone's app settings", chat help named OpenRouter and its key, the window
  setting said "freeform windows are off". Now: "Meg's own voice isn't in this version", "ElevenLabs refused this version's key",
  "Android Settings, Apps, Cockpit, Permissions", "needs internet" / "Commands only in this version", "this unit doesn't open app
  windows". (Meg's own spoken replies about the OpenRouter key, in voice/core MegBrain, are Meg's team's.)
- **Quiet empty values.** Drive's boost with no reading was a 120 sp white bar; now a small dim dash with no unit. Lite's Service card
  said "Service" under the page title "Service" and showed six lone dashes; now it is "Last done and next due", the line under each
  item says why there is no figure, and Done has a 76 px target. Diagnostics' command-guard lines are status tags, not button pills.
- **Trips: the week and the month (PM item 11).** The period tabs (All, Week, new Month = the last 30 days) moved to the head of the
  list they filter, since three did not fit beside the title. Week and Month show what the period adds up to above the list: distance,
  drives, time at the wheel, the average drive score, the fuel bought (only fills with a price), and "demo" when demo trips are in it.
  An empty period says so ("None this week", "Tap All for your earlier drives"). `TripTotals` is pure and tested (totals equal the
  sum of the listed trips, unpriced fills ignored, damaged distances count as nothing, empty periods are zero). Trip and fuel-log
  times now follow the chosen clock, with AM / PM in a trip's title and range ("Today · 7:05 PM", "7:05 – 7:35 PM"); chart ticks stay
  short. Not done: Home's Last trip tile still uses 24-hour time (`HomeTiles.lastTrip` is called from CockpitApp, the lead's file:
  pass `settings.clock` to `TripFmt.title`).
- **Larger small text on the S24: tried and reverted.** Drawing text of 20 px and under 15 % larger on the phone window only (one
  place, in `Txt` / `Para`) was a clear readability win but caused 11 new problems in renders of every screen: "Strong" running into
  "48 dBµV" on Radio, new "…" in Home's Climate tile, Diagnostics' Protocol value and Settings > Home's shortcut chips, a hint running
  past its card in Settings > Home, help lines crossing row dividers in Display (Motion) and Screen control, the Maps location card's
  text on its button, and Sound's EQ axis labels clipped. It cannot be done in one place without clipping; it needs those 11 spots
  widened first (each is a fixed-width one-line text), then the boost is one line.

### Still weak, ranked

1. The S24 text size (above): readable on the head unit, small on the phone until the 11 fixed-width spots are widened.
2. Home's Last trip tile on the 24-hour clock in 12-hour mode (CockpitApp, one argument).
3. Meg's spoken lines still name the OpenRouter key and "rebuild" (voice/core MegBrain, Meg's team).
4. Drive's "Peak" boost pill is still an outlined pill (it holds a live value, so it is not a plain StatusTag yet).
- **Drive finding 10: one tank, one entry.** Two quick taps on "Save fill-up" logged the fill-up twice. Now the button rests (disabled
  look) after a save until litres or amount change, and a second tap that lands before the screen redraws is ignored too. Checked
  with team qa-drive's `DriveWeekTest.aDoubleTapOnSaveLogsOneFillUp` (run here from their branch; it stays on their branch) and
  their `tripTimesFollowTheTwelveHourClock`, both green.

## Company round 3 (23 December, 00:10): a look at tonight's new screens

Rendered every screen again (full app and Lite, head unit and S24, day and night, 192 renders) on the lead's 11cbb6b and looked at
what other teams built tonight: Media and the Maps & music card, Wake phrases' Hearing row, Ready to drive and Home's setup line,
Driving, Home's Lite greeting and shortcuts. They read well: Ready to drive is a clear checklist (amber marks, one button each),
Home's "7 things to set up ›" sits quietly in the shortcuts row, the Lite greeting ("Drive safe tonight") is the small kind touch it
should be. Fixed here:

- **Hearing row** said "Best needs an ElevenLabs key in the build" (developer words): now "Best (online) isn't in this version: the
  phone hears her".
- **S24 spots that were one line each**, widened so a larger text size later fits: Radio's "Strong" moved 20 px left of the
  right-aligned "48 dBµV"; Diagnostics' adapter values have 26 px more room (same right edge); Sound's EQ axis labels sit in 22 px
  boxes (the 18 px boxes cut the glyphs); Settings > Meg's service descriptions start 12 px further from their names. The text boost
  stays off.

Not seen in renders (need a tap or real data, so not judged): the Service date picker, Trips' totals with real trips (seen earlier
with demo trips), the speed on the map while moving and "GPS signal lost", the Go home / Go to work / Call shortcuts, the where-parked
card. Still on the S24 list and not one-line: Settings > Home's hint (home's file), Display's Motion and Screen control help lines
(two-line help that crosses the divider), the Maps location card's text over its button, Home's Climate "Needs the Canbox".
Lite Home in the renders shows "Not installed" on four shortcut slots, because the test device has no apps; on a phone the slots show
the apps; an empty slot reading "Not installed" is home's to word.
- **Late additions (00:35).** Core's score card line under the tip sat on the card's bottom edge at 16 px; the four rows of the card
  moved up a few px each and the line is 18 px, inside the card (the Lite wording measures 569 of its 578 px). Maps' saved Home / Work
  pills show the place name at 18 px (was 14).
- **S24 two-line spots settled by shorter words (00:50).** Settings > Home hint "Tap a slot to change what Home shows there."; Display
  Motion "Reduced: needles jump instead of sweeping"; Screen control "Off: switch Cockpit on there for Meg"; Maps location card "The
  map follows the car and finds the way."; Home Climate "No Canbox yet". Each now measures one line with room even at 15 % larger
  text (Barlow at the boosted size, against its box), so none can cross its divider or button, day or night, in either window.

## Look review (23 December, 04:20): stops, the music card, Settings > Maps and Driving, Meg's notes

Rendered the map with three long stops ("Bharat Petroleum, 100 Feet Road, Indiranagar", "Third Wave Coffee, 12th Main, HAL 2nd
Stage", "Cubbon Park, Kasturba Road"), guidance, the speed badge, zoom buttons and the trip bar, on the head unit and the S24 window,
day and night; and Settings > Maps, Driving and Meg's notes in both apps.

- **Stop chips** cut every long name to "Bharat Petroleum, 10…". They now show the place itself, up to the first comma ("Bharat
  Petroleum", "Third Wave Coffee", "Cubbon Park"); the full name stays the spoken label of the cross (`stopName`, tested).
- **The music card beside the map** put the title beside the cover and the artist alone under it, on the left edge. Title and artist
  are now one block beside the cover, on its bottom edge (title up to two lines).
- Looked right as built: the speed badge, zoom buttons and trip bar clear of the stops; the End pill nested 4 px inside the trip
  bar on every side; Settings > Driving's four rows; Settings > Maps; Meg's notes. Not seen: the Google traffic button and "from
  your drives" (the render host has no traffic handler and no drive history), "Keep this area" and its progress (needs the map
  engine), the question card, reminders above the notes (none stored in the render).
- **Traffic button and reminders (04:50).** The map's traffic button drew a globe, which does not say traffic: a new `Ic.Traffic`
  (a traffic light: housing, three lamps, side visors, in the Ic line style) is used there; its spoken label is unchanged. Meg's
  notes with three reminders (missed, later today, tomorrow): a missed one is now in amber, the second line is 18 px (was 17, under
  the floor), and the cross that deletes one is in the text colour with a 76 px target and a spoken name ("Delete reminder").
  Android's font scale (1.15) does not change these screens at all: the design canvas pins its own font scale to 1 on purpose, so
  text is sized by the grid, never by the system setting.

## Night round (look.md)

Done, one commit each, with a test that fails without it: L1 (start-up picture opens instead of ghosting), L7 (Boost wears a
turbo wheel), L8 (past the redline the arc and shift bar turn hot), L9 + L27 (Meg's creature rocks, swells and keeps her pose),
L17 + L20 (the splash waits for its pictures, greets the day in the world's lettering, says EcoSport only in the Ford look),
L16 (the splash reads Home's first pictures ahead: `SkinArtCache.warm`), L5 (`Tabular`: one cell per digit in the seven world
fonts without tabular figures, no kerning in live figures; the speed holds its size from 95 to 100 and shrinks only if "188"
would reach the dial), L24 (the numeral under the needle is drawn again on top, ringed), L19 (one needle sweep per process
when Drive opens, car still or simulated; touch or Reduced motion ends it).

Seen and not ours: on Drive "Boost ›" (DriveVariantsScreen, C29) is drawn on the same baseline as "Peak +0.30 bar" in every world.
Left: L2 (ui/theme), L4 (Lite Drive, size L), L10 (needs a Skin value), L12 (crosses CockpitApp), L14 (crosses HomeScreen), L25.
