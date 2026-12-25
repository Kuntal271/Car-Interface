# VITRAIL, big scene: THE WINDOW WAKES (layout HALO, dark only)
Idea: a rose window has come alive. A glass owl, over two thousand leaded panes, has burst out of the wheel and banks at us, talons first. An old glazier with a lantern waves up at it;
the cat arches; the window's own colours lie on the floor.
Medium: leaded glass. Each pane is ground back from its cut line, so lead varies and swells; it gets its own gradient (brighter in the middle), pulled streaks, hammer dabs, a lit and a
shaded edge; then grisaille barbs in brown paint, cold bevel light on the lead, solder at the joints. Facial discs are two small rose windows; wings run opal > gold > ruby > violet > cobalt.
Light: the key is behind the bird, through the broken wheel (focus 594,372). Colour deepens away from it, so wing tips sink into the stone.
Layers: back = nave, wheel, hole, rays, floor light, glazier, cat, crate. fore = owl, flying panes, veils of light, dust. Slide 6 px at most.
Ring: back has a dark stone groove at radius 286-306. The raised wing covers the ring from about 12:30 to 1:45, the other wing from about 8:15 to 9:30, a few loose panes cross it.
The rest, both ends included, stays open.

Zones on scene.png after a 35 % #070912 scrim (gen/check.py), 5th percentile of `text` / share of pixels at 7:1:
status 14.9:1 / 99.97 %, dock 16.2:1 / 100 %, speed 15.1:1 / 99.97 %, music 15.5:1 / 99.99 %, tiles 15.1:1 / 99.99 %
Status bar: keep words out of x 650-820, the wing passes there (dark cobalt). Left wing fills x 10-290, y 325-520, between speed and music.

What could move. fore ids: `shards` (drift outward, turn), `veils` (breathe), `motes` (rise), `owl` (2 px sway).
back ids: `rays` and `beams` (breathe), `fallen` (shimmer), `dust`, `glazier` (lantern flicker at 857,757), `light`.
Focus points: eyes (537,323) and (632,303), beak (598,360), near talon (488,668), far talon (708,656).
Rebuild: gen/all.sh (vit.py bench, head.py, owl.py, fore.py, back.py, ui.py, check.py). gen/thumbs.py = first three compositions (owl, stag, diver).
ui.png uses a stand-in serif. No text, bitmaps, traced pictures or symbols in the drawings.
