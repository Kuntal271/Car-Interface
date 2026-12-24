# TIMBERLINE

Theme picker line: Cut in lino: snow, spruce and a warm stove

Medium: reduction linocut. Big flat solids with straight knife facets instead of true curves; light is taken OUT with a V gouge: short slivers, thin where the
tool goes in, fat at two thirds, blunt where it breaks out, always following the form. Few inks: spruce black key, snow cream, ice blue, ember, plus wood.

## Palette
| role | hex | use |
|---|---|---|
| bg | #0B1412 | ground, spruce black |
| s1 | #14221F | card |
| s2 | #1E302B | raised |
| s3 | #2B433B | pressed, selected, unlit bar |
| text | #F4EAD3 | words, snow cream |
| dim | #B4BFB2 | labels |
| blue | #5E8F6A | structure, moss |
| sky | #A9D3DC | icons |
| cyan | #7CC7E0 | data fill, ice |
| accent | #F2603A | the one main colour, ember |
| onAccent | #1C0A05 | on accent |
| warn | #FFD23F | warning, lamp yellow (never used in the art for anything else) |
| onWarn | #1E1602 | on warn |
| hair | #F4EAD3 | outline, alpha 0.20 (#33F4EAD3) |

Support inks in the art: night blue #1D4450, moss #3E6B4C, bark #4A2B1E, sawn wood #DDA468, lit ember #FF9A5C, cranberry #8A2E22.

## Shapes (code for any size: gen/shapes.cjs)
**Card**: a block sawn by hand. Two straight cuts to every edge, meeting off centre and at most 1.4 px out of line; one small facet at every corner. Fill s1, outline hair 1.4 wide.
Points for w x h: (11,1.2) (.38w,0) (w-9,1.4) (w,10) (w-1.4,.6h) (w,h-8) (w-12,h) (.58w,h-1.4) (8,h) (0,h-11) (1.4,.4h) (0,8). 460 x 200:
`M11 1.2L174.8 0L451 1.4L460 10L458.6 120L460 192L448 200L266.8 198.6L8 200L0 189L1.4 80L0 8Z`
corner.svg at 64 px on ONE large card per screen, clipped to the card; leave it out where the hero sits (bottom right).

**Key**: the same cut with bigger facets, k = min(.28h, 16). Fill s2, pressed s3, primary accent with onAccent words.
Points: (k,1) (.4w,0) (w-.7k,1.4) (w,.8k) (w-1.4,h-k) (w-.8k,h) (.6w,h-1.2) (.9k,h) (0,h-.7k) (1.4,.7k). 180 x 56:
`M15.7 1L72 0L169 1.4L180 12.5L178.6 40.3L167.5 56L108 54.8L14.1 56L0 45L1.4 11Z`
One gouge of light along the top (fill #48655A on s2 and s3, #FFA27C on accent): (.09w,.17h) (.34w,.10h) (.62w,.12h) (.80w,.17h) (.60w,.20h) (.32w,.21h)
`M16.2 9.5L61.2 5.6L111.6 6.7L144 9.5L108 11.2L57.6 11.8Z`

**Bar**: a row of leaning gouges, n = round((w - .19h) / (.62h)), pitch p = w / (n + .3). Gouge i starts at x = i p:
(x,h) (x+.30p,.58h) (x+.62p,.02h) (x+1.30p,0) (x+1.18p,.48h) (x+.62p,.97h). Lit = cyan, unlit = s3. The last lit one keeps its foot and is scaled in height to .35 + .65 x its fraction.
300 x 20 at 62 %, unlit rest:
`M172.8 20L176.5 11.6L180.5 0.4L188.9 0L187.4 9.6L180.5 19.4ZM185.2 20L188.9 11.6L192.8 0.4L201.2 0L199.8 9.6L192.8 19.4ZM197.5 20L201.2 11.6L205.2 0.4L213.6 0L212.1 9.6L205.2 19.4ZM209.9 20L213.6 11.6L217.5 0.4L225.9 0L224.4 9.6L217.5 19.4ZM222.2 20L225.9 11.6L229.9 0.4L238.3 0L236.8 9.6L229.9 19.4ZM234.6 20L238.3 11.6L242.2 0.4L250.6 0L249.1 9.6L242.2 19.4ZM246.9 20L250.6 11.6L254.6 0.4L263 0L261.5 9.6L254.6 19.4ZM259.3 20L263 11.6L266.9 0.4L275.3 0L273.8 9.6L266.9 19.4ZM271.6 20L275.3 11.6L279.3 0.4L287.7 0L286.2 9.6L279.3 19.4ZM284 20L287.7 11.6L291.6 0.4L300 0L298.5 9.6L291.6 19.4Z`
lit:
`M0 20L3.7 11.6L7.7 0.4L16 0L14.6 9.6L7.7 19.4ZM12.3 20L16 11.6L20 0.4L28.4 0L26.9 9.6L20 19.4ZM24.7 20L28.4 11.6L32.3 0.4L40.7 0L39.3 9.6L32.3 19.4ZM37 20L40.7 11.6L44.7 0.4L53.1 0L51.6 9.6L44.7 19.4ZM49.4 20L53.1 11.6L57 0.4L65.4 0L64 9.6L57 19.4ZM61.7 20L65.4 11.6L69.4 0.4L77.8 0L76.3 9.6L69.4 19.4ZM74.1 20L77.8 11.6L81.7 0.4L90.1 0L88.6 9.6L81.7 19.4ZM86.4 20L90.1 11.6L94.1 0.4L102.5 0L101 9.6L94.1 19.4ZM98.8 20L102.5 11.6L106.4 0.4L114.8 0L113.3 9.6L106.4 19.4ZM111.1 20L114.8 11.6L118.8 0.4L127.2 0L125.7 9.6L118.8 19.4ZM123.5 20L127.2 11.6L131.1 0.4L139.5 0L138 9.6L131.1 19.4ZM135.8 20L139.5 11.6L143.5 0.4L151.9 0L150.4 9.6L143.5 19.4ZM148.1 20L151.9 11.6L155.8 0.4L164.2 0L162.7 9.6L155.8 19.4ZM160.5 20L164.2 11.6L168.1 0.4L176.5 0L175.1 9.6L168.1 19.4ZM172.8 20L176.5 12.3L180.5 1.9L188.9 1.6L187.4 10.4L180.5 19.4Z`

## Placing
- needle.svg: a fire poker, tip still hot. 165 units long on the 700 dial, tip at radius 320 (the band's outer edge).
- dial.svg: sawn log. Bark from radius 326 to 345, snow on the upper rim outside the band, year rings quiet behind the numerals, heart inside radius 200 plain.
- border.svg: a row of spruces on a snow line; 8 px high under the header, repeats every 60 of its 240.
- hero.svg: flush right and bottom, 258 px wide in a 300 px high card; the breath reaches x 55 of 620.
- wide.svg is a full printed block with its own rough edge; standby.svg has no left edge, the lake runs out in gouge marks towards the clock.
- companion: a real wolverine. idle asleep in a curl (low mound), listen up on its hind legs (tall), think scratching its head with tail hooked (wide, open arm), talk on all fours with mouth open and tail up (long).
- Icons: filled, even-odd, facets of 14 to 19 cuts for a circle, strokes 2 to 2.7 that thicken by a quarter along the push, one gouge highlight in a solid mass.
- Display typeface (SIL OFL, Google Fonts): **Zilla Slab** Bold for big words and numbers: wood-type slabs, open even numerals. mock.png stands in DejaVu Serif because Zilla Slab is not on this machine.
