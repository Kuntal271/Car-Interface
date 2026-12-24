# STARLITE

Theme picker line: Neon, chrome and the desert road at night
Name on Home: Starlite

Medium: cut gouache, 1950s commercial print. Every solid is laid down twice: first in paper cream, then in its colour, slipped 3 to 5 units
right and down, so a cream sliver stays on the lit (top left) edge. A hard ink copy slips the other way as shadow. Shade is one darker tone
dragged on with a dry brush. Chrome is white, ink and one pale turquoise in crisp bands, never a blend. Stars are atomic: long and short rays by turns.

## Palette
| role | hex | use |
|---|---|---|
| bg | #071B21 | midnight teal ground |
| s1 | #0D2A32 | card |
| s2 | #143A43 | raised |
| s3 | #1F505A | pressed, selected, unlit bar |
| text | #FFF1D6 | words, paper cream |
| dim | #A9C4BC | labels |
| blue | #E0A52E | structure, mustard |
| sky | #BFEDE2 | icons |
| cyan | #35CFC4 | data fill, turquoise |
| accent | #FF8A3A | the one main colour, tangerine |
| onAccent | #2B1005 | on accent |
| warn | #FF5C86 | warning, flamingo neon |
| onWarn | #2A0410 | on warn |
| hair | #FFF1D6 | outline, alpha 0.24 (#3DFFF1D6) |

Support colours in the art: cherry #D8323C, dark cherry #8F1D31, plum #4A1530, pink #F49A8C, deep teal #0F6A70, ink #04121A, dark tangerine #D9591F.

## Shapes (code for any size: gen/shapes.cjs)
**Card**: a television tube, sides bow out 3, corners r 18. Fill s1. The outline is the SAME path in hair 1.5 wide, slipped by +4 x, +3.5 y: line and
colour do not agree, that is the whole trick. Formula: `M r 0 Q W/2 -3 W-r 0 Q W 0 W r Q W+3 H/2 W H-r Q W H W-r H Q W/2 H+3 r H Q 0 H 0 H-r Q -3 H/2 0 r Q 0 0 r 0Z`. 460 x 200:
`M18 0Q230 -3 442 0Q460 0 460 18Q463 100 460 182Q460 200 442 200Q230 203 18 200Q0 200 0 182Q-3 100 0 18Q0 0 18 0Z`
corner.svg at 64 to 72 px, on ONE large card per screen.

**Key**: a motel sign panel, taller at the left, tapering right. Three layers: ink copy at +3,+4; paper copy (text colour, on s2 keys hair) at -2,-2; then the
colour: s2, pressed s3, primary accent with onAccent words. With H as unit: `M.3H 0 L W-.22H .09H Q W .1H W-.02H .33H L W-.09H .74H Q W-.12H .93H W-.32H .94H L.26H H Q0 H .02H .74H L.05H .25H Q.06H 0 .3H 0Z`. 180 x 56:
`M16.8 0L167.7 5Q180 5.6 178.9 18.5L175 41.4Q173.3 52.1 162.1 52.6L14.6 56Q0 56 1.1 41.4L2.8 14Q3.4 0 16.8 0Z`

**Bar**: a row of tail fins leaning the way the value grows. n = round((W - .34h) / .62h), step = (W - .8h) / (n - 1). One fin at x, h tall:
`M x h Q x+.12h .4h x+.34h 0 L x+.8h 0 Q x+.58h .4h x+.46h h Z`. Lit cyan, rest s3; the last lit fin grows from .35 to 1 of its height. 300 x 20 at 62 %:
lit `M0 20Q2.4 8 6.8 0L16 0Q11.6 8 9.2 20ZM12.3 20Q14.7 8 19.1 0L28.3 0Q23.9 8 21.5 20ZM24.7 20Q27.1 8 31.5 0L40.7 0Q36.3 8 33.9 20ZM37 20Q39.4 8 43.8 0L53 0Q48.6 8 46.2 20ZM49.4 20Q51.8 8 56.2 0L65.4 0Q61 8 58.6 20ZM61.7 20Q64.1 8 68.5 0L77.7 0Q73.3 8 70.9 20ZM74.1 20Q76.5 8 80.9 0L90.1 0Q85.7 8 83.3 20ZM86.4 20Q88.8 8 93.2 0L102.4 0Q98 8 95.6 20ZM98.8 20Q101.2 8 105.6 0L114.8 0Q110.4 8 108 20ZM111.1 20Q113.5 8 117.9 0L127.1 0Q122.7 8 120.3 20ZM123.5 20Q125.9 8 130.3 0L139.5 0Q135.1 8 132.7 20ZM135.8 20Q138.2 8 142.6 0L151.8 0Q147.4 8 145 20ZM148.2 20Q150.6 8 155 0L164.2 0Q159.8 8 157.4 20ZM160.5 20Q162.9 8 167.3 0L176.5 0Q172.1 8 169.7 20ZM172.9 20Q175.3 8.9 179.1 1.6L188.3 1.6Q184.5 8.9 182.1 20Z`
unlit `M172.9 20Q175.3 8 179.7 0L188.9 0Q184.5 8 182.1 20ZM185.2 20Q187.6 8 192 0L201.2 0Q196.8 8 194.4 20ZM197.6 20Q200 8 204.4 0L213.6 0Q209.2 8 206.8 20ZM209.9 20Q212.3 8 216.7 0L225.9 0Q221.5 8 219.1 20ZM222.3 20Q224.7 8 229.1 0L238.3 0Q233.9 8 231.5 20ZM234.6 20Q237 8 241.4 0L250.6 0Q246.2 8 243.8 20ZM247 20Q249.4 8 253.8 0L263 0Q258.6 8 256.2 20ZM259.3 20Q261.7 8 266.1 0L275.3 0Q270.9 8 268.5 20ZM271.7 20Q274.1 8 278.5 0L287.7 0Q283.3 8 280.9 20ZM284 20Q286.4 8 290.8 0L300 0Q295.6 8 293.2 20Z`

## Placing
- needle.svg: 170 units long on the 700 dial, tip at radius 320, so its star rests just inside the numeral ring.
- dial.svg: the three cherry stones sit at a quarter, half and three quarters of the sweep, outside radius 325, true for any scale.
- border.svg: period 60, 8 px high under the header.
- hero.svg flush right and bottom; the car runs off the card.
- Display typeface: Righteous (SIL Open Font License, Google Fonts) for big words and numbers. Second choice: Krona One.
- Icons: filled, even-odd; strips thicker at one end, boxes with bowed sides, one offset sliver or slit in every solid.
