# Monsoon: layered cut paper, lit from behind

Picker line (34 characters): **Cut paper hills in the first rains**

Light comes from the top left and from behind. Every form is a stack of sheets. A sheet is three flat paths: its shadow (the same shape moved right
and down, #040A14 at about 50 %, only where another sheet lies below), the sheet, and a sliver of lighter cut edge on the top and left rim. No
outlines, no gradients. Neighbouring sheets always differ clearly in lightness.

## Palette (dark)
| role | hex | what |
|---|---|---|
| bg | #0A1524 | night behind the theatre |
| s1 | #12233A | card sheet |
| s2 | #1A3049 | raised sheet: keys, rows |
| s3 | #24506A | pressed or selected sheet |
| text | #F0F4E8 | rice paper |
| dim | #A9C1C6 | labels |
| blue | #4A93A8 | structure: rules, ticks, idle outlines |
| sky | #8FD0CF | icons |
| cyan | #4FCBB5 | data fill |
| accent | #F6C02E | umbrella yellow, the one main colour |
| onAccent | #1C1505 | |
| warn | #FF7A59 | wet hibiscus |
| onWarn | #210A04 | |
| hair | #8FD0CF at 22 % (#388FD0CF) | cut edge on cards |

Extra sheet colours for code: backing sheet under a card #0C1A2D, lit card edge #3D6A80, lit key edge #5DB1A9, accent edge #FFF0B4, accent backing #B87A14, shadow #040A14 at 50 %,
dial track #1D4160. Leaf greens #1B5E44 #2C8050 #52A65A #8CCB66 for ornament only, never for data.

## Card (460 x 200)
Three sheets. No rounded corners: each corner is one straight snip, and no two snips are the same size. Long edges are not ruler straight: one or two extra
points per edge, 1 to 2 px off, at fixed fractions of the length, so the shape scales.
1. shadow, card shape moved 5,7, #040A14 at 45 %
2. backing sheet #0C1A2D, a little larger and cut differently, so 2 to 4 px show at the right and bottom
3. card sheet s1, then its lit edge #3D6A80: the card shape minus itself moved 1.2,1.4 (or draw only the top and left polyline 1.2 wide)

    backing: M6 -2 L300 1 L455 -1 L464 9 L462 120 L464 194 L452 204 L180 202 L9 204 L-1 193 L1 70 L-2 8 Z
    card:    M9 0 L170 1.2 L452 0 L460 8 L458.8 92 L460 190 L449 200 L262 198.8 L7 200 L0 192 L1.2 118 L0 10 Z
    lit:     M0 192 L1.2 118 L0 10 L9 0 L170 1.2 L452 0   (stroke 1.2, no fill)

corner.svg goes on the top left corner of the main card of a screen only; border.svg under the header (240 wide tile, 16 high, may be drawn 10 high).

## Key (180 x 56)
Two sheets, right end cut on a slant, one V notch (6 wide, 5 deep) in the bottom edge at 82 % of the width: the same notch every icon has.

    key:     M6 0 L176 1 L180 6 L174 56 L151 56 L148 51 L145 56 L5 55 L0 50 L1 6 Z

Idle: s2, lit edge #5DB1A9 at 60 %, shadow 3,5. Main action: accent with onAccent text, edge #FFF0B4, backing #B87A14 moved 2,4 in place of the shadow.
Pressed: the sheet moves 2,3 on to its shadow and turns s3. Selected: s3 with a 4 px yellow strip tucked under the left edge.

## Bar (300 x 20)
The rest of the track is a slot cut through the card; the lit part is a strip of bright paper laid in it.

    slot:    M3 0 L297 1 L300 5 L299 17 L295 20 L4 19 L0 15 L1 4 Z          fill #0A1524, then its own shape minus itself moved 2,3 in #040A14 at 60 % (inner shadow)
    lit 60%: M3 0 L186 .5 L178 19.5 L4 19 L0 15 L1 4 Z                       fill cyan (or accent), top edge 1.2 px #D3EFE0, shadow 3,3 on the slot

The lit end is always cut on the same slant (8 px over the height). Marks in the slot are thin pointed slits, 2 wide, blue.

## Motion hints
Sheets slide, they do not fade: a card comes up 8 px while its shadow offset grows from 0 to 5,7. Boot: cross-fade a to b, then the frog.
The needle is a shut umbrella: point at the band, cloth from 8 % to 73 % of its length, crook at the pivot end.
