# HEDGEROW, big scene: THE HILL GOT UP AND RAN (layout VISTA, dark only)
Idea: the hill above the inn was a sleeping hare. It has torn itself out of the ground with the whole parish still on its back (seven cottages, a mill, hedges, sheep) and lands over the lane, one forepaw
in the beam of a small tourer that has just stopped. The drinkers are out in the yard; the hare is gone from the inn's sign, only its shape is cut out; the pit it slept in (a hare's bed is called a form) steams with clods at the right.
Medium: stone lithograph. Hare modelled as solids (gen/hare.cpp, forge.h), then printed in ladders of six flat inks with crayon grain smeared along the fur (press.py, coat.py).
Fields, hedges and houses are surveyed on to its real surface (land.py, grow.py). No outlines, no bitmap, no lettering. Amber = sun, ears, eye, windows, lamps. No poppy: it stays free for warnings.
Light: key = low sun from the left (318,448); under-light = headlamps (375,579) on paws; the rain side is cold slate. Dusk veil at the foot and under the dock is part of fore.

Zones on scene.png after a 35 % #0A1618 scrim (gen/zones.py): 5th percentile of `text` / share of pixels at 7:1
status 11.8:1 / 100 %, dock 12.2:1 / 99.4 %, speed 10.4:1 / 98.5 %, shelf 13.5:1 / 99.99 %. Bare picture, no scrim: 97.0 % or more in every zone.
Speed zone: the muzzle enters at x 505-560, y 225-330. Keep figures left of x 500 below y 225. Dock: tail and hind feet reach x 1172-1210, y 206-585, dimmed by the veil. Below y 330 the left sky is bright: no words there.

What could move. fore ids: `wake` (clods, sheep, leaves: drift right and down), `air` (streaks, fade), `whiskers` (1 px tremble), `hare` + `whiskers` together (2 px rise and fall), `near` (parallax only).
back ids: `rain` (slide down-left along slope .42), `car` (beam flicker), `inn` (window glow), `storm` (drift right), `viaduct` (train is in it), `form`, `lane`, `folk`, `hills`, `hills_far`, `sky`.
Focus points: eye (717,275), nose (525,315), mill (1082,125), inn door (158,560), car (346,585), sign (275,525), train (930,498), near paw (505,525).
Importer: both files are one scale(.1) group with coordinates in tenths of a px; fills, fill-opacity and a few linear and radial gradients only (no filters, masks, clips, blend modes, text).
Gradient ids (beam, lamp, spill in back; dusk, side in fore) do not collide. back.svg is 3.9 MB: export pixels, do not parse on the device. Slide the layers 6 px at most. Paint is complete behind the hare.
Rebuild: gen/build.sh [fore|back] (6 to 8 minutes on a busy machine; compiles hare.cpp and cut.cpp; HR_WT = scratch folder for the render buffer). gen/thumbs.png = the three first ideas. ui.png uses Cabin Bold and Barlow.
