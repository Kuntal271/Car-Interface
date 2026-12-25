# TIMBERLINE, big scene: THE OLD ONE OF THE RIDGE (layout VISTA)
Idea: a mountain-sized real wolverine comes over the ridge and roars; its breath IS the blizzard. Between its paws one small ranger holds up a lantern and does not run.
Medium: reduction lino. The animal was sculpted as solids in code (gen/sculpt.py, gen/rm.c), seen through a very wide lens, then cut: 5,700 locks of fur that follow
the muscles, each a dark cut with gouges of light in it; teeth, claws, nose and tongue in seven flat inks. Limited ink list in gen/fur.py. No bitmap, no tracing.
Anatomy: five toes with claws, mustelid teeth (6 incisors, canines, premolars), low broad head, small round ears, dark mask, pale brow and cheek band, pale flank.
Light: key = lantern, ember, from below (742,505); second ember lamp = the truck's bent headlamp from the left; rim = aurora green on the left, ice blue on the right.
Layers: back = sky, aurora, mountains, spruces, truck and beam, snow burst behind the paw, near drift. fore = beast, breath, near paw, ranger, sprays and flakes. Slide them 6 px at most.

Zones after the 35 % scrim, share of pixels giving text #F4EAD3 at least 7:1:
status 99.5 %, dock 98.9 %, speed 99.6 %, shelf 97.9 %. Bright bits left: claw tips and snow sprays to y 650, x 860-1140, and the burst's foot x 280-540, y 610-640.
Best for words in the shelf: y 655-790.

What could move (group ids in fore.svg): `breath` (drift left, 20 px, fade), `snow` (flakes, leftward), lantern glow (circle in `ranger`, flicker .8 to 1),
beast (`beast` + `paw` together, 1 % slow breathing). In back.svg: aurora (slow brightness), the headlamp beam (flicker), stars.
Focus points: eyes (707,180) (878,200), mouth (770,360), lantern (757,515), truck (72,546).
Build: see gen/all.sh; gen/final.py makes scene.png, ui.png and the zone test. ui.png uses DejaVu Serif for Zilla Slab.
