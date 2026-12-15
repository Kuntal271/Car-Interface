# Design review: every screen, day and night

The design team's review of the whole app, December 2026. Every screen and every Settings page was rendered by Robolectric
(the real MainActivity, demo data, Ford theme) at 1280x800 in the day look and the night look (`nightLook=Always`): 23 screens,
46 renders. Two designers reviewed them against the code; a PM / architect audited every shared component and its call sites.
The test that makes the renders is described at the end.

Paths are relative to `app/src/main/java/dev/kuntal/cockpit/ui/`. Coordinates are design px on the 1280x800 canvas. Line numbers
are from commit e8338da (the start of this review); they drift as teams commit, the composable named next to each is the anchor.

Severity: **P0** broken, illegible or unsafe while driving. **P1** clearly wrong or inconsistent. **P2** polish.

## What the design system fixed (no screen change needed)

These were measured on the first renders and are fixed in `ui/theme` and `ui/components` on the design branch. Every screen that
uses the shared pieces gets them for free.

- **Night contrast.** `Palette.night()` dims each role but never below a floor, measured against the lightest surface text sits on
  (a chip over a raised card): text 7:1, labels / links / warnings 4.5:1, icons 3:1. Midnight's labels were 3.5:1 and its icons
  2.1-2.5:1 at night. Night hairlines fade less (they were 1.2:1). `PaletteContrastTest` holds all four looks to this.
- **Unlit segments.** Bars, sliders, the toggle track and the parking radar arcs use the new `p.unlit`: as faint as it can be while
  the scale stays visible (1.45:1 against the card, day and night). They were 1.1-1.4:1, invisible at night.
- **Touch targets.** `PillBtn`, `TabPills`, `ToggleSwitch` and `SegSlider` (default) now have the 76 px hit area that `Chips`,
  `OptionChip` and `Stepper` had. Callers that pass `h = 40/44/48` keep their look and get 76 px of touch.
- **Press, disabled and state.** One press look for every shared control (squeeze 4 % and dim to 80 %, the whole pill including its
  fill; it was only the label in `PillBtn`), with no recomposition per press, and snapping under Reduced motion. Disabled `PillBtn`,
  `OptionChip`, `Stepper` buttons, `ToggleSwitch`, `IconBtn`, `LinkBtn`: no fill, soft hairline, faded text. Every shared control now
  says what it is to TalkBack and UI tests: buttons, tabs / radio buttons with selected state, switches with on/off, named icon buttons.
- **Slider knob.** It stays inside the slider at 0 % and 100 % (it hung half over the card edge on Media and Sound volume) and dims at
  night. The tach tip and its glow dim at night too (they were the brightest pixels on the night Drive screen). NaN readings and
  absurd tach scales no longer reach the canvas.
- **Stepper.** Values of stacked steppers share one right edge (the unit has a fixed slot).
- **Icons.** One line weight at every size (1.6-2.4 px; it was 1.5 px on chips and 2.6 px on tiles). `Ic.Fog` is now the ISO fog lamp
  (it looked like the headlight). New: `Ic.Backspace`, `Ic.Feet`, `Ic.Face` (`Ic.Trash` already existed).
- **New pieces for the requests below:** `StatusTag` (a status, not a button: 28 high, radius 8, a dot, no border), `LinkBtn` (cyan
  text action with a chevron and a 76 px hit area), `IconBtn` (round icon-only button with a required spoken label),
  `SettingToggle` (a SettingRow with a switch, for every on/off setting), `SectionLabel`, `Stepper(..., canMinus, canPlus)`,
  `ToggleSwitch(x, y, on, label, enabled)`, `Icon(..., contentDescription)`, `SettingRow(..., helpWidth)`, `OptionChip(..., enabled)`.
- **Tokens.** `Type` (Caption 18 ... DisplayL 72, with `Txt(text, Type.X, color)`), `Space`, `Radius`, `IconSize`, `BarH`, `Touch`,
  and the colours `p.unlit` and `p.chip` in `ui/theme/Theme.kt`. Screens should use them instead of new numbers.

## The ten that matter most

1. **P0 Sound** `EngineSoundUi.kt` L42: the engine-sound level slider passes `hit = 28`. Drop the argument (the default is now 76).
   With style Off it still shows "Level 60" lit: pass `onFrac = null` and draw the level in `p.dim` while Off.
2. **P0 Radio** `RadioScreen.kt` L83-87: a frequency of 100 MHz or more ("104.0") at 210 sp is 443 px wide and overprints the
   station name at x 414. Move the right column to x 500 and use 190 sp.
3. **P1 every screen**: status markers (Stereo, RDS, Connected, Active, Missed, Peak, Gear, FLAC, Mode xx, the score) use the same
   round outlined pill as buttons. Use `StatusTag`; keep round pills for things that respond to touch.
4. **P1 Settings, Connections, Meg, About**: on/off settings are "On | Off" chips, where a selected "Off" is a solid accent pill
   that reads as on. Use `SettingToggle` everywhere.
5. **P1 Home / Drive / Media**: placeholders drawn as values: a lone "–" with "MHz" on the Radio tile, "Gear –", "0–100 best" as a
   cyan dash, "Navigation / Maps / Opens your maps". Draw an empty value as "–" in `p.dim` with no unit, or a hint ("Tap to tune").
6. **P1 Shell** `Shell.kt` L157: the Meg mic in the status bar is 58x38 with no hit area; add `.minHit()` and use `p.chip`.
   Small hand-built targets elsewhere: Home "Edit Home ›" 120x32, Split zoom 56, Notes delete 64, Meg "Try again" h48, Apps split
   pill h44, Trips h40, ServicePanel h48. Use `LinkBtn` / `IconBtn` / `PillBtn`, which carry the 76 px hit area.
7. **P1 Trips** `TripsScreen.kt` L117: Trip A "Reset" wipes the counter on one tap. Arm it like Delete ("Tap again to reset").
8. **P1 Phone / Maps** `CockpitApp.kt` L432/L470: a direct start on Phone or Maps renders the developer fallback "Not built yet".
   Route those through `go()` so PhoneDemo / the dialer and Split are what a driver sees.
9. **P1 Apps** `AppsScreen.kt` L118: "Loading apps…" forever when no apps come back. Separate loading (skeleton tiles) from empty
   (`WaitingCard`, "No apps found").
10. **P1 Parking** `ParkingScreen.kt` L193-210: the camera guides are not clipped to the card and run past its edges; all three
   distance bars are cyan (make 0.5 m amber); a dim "R" circle is always shown and looks like a reverse button.

Pill heights: there are six (36, 40, 44, 46, 48, 56). Use two: 48 for selectors (tabs, chips) and 56 for actions, both with the 76
px hit area the shared components now give. "Demo data" marks are placed by hand per screen and collide with neighbours (2 px
from "Connected" on Projection, inside Standby's clock gap): put the mark at the right end of the screen's title row, or once in
the status bar.

## Screens: Home, Drive, Car, Media, Phone, Maps, Apps, Trips, Parking, Diagnostics, Sound, shell

### Home

**Verdict:** a strong, dense dashboard with a clear two-column grid. Column gutter is 25 px, card gap 12–13 px, and every edge sits on x 24 / 703 / 728 / 1143. What lets it down is placeholder content: a lone "–" for radio MHz, a triple "Navigation / Maps / Opens your maps", and "Gear –". Two small tap targets and data badges styled like buttons add to it.

- **P1** `HomeContent.kt` L45 (`EMPTY.radio`) and `HomeScreen.kt` `ShortcutTile`: the Radio tile shows a 54 sp "–" plus "MHz". When `t.value == Fmt.DASH`, `ShortcutTile` should skip the `ValueUnit`. Show "Tap to tune" in `p.dim` at 26/26 Condensed SemiBold on the value baseline (548). Keep title "Radio" and subtitle "Opens the radio". Apply the same rule to the Climate placeholder (`"–"` / "No Canbox data", L46) and to `HomeContent.tile()`'s generic `Shortcut(Fmt.DASH, …)`.
- **P1** `HomeContent.kt` L44 (`EMPTY.maps`): the header label "Maps", value "Navigation", title "Maps" and subtitle "Opens your maps" say the same thing three times. Change to `Shortcut("No route", null, "Navigation", "Tap to plan a route")`, or drop the value and render title and subtitle only.
- **P1** `HomeScreen.kt` L151–154, Gear pill: "Gear –" at a standstill reads as a broken value. When `s.value.gear == null`, either hide the pill, or render the dash in `p.dim` and the label "Gear" in `p.dim` too. The same pill is on Drive.
- **P1** `HomeScreen.kt` L122, "Edit Home ›": the tap box is 120 x 32 with no `minHit()`. Add `.minHit()` after `.size(…)`. Better, use the shared link component proposed in LinkBtn.
- **P2** `HomeScreen.kt` L256, the source pill ("Demo audio"): a `p.blue` .30 filled 187 x 40 pill sits beside the "Queue ›" link and reads as the primary button. Make it a status badge: hairline, `p.dim` 18 SemiBold, with a 16 px source icon. Use the same style as the "FLAC · 44.1 kHz" badge on Media (see StatusTag).
- **P2** `HomeScreen.kt` L133: the Speed card is tappable (it opens Drive) but has no affordance, while the Engine and Fuel cards are not tappable. Add `Icon(Ic.ChevR, 22, p.dim)` at (1098, 104), as on the Diagnostics Service and Faults tiles. Otherwise make all vitals cards go to Drive.
- **P2** Segment bars use five heights on one screen: speed 10, rpm and boost 8, fuel 24, vitals 10, progress 10. Use the BarH presets sizes: speed, rpm, boost and progress M = 8, fuel L = 24, vitals S = 8. The vitals bar (6 segments, 64 px) floats beside the value with no visual tie. Move it under the value (y 768) at full card width (154 px), or drop it.
- **P2** `MediaProgress` L282 uses 64 progress segments; Media uses 40 (`MediaScreen.kt` L170). Pick one count (40) for the same role.
- **P2** `ShortcutTile` L343: the subtitle letter-spacing is .04em, unlike the .012em used everywhere else. Use the default.

### Drive

**Verdict:** the best screen. The hierarchy (tach and speed, then boost, then four vitals, then the trip strip) is right, and night dimming looks good. Issues are placeholder styling, a cramped trip strip, and weight inconsistencies.

- **P1** `DriveScreen.kt` L138, "0–100 best": an empty value is drawn as a cyan dash with an "s" unit (`accent = true`). Use `p.cyan` only when `zeroTo100Best != null`. Otherwise render "–" in `p.dim` with no unit, or the text "Not yet" in `p.dim` 23 Condensed (empty value: "–" in p.dim, no unit).
- **P1** `DriveScreen.kt` L101–110: the Gear pill "Gear –" has the same problem as on Home. Hide it or dim it when `gear == null`.
- **P1** `DriveScreen.kt` L75–80 and L208–211, the trip strip: the card starts at y 698 but the labels are at y 704. That leaves 6 px of top padding against about 10 px at the bottom, and the label caps nearly touch the hairline. Move the labels to y 707 and the value baseline from 765 to 767, or make the strip 84 px tall by moving the four vitals tiles up 6 px (tile height 150 → 147).
- **P2** `DriveScreen.kt` L199: vital values are `FontWeight.Bold` 64, while the boost value is SemiBold 120 and Home vitals are SemiBold 56. Use one value weight (SemiBold) per one value weight: Condensed SemiBold.
- **P2** `DriveScreen.kt` L86: the shift-light bar is 977 px and runs over the boost card, so 48 unlit segments draw a long faint stripe across the whole screen at idle. Limit it to the tach column (x 24–624). Put "Shift 5,200 rpm" right-aligned at 624, or centre it above the tach.
- **P2** `Tach.kt` L121: the tip (`Color.White`) and its glow are not dimmed at night. At night it is the brightest thing on screen. Use `p.text` for the tip and `p.cyan` for the glow.
- **P2** `DriveScreen.kt` L167: a private `IconLabel` duplicates `IconLabelAt` (Extras). Delete it and use the shared one (use IconLabelAt).

### Car

**Verdict:** a clear three-column layout and a nice top view, but each column has a problem. The left list has inverted hierarchy. The centre has a hidden tap target and illegible rear arcs. The right column is a 560 px climate card holding three items with about 100 px voids between them.

- **P1** `CarScreen.kt` L101–112: the two top cards' values sit on different baselines (Odometer 180, Outside 185), which is visible across the screen. Set the Outside `ValueUnit` baseline to 180. Also give Odometer an icon label (`IconLabelAt(48, 100, Ic.Route, "Odometer")`) to match "Outside" and "Climate".
- **P1** `CarScreen.kt` `StatusList` L157–159: the label is 21 SemiBold `p.text` and the value is 18 Bold `p.text`, so the value is smaller than its label. Make the label 20 Medium `p.dim` and the value 21/25 SemiBold `p.text`, keeping the value right-aligned at x 318.
- **P1** `CarScreen.kt` `Climate` L174–197: the card has dead space. Redistribute the content: temperature baseline 425 → 340; "Fan" label 527 → 420; fan bar 555 → 448; "Airflow" label 671 → 540; icons 712 → 580. Then use the space freed at the bottom for icon labels.
- **P1** `CarScreen.kt` L191–196, airflow: the four 28 px icons have no labels, and `Ic.Chevd` (a chevron) stands for feet. Add 16/20 `p.dim` labels under each icon ("Face", "Feet", "Screen", "Recirc"), and add an `Ic.Feet` glyph (icons, done). The icons are display-only; keep them free of any pill or button chrome.
- **P1** `Icons.kt` L69/L76: `Ic.Fog` is the headlight glyph with its rays tilted about 1 px, so the two rows look identical at 26 px. Draw the fog lamp per ISO 2575: beams crossed by a wavy vertical line (icons, done).
- **P1** `CarScreen.kt` L129: tapping the car opens Parking, but nothing says so. Add a cyan "Parking view ›" link in the header row at x 700, y 86, with `minHit`. Move the "n open" door chip to sit after it, or swap the link out while doors are open.
- **P2** `CarArt.kt` L93: unlit radar arcs are `p.blue.copy(alpha = .22f)`, which measures 1.20:1 at night (rear arcs invisible). Use `p.unlit` (p.unlit, done).
- **P2** `CarScreen.kt` L234/237: tyre units ("bar") are `p.text`; units are `p.dim` everywhere else. Change them to `p.dim`.
- **P2** `CarScreen.kt` L96: "Vehicle · top view" at 28 Condensed is a page title off the 34 scale used by Trips, Diagnostics and Sound, and "· top view" adds nothing. Change it to "Vehicle" through the shared PageHeader (a shared page header: 34 Condensed SemiBold at baseline 113, Demo mark 16 px after it, optional back chevron).

### Media

**Verdict:** a good player with a correct transport (80 px buttons) and a clean queue. The volume knob bleeds out of its card, the YouTube chip is jammed against the card edge, and the album art does not align with the text block.

- **P1** `MediaScreen.kt` L197 with `SegSlider`: at volume 0 the knob halo (r 24) is centred on x 48, so it reaches x 24, the card's own edge. It touches the card border (see the zoom). Fix this in `SegSlider` (SegSlider, done).
- **P1** `MediaScreen.kt` L131 and L141–142: the art sits at y 195 while the text block starts at 162 (FLAC badge), and the "Get YouTube Music" chip is 36 px tall at y 497. That leaves 7 px between the chip and the card bottom against 22 px side padding. Move the art to `(46, 162)` at size 290 so it ends at 452, and put the chip at `y = 470, h = 44` so it ends at 514 with 26 px padding. The art top then lines up with the badge.
- **P2** `MediaScreen.kt` L137, `DemoMark(545, 88)`: it sits in the tab row at a similar pill height, so it reads as a fifth tab. Move it into the queue card header (x 900, y 96), or below the tabs.
- **P2** `MediaScreen.kt` L202: "EQ · Punch" is a navigation action styled like the Shuffle and Repeat toggles. Add a trailing `Ic.ChevR` 18 so it reads as "go to Sound".
- **P2** `MediaScreen.kt` L158–164: the 64 sp title wraps "Midnight / City" onto two lines, while Home fits the same title on one line at 56. Step the size down 64 → 56 → 48 until it fits on one line, using `rememberFit` (as `ShortcutTile` does). Wrap only when 48 still does not fit.
- **P2** `MediaScreen.kt` L218: "Up next" at 26 Condensed SemiBold `p.text` is a third style of section title (cards elsewhere use 19 `p.dim`). Choose one (a shared page header: 34 Condensed SemiBold at baseline 113, Demo mark 16 px after it, optional back chevron).
- **P2** The queue has no scroll affordance beyond "1–8 of 12". Add a 24 px bottom fade (s1 → transparent) over the LazyColumn at y 719–743.

### Phone and Maps

**Verdict:** both shots show the developer fallback `NotYet`: 96 sp "Phone" or "Maps" over "Not built yet". This only appears because the harness sets `screen` directly. In the app, `go()` (`CockpitApp.kt` L246–247) routes Phone to PhoneDemo or the vendor app, and Maps to Split. The fallback is still reachable through `startOn`, so it can ship to a driver.

- **P1** `CockpitApp.kt` L432 and L470 (`NotYet`): a driver must never see "Not built yet". Replace the `else -> NotYet(screen)` branch with a redirect, `LaunchedEffect(screen) { go(screen) }`. Also normalise `startOn` and `returnTo` through `go()` (L166/169), so `Dest.Phone` and `Dest.Maps` can never be the rendered screen. If a fallback must remain, use `WaitingCard` with a real message, not dev copy.
- **Note:** the real Phone and Maps surfaces are PhoneDemo and Split. They are not in this set, so re-shoot those for this review slot.

### Apps

**Verdict:** the header row is fine (56 px search, Side by side). The shot is stuck on "Loading apps…" because Robolectric has no launchable apps. That exposes a real gap: an empty result is indistinguishable from loading, and loading has no visual.

- **P1** `AppsScreen.kt` L118–119: `apps.isEmpty()` is taken to mean "loading", so a query that finishes with nothing loads forever. Have `produceState` return `null` while loading (`CockpitApp.kt` L399) and an empty list when done. While loading, show 12 skeleton tiles: `tile()` with a 56 px `p.unlit` disc and a 90 x 14 `p.unlit` bar. When done and empty, show `WaitingCard(…, Ic.Grid, "No apps found", …)`.
- **P2** `AppsScreen.kt` L106–112: the "◆ Recent" legend sits right-aligned in the control row in cyan and dim text, so it looks like a sort or filter toggle. Move it under the grid's top-right, or into the count text ("◆ recent · 42 apps") in `p.dim`, without the control-row placement.
- **P2** `AppsScreen.kt` L162: the last-pair pill in `SplitHint` is 44 px with no `minHit`. Add `.minHit()`.

### Trips

**Verdict:** rich and well aligned: 25 px column gutter, 12 px card gaps, units in a column. The main problem is that accent blue means three things here: selected row, selected filter, and a score that is secretly a toggle. Trip A Reset is a one-tap destructive action behind a small text link.

- **P1** `TripsScreen.kt` L117: Trip A "Reset" resets on a single tap with a 93 x 56 hit area and no confirmation, while Delete next to it needs two taps. Use the same two-tap arm pattern as `Buttons`: the first tap turns the link amber and says "Tap again to reset", and it disarms after 4 s. Add `.minHit()`.
- **P1** `TripsScreen.kt` `ScorePill` L237–246: the solid-accent "Score 91 · Smooth" looks like a status, but tapping it silently swaps the bottom card between breakdown and events. Make the score a badge (outlined, `p.cyan` text, StatusTag). Add an explicit two-option `TabPills(542, 574, ["Score", "Events"], h = 40)` inside the bottom card (move the card content down 20 px) instead of the hidden toggle.
- **P2** `TripsScreen.kt` L205: "Max boost +1.04" is `p.cyan` while the five sibling values are `p.text`. Accent is for selection and links. Use `p.text`.
- **P2** `TripsScreen.kt` `Chart` L272–276 and L295: axis numbers and units are `p.text` 18, as bright as the data, and the boost series is a white dashed line. Make the axis text `p.dim`. Draw boost in `p.sky`, dashed, so the primary series (speed, cyan) leads. Update the legend at L284.
- **P2** `TripsScreen.kt` L232–233: an unarmed Delete is transparent with a hairline, so it reads as disabled next to the filled Export. Use `p.chip` fill (PillBtn non-primary) and keep amber for the armed state.
- **P2** `TripsScreen.kt` L201: the label "Avg · est." is vague. Use "Consumption · est.".
- **P2** The trip list (L135) shows exactly six rows with no hint that more exist. Add a bottom fade, as on Media.
- **P2** `TripsScreen.kt` L119 and L161: the cyan text links "Reset" and "Fuel log" are hand-placed hit boxes. Use the LinkBtn link component.

### Parking

**Verdict:** a solid full-screen layout with a correctly disabled Exit in reverse. It has camera-overlay correctness issues (guides bleed out of the card, single-colour distance bars) and redundant or misleading badges.

- **P1** `ParkingScreen.kt` `Guidelines` L193–206: the canvas is not clipped to the card's rounded rect. The dashed corridor runs to x ≈ 20 and 878 at y 740, past the card edges at 24 and 873 (see the zoom). Wrap the drawing in `clipPath(RoundRect(0, 0, w, h, 24 dp))` as the stripe canvas does, or end the corridor at y 640.
- **P1** `ParkingScreen.kt` L205: all three distance bars are cyan. The automotive convention is near = warning, mid = caution, far = OK. With no red in the palette, draw the 0.5 m bar in `p.warn`, 1.0 m in `p.cyan` and 2.0 m in `p.sky`, and colour the labels to match (L210).
- **P1** `ParkingScreen.kt` L137–140: a hairline circled "R" is always shown, dim when not in reverse. It looks like a button and suggests reverse. Show it only while `rev`, as a solid `p.accent` badge reading "R · Reverse". Hide it otherwise.
- **P2** Four indicators say the same thing: "Camera view · demo", "Demo data" (L127–131), the "Rear view" label (L111) and the "Rear" tab. Keep one demo badge ("Camera view · demo", which is more specific) and drop `DemoMark(280, 98)` and the "Rear view" text.
- **P2** Parking sensor card: the car glyph is 0.38 scale and its unlit rear arcs measure 1.19:1 at night. Fix with p.unlit, done and scale the glyph to 0.45.

### Diagnostics

**Verdict:** well organised: tiles, table and side cards on a 24 / 375 / 400 / 1143 grid. Drillable tiles have chevrons, which is good. Copy and some "chips" are developer-facing, and the Trend column starts empty.

- **P1** `DiagnosticsScreen.kt` L170–174, Command guard copy: "Clearing codes and writes are blocked in code and tests" is developer language. Use "Cockpit only reads from the car. It never clears fault codes or changes any setting."
- **P2** `DiagnosticsScreen.kt` L160–165: the "Mode 03 / 07 · read / Mode 04 · blocked / Mode 22 · blocked" lines are drawn as outlined pills, the same shape as the app's toggle chips, but they are static. Render them as a plain list: `Ic.Check` `p.cyan` or `Ic.Close` `p.dim` 18, then the text at 18 `p.dim`, rows 30 px.
- **P2** `DiagnosticsScreen.kt` `Table` L253–268: the Trend column has a header and nothing under it until two samples arrive (1 Hz), and it is empty in the shot. While `ok.size < 2`, draw a flat `p.unlit` 1 px baseline at mid-height so the column never looks broken.
- **P2** The Hz column (821 / 274 / 82 in the sim) and the PID code column are engineering data. Hide them unless Settings > Developer is on, and give Parameter the space.
- **P2** The Battery tile repeats the status-bar voltage and table row 0142, and Coolant repeats row 0105. Consider an "Engine load" or "Fuel" tile instead, or accept the duplication as glanceable.

### Sound

**Verdict:** an ambitious, well-built screen. It has one unsafe touch strip, contradictory state (engine sound "Off" with a lit level), a bleeding volume knob, and three different pill heights.

- **P0** `EngineSoundUi.kt` L42: the Engine sound level `SegSlider(…, hit = 28)` is a 28 px touch strip for a control used while driving. Use `hit = MIN_HIT` (76). There is room: move the chips to y 676 and the bar to y 752. Also make `SegSlider` refuse `hit < 56` (SegSlider default hit, done).
- **P1** `EngineSoundUi.kt` L35/L42: with style Off, "Level 60" and 12 lit segments still show, so the screen contradicts itself. When `e.style == EngineStyle.Off`, render the slider disabled (all `p.unlit`, no input, using a new `SegSlider(enabled = false)`, SegSlider, done). Render "Level 60" in `p.dim.copy(alpha = DISABLED_ALPHA)`.
- **P1** `SoundScreen.kt` L119: the volume knob halo bleeds into the card edge at 0. Fix in `SegSlider` (SegSlider, done).
- **P1** `SoundScreen.kt` L134–138: the Subwoofer value "0 dB" is 18 px, the smallest number on the screen, beside a slider. Show it at 30/34 Condensed Bold like the EQ readouts, right-aligned on the "Subwoofer" baseline. Draw the 12-segment slider bipolar (lit from the centre) like boost, because 0 dB currently shows as "half full".
- **P2** `SoundScreen.kt` L156: `Bands` has a private `unlit = p.sky.copy(alpha = .18f)`, measured 1.24:1 at night. Use `p.unlit`. Draw row r = 12 (0 dB, never lit) as a 2 px `p.dim` .5 line so the zero axis is visible.
- **P2** `SoundScreen.kt` `Pad` L211–212: 6 columns x 5 rows puts the centre (y 300) mid-cell, so the cyan crosshair at 0/0 floats between gridlines. Use 6 x 6 rows, or 4 x 4, so the centre lies on a gridline. The corner labels Front, Rear, L and R are `p.text` 20 SemiBold, which competes with the marker. Make them `p.dim`.
- **P2** Selectable pills on one screen come in three heights: presets 48 (TabPills), engine styles 40, and a 44 default. Use 48 for both rows (two pill heights: 48 and 56).

---

### Shell (status bar and dock)

- **P1** `Shell.kt` L157 `MegButton`: a 58 x 38 tap area with no `minHit`, in the busiest strip of the screen. Add `.minHit()` (overflow into the bar is fine) and use `p.chip` instead of `sky .16`.
- **P2** `Shell.kt` L141 `LinkItem`: a simulated link ("sim") uses the same solid cyan dot as a real connection, so with demo data on, all four indicators look live. Draw a hollow `p.cyan` ring (Stroke 2) for simulated and keep solid for connected.
- **P2** `Shell.kt` L133: the volume readout shows a bare "0" next to a speaker. At 0, use a muted-speaker icon and the text "Mute".
- **P2** Trips, Diagnostics and Sound light the Home dock slot (`dockSlot()`, L77) but have no back affordance in the page. Add an optional "‹" back chevron (56 x 56, `minHit`) to the PageHeader (a shared page header: 34 Condensed SemiBold at baseline 113, Demo mark 16 px after it, optional back chevron) for non-dock screens.

## Screens: Phone, Radio, Projection, Split, Standby, Settings

### PhoneDemo (`screens/PhoneScreens.kt`, `PhoneDemoScreen`)

**Verdict:** The layout and hierarchy are clean. The dial pad and Call button are well sized for driving, and the list rows are readable in day and night. Three things let it down: the header card is cluttered by a floating Demo pill, the tab row and Search button are different heights, and the backspace key looks like "clear all".

- **P1: Backspace key uses the Close (X) icon.** Line 69 uses `Icon(Ic.Close, 26, p.text)`. It reads as "clear the number", but it deletes one digit.
  - Add `Ic.Backspace` (an arrow-left-in-tag shape) to `components/Icons.kt` and use it here.
  - Make the key 64x64 with `.minHit()` (it is 62x56 with no minHit).
  - Add long-press to clear all.
- **P1: Tab row and Search button do not match.** `TabPills(518, 80, …)` draws 48 px pills (80–128), while `PillBtn(1004, 76, 140, "Search", h = 56)` spans 76–132. Two heights and two tops sit on one row.
  - Either pass `h = 56` to TabPills (line 80) and move it to y 76,
  - or make Search `h = 48` at y 80.
  - Pick one height for every row of tabs plus action (see "What the design system fixed").
- **P1: The Demo pill is wedged into the device header.** `DemoMark(200, 90)` (line 67) floats between "Pixel 8" and the signal icon. Its top (90) aligns with nothing: the name is at 95 and the card at 80.
  - Move it to the right of the header so it reads as a status with the battery and signal: `DemoMark(318, 98)`.
  - Better still, give DemoMark one fixed slot app-wide (see "What the design system fixed").
- **P2: The battery icon and "82%" sit on a different row from the signal icon** (line 64: signal at y 98, battery at y 124). The block reads as unaligned.
  - Put signal, battery and % on one row at y 112, right-aligned to x 469, or stack them with one right edge (469).
- **P2: The keys without letters (1, \*, #) put their digit high** because every digit is offset `-14` (line 74). On those keys the digit should be centred.
  - Use `Modifier.at(0, if (l.isEmpty()) 0 else -14)`.
- **P2: Initials for non-person contacts look odd** ("HO" for Home, "GA" for "Garage · service desk").
  - In `PhoneDemo` data, give places an icon (`Ic.Home`, `Ic.Car`) the same way the unknown number gets `Ic.User`.
- **P2: Every row's call button is a blue outline on s2.** At night it is a 1 px outline at .72 and the action loses weight.
  - Use `fill = p.sky.copy(alpha=.14f)` (the roundBtn style) with the blue icon, so the action reads as a button rather than a ring (line 107).
- **P2: About 70 px of empty card under the 7 rows** (the card ends at 775, the last row at 706).
  - Either size the card to the rows (height 586),
  - or add a "Show all" row so the list does not look truncated.

### RadioDemo (`screens/RadioScreen.kt`, `RadioDemoScreen`)

**Verdict:** A strong, glanceable hero frequency and good 96 px transport buttons. However, the hero layout breaks for any frequency of 100 MHz or more, status chips look like buttons, and the preset tiles are cramped.

- **P0: A frequency of 100 MHz or more overprints the station name.**
  - The cause: `Txt(RadioDemo.mhzText(radio.tenths), 210, …, baselineAt(46, 338))` (line 83) is 443 px wide for "104.0" and ends at about x 499. The station name and RDS box start at x 414 (lines 84, 58, 87). Tapping preset P5 (104.0) or P8 (101.9) shows it.
  - Fix:
    - Move the right column to x 500. Use `Modifier.at(500, 158).width(622.dp)` on the name and preset lines, and RDS box `at(500, 277).size(621.dp, 78.dp)` with its text at x 516.
    - Drop the hero to 190 sp (max 401 px, so it ends at about x 447 and leaves a 50 px gap).
    - Alternatively, keep 210 sp and use 168 sp when `tenths >= 1000`.
- **P1: Stereo and RDS look like buttons but are status indicators.** They are full-height outlined pills on the same row and in the same shape as the FM/AM tabs (lines 77–78), so drivers will tap them.
  - Replace them with a status tag (dot plus text, no full pill border, 28 high), or merge them into the signal readout: "Stereo · RDS · Strong 48 dBµV".
- **P1: Two pill heights on one row.** Source tabs are 48 (line 75), FM/AM are `h = 40` (line 76), and the status pills are 40.
  - Use `h = 48` for FM/AM at y 80 and keep status tags smaller and visually different.
- **P1: The tuning needle is weaker than the ticks.** It is a 2 px cyan line (line 91), the same weight as a major tick (2 px sky). At a glance the current frequency cannot be found on the scale.
  - Draw it 4 px wide from y 356 to y 430 with a 10 px cyan dot cap at the top.
  - Draw the preset triangles in `p.dim`, not `p.blue`, so the needle is the only saturated mark.
- **P1: The scale margins are asymmetric.** Ticks run from x 63 to x 1132 (`scaleX(87.5)` to `scaleX(108.5)`) inside a card from 24 to 1144: a 39 px left margin against 12 px on the right.
  - Change `scaleX` to `46.0 + (mhz - 87.5) * 50.0`, which gives 46 to 1096, with matching 22 px insets from the content edges. Use the same function for the labels and the needle.
- **P1: The preset tiles are cramped.**
  - The problem: "P1" (y 8–26) almost touches the 44 sp digits (cap top at about y 30), and the name sits 4 px under the digit baseline (line 109: baseline 62, name top 66). See `zoomB_radio_presets.png`.
  - Either drop the "P1" label (position already implies it), or move it into the top-right corner at 15 sp: `Modifier.at(140, 10)`.
  - Then lay out the tile as freq baseline 52 and name at y 62, with 16 px top and bottom padding.
- **P1: Empty presets are dead.** `if (pr != null) Modifier.tap` (line 108) means the "– Empty" tiles do nothing, and the big white dash (line 111, `p.text`) is louder than real data.
  - Make empty tiles save the current station on tap (`radio.saveAt(i)`).
  - Label them "Tap to save".
  - Draw the dash in `p.dim`, or replace it with `Ic.Plus` in `p.dim`.
- **P2: Hard-coded tagline hack.** Line 86 appends " · Bajao!" only when the station is "Red FM". Move the tagline into `RadioDemo.STATIONS` data.
- **P2: "FM · MHz" (line 57, y 154) sits 2 px from the cap top of the 210 sp digits.**
  - Move it to y 152 and use `p.dim` at 18 sp, or drop it; "MHz" is already implied.
- **P2: Source tabs that are not in the demo (Bluetooth, USB, Streaming) look enabled** and only show a toast.
  - Render them at text alpha .5 with no border, or hide them in demo mode.
- **P2: "dBµV" is engineering jargon for drivers.** Show bars plus "Strong" and drop the number (line 81), or move it to a debug build only.
- **P2: The Demo pill floats** at `DemoMark(800, 168)` with no relationship to the station name baseline.
  - Right-align it to the card's content edge: `DemoMark(` right edge 1120 `, 160)`.

### Projection (`screens/ProjectionScreen.kt`, `ProjectionDemoScreen`)

**Verdict:** The three-card structure works. However, there are dead affordances (chevrons, "+ Add"), the stat columns have uneven insets, and the AA/CarPlay buttons are ambiguous: they act as a mode selector but look like launch buttons.

- **P1: "+ Add" and the row chevrons promise actions that do not exist.**
  - "+ Add" is static cyan text in the StaticLayer (line 68), and its hit area would be about 50x21 if it were tappable.
  - The rows show `Ic.ChevR` (line 85) but have no `.tap`.
  - Either make each phone row a `.tap` Box of 398x72 (for example `onNotice("… not part of the demo")`) and "+ Add" a `PillBtn(1000, 92, 120, "Add", ic = Ic.Plus, h = 48)` with minHit,
  - or remove the chevrons and the "+ Add".
- **P1: The Link and Throughput stats have uneven insets.**
  - Dividers sit at x 240 and 456 (line 65). The labels and values sit at 48, 256 and 463: 24, 16 and 7 px after each divider.
  - Use 48, 264 and 480: change lines 66–67 and 72–74 to `at(264, …)`, `BaselineRow(264, …)`, `at(480, …)` and `BaselineRow(480, …)`.
- **P1: The Android Auto and CarPlay buttons are ambiguous.** Both are 96 px pill buttons. "Android Auto" launches, while "CarPlay" only turns blue (line 76), so the blue fill means both "selected" and "primary action".
  - Make Android Auto the only primary action ("Open Android Auto").
  - Move the AA/CarPlay choice into a `TabPills` segmented control above it, or drop CarPlay since the paired iPhone row already covers it.
- **P1: The Demo data and Connected pills are 2 px apart** (`DemoMark(400,102)` ends at about 532; Connected starts at 534, line 71). They also end at x 660, a 12 px inset in a card whose left inset is 24.
  - Right-align Connected to x 648 and put DemoMark 12 px to its left, or move DemoMark to its global slot.
- **P1: The settings card has uneven padding:** 15 px at the top (the card starts at 385, the first title at 400) and about 30 px at the bottom.
  - Change `ys` (line 93) to `listOf(409, 499, 589, 679)` (90 step), or make the card y 380 with height 396 and keep the 92 step starting at 404.
- **P2: Toggles have a 56 px touch strip** (`ToggleSwitch`, no minHit) although the rows are 92 apart. See "What the design system fixed".
- **P2: The illustration is oversized and slightly off.**
  - "Cockpit" is not centred vertically in its box (text centre about y 311, box centre 327; line 62: `at(408, 287)`). Use `at(408, 303)`.
  - The wifi glyph sits on top of the dotted line. Move the icon to `at(288, 284)`.
  - "AA" is jargon. Use the Android Auto glyph or "Phone".
  - About 90 px of dead space above the sketch; move the sketch up 40 px.
- **P2: Connection status appears three times** with different words: the status bar says "Android Auto sim", the card says "Connected", and the paired row says "Active". Pick one term ("Connected") for both pills.

### Split (`screens/SplitScreen.kt`)

**Verdict:** The concept is right (map plus three big transport buttons), and night mode is fine. As rendered, though, it looks unfinished: the map is a flat navy void, the music card has a large hole where artwork belongs, the progress track vanishes, and the gutter is narrower than on every other screen.

- **P1: The blank map reads as broken.** With no tiles or no location permission, `drawRect(p.s1)` (line 152) is all you see.
  - Draw a faint placeholder grid: 1 px `p.hairSoft` lines every 64 px, plus a centred dim `Ic.Nav` at the car position, so the panel reads as "map, waiting".
  - In the "Allow location" card (lines 125–128), add a 22 px `Ic.Nav` before the sentence.
- **P1: The gutter is 16 px** (`MUSIC_X = MAP_X + MAP_W + 16`, line 276). Every other screen uses about 24 px (Phone 25, Projection 26, Settings 24).
  - Set `MAP_W = 712` and `MUSIC_X = MAP_X + MAP_W + 24` (music width 384 unchanged).
- **P1: The zoom buttons are below the touch floor.** They are 56x56 with no minHit, and their 68 px pitch would make 76 px hit areas overlap (lines 121–122, 135).
  - Use 64x64 buttons at a 76 px pitch: `ZoomBtn(MAP_W - 16 - 64 - 12 - 64 …)`, `.size(64.dp).minHit()`.
- **P1: The progress track is invisible at night** (SegSlider unlit at 1.2:1, line 243). Fix this in `SegSlider` (see "What the design system fixed").
- **P1: The music card has a vertical hole.** There are about 130 px of nothing between "YouTube Music" (y 118) and the title (bottom-aligned at 230), and about 170 px of empty card under "Up next" (which ends at about 600, with the card ending at 776).
  - Add `AlbumArt(Modifier.at(28, 70).size(96.dp))` with the title block to its right,
  - or move the transport to the bottom (`BTN_Y = 560`) and Up next above it, so the card fills top to bottom.
- **P2: "Map: Esri" is 13 sp** (line 123), below any legibility floor, and 4.8:1 at night. Use 16 sp and move it to the bottom-right above the zoom buttons, or into the corner at x 16, y H-22, left of "Google Maps".
- **P2: The transport icons are placed by hand-tuned offsets** (`Icon(Ic.Prev, 32, …, Modifier.at(32, 28))`, lines 255–259). Use `contentAlignment = Alignment.Center` on the Box so the glyphs stay centred if `BTN_W` or `BTN_H` change.
- **P2: The prompt copy is cramped.** The quotes and ellipsis in "Not navigating. Say “Hey Meg, navigate to…”" (line 194) crowd the pill. Use two weights instead: "Not navigating" (text) followed by "Say “Hey Meg, navigate to …”" (dim).

### Standby (`screens/StandbyScreen.kt`, `StandbyScreen`)

**Verdict:** A calm and premium look, and the night dimming of the clock is well judged. The vertical rhythm is off, though: the clock crowds the facts strip, the strip columns are unequal, and the Demo pill sits in the clock's space.

- **P1: The clock crowds the facts strip.** The clock glyphs span y 333–577, so there are 56 px from the date to the clock but only 23 px from the clock to the strip hairline at 600.
  - Move the Row to `at(0, 214)` (line 94) and the date to `at(0, 236)` (line 87). That gives about 40 px both sides.
  - Or reduce the clock to 300 sp.
- **P1: The Demo pill (`DemoMark(90, 556)`, line 101) sits between the clock and the strip** and fights both. Move it to the top-left, `DemoMark(90, 66)`, mirroring "Tap to wake".
- **P2: The strip columns are unequal.** Dividers at 351, 640 and 928 give widths of 261, 289, 288 and 262.
  - Use equal 275 px columns: dividers at 365, 640 and 915, labels at 393, 668 and 943 (lines 105, 107–111).
  - Also make the last column left-aligned like the others (drop `alignEnd`), or right-align all four consistently.
- **P2: "Tap to wake" (line 100) is 22 sp at 90 % white,** brighter than the date. On a standby screen the instruction should be the quietest element. Use `p.dim` at 19 sp.
- **P2: "Doors Unlocked" while parked** is safety-relevant but is drawn in plain white. Use `p.warn` for the value when unlocked and the vehicle is off; that matches the app's own rule that amber is for warnings.

### Settings: shared frame (`screens/SettingsScreen.kt`, `SettingsScreen`)

- **P1: Boolean settings use "On | Off" Chips** (Display, Meg, About), while Projection uses `ToggleSwitch` for the same kind of setting.
  - When "Off" is selected it is the solid blue pill (About > Frame-time overlay), which reads as "active". This is ambiguous at a glance.
  - Use `ToggleSwitch` for every boolean in `SettingRow` (lines 123–125, 130–132, 290; `MegSettings.kt` lines 112–122) and keep Chips for choices of three or more.
- **P1: Group headers have three styles.**
  - Vehicle: "Units"/"Gauges" are 18 sp dim, with 12 px above them (lines 141, 145).
  - Home: "Big tiles"/"Shortcuts"/"Readings" are 21 sp SemiBold text.
  - Notes: "Notes" plus a sub-line, duplicating the page title.
  - Introduce one `SectionLabel` (18 sp SemiBold dim, letterSpacing .04em) with 24 px above and 8 px below, and use it everywhere.
- **P2: The category list rows show `Ic.ChevR`** (line 93). This is master-detail, not a drill-in, so the chevrons add noise. Remove them, or show one only on the selected row.
- **P2: Page titles differ in size.** The detail title is 32 sp (line 98); Projection uses 34 sp for its screen title. Settle on one screen-title token (32 sp Condensed SemiBold).

#### Settings-Display
**Verdict:** The tidiest page, with consistent 72 px rows. Problems are mostly wording and the boolean pattern.

- **P1:** "Night colours: Sunset / Lights / Always / Never". "Lights" is jargon, and "Dimmer at night" does not say what triggers it. Rename the options to "At sunset / With headlights / Always / Never" (in the `NightLook.label` data) and the help text to "When to switch to the dimmer night palette".
- **P1:** "Start-up splash" and "Open music apps in a window" use On/Off chips. Switch them to `ToggleSwitch` (frame item above).
- **P2:** "Standby clock: Off / 5 min / …" does not say these are delays. Use title "Standby clock after" and help "Idle time while parked".
- **P2:** The Theme help "…with lime data" is designer language. Use "Ford blue or Midnight (navy and lime)".

#### Settings-Home (`screens/HomeSettings.kt`)
**Verdict:** It works, but the slots look identical to selection chips, the three rows have different widths and gaps, and the labels are close to being cut off.

- **P1: The slot pills give no sign they are editable** (`SlotPill`, line 107). They look exactly like unselected Chips.
  - Add the slot number in dim ("1", "2" …) on the left and `Ic.ChevR` or a swap icon on the right.
  - Use `fill = p.sky.copy(alpha=.12f)` plus `p.hair` like PillBtn, so they read as buttons.
- **P1: The rows are ragged.**
  - Big tiles: 3x220 with 12 px gaps, ending at x 1096.
  - Shortcuts: 5x132 with 10 px gaps, ending at x 1112.
  - Readings: 2x220.
  - None reaches the 708 px content edge (x 1120).
  - Fix with a 12 px gutter and the full width: tiles `w = 228` at `X + 240*i`; shortcuts `w = 132` at `X + 144*i`; readings `w = 228` at `X + 240*i` (lines 65, 67, 69).
- **P1: Shortcut labels have about 3 px slack** at 132 px wide with 14 px padding ("Diagnostics" measures 101/104). Installed-app names will be cut off. Reduce the padding to 10 px, or use 2 lines (`maxLines = 2`, 18 sp) in the shortcut row.
- **P2: Copy.** "Tap a slot to choose what Home shows there. Home → “Edit Home” opens this page." (line 70) describes navigation instead of helping. Use "Tap a slot to change it".
- **P2: "Original layout" resets without confirmation.** Arm it on the first tap the way "Forget all" does ("Tap again to reset").
- **P2: Chooser close button** (line 120) is 56 px, has no minHit, and uses a dim icon. Add `.minHit()` and use `p.text`.

#### Settings-Meg (`screens/MegSettings.kt`)
**Verdict:** Status and actions contradict each other, amber is used for instructions, and the selected voice chip does not show the voice actually in use.

- **P1: "Not started yet" (amber) sits next to "Try again"** (lines 90 and 99). Nothing was tried, so "again" is wrong.
  - Label the button "Start listening" when the status is not-started, and keep "Try again" for failures.
  - The button is `h = 48` with no minHit. Make it `h = 56`.
- **P1: The voice row's selected state contradicts its status line.** The "Meg" chip is solid blue while the line says "Phone voice for now…" (line 77).
  - Show the effective voice as selected: keep "Phone" selected until the key exists, and give the Meg chip a dim "key needed" badge.
- **P1: Amber is used for an instruction.** "copy your ElevenLabs key, then tap Meg" is in `p.warn`, but amber is reserved for warnings (`theme/Theme.kt` comment).
  - Use `p.dim` for setup guidance.
  - "Copy your key to the clipboard" is also not a driver-safe flow. Gate it behind a parked-only setup sheet.
- **P2:** "through OpenRouter" (line 111) is vendor jargon. Use "Needs internet".
- **P2:** The Wake row reserves a third line (`heardLine`, y +62) that is empty in this state, so the text block sits above the row's centre. Collapse it when empty, or centre the block.

#### Settings-Notes (`MegSettings.kt`, `NoteList`)
**Verdict:** The empty state is one dim sentence at the top of a 500 px empty card, and the sub-header repeats the page title.

- **P1: Weak empty state.** Replace lines 139–142 with a centred empty state in the card: `Ic.Chat` at 56 in `p.sky`, title "No notes yet" at 32 sp, and the example in dim. That is `WaitingCard` minus its card; add a `card = false` parameter.
- **P1: The delete control is `Ic.Close` in `p.dim`** in a 64 px box (line 152–153), below the 76 floor and ambiguous. Use `Ic.Trash` (add it to Icons.kt) in `p.text` with `.minHit()`.
- **P2:** "Notes" plus "Kept on this unit only" (lines 132–133) repeats "Meg's notes". Drop "Notes" and keep the privacy line as the page sub-title at y 150.
- **P2:** "Forget all" is `h = 48` (line 135). Use `h = 56`. In the armed state ("Tap to confirm") use `p.warn` fill so the state change is visible.

#### Settings-Connections (`SettingsScreen.kt`, `ConnectionsPage`, `SourceRow`)
**Verdict:** A clear selection model, but there are two left text edges on one page, the status label is ambiguous, and "Canbox" is jargon.

- **P1: Two text edges.** Source titles start at x 464 (icon column at 412, `SourceRow` line 220), while the explanation and "Canbox and media" start at 412.
  - Either give the Canbox row a 32 px icon too (`Ic.Car`) so all titles start at 464,
  - or drop the source icons and start everything at 412.
- **P1: "Canbox" is internal jargon.** Use "Car data and media" with the help text "Demo doors, climate, parking radar and player when no car bus is connected" (line 210).
  - The chips "Demo data | Off" are not parallel. Use a `ToggleSwitch` titled "Demo car data".
- **P2: The status "Simulated drive"** is top-right cyan text with no indicator (line 164). Add an 8 px dot in the same colour, the same pattern as the status bar, so it reads as live status and not a link.
- **P2: The "In use / Use" pills are 150x44** (line 222), unlike Chips (46) and PillBtn (56). Since the whole 88 px row is the target this is cosmetic. Use 46 to match Chips.
- **P2: The explanation paragraph is 14 px under the last source row** (row ends 414, para at 428) but 16 px above the Canbox row. Add a hairline under the Wi-Fi row (drop `last = true`, line 169) and start the para at y 432.

#### Settings-Vehicle (`SettingsScreen.kt`, `VehiclePage`)
**Verdict:** Good controls and sizes, but the stepper values do not align and the group headers are cramped.

- **P1: Stepper values have no common right edge.** "6,000" ends at x 1000 but "200" ends at x 960, because the unit width varies ("rpm" vs "km/h"; `Stepper` in `components/Controls.kt` lines 236–240). Give the unit a fixed-width, start-aligned slot (see "What the design system fixed").
- **P1: Group headers are cramped.** "Units" is 12 px below the title and "Gauges" 12 px below a hairline (lines 141, 145).
  - Start "Units" at y 150 and the rows at 176.
  - Put "Gauges" at y 412 and shift the gauge rows to 434, 506, 578, 650 (the last row ends at 722; the card ends at 776).
- **P2: "Tach scale" and "Speed scale" are unclear.** Add help text: "Top of the rpm dial" and "Top of the speed dial". "Shift light from" becomes "Shift light at".
- **P2: Stepper hit areas overlap.** The 76 px StepButton hit areas overlap by 4 px between 72 px rows. Accepted for now: the overlap is 2 px on each side and the row under the finger wins; the alternative (a 72 px hit) breaks the 76 floor.

#### Settings-About (`SettingsScreen.kt`, `AboutPage`)
**Verdict:** Fine as a reference page. Value styling is inconsistent, and the developer group's On/Off chips make "Off" look active.

- **P2: The same role has two styles.** "Version" is 21 sp SemiBold text (line 268) while "Fonts" and "Vehicle access" are 19 sp dim (lines 269–270). Use 19 sp `p.dim` for all read-only values, or 21 sp text for all.
- **P2: "Read-only (OBD-II mode 01)"** is jargon for a driver. Use "Read-only: never writes to the car", and keep the mode number for the debug build.
- **P2: "Frame-time overlay"** uses On/Off chips (line 290). Switch to `ToggleSwitch`. "Live verdict" is unclear; use "Shows frame timing on every screen".

## Themes: every screen in all six looks

Every screen above was rendered again in each look of `Themes.all` (Ford, Midnight, Daylight, OLED black, Graphite, Aurora), day
and night: 276 renders. The screens are clean: every scrim uses `p.bg`, every accent fill carries `p.onAccent`, map tiles switch
light / dark with the background, and there is no hex colour in a screen. What the design system fixed after this pass: the switch
knob (it was the text colour on the accent track, 1.04:1 on Midnight), a `knob` colour for slider knobs and the tach tip (a navy
disc on Daylight read as a hole), the tach sweep starting from the background instead of black (a dark band on Daylight), Daylight's
data colour (teal, so data no longer looks like selection), its warnings (amber, they read brown) and card colour, Graphite's data
colour (pale ice, apart from the teal selection), OLED's icons, and Aurora's third glow (a murky green patch). Cards on Midnight,
Aurora and OLED are 1.05-1.07:1 against the background and stand out by their hairline: never ship a card style without one.

Screens that bypass the theme (requests):

- **P0** `screens/StandbyScreen.kt` L199 (BootScreen): "Welcome" is `Color.White`, unreadable on Daylight. Use `p.text`.
- **P1** `CockpitApp.kt` L451: the quick panel's Night toggle lays `Color.Black.copy(alpha = .45f)` over everything: a grey wash on
  Daylight, and double dimming on top of the night palette. Make the toggle force the night palette (`nightColours = true`) and drop
  the scrim.
- **P1** Settings > Display: offer `Themes.all` (team settings has the picker; the hookup is one line in `ThemeChoices.all`).
- **P2** `screens/StandbyScreen.kt` L200: the boot subtitle "EcoSport · 1.0 EcoBoost" shows on looks without the Ford mark; show it
  only when `p.fordMark`.
- **P2** `screens/ParkingScreen.kt` guidelines: they follow the theme, but they are drawn over camera video, where Daylight's dark
  teal disappears on asphalt. Draw them in a fixed set (the Ford palette's cyan and warn) with a 1 px dark outline.

## How the renders are made

A temporary Robolectric test (not committed) started MainActivity once per theme for every `Dest` and every `SettingsPage` with
`--es set "nightLook=Never|Always,demoData=true"` and `--ez reset true`, idled the looper 3 s and drew the decor view into a PNG,
exactly like `film/PhoneShot.kt`. To redo it, copy `PhoneShot`, loop over `Dest.entries` and `SettingsPage.entries` with those
extras and run it with `-PphoneShot=<dir>`. Phone and Maps render the developer fallback when started directly (item 8 above).
