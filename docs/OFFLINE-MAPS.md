# Offline map areas (backlog 17, the area half)

## What OpenFreeMap allows (read 2026-12-23)

Sources: <https://openfreemap.org/> (the question "Can my app download areas for offline use?"),
<https://openfreemap.org/quick_start/> ("Mobile Apps") and the terms of service <https://openfreemap.org/tos/> ("Offline
Downloads", last updated 19 December 2026).

- Offline downloads are allowed, each download at most **3,000 tiles and 50 MB**, made with at most 4 parallel requests or
  **with MapLibre Native's built-in offline download at its default settings**, and with a **unique User-Agent** identifying the app.
- Each download is **started by the user**. Larger areas or long routes may be saved as several separate downloads, each within
  the limits. Anything beyond that: ask OpenFreeMap (info@openfreemap.org).
- Collecting data automatically is not allowed except for these offline downloads. The weekly planet files and self-hosting are
  the route for bulk use. We do neither.
- Attribution is required ("OpenFreeMap © OpenMapTiles Data from OpenStreetMap"); the map keeps its attribution line on screen,
  online and offline.
- The terms do not say whether the style, its sprites and its fonts count as tiles; we count only tiles in the estimate, and the
  50 MB cap covers everything a download fetches.

## How Cockpit stays inside them

- **Started by the driver, one area at a time.** "Keep this area" on the map (with no route on) asks first: the size for the
  area on screen, or why not. Nothing downloads before the yes. By voice ("save this map area", "map ka yeh area save karo";
  CockpitAct.KeepArea from team meg) she asks the same question and waits for a spoken yes or a tap on her card ("Keep it" /
  "Not now"); no starts nothing; with no map on screen she says to open it. The voice way works while our own map guides, when
  the button is hidden.
- **Within one download's limits.** The tile pyramid of the area on screen (zoom 5 to 14, OpenFreeMap's vector tiles stop at 14) is
  counted before anything starts (`data/OfflineAreas.kt`); more than 3,000 tiles, or more than 50 MB at 16 kB a tile (generous),
  is refused with the widest square that fits here ("up to about 60 by 60 km fits here"). During the download, a look that passes
  50 MB is stopped and says so.
- **MapLibre's own offline download at its default settings** (`source/OfflineMaps.kt`, `OfflineManager`, nothing tuned), and
  every map request carries Cockpit's own User-Agent. The HTTP client that adds it allows 20 requests at once to the server, as
  MapLibre's own does.
- **Day and night are two downloads** (the "liberty" and "dark" styles, each with its sprites and fonts at the screen's pixel
  ratio), each within the limits, started by the same yes. The tiles are the same; the map database keeps one copy.
- **Mobile data:** on a metered connection she asks first ("You're on mobile data. Download about ... on it?"); a download the
  driver allowed only on Wi-Fi pauses when the unit moves to mobile data and goes on back on Wi-Fi. One connectivity callback is
  registered while a download runs, waits or is paused, and unregistered when none does. A phone's hotspot is Wi-Fi that Android
  marks metered: it counts as mobile data.
- **Lost connection and restarts:** MapLibre waits out a lost connection by itself ("Waiting for a connection"); a download stopped
  by a restart goes on at the next start (on Wi-Fi, or on mobile data if it was allowed there).
- **Room:** before starting, the unit must have the area's size plus 200 MB free, said in words if not ("Not enough space: this
  needs about 40 MB and 30 MB is free."); a full disk during the download stops it and says so.
- **The list:** Settings > Offline maps: each area with its name (when it was kept; no place name is looked up, that would send
  where the car is), size, date and progress, Resume for a stopped one, and Delete (two taps).

## What only a phone or the unit can confirm

The map engine needs the device; the rules and the screens are tested with a fake store (`OfflineKeeperTest`, `OfflineAreasTest`,
`OfflineMapsUiTest`). Not yet seen on a device:
- that a kept area draws with no signal, by day and by night, with its labels (fonts) and icons (sprites);
- the real sizes against the 16 kB-a-tile estimate, and that the 50 MB stop never triggers for an area the estimate let through;
- that the second look's download reuses the first's tiles (one copy on disk);
- that a lost connection resumes by itself, and a restart picks the download up;
- that OpenFreeMap sees our User-Agent (it is set on MapLibre's HTTP client before the first map request).

## Checked by eye (in the test runtime, not on a device)

The map's button and its question card, and Settings > Offline maps, drawn at 1280x800 with text 15% larger, by day and by
night: nothing clipped; the card sits under the map's top buttons, clear of the car and the speed badge. The unit and the S24
themselves were not available here; their check is still to do.
