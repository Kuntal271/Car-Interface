# MONSOON, big scene: THE FIRST BIG RAIN (layout LEAP, dark theme)
Idea: a child jumps off the kerb straight at us, boot sole first; the umbrella has turned inside out and pulls the other way. The crown of splash is frozen, and the whole street hangs upside down in the big drops.
Medium: layered cut paper lit from behind, as in the rest of the world. Every tone is one more sheet: shadow, sheet, lit cut edge. Child, frogs, taxi and crown were first modelled as solids in code
(gen/clay.*, kid.cpp, life.cpp, water.cpp), then cut into stacks (cut.py). Eyes, mouth, nose and brows are drawn by hand on the modelled face (kidpaint.py). A faint paper grain lies over all. No bitmap, no lettering.
Light: a lamp behind seven cut cloud sheets round the head; lightning as mint rim light from the right; key high left; warm shops below.
Layers: back = clouds, bolt, hills, palms, two rows of houses, wires, folk, taxi and its wave, flood. fore = child, crown, drops, frogs, boats, near rain, corner leaves. back is complete behind the child; slide 8 px at most.

Zones after the 35 % scrim, share of pixels giving text #F0F4E8 at least 7:1 (gen/ui.py prints it):
- status >=7:1 on 98.7 % p5 13.3:1 worst 4.1:1
- dock >=7:1 on 100.0 % p5 14.1:1 worst 12.1:1
- tiles >=7:1 on 99.3 % p5 10.8:1 worst 3.1:1
- music >=7:1 on 95.0 % p5 7.0:1 worst 2.8:1
- readings >=7:1 on 98.0 % p5 10.9:1 worst 2.1:1
- shortcuts >=7:1 on 98.6 % p5 11.6:1 worst 4.9:1
Music is the tightest: toe of the left boot and taxi wave at its top right (x 400-470, y 560-620). Keep words left of x 390 there.
Hand and face stay clear of the dial disc.

What could move: rain (slants 1:3, down to the left), big drops (drift 3 px, turn), string lamps (sway), the bolt (one soft flash, rarely), water from the spouts, plaits and bows (2 px),
the frog on the paper boat (bobs), taxi lamps, cats' eyes (blink).
Focus points: eyes (585,226) (636,217), mouth (617,264), front sole (622,590), umbrella crown (424,174), big drop (356,312), left frog (326,498), dial centre (975,255).
Rebuild: gen/build.sh, then python3 back.py 3; python3 fore.py 2.5; python3 ui.py (about 5 min; temp files go to the scratchpad folder mb). thumbs.py holds the three first ideas.
ui.png uses a system sans as stand-in.
