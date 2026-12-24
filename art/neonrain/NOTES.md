# Neon Rain: a hillside city by the river, just after the rain

Picker line (40 characters): **Lit signs and wet streets after the rain**

Medium: scroll-comic digital drawing. A thin dark ink line a little heavier below and to the right, two flat tones per colour, one hard rim of light from
a coral or amber sign. The one strong idea: every light meets wet ground and is **cut into blades**, thin slices with pointed ends that loosen toward the viewer.
Glow is a flat lighter shape, never a blur. Signs are blank.

## Palette (dark)
| role | hex | what |
|---|---|---|
| bg | #0D0E22 | ink navy, the wet street |
| s1 | #1A1735 | card |
| s2 | #282148 | raised: keys, rows |
| s3 | #472C66 | pressed or selected |
| text | #FFF2E4 | warm white |
| dim | #C6B6D0 | labels |
| blue | #6672D6 | structure: ticks, rules |
| sky | #FFBFAE | icons, warm glass |
| cyan | #5CE0B6 | data fill, mint |
| accent | #FF6078 | the one main colour, coral-pink |
| onAccent | #2B0413 | on accent |
| warn | #FFE05A | lemon |
| onWarn | #241A00 | on warn |
| hair | #FFF2E4 | outline, alpha 0.16 (#29FFF2E4) |

Extra for code: ink #080818, idle rim tube #54479A, unlit tube #47306E, dial track #33285E, mint core #C8FBE4, accent core #FFC9BE, accent lip #A32A55, warn core #FFFBE0, reflection on the street #33285E.

## Blade (used by card and bar)
From x0 to x1, top y, height h, m = y + h/2, L = x1 - x0:
`M x0 m C x0+.12L y-.17h, x1-.2L y-.17h, x1 m C x1-.2L y+1.17h, x0+.12L y+1.17h, x0 m Z`

## Card (460 x 200)
A sign box standing on a wet street. 1. round rect, radius 16, grown 1.5, ink. 2. round rect radius 16, s1. 3. an unlit tube along the left and top edge, one gap,
stroke 3, round caps, #54479A (accent when the card is active). 4. two blades under it, #33285E: x .16w to .86w at y h+4, 3 high, 90 %; x .3w to .66w at y h+8.5, 2.4 high, 60 %. Leave 14 between rows of cards.

    fill: M16 0H444A16 16 0 0 1 460 16V184A16 16 0 0 1 444 200H16A16 16 0 0 1 0 184V16A16 16 0 0 1 16 0Z
    tube: M1.5 124V16Q1.5 1.5 16 1.5H202M216 1.5H228          (general: up from .62h, right to .44w, gap 14, a last 12)

corner.svg goes on ONE large card per screen, at 58 to 64 px, and hides that card's own tube corner.

## Key (180 x 56)
Round rect radius 15 in the lip colour (ink; #A32A55 on accent), the face over it 5 shorter, then a glint with one gap, stroke 2.6.
Idle face s2, glint #54479A. Main action: accent, glint #FFC9BE, words onAccent. Pressed: the face moves down 4 and turns s3 (accent stays accent). Selected: accent.

    face:  M15 0H165A15 15 0 0 1 180 15V36A15 15 0 0 1 165 51H15A15 15 0 0 1 0 36V15A15 15 0 0 1 15 0Z
    glint: M15 4H90M99 4H105

## Bar (300 x 20)
All strokes with round caps on y 6; a = lit length = width x value, at least 10.

    ink under it:  M5 6H(a-5)   13 wide  #080818
    lit tube:      M5 6H(a-5)   10 wide  cyan (accent or warn when it means that)
    core:          M7 4.6H(a-9) 2.6 wide mint core
    unlit rest:    M(a+13) 6H295 6 wide  #47306E          the gap between them marks the value
    reflection:    blade .04a to .98a at y 14, 2.6 high, 55 %; blade .2a to .8a at y 18, 2 high, 30 %; same colour as the tube

## Typeface
**M PLUS Rounded 1c** (Google Fonts, SIL Open Font License), ExtraBold for speed and big numbers, Bold for titles: one weight, round ends, open numerals, like bent glass. Second choice Varela Round.
Not installed on this machine: mock.png uses Inter, so check widths.

## Placing
- needle.svg: **150** units long on the 700 dial, tip on radius 322, drawn over the band.
- The band: 16 wide on radius 310, cyan with a 3 wide mint core at radius 313; track #33285E. Houses stand on radius 322, only the dim reflections pass behind numerals and ticks.
- border.svg: 240 x 16 under the header, full size or 10 high.
- hero.svg bleeds off right and bottom, corners follow the card. wide.svg fills its rectangle. standby.svg bleeds right and bottom, its left edge is free.
- boot_a to boot_b: one short flicker (b, a, b, about 90 ms each) before the cross-fade suits a tube coming on.
- Icons: 2.2 wide tube on a 24 grid, corners bent not cut, closed shapes have one gap, low on the left. Rows of dots are the only solids.
- All art is made by gen/*.py (`python3 gen/<name>.py`); check with `python3 check.py`.
