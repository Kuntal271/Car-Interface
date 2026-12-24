# KONKAN: hand-pulled screen print of the coast road

Theme picker line: **Red cliffs, coconut palms, a sea breeze** (39 characters)

## Palettes
| role | day | night | use |
|---|---|---|---|
| bg | #E3D3AE | #0C1D2E | page |
| s1 | #F0E2C2 | #17334C | card |
| s2 | #E6D4A9 | #1F4059 | raised, keys |
| s3 | #D9C28D | #284F69 | pressed or selected |
| text | #14202B | #F6EBD3 | words and figures |
| dim | #474334 | #BCCBC8 | labels |
| blue | #1D4A63 | #5E93AE | structure, printed shadow |
| sky | #1F5A66 | #A5D3C6 | icons |
| cyan | #1B665A | #6CCBB0 | data fill |
| accent | #A93419 | #F58F68 | the one main colour: laterite |
| onAccent | #FBF1DC | #1A0F0A | on accent |
| warn | #96124F | #FFCB45 | day: kokum purple, an ink kept only for warnings; night: lamp yellow |
| onWarn | #FFF3E0 | #1C1404 | on warn |
| hair | #14202B at 22 % | #F1E3C3 at 20 % | outline |

Art inks (same in both): paper #F1E3C3, yellow #EDAD2E, laterite #B53C22, sea #2F8A7B, ink blue #17324C. Overprints: orange #D2691F, leaf #5F7F2C,
bark #5A2A22, teal #14505C, maroon #6B2119.

## Contrast (work/pal.py)
```
day   text     on s1      12.9  need   10  ok
day   text     on bg      11.2  need   10  ok
day   text     on s2      11.3  need    8  ok
day   text     on s3       9.5  need    7  ok
day   dim      on s1       7.7  need  5.5  ok
day   dim      on s2       6.8  need  5.5  ok
day   dim      on bg       6.7  need  4.5  ok
day   cyan     on s1       5.3  need  4.5  ok
day   accent   on s1       5.1  need  4.5  ok
day   sky      on s1       6.0  need  4.5  ok
day   warn     on s1       6.6  need  4.5  ok
day   onAccent on accent   5.9  need  4.5  ok
day   onWarn   on warn     7.7  need  4.5  ok
day   warn vs accent: colour distance 43 (need 25) ok
day   warn vs cyan: colour distance 80 (need 25) ok
day   accent vs cyan: colour distance 83 (need 25) ok
day   bg luminance 0.66, s1 0.77
night text     on s1      11.0  need   10  ok
night text     on bg      14.4  need   10  ok
night text     on s2       9.2  need    8  ok
night text     on s3       7.4  need    7  ok
night dim      on s1       7.8  need  5.5  ok
night dim      on s2       6.5  need  5.5  ok
night dim      on bg      10.2  need  4.5  ok
night cyan     on s1       6.7  need  4.5  ok
night accent   on s1       5.6  need  4.5  ok
night sky      on s1       7.9  need  4.5  ok
night warn     on s1       8.6  need  4.5  ok
night onAccent on accent   8.1  need  4.5  ok
night onWarn   on warn    12.1  need  4.5  ok
night warn vs accent: colour distance 46 (need 25) ok
night warn vs cyan: colour distance 77 (need 25) ok
night accent vs cyan: colour distance 77 (need 25) ok
night bg luminance 0.01, s1 0.03
```

## Files that change at night
scene_night, tone_night, dial_night (asked for), and corner_night, border_night (brighter inks on the blue card). All other art carries its own
cream paper edge and is used unchanged on both cards. hero.svg bleeds off its right and bottom edges: set it flush into the card's bottom right.

## Card, key and bar
All are one shape, a block cut with a knife: four corners nicked at 45 degrees, one point in each long edge that drifts by up to 1.6, straight lines only.
`drift(i, seed) = fract(sin(seed * 12.9898 + i * 78.233) * 43758.5453) * 2 - 1`, so a card keeps its own cut each time it is drawn (work/shapes.py, `block`).
- Card: fill s1. Under it the same path in `blue` at 55 % (night 50 %), moved 3 right and 3.5 down: the second ink, out of register. No outline, no blur.
- Key: same block, fill s2, same shadow. Pressed: fill s3 and the shadow goes, the block moves 2 down. Selected: fill accent, words onAccent.
- Bar: laterite kerb stones. Pitch 20, gap 3; each lit stone is a slightly skewed four-sided block in cyan at full height; unlit stones are the same width, a third
  of the height, centred, dim at 45 %. Red line or fault: the lit stones turn warn.

Card 460 x 200: `M6.9 0.0L231.0 -0.5L454.3 0.0L460.0 4.1L461.0 110.0L460.0 191.5L454.4 200.0L236.1 200.1L6.1 200.0L0.0 194.4L0.7 80.0L0.0 8.6Z`

Key 180 x 56: `M8.0 0.0L93.9 0.1L174.3 0.0L180.0 4.9L179.0 30.8L180.0 47.7L174.4 56.0L72.6 55.6L5.6 56.0L0.0 50.4L1.6 22.4L0.0 6.3Z`

Bar 300 x 20 at 55 %, lit: `M-1.1 0.0L16.4 1.1L18.1 19.4L0.6 18.9ZM20.2 1.0L38.0 0.0L36.8 20.0L19.0 20.0ZM39.7 0.3L57.3 0.3L57.3 20.0L39.7 19.7ZM59.5 0.9L77.9 0.5L77.5 20.0L59.1 19.5ZM80.1 0.0L96.4 0.0L96.9 19.4L80.6 20.0ZM99.1 0.8L117.8 0.9L117.9 20.0L99.2 19.1ZM118.9 0.0L136.1 1.1L138.1 19.1L120.9 18.9ZM141.0 0.0L157.0 0.0L156.0 20.0L140.0 20.0Z`

unlit: `M159.3 6.8L177.0 6.9L177.7 13.2L160.0 12.8ZM179.8 6.8L197.0 6.8L197.2 13.2L180.0 13.1ZM201.2 6.8L217.0 6.8L215.8 13.2L200.0 13.8ZM219.3 6.8L237.0 6.9L237.7 13.2L220.0 12.9ZM240.1 6.8L257.0 7.0L256.9 13.2L240.0 13.2ZM261.1 6.8L277.0 6.6L275.9 13.2L260.0 13.7ZM281.0 6.8L297.0 6.6L296.0 13.2L280.0 13.7Z`

## Icons
Lino cuts: solid silhouettes, nicked corners, edges that drift, and exactly one gouge mark each, a sliver that enters fine and leaves blunt. Fill with sky, or text on keys.
Drawn even-odd, two decimals (one is too coarse on a 24 grid).

## Dial
Speed stands on the sun (day) or inside the moon's rim (night). Laterite kerb stones mark each numeral outside the band, frond spokes stand between numerals: pale behind
the figures, full ink past radius 321. Unlit band: dim at 35 %. Needle: outrigger paddle, tip up.

## Rebuild
`work/*.py` (hero, wide, standby, boot, badges, meg, emblem, dial, needle, scene, icons), shared tools in ink.py and parts.py. `python3 check.py` proves the set.
