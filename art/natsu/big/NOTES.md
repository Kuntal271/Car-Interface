# NATSU, big scene: THE WHALE IN THE THUNDERHEAD (layout VISTA, day and night)
Idea: at noon a humpback of cumulus breaches out of a storm tower over the rice fields and looks down at one child on a bicycle, whose hat has just blown off.
Medium: poster paint. The whale and tower were sculpted as solids in code (gen/whale.py, gen/rm.c: spine, humpback profile, 16 throat pleats, jaw ledge, knobs, long scalloped fins,
notched flukes, packed-ball billows), lit by one sun, calmed into ten flat tones, cut out as paths, then dabbed over with a flat brush. Eye, mouth, land and people are hand-built shapes.
Light: sun high on the left, out of the picture. Lit cloud is cream, turning edges peach, shade lilac to blue, with a little field green thrown up into the undersides.
Night is the same drawing from the same generator: moon ramps for cloud, `moon()` for every other pigment, plus lamps, lit train, lanterns, fireflies, stars, a moonbow.
Layers: back = sky, tower, rainbow, land, train, poles, lanterns, egrets, child. fore = whale, rain, spray, swallows, wind-bell, sunflowers. Slide them 6 px at most.

Zones, share of pixels after a 35 % scrim of the page colour (text at 7:1 / dim at 4.5:1):
day: status 96.2 / 94.4 %, dock 98.7 / 97.6 %, speed 99.3 / 93.8 %, shelf 99.4 / 99.3 %
night: status 100.0 / 100.0 %, dock 96.0 / 96.0 %, speed 100.0 / 100.0 %, shelf 99.2 / 99.3 %
Shelf: keep words between y 650 and 790. Night dock: the right fluke tip (1172-1212, 185-245) and one lit cloud (1172-1204, 370-450) are the bright spots.
The accent and cyan stay clear in the speed zone and shelf. ui.png uses Outfit Bold as a stand-in for Zen Maru Gothic.

What could move (group ids). fore: `whale` (rise 3 px, slow), `rain` (fall along 101 degrees), `spray`, `swallows`, `strip` in `windbell` (swing), `sunflowers` (sway 1 degree).
back: `hat` (tumble up left), `rainbow` (fade in and out), `cirrus`; the train is in `train` / `littrain`, inside `land`; at night `fireflies` (blink), `lanterns` (flicker), `stars`.
Focus points: eye (808,336), child (410,560), hat (356,494), train (562,560), wind-bell (174,420), biggest sunflower (54,474), flukes (1045,205).
Rebuild: gen/all.sh. gen/final.py makes the four pngs and the zone test. No text, bitmaps or traced pictures; no existing character or creature.
