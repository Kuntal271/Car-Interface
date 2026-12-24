# Shan Shui: mineral colour, gold line and bare silk

Picker line (43 characters): **Blue-green mountains and one lantern's road**

A night scroll on dark silk. Azurite and malachite lie in three to five flat washes, thick on the crown of a rock and thin at its foot; a gold line closes the form;
mist is never painted, it is long lens-shaped slots where the silk shows through. Every line is one brush stroke: pressed at the start, lifted at the end.
No gradients, no blur, no even-width outlines, no writing.

## Palette (dark)
| role | hex | what |
|---|---|---|
| bg | #16130C | silk at night |
| s1 | #221D12 | card silk |
| s2 | #302919 | keys, rows |
| s3 | #4B3F22 | pressed or selected |
| text | #F4E9CD | raw silk |
| dim | #C3AE82 | labels |
| blue | #3F82BE | azurite: structure, card rollers |
| sky | #DDB566 | icons: gold |
| cyan | #5CC795 | data fill: malachite |
| accent | #E8553A | cinnabar, the one main colour |
| onAccent | #1A0703 | |
| warn | #FFE27A | pale orpiment yellow |
| onWarn | #1D1604 | |
| hair | #D9AE5F at 28 % (#47D9AE5F) | outline |

Extra for code: roller #2A5F97 with lit strip #5FA3D6 and shade #1A3650, jade knob #46A37B, ferrule #D9AE5F, ferrule line #F3D898, key foot #A9341F, key sheen #FF8A66,
unlit thread #8C6A33, dial track #3A301C, nav rail #1B170E. Warn is only for warnings; icons are the deeper gold, so the two never sit at the same strength.

## Card: an opened scroll (460 x 200, w and h free)
A silk sheet, a roller down its left edge, a gold stroke along the top and a quieter one along the foot, both thick at the roller and gone at the right. No box outline, no radius.

    silk:    M6 2 Q w/2 0 w-1 1.5 Q w-3 h/2 w h-1 Q w/2 h+1 6 h-2 Z                      s1
    top:     M6 1 Q .35w -1.5 w 1.5 Q .35w 1.5 6 4 Z                                      #D9AE5F
    foot:    M6 h-4 Q .35w h-1 w h-1.5 Q .35w h+2 6 h-1 Z                                 #D9AE5F at 70 %
    roller:  rect 0,0,9,h #2A5F97; lit strip x 1.5 to 4 #5FA3D6; shade x 7.5 to 9 #1A3650; two 1.6 high #F3D898 lines 5 in from each end
    knobs:   jade ellipse 12 x 8 centred 4.5,-5.5 and 4.5,h+5.5, with a 7 x 2 gold ferrule between knob and roller (leave 10 px above and below a card)

Keep text 24 px clear of the left edge. corner.svg belongs to the RIGHT top corner of the main card (mirrored), because the roller holds the left.
border.svg runs under the header, 180 x 12 or 240 x 16.

## Key: one loaded dab (180 x 56)

    key:     M3 4 Q w/2 -1 w-2 2 Q w-6 h/2 w-1 h-3 Q w/2 h+1 1 h-1 Q 7 h/2 3 4 Z

Both ends pinch in by about 5. Idle: s2, with the gold foot stroke M2 h-4 Q .35w h-2 w-2 h-3.6 Q .4w h+1 1 h-1 Z at 55 %. Selected: s3, foot stroke at 100 %, icon in accent.
Main: accent, foot band 7 high in #A9341F, one sheen stroke M9 7 Q .4w 3 .8w 5 Q .4w 6 10 11 Z in #FF8A66. Pressed: fill s3, drop 2 px, no foot stroke.

## Bar: a stroke travelling along a thread (300 x 20, L = lit length)

    lit:     M0 11 C1 3 9 1 18 3.5 Q .55L 5 L-16 5.5 Q L-4 7 L+5 10 Q L-6 14 L-18 15 Q .5L 16.5 20 17 C9 20 1 18 0 11 Z      cyan (accent or warn when it matters)
    rest:    a 1.4 line at y 10 from L to 300, with a dot of radius 1.7 every 16, both #8C6A33

Under L = 40 draw only the pressed head, scaled to L. Optional sheen: white at 35 %, M8 6 Q .3L 6 .7L 7.4 Q .3L 8 7 9 Z.

## Dial and needle
dial.svg: outside radius 325 stand eight ranges with mist between, inside 214 runs the cloud ring; radius 222 to 263 is kept plain for numerals on any scale.
Band track #3A301C, lit cyan, red-line warn. Needle: a writing brush, 150 long on the 700 dial, tip at radius 302, 9 wide.

## Type
Display: **Overlock Black** (SIL Open Font License, Google Fonts): round lifted stroke ends, wide open numerals. Tried in mock.png for clock, speed, numerals and titles.
Labels stay in the app's sans.

## Motion hints
Boot: cross-fade a to b, then the rollers could slide 10 px outward. Cards unroll: the roller stays, silk grows from it to the right in 220 ms. Bars are drawn like a stroke, head first.
Companion: the pup rests low (idle), sits up with gills fanned (listen), curls its tail over a pearl (think), opens wide with one paw up (talk).
