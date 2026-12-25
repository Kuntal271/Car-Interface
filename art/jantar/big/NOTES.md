# JANTAR, big scene: THE BEAST PICKS A STAR (layout HALO, dark only)
Idea: at night the great brass elephant of the observatory wakes, steps through the ring on to the stair, sole first, and takes one vermilion star out of the turning sky.
The observers it was built for ride on it (skull, tusk) and stand under it with lanterns; one small pangolin of the yard looks up.
Medium: copperplate on brass. The animal is modelled as solids (gen/ele.cpp, sdf.h: one low, wide camera), then every plate is cut in swelling lines that follow its form
(gen/burin.py, hero.py): six flat brass tones, ivory for tusks and nails, blued steel for the night on the far side. No bitmap, no lettering; brow plate = an invented star map, not a symbol.
Light: key = the star (806,104), warm, falling off to the lower left; rim = blue night from the left; amber works in the belly (598,590); lanterns from below.
Layers: back = sky chart, invented constellations, sundials, ring, star wheel, steam, floor. fore = elephant, star and its wake, birds, embers, grit, people. back is complete behind her; slide 6 px at most.
Ring: back holds a dark channel at radius 286-306 for the app's ring, brass scale outside, steel scale inside. fore crosses it at the trunk (about 1:00 to 1:45), with the left tusk and its lantern
(about 7:45 to 8:15) and with a few birds. Both ends stay open.

Zones on scene.png after a 35 % #070C1A scrim (gen/check.py): 5th percentile of `text` / share of pixels at 7:1
status 13.7:1 / 98.54 %, dock 15.9:1 / 100.00 %, speed 15.4:1 / 99.96 %, music 15.1:1 / 99.97 %, tiles 14.6:1 / 99.86 %
Status bar: the star's wake runs at y 42-60 between x 480 and 700; keep words out of there. The star's rays end at x 868.
Pavilion on the left sundial (170-232, 318-408) stands between speed and music: leave y 336-512 free there.

What could move. fore ids: `star` (breathe, turn 45 degrees), `wake`, `embers` (fall), `birds` (drift up and left), `grit` (fall), `works` (amber glow, pulse with the engine), `folk`, `riders`.
back ids: `wheel` (star trails, turn slowly about 586,400), `chart` and `figures` (turn the other way, very slowly), `steam`, `folk`.
Focus points: eyes (488,299) and (680,344), brow plate (606,255), star (806,104), sole (475,660), left tusk tip (345,516).
Importer: fore uses mix-blend-mode (#shade multiply, #light screen) clipped inside the animal, and clipPath: export it with a browser, not a plain SVG converter. All coordinates are tenths of a px in one scale(.1) group.
Rebuild: gen/all.sh (about a minute; compiles ele.cpp and cut.cpp; burin.py keeps its render in the scratch folder WT). gen/thumbs.py = the three first ideas. ui.png uses Philosopher and Barlow.
