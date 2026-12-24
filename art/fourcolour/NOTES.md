# FOUR COLOUR

Theme picker line: A night courier above an inked city

Medium: the newsstand comic page as a printing craft. The four process inks do the four jobs of the screen: **cyan = data, magenta = the main colour,
yellow = warning, black = ground.** Brush line is thin toward the light (upper left) and heavy lower right; flat colour sits a hair off register, so a sliver of
paper shows on the lit edge; the second tone is coarse 45 degree dots; shadows are solid black.

## Palette
| role | hex | use |
|---|---|---|
| bg | #0B0F22 | ground, blue-black ink |
| s1 | #161C36 | card |
| s2 | #222B52 | raised |
| s3 | #33407A | pressed, selected, unlit band |
| text | #FFF3D6 | words, newsprint cream |
| dim | #B7C0DC | labels |
| blue | #4C74D6 | structure |
| sky | #9BE3F5 | icons |
| cyan | #35C9EE | data fill (process cyan) |
| accent | #FF4C9A | the one main colour (process magenta) |
| onAccent | #22031A | on accent |
| warn | #FFD21F | warning (process yellow): keep yellow for this in the UI |
| onWarn | #1E1600 | on warn |
| hair | #FFF3D6 | outline, alpha 0.34 (#57FFF3D6) |

Support: ink shadow under cards and keys #05070F, highlight on accent #FFC2DD, unlit dot #5A68A6, coat teal #12938F / #0A5C68, deep magenta #B51E6E, tan #D98A3A.

## Shapes (code for any size: work/shapes.cjs)
**Card**: a panel cut slightly out of square. `M2 0L{w} 3L{w-3} {h}L0 {h-3}Z`. First the same path moved (5, 6) in ink shadow, then fill s1, then stroke hair 2 wide. 460 x 200:
`M2 0L460 3L457 200L0 197Z`

**Key**: a panel leaning forward. `M7 0L{w} 2L{w-7} {h}L0 {h-3}Z`, same path moved (4, 5) in ink shadow; fill s2, pressed or selected s3, primary accent with onAccent words. 180 x 56:
`M7 0L180 2L173 56L0 53Z`
One highlight wedge (blue on s2/s3, #FFC2DD on accent): `M11.5 5L{.42w} 5.8L12 9L8.4 {.62h}Z`, 180 x 56: `M11.5 5L75.6 5.8L12 9L8.4 34.7Z`

**Bar**: a row of halftone dots. count = round(w / h), pitch s = w / count, dot i centred at s(i + 0.5). Unlit: radius 0.19 h in #5A68A6. Lit: radius 0.48 h in cyan.
The dot being filled grows: radius h(0.19 + 0.29 sqrt(part)). Same as two dotted strokes with round caps. 300 x 20 at 62 %:
lit `M0.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM20.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM40.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM60.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM80.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM100.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM120.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM140.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM160.4 10a9.6 9.6 0 1 0 19.2 0a9.6 9.6 0 1 0 -19.2 0ZM183 10a7 7 0 1 0 14 0a7 7 0 1 0 -14 0Z`
unlit `M186.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0ZM206.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0ZM226.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0ZM246.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0ZM266.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0ZM286.2 10a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0Z`

## Type
Big words and numbers: **Paytone One** (Google Fonts, SIL Open Font License): one heavy, open, upright weight, reads at a glance. Labels stay in the app's sans.
The mock uses a stand-in, the font is not installed here.

## Placing
- needle.svg: 160 units long on the 700 dial (scale 0.4), tip at radius 320, the band's outer edge.
- dial.svg: burst points live outside radius 325, the inner burst edge between 199 and 219; nothing is tied to numeral positions, so 0 to 6 or 0 to 8 is safe.
- hero.svg: flush right and bottom; at 256 px wide it fills a 296 px high card, clip at the card's edge.
- corner.svg: top left only, at 64 px, on ONE large card per screen. All four corners is too much.
- border.svg: the printer's colour bar with register marks, 8 px high at about 75 %, period 240.
- tone.svg at 16 %, scene.svg at 50 %.
- Badges and companion carry their own cream cut-out edge: use them straight on bg, s1 or s2.
- Dots are zero-length strokes with round caps (h.1): renderers must honour stroke-linecap round.
- Icons: filled, even-odd. A stroke starts heavy and leaves light, straight sides bow out a touch, one highlight cut from the upper left per icon.
