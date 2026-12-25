# HIGHWAY, big scene: THE LAST HAIRPIN (layout VISTA, dark only)
Idea: a painted lorry swings round a ghat hairpin at us, seen from bumper height with a very wide lens. Its garland tears loose and the marigolds stream across a huge low moon.
The driver, a grey-streaked woman with flowers behind her ear, is laughing; the theme's mynah rides on the dash. Tea-stall people have come out to wave.
Medium: enamel brush painting. Every petal, feather and diamond is one stroke of the theme's own brush kit, laid on 3D surfaces (gen/lorry2.js) and put through one camera (gen/cam.js),
so all ornament foreshortens truly. The body bends round the corner behind the cab on purpose. Clouds are rolled scrolls, as in old court painting of the monsoon.
Light: headlamps are the key; bulbs along the crown and visor warm the front; the moon rims the left edges, clouds and ridges. Foot, far wheels and cliff sink into oxblood.
Layers: back = sky, moon, clouds, ranges, ghat road, stall, cliff, tarmac (painted whole behind the lorry). fore = lorry, garlands, tassels, flowers, spray. Slide 6 px at most.

Zones on scene.png after a 35 % #180A0E scrim (gen/check.py), 5th percentile of text / share of pixels at 7:1:
status 16.3:1 / 99.9 %, dock 15.3:1 / 100.0 %, speed 10.5:1 / 98.9 %, shelf 14.4:1 / 99.4 %
Shelf: keep words below y 650. Brightest spots inside the zones: moonlit cloud at the lower right of speed (520-560, 300-330); stall foot at 610-630 in the shelf.

What could move. fore ids: `flying` (drift left and up), `near`, `tassels` (sway), `garlands`, `bulbs` (chase or twinkle), `beams` (breathe), `spray`, `horns` (2 px jump on a warning).
back ids: `clouds` (1 px a second), `rain`, `climb` (glow of the convoy), `stall` (bulbs, steam), `moon`.
Focus points: driver (717,310), mynah (808,322), near lamp (855,428), far lamp (590,425), lotus (755,150), moon (432,458), stall (196,580).
Rebuild: gen/all.sh, then gen/ui.js and gen/check.py. ui.png uses Outfit Bold as stand-in type. gen/thumbs.js = the first compositions. No text, bitmaps, traced pictures, gods or marks.
