# Ukiyo, big scene (layout VISTA): the fox that keeps the village
Idea: a spirit fox as large as the mountains lies curled round a post town. Head, ruff and forepaw on the right, back and haunch are the hills behind,
six tails are the storm: five across the sky, the sixth laid round the front as the dark ground under the controls. Beneath its chin a road runner clears the
broken bridge, one sandal coming at us, and the lit road bends right round the gorge.

Light: the lantern is the warm key (runner, near bridge, breath); the fox's snow is the cold one; its amber eye holds the lantern's reflection.
Medium: swelling key lines, cloth patterns bent along every band (hemp leaf, scales, tortoiseshell, steam, arrow, snow), real gradations, grain lines over the whole block.
Layers: `back.svg` is complete behind the hero. `fore.svg`: runner, lantern, both bridge stubs, dog, sixth tail, dark bank, near snow. Slide up to 12 px.

Zones after a 35 % scrim, text #F6EEDC, 5 % darkest-case contrast (check.py):
status 9.5:1, dock 13.3:1, speed 7.5:1, shelf 9.7:1. Share of pixels at 7:1 or better: 96, 100, 96, 99.8 %.
Ear tips and the top ruff lock (x 880-1080) reach into the status bar: put no words there.
Below y 330 on the left the snow is light: captions under the speed must end at y 325.

Could move: near snow (falls left and down), lantern glow (breathes, centre 359,419 r 150), scarf ends, falling planks, breath bands from the nose (655,330),
the eye (centre 827,231: a slow blink), road lamps coming on one after another from the right bank round to the left.

Rebuild: `bash go.sh` (back.py, fore.py, scene.png), then ui.py, check.py. Tools lib.py, world.py; figures fox.py, runner.py.
