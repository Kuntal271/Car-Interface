# Ukiyo: a snowy post road, cut in wood and printed

Picker line (43 characters): **Woodblock snow on the lantern-lit post road**

Medium: multi-block woodcut. A key block in near-black indigo whose lines swell and thin; flat pigments; tone only in 2 to 4 flat steps, never a gradient; thin level grain lines
cut out of large areas; snow, wind and highlights left as white paper. Printed areas run out to the left in long dry strips instead of fading.
One story runs through the pictures: the traveller crosses the bridge (hero), reaches the town (wide), and hat and kettle are inside the inn (standby). The emblem is a lantern
that has borrowed the hat.

## Palette (dark)
| role | hex | what |
|---|---|---|
| bg | #0A1630 | night, Prussian indigo at full strength |
| s1 | #122549 | card |
| s2 | #1C3764 | raised: keys, rows |
| s3 | #2A4E82 | pressed or selected |
| text | #F6EEDC | bare paper |
| dim | #AEBFD2 | labels |
| blue | #5585B5 | structure: rules, unlit bar, ticks |
| sky | #C3D3DF | icons |
| cyan | #A8D8C2 | data fill, pale celadon |
| accent | #F0733A | persimmon, the one main colour |
| onAccent | #1A0B06 | |
| warn | #F4C534 | ochre yellow, kept for warnings |
| onWarn | #1C1403 | |
| hair | #5585B5 at 35 % (#595585B5) | outline |

Art inks for code: key block #071024, snow #F3EBDA, snow shade #B4C7D4, card bands #24477A and #1A3562, card grain #25467C, accent shadow #8E3418.

## One formula for every block
`d(i) = fract(sin(seed * 12.9898 + i * 78.233) * 43758.5453) * 2 - 1`: the hand's drift, fixed per card by its seed.
`block(w,h)`: a rectangle with corners cut at c = 4, one or two extra points per edge at 34 % and 71 % (top), 45 % (right), 62 % and 27 % (bottom), 55 % (left), every point moved by 1.2 * d(i)
across its edge. Straight lines only. Code: ui.py.

### Card (460 x 200)
1. `block` in #071024 moved 2,3 (the key block printed a little out of register), 2. `block` in s1, 3. two flat strips along the top edge, #24477A to y 8 and #1A3562 to y 15 (stepped tone, does not
scale with the card), 4. three grain lines 1.4 wide, #25467C, 12 px from the right edge at h-26, h-19, h-12, lengths 34, 24 and 13 % of w, 5. `block` outline #071024, 2.4 wide.

    M5.0 0.0L156.4 0.6L326.6 -1.0L455.8 0.0L460.0 4.8L459.2 90.0L460.0 196.8L455.1 200.0L285.2 201.1L124.2 199.5L4.7 200.0L0.0 194.8L-0.6 110.0L0.0 4.4Z

### Key (180 x 56)
`block` in #071024 moved 1,4, then `block` in s2 with a 2.2 outline #071024 and one cut line in blue, 1.6 wide, from 6,3.5 to 60 % of w.
Main action: fill accent, shadow #8E3418, and **snow lying on the top edge** from 4 to 72 % of w (humps 26 wide, 7 high, #F3EBDA). Pressed: the block moves 1,4 on to its shadow, fill s3, and the snow drops off.
Selected: fill s3 with a 5 px accent strip at the left edge.

    M4.1 0.0L61.2 -0.1L127.8 -0.4L177.0 0.0L180.0 2.9L180.7 25.2L180.0 50.9L176.1 56.0L111.6 55.4L48.6 56.0L4.8 56.0L0.0 52.5L1.2 30.8L0.0 4.0Z

### Bar (300 x 20)
Lit: a flat strip, right end slanted 8 px, `M2 0 L e+4 .6 L e-4 h L1 h L0 h/2 Z` with e = w * value, crossed every 30 px (first at 26) by the white cut the icons have:
`M x+4.2 -.5 L x+6 -.5 L x-1.6 .8h Z` in s1. Unlit: three level grain lines in blue at 70 %, 1.6 wide, at 25, 50 and 75 % of h, starting at e+6, e+9, e+12. Warning: lit part in warn.

## Dial
Lacquer tray: rim outside radius 322, stepped bands to 206, calm well inside 202. The gold pine-needle pairs sit every 10 degrees at radius 323 to 340 with a single short needle between,
so any scale fits. Band unlit: #0B1830 at 80 %. Needle: writing brush, **length 168** on the 700 dial, tip at radius 318, turning about the centre.

## Pictures
hero bleeds off right and bottom: set it flush in the card's bottom right corner. standby bleeds off the right edge. wide is a whole print with its own edge.

## Icons
Seal-carver's hand: 2.8 strokes flaring at the ends, corners knocked off, edges chipped, one slash each falling from upper right to lower left. Even-odd, two decimals.

## Type
Big words and numbers: **Kaisei Tokumin**, ExtraBold (Google Fonts, SIL Open Font License); labels stay in the app's sans. mock.png shows a stand-in serif, the font is not installed here.
Subset it to Latin before bundling, the full file carries Japanese.

## Motion hints
Boot: the screen slides open, a to b (the pine and the moon are already there as shadows on the paper). Companion: idle is folded shut, listening unfolds the neck, talking opens both wings.

## Rebuild
hero, wide, standby, boot, emblem, dial, chick, badges, strips, icons (.py); shared tools block.py, scenery.py, heron.py, ui.py. Then check.py, sheet.py, mock.py.
