# STARLITE, big scene: THE LAST ORDER OF THE NIGHT (layout LEAP)
Idea: a carhop on jet skates kicks off out of a saucer-shaped drive-in and flies over our heads, lunch still (mostly) on the tray. Her grin says she does this every night.
Medium: cut gouache and airbrush. Skater, lunch and cars were modelled as solids in code (gen/fig.cpp, car.cpp, core.h: one wide camera 55 cm above the lot), then cut into short ladders
of flat colour per material (gen/paint.py): dry-brush edges, sprayed grains, ink only where forms overlap. Face features are drawn by hand on the modelled skin (gen/face.py). No bitmap, no lettering.
Light: key = the warm sign, high left in front; rim = the moon, turquoise, from the right; pink neon on left edges; jets, tangerine, from below.
Chrome is a true mirror (paint.py, CHR): night above, hot sky line, black line of the desert, sand growing paler below, the roof's tubes in it.
Layers: back = sky, ringed moon, meteors, mesas, road, roof, kitchen, cars and guests, the visitor with its coin. fore = skater, lunch, jets, dust, tumbleweeds, dark foot of the picture.
back is painted complete behind her; slide the layers 8 px at most, and fore not upwards (dust fades out at y 740).

Zones after the 35 % scrim, share of pixels giving text #FFF1D6 at least 7:1 (gen/ui.py prints it):
@@ZONES@@
The moon is centred at 934,262, radius 212, so its rim stands round the dial like a corona. Bright spot in the tiles: vanilla shake, x 268-300, y 84-140; keep words left of x 262.

What could move (all easy to split off): the two jet flames (flicker), roof tubes and rim bulbs (chase round), meteors, tumbleweeds (roll outward), scarf and hair (sway 2 px),
the drops of the shakes, the visitor's coin (turns), its three eyes (blink one after the other).
Focus points: eyes (582,227) (618,218), grin (612,262), tray (398,160), front skate (640,560), visitor (285,480), dial centre (975,255).
Rebuild: in gen/, g++ -O3 -march=native -ffast-math -fopenmp fig.cpp -o fig (same for car.cpp -o car); python3 back.py; python3 fore.py 3 (about 8 min); python3 ui.py. thumbs.py: the three first ideas.
ui.png uses Righteous.
