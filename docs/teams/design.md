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

`ui/screens/ThemeChoices.kt` (team settings): the one-line hookup they asked for, `all = Themes.all.map { ... }`, after the
lead merged settings into the integration branch and asked us to merge it in; and in `settings/SettingsModelTest.kt` the
"unknown theme from a newer version" example id changed from "Aurora" (now a real theme) to "FromTheFuture". New test files: `ui/theme/PaletteContrastTest.kt`, `ui/components/ComponentBreakerTest.kt`.
Docs: `docs/design/REVIEW.md`, this report.

## Requests to other teams

The full list, per screen with P0/P1/P2, file, line and exact change, is `docs/design/REVIEW.md`. The ones that matter most:

1. **Settings**: done by us (see above); the picker now offers all six looks. With six cards the theme row scrolls and the third card is cut at the card edge with no hint (render checked): give the row an end fade, or lay the six looks out as a 3 x 2 grid on their own row.
2. **Screens** `EngineSoundUi.kt` L42: drop `hit = 28` (the slider now enforces 56; there is room for 76 by moving the chips up 6).
   With style Off, pass `onFrac = null` and draw "Level" in `p.dim`.
3. **Screens** `RadioScreen.kt` L83-87: a frequency of 100 MHz or more overprints the station name; move the right column to x 500
   and use 190 sp.
4. **Screens** `StandbyScreen.kt` L199: boot "Welcome" is `Color.White`, unreadable on Daylight; use `p.text`. L200: show the
   model name only when `p.fordMark`.
5. **App** `CockpitApp.kt` L451: the quick panel Night toggle draws a 45 % black scrim; force the night palette instead.
   L432 / L470: a direct start on Phone or Maps shows the developer fallback "Not built yet"; route through `go()`.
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
