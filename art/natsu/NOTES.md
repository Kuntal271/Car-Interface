# NATSU: poster-paint summer

Theme picker line: **Cloud towers, rice fields, one slow train** (41 characters). Name on Home: Natsu.

## Palettes
| role | day | night | use |
|---|---|---|---|
| bg | #D8CDA2 | #0E1838 | page: old straw matting |
| s1 | #E8DFBF | #1A2C52 | card |
| s2 | #DACFA4 | #233963 | raised, keys |
| s3 | #CBBD88 | #2D4776 | pressed or selected |
| text | #141B33 | #FBF0DC | words and figures |
| dim | #43442F | #BBC8DE | labels |
| blue | #2E5C86 | #6787C0 | structure, undercoat |
| sky | #1D5380 | #A6D0EC | icons |
| cyan | #0F6073 | #6CCFDA | data fill |
| accent | #B02D12 | #FF8A62 | the one main colour: sun-hot vermilion |
| onAccent | #FFF3DC | #200C08 | on accent |
| warn | #64249A | #FFD648 | day: morning-glory violet, kept for warnings; night: crossing-lamp yellow |
| onWarn | #FFF3DC | #1E1604 | on warn |
| hair | #141B33 at 20 % | #FBF0DC at 18 % | outline |

Paints (same in both): sky #1F63A8 #2F7FC0 #4F9DD0 #7DBBDB #CFE6E0, cloud #6F93BC #9DB6D2 #CBD4DE #F0E3D2 #FFF8EA, vermilion #D9401F, sunflower #F6B52C, leaf #24604A #3F8450 #74A746.

## Contrast (work/pal.py)
```
day   text     on s1      12.8  need   10  ok
day   text     on bg      10.7  need   10  ok
day   text     on s2      10.9  need    8  ok
day   text     on s3       9.1  need    7  ok
day   dim      on s1       7.5  need  5.5  ok
day   dim      on s2       6.4  need  5.5  ok
day   dim      on bg       6.3  need  4.5  ok
day   cyan     on s1       5.4  need  4.5  ok
day   accent   on s1       4.9  need  4.5  ok
day   sky      on s1       6.1  need  4.5  ok
day   warn     on s1       7.0  need  4.5  ok
day   onAccent on accent   5.9  need  4.5  ok
day   onWarn   on warn     8.5  need  4.5  ok
day   warn vs accent: colour distance 99 (need 25) ok
day   warn vs cyan: colour distance 75 (need 25) ok
day   accent vs cyan: colour distance 92 (need 25) ok
day   bg luminance 0.61, s1 0.74
night text     on s1      12.2  need   10  ok
night text     on bg      15.4  need   10  ok
night text     on s2      10.1  need    8  ok
night text     on s3       8.2  need    7  ok
night dim      on s1       8.1  need  5.5  ok
night dim      on s2       6.8  need  5.5  ok
night dim      on bg      10.3  need  4.5  ok
night cyan     on s1       7.6  need  4.5  ok
night accent   on s1       5.9  need  4.5  ok
night sky      on s1       8.4  need  4.5  ok
night warn     on s1       9.8  need  4.5  ok
night onAccent on accent   8.1  need  4.5  ok
night onWarn   on warn    12.8  need  4.5  ok
night warn vs accent: colour distance 54 (need 25) ok
night warn vs cyan: colour distance 90 (need 25) ok
night accent vs cyan: colour distance 87 (need 25) ok
night bg luminance 0.01, s1 0.03
```

## Files that change at night
scene_night, tone_night, dial_night, corner_night, border_night. All other art is used unchanged on both cards: the pictures are painted patches with torn brush edges, the
badges carry a lick of cream paint round them. hero.svg bleeds off right and bottom: set it flush into the card's bottom right corner and clip it to the card.

## Card, key and bar (work/shapes.py: `patch`, `lick`, `bar`)
`drift(i, seed) = fract(sin(seed * 12.9898 + i * 78.233) * 43758.5453) * 2 - 1`, so each card keeps its own hand.
- Card = one coat of a wide flat brush. Rounded rectangle, r = min(16, 0.26 h), drawn with quadratic curves; the long sides bow by drift * 3; the right side has one split
  about 4 deep where the bristles lifted. Fill s1. Under it the same path in `blue` at 42 % (night 34 %), moved 2 right and 4 down: the undercoat. On top, along the top edge, a 3 px
  lick of light that starts at the left corner and dries out after 35 to 75 % of the width: #FFF9E6 at 80 % (night s3 at 80 %). No outline, no blur.
- Key = the same patch, fill s2, with undercoat and lick. Pressed: fill s3, no undercoat, moved 2 down. Selected: fill accent, words onAccent, lick at 35 %.
- Bar = short slanted dabs, pitch 16, dab 74 % of the pitch, leaning right by 0.22 h, top left and bottom corners rounded. Lit: full height in cyan. Unlit: a small slanted
  touch 28 % of the pitch wide and 40 % high, centred, dim at 50 %. Red line or fault: lit dabs turn warn.

Card 460 x 200: `M16.0 0.0Q230.0 -0.3 444.0 -0.3Q460.0 0.0 460.8 16.0L461.0 97.8L456.0 100.6L461.5 102.6L459.1 184.0Q460.0 200.0 444.0 200.6Q230.0 197.1 16.0 200.0Q0.0 200.0 0.1 184.0Q-1.3 100.0 0.0 16.0Q0.0 0.0 16.0 0.0Z`

Its lick: `M16.0 1.2Q171.8 0.5 343.5 1.6L329.5 2.8L339.5 3.4Q171.8 3.6 12.0 4.6Z`

Key 180 x 56: `M14.6 0.0Q90.0 1.9 165.4 0.1Q180.0 0.0 180.8 14.6L181.0 26.9L176.1 29.6L181.5 31.6L179.5 41.4Q180.0 56.0 165.4 55.4Q90.0 53.5 14.6 56.0Q0.0 56.0 -0.2 41.4Q-2.1 28.0 0.0 14.6Q0.0 0.0 14.6 0.0Z`

Bar 300 x 20 at 55 %, lit: `M6.7 0.0L15.4 0.6L12.4 18.8Q10.7 20.0 8.7 20.0L3.7 20.0Q0.7 20.0 1.3 17.0L3.7 3.0Q3.7 0.0 6.7 0.0ZM23.3 0.0L32.0 0.6L27.4 18.8Q26.5 20.0 24.5 20.0L18.7 20.0Q15.7 20.0 16.3 17.0L20.3 3.0Q20.3 0.0 23.3 0.0ZM38.8 0.0L47.4 0.6L43.5 18.8Q42.3 20.0 40.3 20.0L34.8 20.0Q31.8 20.0 32.4 17.0L35.8 3.0Q35.8 0.0 38.8 0.0ZM54.4 0.0L63.1 0.6L59.4 18.8Q58.1 20.0 56.1 20.0L50.7 20.0Q47.7 20.0 48.3 17.0L51.4 3.0Q51.4 0.0 54.4 0.0ZM70.6 0.0L79.3 0.6L74.8 18.8Q73.8 20.0 71.8 20.0L66.1 20.0Q63.1 20.0 63.7 17.0L67.6 3.0Q67.6 0.0 70.6 0.0ZM85.7 0.0L94.4 0.6L91.3 18.8Q89.6 20.0 87.6 20.0L82.6 20.0Q79.6 20.0 80.2 17.0L82.7 3.0Q82.7 0.0 85.7 0.0ZM101.4 0.0L110.1 0.6L107.2 18.8Q105.4 20.0 103.4 20.0L98.5 20.0Q95.5 20.0 96.1 17.0L98.4 3.0Q98.4 0.0 101.4 0.0ZM118.6 0.0L127.3 0.6L121.6 18.8Q121.2 20.0 119.2 20.0L112.9 20.0Q109.9 20.0 110.5 17.0L115.6 3.0Q115.6 0.0 118.6 0.0ZM133.2 0.0L141.9 0.6L138.5 18.8Q137.0 20.0 135.0 20.0L129.8 20.0Q126.8 20.0 127.4 17.0L130.2 3.0Q130.2 0.0 133.2 0.0ZM149.4 0.0L158.1 0.6L153.9 18.8Q152.8 20.0 150.8 20.0L145.2 20.0Q142.2 20.0 142.8 17.0L146.4 3.0Q146.4 0.0 149.4 0.0Z`

unlit: `M165.0 6.4L169.4 6.8L166.3 14.4L161.9 14.0ZM180.8 5.8L185.2 6.2L182.1 13.8L177.7 13.4ZM196.6 6.0L201.0 6.4L197.9 14.0L193.5 13.6ZM212.4 6.4L216.8 6.8L213.7 14.4L209.2 14.0ZM228.2 6.3L232.6 6.7L229.5 14.3L225.0 13.9ZM244.0 5.8L248.4 6.2L245.2 13.8L240.8 13.4ZM259.8 6.0L264.2 6.4L261.0 14.0L256.6 13.6ZM275.5 6.3L280.0 6.7L276.8 14.3L272.4 13.9ZM291.3 5.9L295.8 6.3L292.6 13.9L288.2 13.5Z`

## Typeface
**Zen Maru Gothic** Bold (SIL OFL, Google Fonts): round brush ends like the art, open wide numerals. Second choice: M PLUS Rounded 1c ExtraBold. Labels stay in the app's
Fira Sans Condensed. mock.png uses Outfit Bold as a stand-in, Zen Maru Gothic was not on the machine and has not been tried in the layout.

## Dial and needle
Speed stands in a clear pool of paper (day) or night sky, radius 206; a bank of summer cloud rings it, pale behind the numerals; rice field at the foot. Outside the band, radius
325 to 345, a telegraph line sags between insulators every 15 degrees with swallows on it: it does not depend on the 0 to 7 scale. Unlit band: dim at 35 %.
Needle: a red darter, tail to the mark. Length on the 700 dial: 165, tip at radius 318, so its head sits at radius 153. The day dial's middle is lighter than s1 on purpose.

## Icons
A loaded flat brush: strokes land round and lift off square, dabs are fat with soft corners, one dry-bristle streak (a long split and a short one) in each. Fill with sky, or text
on keys. Even-odd, two decimals (one is too coarse on a 24 grid).

## Companion
A striped skink with a sea-blue tail on a warm stone. The tail tells the state: idle lies round the stone, listen straight up, think curled, talk waving.

## Rebuild
`work/*.py` (hero, wide, standby, boot, badges, meg, emblem, dial, needle, scene for scene, tone, corner and border, icons, notes, mock, sheet); shared brushes in paint.py.
`python3 check.py` proves the set.
