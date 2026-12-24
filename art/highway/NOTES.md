# HIGHWAY

Theme picker line: Enamel, marigolds and the ghat road at night

Medium: enamel brush painting. One-stroke petals pressed round at the end, a lighter second stroke on one shoulder (split bristles when large),
a thin cream liner. Oxblood ground. Pattern sits on edges; middles stay plain.

## Palette
| role | hex | use |
|---|---|---|
| bg | #180A0E | ground, near-black oxblood |
| s1 | #28111A | card |
| s2 | #371A25 | raised |
| s3 | #4C2633 | pressed, selected, unlit bar |
| text | #FFF3D9 | words, liner white |
| dim | #D2B3A6 | labels |
| blue | #2F8F93 | structure |
| sky | #8FDCCB | icons |
| cyan | #42C4B4 | data fill |
| accent | #FFC629 | the one main colour, chrome yellow |
| onAccent | #2A1206 | on accent |
| warn | #FF6B4A | warning, hot vermilion |
| onWarn | #240806 | on warn |
| hair | #FFF3D9 | outline, alpha 0.22 (#38FFF3D9) |

Support colours used in the art: second stroke on cyan #B5EBDC, on accent #FFEB9C, red #D6322D, pink #EE4F88, leaf #3F9A3C, teal #148583.

## Shapes (formulas for any size are in gen/shapes.js)
**Card**: enamel panel with scooped (concave) corners of radius 14; each edge bows out 1.2. Fill s1. Then a liner: the same shape inset 5 with radius 12,
stroke hair 1.4 wide. 460 x 200:
`M14 0Q230 -1.2 446 0A14 14 0 0 0 460 14Q461.2 100 460 186A14 14 0 0 0 446 200Q230 201.2 14 200A14 14 0 0 0 0 186Q-1.2 100 0 14A14 14 0 0 0 14 0Z`
corner.svg at 46 to 64 px sits with its yellow heart in the scoop. Use it on ONE large card per screen; small cards keep the plain scoop.

**Key**: one press of a flat brush, rounder on the left, a hair lower on the right. Fill s2, pressed s3, primary accent with onAccent words. 180 x 56:
`M20.2 1.1C63 -1.1 126 0.6 159.8 2.2C175.5 3.4 180 14 180 28C180 44.2 174.4 53.8 159.8 54.9C117 57.1 54 56 18.1 54.3C4.5 52.6 0 42.6 0 28C0 11.2 6.7 1.7 20.2 1.1Z`
Second stroke along the top left (fill #7A4A56 on s2/s3, #FFEB9C on accent):
`M7.3 29.1C6.7 13.4 13.4 7.3 28 6.7C63 4.5 90 5 111.6 6.7C81 7.8 54 8.4 30.8 10.6C16.8 11.8 11.2 17.9 7.3 29.1Z`

**Bar**: a string of petals pointing the way the value grows, count = round(width / (0.95 x height)), each overlapping the last by 0.3 of a step.
Lit = cyan plus second stroke, unlit = s3. The last lit petal is scaled 0.45 to 1 by the fraction it holds. 300 x 20 at 62 %:
unlit `M163.1 10C169.2 8 172.9 0 180.2 0C185.1 0 187.5 4.4 187.5 10C187.5 15.6 185.1 20 180.2 20C172.9 20 169.2 12 163.1 10ZM181.9 10C188 8 191.6 0 198.9 0C203.8 0 206.3 4.4 206.3 10C206.3 15.6 203.8 20 198.9 20C191.6 20 188 12 181.9 10ZM200.6 10C206.7 8 210.4 0 217.7 0C222.6 0 225 4.4 225 10C225 15.6 222.6 20 217.7 20C210.4 20 206.7 12 200.6 10ZM219.4 10C225.5 8 229.1 0 236.4 0C241.3 0 243.8 4.4 243.8 10C243.8 15.6 241.3 20 236.4 20C229.1 20 225.5 12 219.4 10ZM238.1 10C244.2 8 247.9 0 255.2 0C260.1 0 262.5 4.4 262.5 10C262.5 15.6 260.1 20 255.2 20C247.9 20 244.2 12 238.1 10ZM256.9 10C263 8 266.6 0 273.9 0C278.8 0 281.3 4.4 281.3 10C281.3 15.6 278.8 20 273.9 20C266.6 20 263 12 256.9 10ZM275.6 10C281.7 8 285.4 0 292.7 0C297.6 0 300 4.4 300 10C300 15.6 297.6 20 292.7 20C285.4 20 281.7 12 275.6 10Z`
lit `M0 10C4.7 8 7.5 0 13.1 0C16.9 0 18.8 4.4 18.8 10C18.8 15.6 16.9 20 13.1 20C7.5 20 4.7 12 0 10ZM13.1 10C19.2 8 22.9 0 30.2 0C35.1 0 37.5 4.4 37.5 10C37.5 15.6 35.1 20 30.2 20C22.9 20 19.2 12 13.1 10ZM31.9 10C38 8 41.6 0 48.9 0C53.8 0 56.3 4.4 56.3 10C56.3 15.6 53.8 20 48.9 20C41.6 20 38 12 31.9 10ZM50.6 10C56.7 8 60.4 0 67.7 0C72.6 0 75 4.4 75 10C75 15.6 72.6 20 67.7 20C60.4 20 56.7 12 50.6 10ZM69.4 10C75.5 8 79.1 0 86.4 0C91.3 0 93.8 4.4 93.8 10C93.8 15.6 91.3 20 86.4 20C79.1 20 75.5 12 69.4 10ZM88.1 10C94.2 8 97.9 0 105.2 0C110.1 0 112.5 4.4 112.5 10C112.5 15.6 110.1 20 105.2 20C97.9 20 94.2 12 88.1 10ZM106.9 10C113 8 116.6 0 123.9 0C128.8 0 131.3 4.4 131.3 10C131.3 15.6 128.8 20 123.9 20C116.6 20 113 12 106.9 10ZM125.6 10C131.7 8 135.4 0 142.7 0C147.6 0 150 4.4 150 10C150 15.6 147.6 20 142.7 20C135.4 20 131.7 12 125.6 10ZM144.4 10C150.5 8 154.1 0 161.4 0C166.3 0 168.8 4.4 168.8 10C168.8 15.6 166.3 20 161.4 20C154.1 20 150.5 12 144.4 10ZM163.1 10C169 8.1 172.4 0.4 179.4 0.4C184.1 0.4 186.4 4.6 186.4 10C186.4 15.4 184.1 19.6 179.4 19.6C172.4 19.6 169 11.9 163.1 10Z`
second stroke `M7.5 7.2C9.8 2.8 14.6 1.6 16.5 6.8C13.9 4.8 10.9 4.8 7.5 7.2ZM22.9 7.2C25.8 2.8 32.1 1.6 34.6 6.8C31.2 4.8 27.3 4.8 22.9 7.2ZM41.6 7.2C44.5 2.8 50.9 1.6 53.3 6.8C49.9 4.8 46 4.8 41.6 7.2ZM60.4 7.2C63.3 2.8 69.6 1.6 72.1 6.8C68.7 4.8 64.8 4.8 60.4 7.2ZM79.1 7.2C82 2.8 88.4 1.6 90.8 6.8C87.4 4.8 83.5 4.8 79.1 7.2ZM97.9 7.2C100.8 2.8 107.1 1.6 109.6 6.8C106.2 4.8 102.3 4.8 97.9 7.2ZM116.6 7.2C119.5 2.8 125.9 1.6 128.3 6.8C124.9 4.8 121 4.8 116.6 7.2ZM135.4 7.2C138.3 2.8 144.6 1.6 147.1 6.8C143.7 4.8 139.8 4.8 135.4 7.2ZM154.1 7.2C157.1 2.8 163.4 1.6 165.8 6.8C162.4 4.8 158.5 4.8 154.1 7.2ZM172.9 7.2C175.8 2.8 182.1 1.6 184.6 6.8C181.2 4.8 177.3 4.8 172.9 7.2Z`

## Placing
- needle.svg: at 170 units long in the 700 dial, tip on the band's outer edge.
- border.svg: 8 px high under the header, about 75 % opacity. Period 240, repeats every 40.
- hero.svg may be cropped at the bottom from y 600: the bumper then rests on the card's edge.
- Icons: filled, even-odd, chunky stroke with a pressed start and lighter end, one liner cut-out per solid mass.
