# FOUR COLOUR, big scene (layout LEAP): "Special delivery"
Idea: the Night Courier dives head first out of a fisheye canyon, open hand almost touching the glass; between thumb and torn satchel you look eighty metres down on the avenue.
Light: cyan moon rim from above, magenta street light from below, black core shadow between them. The yellow burst and the parcels are the only warm light.
Medium: brush contour (thin to the light, heavy lower right), feathered spotted blacks that follow form, 45 degree dots, colour plates a hair off the black with paper showing.

Files: back.svg (city, burst, cat; complete behind him), fore.svg (courier, parcels, pigeons, parcel glow), scene.png, ui.png.
Slide the layers at most 8 px. fore must stay above back; both are 1280 x 800, same registration.

Zones, share of pixels at 7:1 or better for #FFF3D6 after a 35 % scrim to #0B0F22 (work/check.py):
status 99.8 %, dock 100.0 %, tiles 99.2 %, music 98.3 %, readings 97.6 %, icons 99.5 %.
Dial: the coat's right wing, scarf end and sleeve lie under the disc; its lower left edge also crops the cuff and the back of the gripping hand. Needs the disc at about 85 %.
Brightest spots inside zones: torn bag, fingers and strap at x 800-900 y 470-520; coat hem at x 290-300 y 130-330.

What could move: the pigeons (left flock, right pair), the parcels and letters, the glow under them (pulse), scarf tails, the train, cars, lit windows (on, off), the cat's eyes, burst (scale 2 % on a beat).
Fore groups are not separately named: cut by region if they must move alone.

Rebuild: work/all.sh "city pig fig" 3, then node ui.cjs, python3 check.py. eng.cpp + kit.py = sculpting and lens; hand, head, figure, pig = models; inker + compose = ink and plates; city.py = canyon.
