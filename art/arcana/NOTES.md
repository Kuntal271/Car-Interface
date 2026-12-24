# ARCANA: notes for the app

Theme picker line (42 characters): `A night library that folds up into the sky`

## Palette
| role | hex | what it is |
|---|---|---|
| bg | #1A0D20 | deep plum night |
| s1 | #27162F | card |
| s2 | #35213F | key, raised |
| s3 | #503460 | pressed or selected |
| text | #F6EBD7 | vellum |
| dim | #C6B4CB | labels, pale lilac |
| blue | #3E7359 | structure: moss-emerald, unlit books, rails |
| sky | #D9AC52 | icons: old gold |
| cyan | #93DDB8 | data fill: pale mint |
| accent | #EE5675 | rose-red, the one main colour |
| onAccent | #22060F | |
| warn | #FFF13A | lemon yellow, always as a filled panel or with the Warn icon: the icons are old gold |
| onWarn | #1C1204 | |
| hair | #D9AC52 at 50 % | gilt outline |

In the art: ink #150919; gold leaf #6B4A1E #A87A2E #D9AC52 #F8E2A4; moss #263A22 #456230 #6C8C42 #A3BF68; emerald #0F3328 #1C5A44 #2F8562 #7CC8A0;
plum #24122C #341D40 #4C2D5A #71497F #A583B8, lilac #C5AADB #E6D7F1; vellum #8F7256 #C7A97F #EAD4AA #FBF0D8; rose #6E1836 #A92B4C #E8506F #FF9FA9.

## The hand
The old card printer's way: one even dark line for everything, flat jewel colours put on with a stencil that slipped a hair to the lower right, so a sliver of
colour shows outside the line. Gold is three flat tones (body, lit upper left edge, shaded lower right edge), sometimes with a hard diagonal glint. No gradient, no blur, no shadow.
Leaves have ogee sides and a point. Page lines are plain strokes, never letters.

## Type
Display (big words, numbers, key labels): **Young Serif** (Google Fonts, SIL OFL), one weight. Its default figures hang below the line, so
set `fontFeatureSettings = "lnum, tnum"` (`"'lnum' 1, 'tnum' 1"`) or bake those figures in as default when subsetting. Labels and small text: the app's plain sans (Fira Sans Medium in the mock).

## Card (460 x 200): a playing card
Round corners 14, fill s1, outline hair 1.5 px, and a second line inside, 5 px in, radius 10, 1 px, hair colour at 20 %:
`M14 0H446A14 14 0 0 1 460 14V186A14 14 0 0 1 446 200H14A14 14 0 0 1 0 186V14A14 14 0 0 1 14 0Z`
`M15 5H445A10 10 0 0 1 455 15V185A10 10 0 0 1 445 195H15A10 10 0 0 1 5 185V15A10 10 0 0 1 15 5Z`
Leave the inner line out where a picture bleeds to the edge. corner.svg (96 px) goes at (-7,-7) of the one or two largest cards, mirrored at the top right. border.svg runs under the top bar at 80 %.

## Key (180 x 56): a closed book on its side, spine to us
Straight top and foot, ends bowed out by b = 5: `M{b} 0H{w-b}Q{w+b} {h/2} {w-b} {h}H{b}Q{-b} {h/2} {b} 0Z`, here `M5 0H175Q185 28 175 56H5Q-5 28 5 0Z`.
Fill s2, outline hair 1.5 px. Two gilt bands at each end, 1.8 px, hair at 60 %, from 3 px below the top to 3 px above the foot, at k and k+5 from the end,
k = 5.5 % of the width, between 6 and 13 (below k = 8 set them 3.5 apart).
Main key and selected tab: fill accent, no outline, bands and label onAccent (bands 55 %). Selected but not main: fill s3, outline sky 2.2 px. Pressed: fill s3.

## Bar (300 x 20): a shelf that fills with books
Shelf: 2 px line at the foot, hair at 70 %. Books: n = round(w / 12), pitch u = w / n, each a rect of width u - 2, corner 1.5, foot 3 px above the bottom, height (h - 3) x f with f repeating
1, .82, .94, .74, .88. Lit: cyan, with a title mark (rect u - 6 wide, 1.6 high, 3 px below its top, s1 at 55 %; drop it when h < 13). Unlit: blue at 50 %.

## Dial
Unlit band #3A2A48, lit band cyan, ticks and numerals text, red zone accent. The moons in the outer wreath wax from new at rest to full at the end of the scale;
all ornaments stay outside radius 322 or below 216, so any scale fits. needle.svg: a long key with a rose point, **length 168, tip at radius 344**, 25 px wide there; its bow ends at radius 176, clear of the speed.

## Pictures
wide.svg works like a court card: turned upside down it is the same library, and the shelf road is one closed loop through both halves. It fills its whole frame, so fade or clip its edges on Media.
hero.svg bleeds off right and bottom, its lower left third is empty; at 262 wide it fits the 302 high music card without cutting the flock. standby.svg bleeds right and bottom.

## Used sizes
hero 262 to 280, wide 440 and up, standby 540, dial 500 and up, badges 40 and 96, emblem 58, companion 48 and 130.

## Files
key.py is the engine (ink, stencil, gold leaf), parts.py books, moths and vines, iso.py the folding shelves; one script per drawing.
`for f in hero wide standby meg emblem boot dial badges bits icons; do python3 $f.py; done`, `python3 check.py`, `node mock.cjs`. SVG fills are nonzero; icons.json is even-odd.
