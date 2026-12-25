# HEDGEROW: a lithographed evening in the lanes

Theme picker line: **Lanes at dusk, a lit pub, rain on the hills** (43 characters)

Medium: the flat-ink stone lithograph of the 1930s British travel poster, taken as a craft and not from any one sheet. No outlines. Every form is turned by one
lighter plane towards the low sun (upper left) and one darker plane away from it, long shadows run to the right, small detail is cut like a wood
engraving: strokes that enter as a hair and leave blunt. Dark theme only.

## Palette
| role | hex | use |
|---|---|---|
| bg | #0A1618 | page |
| s1 | #12292A | card |
| s2 | #1A3938 | raised, keys |
| s3 | #2A5450 | pressed or selected |
| text | #F6E9C6 | words and figures: buttermilk |
| dim | #B3C6B6 | labels |
| blue | #4E7C84 | structure, light plane of a card, fence |
| sky | #A9CFC6 | icons, light plane of a key |
| cyan | #8FD3CB | data fill: duck-egg |
| accent | #F2A93B | the one main colour: pub-window amber |
| onAccent | #1C1206 | on accent |
| warn | #FF7A62 | warning only: poppy |
| onWarn | #1F0805 | on warn |
| hair | #F5E6BC | at 18 %: outline or divider where one is needed |

Contrast on s1: text 12.6, dim 8.5, icons 9.0, data 9.0, accent 7.6, warn 6.0. onAccent on accent 9.2, onWarn on warn 7.5. `python3 check.py` proves it.

Art inks: blue-black #0A1618, bottle #14322D, dusk blue #1E3C48, moss #2F5842, sage #80995A, slate #4C7280, duck-egg #A6CDC4, buttermilk #F5E6BC, amber #F0A63A,
poppy #D2472D, umber #472B22, ash wood #AB7548.

## Card, key and bar
One idea: a sheet of flat ink with a single light plane, thick in the top left corner, running out to nothing along the top and down the left side. No outline.
- Card (w, h, r 12, k 4): fill s1, plane in blue at 90 %, shadow = the same sheet in #050C0D at 80 % moved 4 right, 5 down, hard edge.
- Key (r 10, k 3.5): fill s2, plane in sky at 55 %. Selected or main: fill accent, plane #FFE9B8 at 100 %, k 4.5, words onAccent. Pressed: fill s3, plane at 90 %, no
  shadow, moved 2 down.
- Plane formula: `M0 h-r V r A r r 0 0 1 r 0 H w-r L r+.6k k A r-.4k r-.4k 0 0 0 k r+.6k Z`
- Bar: a hedge grown along a fence. Pitch about 20 (w / round(w / 20)). Each lit unit is one two-headed bush in cyan with its light plane in white at 40 %; each unlit unit is
  one post 3 wide from 30 % of the height to the foot, with two rails 2 thick at 50 % and 80 %, all blue at 80 %. Red line or fault: lit bushes turn warn.

Card 460 x 200: `M12 0H448A12 12 0 0 1 460 12V188A12 12 0 0 1 448 200H12A12 12 0 0 1 0 188V12A12 12 0 0 1 12 0Z`
its plane: `M0 188V12A12 12 0 0 1 12 0H448L14.4 4A10.4 10.4 0 0 0 4 14.4Z`

Key 180 x 56: `M10 0H170A10 10 0 0 1 180 10V46A10 10 0 0 1 170 56H10A10 10 0 0 1 0 46V10A10 10 0 0 1 10 0Z`
its plane: `M0 46V10A10 10 0 0 1 10 0H170L12.1 3.5A8.6 8.6 0 0 0 3.5 12.1Z`

Bar 300 x 20, 15 units, lit unit at x 0 (move by 20): `M0 20V12.4A5.5 5.5 0 0 1 7 4.8A6.6 6.6 0 0 1 19.2 10V20Z`
its plane: `M0 20V12.4A5.5 5.5 0 0 1 7 4.8A6.6 6.6 0 0 1 14 0.4A9 9 0 0 0 8 9.2A8 8 0 0 0 3.6 20Z`
unlit unit: `M8.5 20V6h3V20Z`, rails over the whole unlit part `M x 10H300M x 16H300` stroke 2.

## Typeface
**Hammersmith One** (SIL Open Font License, Google Fonts): the British humanist sans of the period, wide open numerals. One weight, so use it for big words and numbers;
labels in Cabin (OFL). Neither was installed here: mock.png uses Barlow instead, and carries no Hammersmith numerals to judge.

## Dial and needle
- Rim outside radius 321: a parish standing on the edge of the world (cottages, gates, sheep, ricks, a mill, a lighthouse). Radius 200 to 266: field patchwork under the
  numerals, low contrast. Above the speed: a chalk hare of our own, bent to the curve. Unlit band: s2.
- Rim figures are free of the scale: they work with 0 to 6, 7 or 8.
- Needle: an ash walking stick, ferrule up. Length on the 700 dial: **150**, tip at radius 318, shaft about 6 wide.

## Pictures
- hero.svg bleeds off right and bottom, set it flush in the corner; its left fifth is empty at the top and thin at the bottom. No picture needs a frame except wide.svg, a full sheet.
- meg: hedgehog. idle on all fours, listen upright with the nose to the wind, think curled in a ball with dandelion seeds, talk with the head up and jaws open.
- Icons: flat solids, square cut ends, one light plane cut out on the upper left of the largest mass. Even-odd. Art SVGs use fill-rule nonzero where engraved strokes overlap.
- border.svg repeats every 240: one long hedge with one gate. Show it at full strength.

## Rebuild
`work/*.py` (hero, wide, standby, boot, emblem, dial, needle, meg, badges, scenery, icons; shared tools in ink.py), `node work/page.cjs sheet|mock`.
