# KONKAN, big scene: WHOSE SCARF IS IT (layout LEAP, light look)
Idea: a white-bellied sea eagle bursts out of the sea at us, one open foot in our face, and will not let go of a red scarf. Its owner, a fisherwoman braced in her painted outrigger, will not either, and is laughing. Meg the otter shouts beside her.
Medium: screen print. Bird, feet, cloth, water, woman and hull were modelled as solids in code (gen/*.cpp), then cut into short ladders of flat ink (kkpaint.py), colour plates 1 px out of register against the ink-blue key.
About 550 body and head feathers sit on the clay one by one; flight feathers, eye, brow, laugh, cliff, road, palms and village are drawn shapes. No bitmap, no lettering.
Light: the sun is the dial's place (centre 975,255, radius 213), so the app's disc wears it as a corona. Key from the right; shade is sea green, never grey; right wing is backlit with yellow edges.
Layers: back = paper, rays, sun, headland, road, car, lighthouse, sea, crown of water. fore = boat, otter, woman, scarf, eagle, foam, drops. back is complete behind them; slide 6 px at most.

Zones after a 35 % scrim of bg #E3D3AE (gen/kkui.py prints it): share of pixels with text #14202B at 7:1 or more (5th percentile) / dim #474334 at 4.5:1 or more
- status 97.2 % (9.2) / 97.2 %   - dock 100 % (10.7) / 100 %   - tiles 98.8 % (10.4) / 98.7 %
- music 95.6 % (8.2) / 95.2 %   - readings 99.2 % (10.1) / 99.1 %   - row 99.4 % (9.8) / 99.3 %
Tight spots: wing tips x 330-430 and 770-870 at y 33-60 (no status words there); scarf and heel x 400-470, y 560-640; outrigger float y 560-582 (first music line at y 592 or lower); outer claw x 800-806.
The dial disc must be light (s1 #F0E2C2 at 95 % in ui.png). Outer edge of the corona stays free to x 1190.

What could move: drops (`spray`, drift 3 px), boat (`boat`, rock 1 degree; the `use` clipped by `fist` must turn with it), eye (blink), sun rays (turn slowly), light of the lighthouse, yellow car (along the road).
Focus points: eye (614,239), beak tip (513,300), open foot (486,548), woman's face (110,400), otter (60,470), car (566,176), lighthouse (660,90), dial centre (975,255).
Rebuild: gen/kkbuild.sh (about 4 min, 3 threads; temp files in scratchpad/kk). kkthumbs.py: the three first ideas. kkvec, kkclay and part of kkpaint began as the Starlite scene's tools. Day only. ui.png uses Righteous, as the app does.
