# VITRAIL: notes for the app

Name on Home: **Vitrail**. Theme picker line (42 characters): `Leaded glass: garden and road by moonlight`

## Palette
| role | hex | what it is |
|---|---|---|
| bg | #070912 | the lead before dawn |
| s1 | #14172F | dark violet glass (card) |
| s2 | #1F2348 | the pane above it (key) |
| s3 | #313878 | pressed or selected pane |
| text | #F6F1E2 | opal white |
| dim | #ABB0D6 | labels |
| blue | #5159B8 | structure, rails |
| sky | #C6B4FF | icons: wisteria |
| cyan | #6FE3E1 | data fill: water glass |
| accent | #FF8BA5 | gold-rose glass, the one main colour |
| onAccent | #22060F | |
| warn | #FFBE2E | silver stain yellow |
| onWarn | #1C1202 | |
| hair | #5159B8 at 60 % | light on the outer edge of the lead |

Extra flat tones: lead #04060D, card streak #191D3A, key streak #262B57, accent streak #FFA9BA, lit wisp #A8F2EC, unlit #2C3268. Rose is for the one thing to press and
the selected tab. Straw and apricot live only inside pictures; saturated yellow is kept for warnings.

## The hand
Every shape is its own pane. Dark lead stays between panes and swells where leads meet, because each pane's corners are ground round. Inside a pane: one flat tone, one
darker band on a side, one or two pointed pale wisps along the pull of the glass. No gradient: light is a pale pane next to a dark one.

## Card (460 x 200)
Rounded pane, two corners soft (a = 26: top left, bottom right), two tight (b = 14): `M a 0 H w-b Q w 0 w b V h-a Q w h w-a h H b Q 0 h 0 h-b V a Q 0 0 a 0 Z`
460 x 200: `M26 0H446Q460 0 460 14V174Q460 200 434 200H14Q0 200 0 186V26Q0 0 26 0Z`
Draw in this order: stroke `hair` 7 px, fill s1, stroke lead 4 px, then clipped inside the streak #191D3A: `M0 .7h C .3w .52h .55w .98h w .66h V h H 0 Z`.
corner.svg at (-3,-3), mirrored at the top right, on one or two large cards only. Leave the right one out where hero.svg shows.

## Key (180 x 56)
Same formula with a = 16, b = 10, fill s2, lead 3 px, hair 5.6 px at 50 %. Streak at the top #262B57: `M0 .42h C .3w .2h .6w .62h w .3h V0 H0 Z`.
Main key and selected tab: fill accent, streak #FFA9BA, no hair, icon and label onAccent. Selected but not main: fill s3, 2 px sky edge. Pressed: fill s3 and the
streak flips to the foot.

## Bar (300 x 20)
Repeated panes leaning like reeds. Pitch u = .75 h, slant .2 h: `M x+.2h 1.5 h u-6 l -.2h h-3 h -(u-6) z`, stroke 3 px of the same colour, round joins. Lit cyan, every
fourth lit pane #A8F2EC, unlit #2C3268. Rounded to whole panes; the reading beside it carries the exact value.

## Dial
Unlit band #252A5C, lit band cyan, ticks and numerals text, red zone warn. Leaves behind the numerals are quiet; jewels sit outside radius 325, so any scale fits.
needle.svg at length 150 (range 140 to 160), tip at radius 316, pointing outwards.

## Typeface
Display (big words and numbers): **El Messiri**, Bold (Google Fonts, SIL Open Font License): strokes that swell like lead, wide open numerals. Not on this machine and so not
tried here: check the numerals first. mock.png and sheet.png use Philosopher Bold, which the app already ships and which works as it is with `lnum` set. Labels: the app's sans.

## Companion
idle perched, listen wings half open with crest up, think in the diving pose, talk head thrown back and bill open with three notes of glass. Same twig in all four.

## Files
Sources in gen/: glass.py (the bench: cutting, leading, streaks, curve fitting), flora.py, one script per drawing. `python3 gen/check.py` proves the set, `node gen/mock.cjs`
makes sheet.png and mock.png. Path data is one decimal, each `d` under 32 KB, fills nonzero; icons.json also works even-odd.
