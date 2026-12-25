# NIGHT POST, big scene: OUT OF THE MOUTH OF THE NIGHT (layout LEAP, dark theme)
Idea: the night is a beast of feathers and ink, and it had swallowed the courier. She has jammed her crook staff between its jaws and leaps out at us behind her lantern, laughing.
Lead: Night Post's own courier (repo art/nightpost, called Isha Vare in STYLE.md, Asha in the brief): dark brown skin, scar through her left brow, long plait, marigold knit scarf, green road coat, strap, crook staff, brass lantern.
Companion: Pip, the look's moth-eared fox cub with the jade scarf, holding on to the end of her scarf. Head, ears and tail lamp are the app's own paths (pip_talk.svg), body, paws and tail are drawn for this pose.
Medium: brush and ink. Everything is a black shape first, then light is cut out in few flat steps with a dry edge, hatching that follows the form, some halftone on the coat.
Coat, hands, lantern, plait and the beast's mouth are solids in code (gen/*.cpp); head, neck scarf, Pip, feathers, rays, roof, letters, van are drawn. No bitmap, no lettering.
Face: as in isha_hero and isha_full_lamp: open skin, one shadow, one amber plane, few brush lines; the wool is painted over chin and jaw.
Light: key = the lantern (505,520), amber; rim = the cold of the night, jade, from the right. Ember red only in seals, the badge and a glimpse of tongue.
Layers: back = mane, beast, staff, rays, road and van, roof, loose tiles. fore = Asha, lantern, scarf, Pip, letters, moths, sparks, soft halo. back is complete behind her.
Slide: 8 px at most sideways or down, never fore UPWARDS (the front boot is cut by the lower edge at y 800).

Zones after a 35 % scrim of bg #0B0D0C (gen/npui.py prints it): share with text #F3ECDA at 7:1 or more (5th percentile) / dim #B4B8A8 at 4.5:1 or more
- status 99.5 % (14.2) / 99.4 %   - dock 100 % (14.1) / 100 %   - tiles 99.8 % (14.1) / 99.4 %
- music 98.5 % (11.7) / 97.9 %   - readings 99.2 % (11.9) / 99.2 %   - row 99.7 % (13.6) / 99.7 %
Tight spots: beast's right eye x 750-870, y 50-60 (no status words there); Pip's tail lamp x 40-75 from y 343, ear tips from y 326; lantern foot and a letter x 420-470, y 560-690; satchel edge x 800-828, y 500-580.
The dial disc needs about 90 % of bg: jaw, teeth and a coat tail lie behind it. Nobody's face or hand does; her finger tips end just under its rim at (905,440).

What could move: flame (flicker) and halo (breathe), the beast's pupils (narrow) and lids, sparks, letters (drift 3 px, turn), moths round the lamp, Pip's tail lamp and ears, van along the road, plait end.
Focus points: eyes (603,192) (659,204), mouth (614,263), flame (505,540), beast's eyes (343,131) (808,84), Pip (229,412), satchel (780,555), van (731,655), dial centre (975,255).
Rebuild: gen/npbuild.sh (about 6 min, 3 threads; temp files in scratchpad/np; nppip.py reads art/nightpost/pip_talk.svg). npthumbs.py: the three first ideas. npvec, npclay, nppaint and the hand and sleeve tools began in the Konkan and Starlite scenes.
ui.png uses Bangers and Night Post's own icons.
