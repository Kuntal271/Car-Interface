# JANTAR: notes for the app

Theme picker line (41 characters): `Engraved brass under a wheeling night sky`

## Palette
| role | hex | what it is |
|---|---|---|
| bg | #070C1A | night, almost black |
| s1 | #0F1A33 | enamel plate (card) |
| s2 | #182748 | raised enamel (key) |
| s3 | #263B69 | pressed or selected enamel |
| text | #F7EFDA | ivory |
| dim | #A9B6D3 | labels |
| blue | #3F5E9E | structure: unlit divisions, rails |
| sky | #E3BC69 | icons: polished brass |
| cyan | #86B9F2 | data fill: blued steel |
| accent | #F2542D | vermilion, the one main colour |
| onAccent | #160905 | |
| warn | #FFE45C | sulphur yellow |
| onWarn | #1A1503 | |
| hair | #C99C4E at 42 % | brass outline |

Brass tones inside the art: #4A371C #80602E #BC8E42 #E3BC69 #FBE9B8. Vermilion shade and light: #A12E17 #FFB08A. Keep vermilion for the one
thing to press, the selected tab, and stars; never for data or warnings.

## The hand
Everything is cut with a burin: lines swell and end in a point, scales are divided in 5 and 10, corners are mitred or stepped in by a quarter circle.
No rounded rectangles, no blur, no gradient, no drop shadow.

## Card (460 x 200): an enamel plate with stepped corners
Fill s1, outline `hair` 1.6 px. Each corner is a quarter circle cut INTO the plate, radius 19 on cards with ornament, 11 on small cards:
`M19 0 H441 A19 19 0 0 0 460 19 V181 A19 19 0 0 0 441 200 H19 A19 19 0 0 0 0 181 V19 A19 19 0 0 0 19 0 Z`
corner.svg goes at (-4,-4) of the card and mirrored at the top right: its arc lies on the notch and its star stands in the bay, outside the plate.
Use it on the one or two largest cards of a screen, top corners only; small cards keep the bare notch. border.svg runs under the top bar at 55 %.

## Key (180 x 56): a chamfered plate with one engraved groove
`M12 0 H168 L180 12 V44 L168 56 H12 L0 44 V12 Z`, fill s2, outline `hair` 1.6 px at 60 %.
Groove along foot and right side only: `M16 50.5 H165.5 L174.5 41.5 V16`, stroke 1.8 px, `hair` at 55 %.
Main key and selected tab: fill accent, no outline, groove onAccent at 55 %, label and icon onAccent. Selected but not main: fill s3, outline sky 2.2 px.
Pressed: fill s3 and the groove moves to the top and left side.

## Bar (300 x 20): a divided scale
Base line full width at the foot, 2 px, `hair` at 60 %. Unlit: only divisions, every 10 px, 2 px wide, colour blue, 40 % high, each fifth 80 % high.
Lit: solid cyan from 20 % height to the foot, with one cut 1.8 px in s1 at 70 % along 72 % of the height.
Where lit meets unlit stands a brass index, 8 px wide, 3 px above the bar, roof-shaped top, fill sky, 1.5 px s1 edge:
`M{x} -3 l4 4 v21 h-8 v-21 z`.

## Dial
Unlit band #1C2B52, lit band cyan, ticks and numerals text, red zone accent. needle.svg at length 170, tip at radius 344 (as Night Post's staff).
Star pointers stand midway between numerals 0..7 only: with another scale they may touch a numeral. The needle is brass with a vermilion tip.

## Used sizes the lines were cut for
hero 278 wide, wide 440 and up, standby 540, dial 500 and up, badges 40, emblem 58, companion 48 (big forms) and 130 (scale cuts).
Below those sizes the finest cuts close up, by design into the brass, not into noise.

## Files
Sources: eng.py (the burin), eng3.py (camera), one script per drawing; `python3 check.py` proves the set, `node mock.cjs 2` makes sheet.png and mock.png.
SVG paths are nonzero fill; every `d` is under 32 KB, so each can become an Android vector drawable. icons.json paths work even-odd.
