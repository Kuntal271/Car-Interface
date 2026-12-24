# "Night Post" skin for "Cockpit" (a private car head-unit launcher): art brief shared by all artists

An ORIGINAL world, made for this app. The Night Post is a guild of couriers who carry letters over the mountain passes after dark, each with a
lamp of their own colour. Concept: LAMP AND INK. A hand-inked adventure manga page on black, lit by lamplight. It must look drawn by a
person with a brush, never like a stock vector pack or generic "AI" art. It is shown on a 1280 x 800 car screen on near-black #0B0D0C.

## Originality (most important)
- Everything here is invented for this app: names, faces, hair, clothes, props, emblem. Do NOT draw, echo or lightly alter characters, costumes,
  weapons, creatures, logos or scenes from any existing manga, anime, game or film. If a design starts to remind you of a known character,
  change its silhouette, hair, clothing AND colours. Do not download or trace any artwork.
- Leave out these worn-out tropes altogether: giant swords, headbands, magic books, clovers, horns and single wings, squad capes with animal badges.
- Everyone is an adult, fully clothed, in action or portrait poses; nothing suggestive, no gore, no smoking.

## The guild
- Emblem: a folded letter whose flap opens into a moth's wings, a small flame at the seal.
- Uniform: long waxed road coat, asymmetric button flap, wide knitted scarf, satchel strap; each member wears one bright colour.
- Lead: ISHA VARE, courier of the high pass, late twenties. Dark brown skin, thick black hair in one long loose plait that whips in the wind, a
  scar through the left eyebrow, marigold scarf, a tall crook-shaped lamp staff.
- Crew: TOMAS KEEL (stoker, engine heat: grey beard, goggles pushed up, soot), WREN OKORO (lamp-wright, battery: short coiled hair,
  round earrings, glowing filament in her fingers), BAO LIN (camp cook, fuel: broad, laughing, ladle and steaming pot), ILSE MARR
  (map-maker, routes: sharp nose, short white hair, pencil behind the ear, a map unrolling), DEV SAHNI (signaller, phone: turban, neat
  moustache, a speaking-tube to his ear), PETRA OSK (lookout, camera and reversing: hood, brass spyglass),
  OLD CORVIN (night watchman, standby screen: tall, gaunt, broad hat, long white moustache, a hand lamp held low).
- Voice companion: PIP, a small round moth-eared fox cub, rust and cream, whose tail tip is a tiny lamp.

## Rules for every SVG
- Only `<path>` elements (optionally inside plain `<g id="...">` with NO transform). Each path: `d`, `fill` as #RRGGBB (or `none`), optional
  `fill-opacity`, `fill-rule`, `stroke`, `stroke-width`, `stroke-linecap`, `stroke-linejoin`. No gradients, filters, clip-paths, masks, text, CSS,
  <use>, <circle>, <rect>, images or transforms: a small script turns these into Android vector drawables.
- `viewBox="0 0 W H"` starting at 0 0. At most 1 decimal. Transparent background. At most ~250 paths and 120 KB per figure, 20 KB per motif.
- Paths back to front; groups named by part (`hair`, `face`, `coat`, `eyes`...).

## Drawing style
- Ink lines are FILLED shapes that swell and taper like a brush (thick on the shadow side and at overlaps, thin at the light).
- Two-tone cel shading: a base and one hard-edged shadow; light comes from the figure's own lamp; a thin rim light on any edge that would vanish
  into the black. Solid blacks used boldly, a few hatching lines. Confident angular shapes, not blobs.
- Faces are judged first: correct construction, matching eyes, clear expression. Spend most of your time there.

## Shared palette
ink #0B0D0C | coat #1B2422, coat light #2F3D39 | washi paper #EDE6D3, paper shade #C9BD9E | marigold #F0A92B, deep amber #A8650F
lamp jade #3FB59A, deep jade #1C6557 | ember #E2572B, deep ember #8C2B12 | rust fox #C8622D, cream #F3E3C3 | snow #DCE6E4, slate #7F9490
skins: #5E3A26/#3E2418, #8D5A3B/#643A23, #C68E63/#96613D, #EBC4A0/#C08F69

## How to work
- Render with the preinstalled Chromium: a small Node script with `require('playwright')`, `chromium.launch()`, on #0B0D0C, at the intended size and
  at 2x. LOOK at your renders with the Read tool, criticise them honestly (anatomy, eye alignment, silhouette) and redraw: at least 4 rounds per
  figure. Helpers that turn centre lines into tapered brush strokes are encouraged; keep them in your own folder.
- One browser at a time; the machine has 4 cores and is also compiling.
- /home/user/Car-Interface is read only for you; never commit or push anything.
- Finish with a contact sheet `sheet.png` on #0B0D0C and report: file list with sizes, what is strongest, what is weakest.
