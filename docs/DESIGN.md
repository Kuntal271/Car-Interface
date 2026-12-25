# Design system — "Midnight / Cobalt / Lime" (locked 2026-10-30 by owner)

Owner brief: midnight-black background, electric cobalt blue for the lows, acid lime to highlight. Strict three-colour theme. Typography-specific ("food-specific" in the brief; read as FONT-specific — confirm). Stylish, on-point patterns.

## 1. Palette (three hues + neutrals)

| token | hex | role | contrast on bg |
|-------|-----|------|----------------|
| midnight | #05070D | background, text-on-lime | — |
| cobalt | #2457FF | the lows: base/low/cold/idle ranges, inactive structure, tracks, vacuum side of boost, hairlines | 3.7:1 (graphics only) |
| cobalt-lt | #3D6BFF | cobalt when it must carry small icons/strokes | 4.6:1 |
| lime | #C8FF00 | highlight: live value, needle tip, peak, selection/focus, shift light, warnings | 17.0:1 |

Neutrals (do not count as extra colours; tints of the three): surface-1 #0A0F1E, surface-2 #101830 (cobalt-black), text #EAF0FF, dim text #8190B8 (6.3:1), hairline = cobalt at 30% alpha.

Rules
1. Cobalt = low / cold / idle / vacuum / inactive. Lime = high / hot / active / peak / selected / attention. White-ish text carries normal values.
2. No gradients across hues (a cobalt-to-lime blend passes through teal/green and breaks the three-colour rule). Use hard-stop segments: cobalt below a threshold, lime at/above it.
3. Cobalt is never used for body text (3.7:1). It is for fills, arcs, strokes >= 3 dp, large numerals.
4. Warnings stay in-palette: inverted lime block (midnight text on lime, 17:1) + icon + words + slow pulse (1 Hz, never faster). No red. (Decision flagged: owner may allow a single red exception for critical overheat/low-battery.)
5. Day theme: none in v1. Brightness comes from the unit's own dimming.

## 2. Typography (font-specific)

- Display / numerals: Big Shoulders Display (ExtraBold/Black), OFL — condensed, industrial, sporty. Speed readout, RPM numerals, gauge labels.
- UI text: Space Grotesk (Medium/Bold), OFL, `tnum` on for any changing number.
- Mono data (CAN/diagnostic screens): JetBrains Mono, OFL.
- Bundle TTFs in app/src/main/res/font. Download from the google/fonts repo at M2 and verify each font's OFL licence file before committing. Fallback if unavailable: Barlow Condensed + Inter.
- Scale (sp): speed 200 · RPM numeral 28 · tile value 56 · tile label 18 (min) · dock label 18 · body 22. Nothing smaller than 18 sp.

## 3. Pattern language (what makes it feel designed)

1. Chamfered cards: 45-degree notch on one corner (top-right), 12 dp cut — drawn once with a GenericShape path; no shadows or blur anywhere.
2. Segmented bars: every linear gauge is LED-style segments (cobalt unlit/low, lime lit/high) — cheap to draw, very legible.
3. Hairline grid: 1 dp cobalt-30% rules separate regions; corner ticks (L-brackets) mark the active card.
4. Big condensed numerals aligned to a baseline grid; units in dim small caps.
5. Motion = state only: needle smoothing, 120 ms focus moves, 1 Hz warning pulse. No parallax, no blur, no particle effects (weak GPU).
6. 8 dp spacing grid; 24 dp safe margin; 72 dp minimum touch target on the dock, 64 dp elsewhere.
7. RHD ergonomics: India is right-hand drive, the screen sits to the driver's left, so the nearest edge is the RIGHT edge. Dock = vertical rail on the right; primary actions right-biased. Setting to mirror for LHD.

## 3b. Final design pass (supersedes the numbers above where they differ)

Built as a navigable static site: `docs/design/site/` (open `index.html` via `tools/design.sh serve`, see `docs/design/README.md`). 21 screens at 1280x800 plus design-system, components, specs and a clickable prototype.

- Text floor: 18 px for everything a driver must read. One exception: 16 px JetBrains Mono for non-critical provenance captions and ids.
- cobalt-lt (#3D6BFF) is 4.3:1 on cards (4.0:1 on surface-2), so it is for icons and graphics, or text of 24 px and larger. Small text uses text (#EAF0FF) or dim (#8190B8, 6.0:1 on cards).
- Chamfer is 14 px on cards, 12 px on buttons. Dock is 112 px wide, 8 slots of about 93 px, on the right edge.
- Warning = filled lime block with midnight text, pulsing at 1 Hz. Lime is therefore not used for "normal on" states on the Car screen (those are white text); it marks deviations, selection and live highs.
- Gear, fuel use, range and consumption are estimates and are labelled EST. Fields the car may never send are hidden, never shown as zero.
- Tach lime zone starts at 4,500 rpm, redline 6,000, scale 7,000, shift light from 5,200 (all editable in Settings > Vehicle).
- Owner confirmed the font reading of the brief ("it's right"), though the wording was ambiguous. Bundled fonts are OFL: Big Shoulders Display, Space Grotesk, JetBrains Mono.

## 3c. Ford theme (default since the owner asked for a Ford look)

Two themes share one token set (`docs/design/site/assets/ui.css` :root) and the Ford theme overrides it (`theme-ford.css`, active when `<html data-theme="ford">`). Switch with the Ford / Cockpit buttons on any page, or `?theme=ford|cockpit`. The choice is remembered in localStorage.

| token | Cockpit | Ford |
|-------|---------|------|
| background | #05070D | #050A14 midnight blue |
| structure (`--cobalt`) | #2457FF | #2B72FF Ford blue |
| icons (`--cobalt-lt`) | #3D6BFF | #6AA6FF sky blue |
| live highlight (`--lime`) | #C8FF00 lime | #5CD8FF ice cyan |
| selected / primary fill (`--accent`) | lime | #1F63F0 with white text (5.1:1) |
| warning (`--warn`) | lime block | #FFB81C amber block with dark text (10.7:1) |
| display / UI type | Big Shoulders Display / Space Grotesk | Barlow Condensed / Barlow (OFL stand-ins for the proprietary FordAntenna) |
| shapes | 14 px chamfer, skewed segments | 24 px rounded glass, pill buttons, straight segments |

Ford rules: speed is white (primary reading); cyan only for live values and connected links; amber is the only alarm colour and always comes with an icon and words; no red. Sentence case, no tracked all-caps. The Blue Oval (Wikimedia flat vector, navy lifted to #08399A) appears once per screen: in the Home header lockup next to the model name, on Standby, and in the boot animation. The status bar carries no logo (one mark per screen; the status bar is already dense). It is a Ford trademark: personal use on the owner's own car only, never publish the site or app with it.

Motion (Ford only): screen enter 460 ms ease-out-expo with 38 ms card stagger; press scale 0.96 in 120 ms; ambient light drifts over 16 s; boot sequence about 4 s (oval scales in, ring sweeps clockwise via a conic mask, script wipes in, sheen crosses, "Welcome" rises, load bar). All of it is transform and opacity only. See docs/PERF.md for the smoothness rules and tiers.

Any new colour in a screen must be a token (`var(--lime)` etc., also inside inline SVG attributes, which accept `var()` in Chrome and Android WebView 120+). Hard-coded hex breaks the theme switch.

## 3e. Dial, the default look (24 December 2026)

The owner found the look machine-made: bold wide type, boxes round everything, glow and gradients. Dial answers each:

- **Type:** Fira Sans Condensed for words, Extra Condensed for numbers and titles, medium weight. A humanist face: MIT's driving study found such
  faces read in 12.2 % less glance time for men (no difference for women). Main text is 32 sp class, secondary 21 to 24, never bold for effect.
- **Surface:** warm near-black, one orange, warm white. Orange marks where you are (dock, list) and the one main button; a selected chip or
  switch is filled with the text colour. Amber stays for warnings.
- **No boxes round readings:** on Home and Drive they lie on the background between hairlines. Cards are flat, corners 4 to 8.
- **No glow, no gradient** (Meg's own light line aside). Meg's panel is as high as her words and covers no more.
- **Settings:** nine pages, not twelve. Meg's notes and Screen control are inside Meg, Your pictures inside Display, with an arrow back.

## 3f. Skins: looks that change more than colours

`Palette.skin` (`ui/theme/Skin.kt`) can replace, each on its own: the shape of cards, keys and bars (`SkinShape`), the lettering of big words and
numbers (`font`, from 30 sp up; small print keeps Fira Sans), the icon family (`icons`, filled shapes on a 24 grid), the drawings (`art`) and the
picture that fills Home (`scene`). A look that is light by day names its `night`; every other look is its own colours, dimmed.

- **Drawn worlds** (`ui/theme/worlds/`, one file each; sources and drawing rules in `art/<theme>/NOTES.md`): Highway, Ukiyo, Neon Rain, Arcana,
  Shan Shui, Natsu, Starlite, Four Colour, Timberline, Monsoon, Jantar, Konkan, Hedgerow, Vitrail and Night Post. Each has 22 drawings of its own:
  an emblem, three figures, a start-up picture before and after, a dial face with its needle, scenery, a corner, a border strip, six badges that
  stand for icons, and Meg as a creature of that world in four moods. Every one follows a craft (woodblock, lino, enamel, leaded glass,
  lithograph, gouache), never a studio's or an artist's own characters. New drawings must stay original to this project.
- **Museum pictures** (`worlds/Masters.kt`): real works from open collections and one photograph by the Webb telescope, with colours taken from
  each and plain glass cards (`Plate`). Credits are in `NOTICE.md` and `art/masters/credits.md`.
- **My picture** (`ui/theme/OwnLook.kt`): any picture the driver picks, or shares into Cockpit from a browser or gallery (`PictureShareActivity`),
  becomes a look: a wide one fills Home, an upright one stands as a poster over its own blur, and the colours come from its hues.

**Home on a picture** (`ui/theme/Scene.kt`, `ui/screens/HomeOnScene.kt`). Pictures are 1600 x 1000, in two layers: the world, and the hero, who
comes forward once when Home opens. Three layouts say where the hero is and so where words may stand: *Leap* (hero in the middle, dial top right),
*Halo* (hero inside the rev counter, which runs between the two layers), *Vista* (speed in the sky, everything to press along the foot). The app
darkens the places words stand (`shades`), so a label keeps 4.5:1 over any picture; on a display wider than 16:10 the world goes on at both sides,
mirrored and fading. Standby shows the same picture with a small clock at its foot; other screens have it at 20 % behind them.

**Standby** has two faces: by day the look's scene goes on behind the clock; from 20:00 to 06:00 it is the quiet picture of the same world
asleep, and where that drawing has a free moon (`SkinArt.Figures.moon`) it is in tonight's phase (`data/Moon.kt`, from the date alone).

**Postcards** (Trips > a drive > Postcard, `ui/screens/TripPostcard.kt`): the look's picture, the drive's name and sums, and a road whose hills
are how fast the car went, with its stops at the place on the road where they happened. What was not recorded is left out (`data/TripStory.kt`).

**Rules.** One main colour per look; the warning colour is used for warnings only. Data, text and icon contrast is checked for every look by day and
night (`PaletteContrastTest`). Digits stand on the line; where a face has old-style digits its lining ones are used. Drawings are decoded off the
main thread; only the look in use is kept in memory (about 40 MB).

**Your pictures** (Settings > Display) puts the driver's own image on Home's empty music card, faintly behind Drive (18 %, so labels keep 4.5:1
over a white photo) and beside the standby clock, in every theme. Files stay in the app's private storage (`ui/theme/OwnPictures.kt`).

## 3d. Review spec v2 (what the design critique loop checks)

The numbered rules S1-S8 in `docs/design/critique/REVIEW-PROMPT.md` are the contract every screen is reviewed against; objective items (text >= 18 px, touch targets >= 56 px, gaps of 12 or 24 px, one logo, no overflow) are measured by `tools/design.sh probeall` and `qaall`, not judged by eye. Colour roles: white = measured values and titles; dim = labels and units; ice-cyan = data fills, chart lines, links, live/armed indicators and Peak/Best callouts; Ford blue = structure, inactive segments, primary buttons and selected controls; amber = warnings and limits only.

## 4. Screen sketches (1280x800)

Drive: tach arc 270 degrees, cobalt track, lime progress after the threshold (default 4500 rpm), shift-light segments across the top; centre speed numerals (lime); right column: boost bar (vacuum = cobalt segments below zero, positive boost = lime segments), coolant, intake, battery, fuel as segmented tiles; bottom strip: trip km / avg / max / max boost / 0-100 timer.
Home: left 60% context card (Now Playing or last app), right 40% three live vitals; right-edge dock rail: Maps, Media, Phone, Drive, Apps, Settings.
Car (new, from Canbox): top-down car with door/trunk state (lime = open), A/C state and set temps, parking-radar arcs, outside temperature, steering-key echo for debugging.
