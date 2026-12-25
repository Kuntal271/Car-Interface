# Shan Shui, HALO: the river dragon and the lantern

**Idea.** The gorge is asleep on a dragon's back. One coil of it is the rev ring; the head hooks over the top and comes down to look at a traveller smaller than its eye.
**Own dragon.** A river newt grown old: gill plumes, a leaf crest, nostril pads, antlers that are pine wood with pines on them, four webbed fingers. No emblem, no writing.
**Light.** One key, the pearl at 592,442. It lights every form from inside the ring (belly plates and chin cream, flanks malachite, outer back deep azurite). A thin cool moon from above
left keeps the crown readable. Outside the ring it is night. Cinnabar: the traveller's robe, sash and lantern tassel, and the cranes' crowns as pin points.
**Colour.** Azurite #0B141C to #8CC6E2, malachite #0B1611 to #8AD2A2, ochre and gold #17110A to #FBEBBE, silk #14130D. Grain of pigment and weave of silk is one filter per layer.

## Layers
- `back.svg`: gorge, falls, bridge, traveller, pearl, and the whole coil. `fore.svg`: hand, head, mane, whiskers, near stones and cloud banks.
- **Draw the ring between the two**: it lies on the coil (body starts at radius 283) and passes under head and hand, as in `ui.png`. Drawn on top of both it still misses the near eye (it crosses the brow).
- Slide: tested 8 px each way. Keep downward slides of `fore` under 3 px, the antlers are cut at y 0.

## Zones, after the 35 % scrim, text #F4E9CD (share of pixels at 7:1 or better, 5th percentile)
status 98.8 %, 10.1 | dock 100 %, 13.8 | speed 98.3 %, 9.8 | music 97.3 %, 9.4 | readings 97.9 %, 9.0. Set readings from x 905: the coil's edge runs to about 975 behind them.

## What could move
Pearl (breathes, 4 s), lantern (sways), water on the falls, mane and whiskers (slow drift), cloud banks (4 px sideways), cranes, an eyelid once a minute.

## Rebuild
headsdf.py and paw.py (forms modelled as distance fields, about 5 min) -> head.py, body.py (washes, scales, gold line) -> scene.py -> ui.py (scene, ui, contrast). thumbs.py: the three first ideas.
