# ARCANA big scene: the Keeper opens the city (layout HALO)
Idea: she floats out of a well of books. The great book opens at us, a small city stands up on its pages, and behind her it has already grown
into streets of book-towers that run up the walls and over her head to a moon. Her finger draws the line of light that the rev ring follows.
Light: key warm, out of the gutter of the book (canvas 548,640); rim lilac, from the moon in the mouth of the well (about 640,275).
Medium: tapered ink, six flat tones per material, engraved section hatching, gilt lines, stencilled leaves on hem, lapels and pockets.

Layers: `back.svg` is complete behind her (well, moon, bridges, gilt hoop with 13 waxing moons). `fore.svg` is Keeper, book, page city, moths, light.
Ring: draw it between the layers, centre 586,400 radius 296, 18 wide. `back` has a dark seat for it from 284 to 308. Fingertip, braid, scarf,
coat-tails and moths break over it; the braid hides a stretch of it at the top, about 11 to 1 o'clock, so never put the only reading there.
The drawn light line runs just inside, radius about 277, from the fingertip (768,137) over the top to 9 o'clock.

Zones after a 35 % scrim toward bg, text at 7:1 (share of pixels that miss; limit 5 %):
status 1.2, dock 0, speed 1.6, music 4.2, tiles 3.0. Music is the tightest: its right edge touches the book cover, keep words left of x 300.

What could move: the moths (spiral from the book outward), sparks over the gutter, the star at her fingertip, a glint along the light line,
lamps in the towers, the moons (light them one by one with the revs).

Made by: maq.py, head.py, body.py (clay models of hands, head, figure), gbuf.py (camera and light), npr.py (cuts ink and tones from them),
face.py, hero.py, fore.py, back.py (the well), ui.py (test). Run `bash go.sh 2.4`, one process at a time; the first run takes about 5 minutes.
